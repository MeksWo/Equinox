package com.personal.equinox.data.lyrics

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

/**
 * Shared recording-identity validator used by name-based lyrics providers so a
 * fuzzy search miss falls through to the next source instead of scrolling the
 * wrong song's lyrics in time with the current track.
 */
object LyricsMatcher {

    /**
     * Returns a positive match score when the candidate represents the same
     * song (and recording variant) as the requested track, or `null` when it
     * should be rejected outright.
     */
    fun scoreCandidate(
        candidateTitle: String?,
        candidateArtist: String?,
        candidateDurationSec: Double?,
        wantedTitle: String,
        wantedArtist: String,
        wantedDurationMs: Long,
        maxDurationDiffSec: Double = 12.0,
        requireArtist: Boolean = true,
    ): Int? {
        val rawCandTitle = candidateTitle?.trim().orEmpty()
        val rawWantedTitle = wantedTitle.trim()
        if (rawCandTitle.isEmpty() || rawWantedTitle.isEmpty()) return null

        val wantedNormArtist = normalize(wantedArtist)
        val titleScore = matchTitleScore(rawCandTitle, rawWantedTitle, wantedArtist) ?: return null

        // Recording-level variants (live, remix, acoustic, karaoke, sped up, language versions)
        // must match unless both sides omit them; remaster/soundtrack tags do not count.
        val candVersions = versionWords(rawCandTitle)
        val wantedVersions = versionWords(rawWantedTitle)
        if (candVersions != wantedVersions) return null

        val artistBonus = when {
            wantedNormArtist.isEmpty() -> {
                // Without an artist, demand an exact core title so common words cannot misfire.
                if (titleScore < TITLE_CORE_EXACT) return null
                0
            }
            else -> {
                val rawCandArtist = candidateArtist?.trim().orEmpty()
                if (rawCandArtist.isEmpty()) {
                    if (requireArtist) return null
                    0
                } else {
                    artistMatchScore(rawCandArtist, wantedArtist)
                        ?: if (requireArtist) return null else 0
                }
            }
        }

        val effectiveTolerance = if (wantedNormArtist.isEmpty()) {
            minOf(maxDurationDiffSec, 4.0)
        } else {
            maxDurationDiffSec
        }

        val durationBonus = if (
            wantedDurationMs > 0L &&
            candidateDurationSec != null &&
            candidateDurationSec > 0.0
        ) {
            val diff = abs(candidateDurationSec - wantedDurationMs / 1000.0)
            if (diff > effectiveTolerance) return null
            when {
                diff <= 1.5 -> 30
                diff <= 3.0 -> 22
                diff <= 6.0 -> 12
                else -> 4
            }
        } else {
            0
        }

        return titleScore + artistBonus + durationBonus
    }

    /**
     * Checks whether synced line timestamps are plausible for a track of
     * [durationMs]. Catches metadata-less providers that return a much longer
     * song (or a tiny bogus fragment) for the active track.
     */
    fun timestampsFitDuration(lines: List<LyricLine>, durationMs: Long): Boolean {
        if (durationMs <= 30_000L) return true
        val sung = lines.filter { !it.isGap && it.text.isNotBlank() }
        if (sung.isEmpty()) return false
        // Plain/unsynced lyrics all carry timestamp 0.
        if (sung.none { it.timeMs > 0L }) return true

        val lastMs = sung.maxOf { line ->
            maxOf(
                line.timeMs,
                line.sungUntilMs ?: 0L,
                line.words.maxOfOrNull(LyricWord::endMs) ?: 0L,
            )
        }
        if (lastMs > durationMs + MAX_SYNCED_OVERHANG_MS) return false
        return true
    }

    /**
     * Checks whether a URL slug or HTML link label plausibly identifies the
     * requested song and artist (used by HTML-only scrapers like Megalobiz).
     */
    fun matchesLinkText(linkText: String, wantedTitle: String, wantedArtist: String): Boolean {
        val hay = normalize(linkText)
        if (hay.isEmpty()) return false
        val hayTokens = hay.split(' ').filter { it.isNotEmpty() }.toSet()
        val titleTokens = coreTitle(wantedTitle).split(' ').filter { it.isNotEmpty() }
        if (titleTokens.isEmpty()) return false
        if (!titleTokens.all { it in hayTokens || (it.length >= 2 && isCjk(it) && hay.contains(it)) }) {
            return false
        }
        val wantedArtists = artistsOf(wantedArtist)
        if (wantedArtists.isEmpty()) return true
        return wantedArtists.any { artist ->
            val parts = artist.split(' ').filter { it.isNotEmpty() }
            parts.isNotEmpty() && parts.all {
                it in hayTokens || (it.length >= 2 && isCjk(it) && hay.contains(it))
            }
        }
    }

    internal fun matchTitleScore(
        candidateTitle: String,
        wantedTitle: String,
        wantedArtist: String,
    ): Int? {
        val candNorm = normalize(candidateTitle)
        val wantedNorm = normalize(wantedTitle)
        if (candNorm.isEmpty() || wantedNorm.isEmpty()) return null
        if (candNorm == wantedNorm) return TITLE_EXACT

        val candCores = titleVariants(candidateTitle, wantedArtist)
        val wantedCores = titleVariants(wantedTitle, wantedArtist)
        if (candCores.any { it in wantedCores }) return TITLE_CORE_EXACT

        // Safe subset check: allows subtitles such as "Song (Subtitle)" vs "Song Subtitle",
        // while rejecting short/ambiguous mismatches like "Stay" vs "Stay With Me" or
        // "Out of Time" vs "Out of Touch".
        for (cand in candCores) {
            for (want in wantedCores) {
                val candTokens = cand.split(' ').filter { it.isNotEmpty() }
                val wantTokens = want.split(' ').filter { it.isNotEmpty() }
                if (candTokens.isEmpty() || wantTokens.isEmpty()) continue

                val (shorter, longer) = if (candTokens.size <= wantTokens.size) {
                    candTokens to wantTokens
                } else {
                    wantTokens to candTokens
                }
                val longerSet = longer.toSet()
                val shorterText = shorter.joinToString("")
                val ratio = shorter.size.toDouble() / longer.size.toDouble()
                val startsSame = longer.take(shorter.size) == shorter
                if (
                    shorter.all { it in longerSet } &&
                    (shorter.size >= 2 || shorterText.length >= 4) &&
                    (ratio >= 0.65 || (startsSame && shorter.size >= 2 && ratio >= 0.5))
                ) {
                    return TITLE_SUBSET
                }

                // Mixed CJK + Latin bilingual titles (e.g. "VORTEX 漩涡" vs "VORTEX").
                val candSegs = scriptSegments(cand)
                val wantSegs = scriptSegments(want)
                if (candSegs.size != wantSegs.size && candSegs.isNotEmpty() && wantSegs.isNotEmpty()) {
                    val shared = candSegs.intersect(wantSegs)
                    if (shared.any { seg -> (isCjk(seg) && seg.length >= 2) || (!isCjk(seg) && seg.length >= 4) }) {
                        return TITLE_SUBSET
                    }
                }
            }
        }
        return null
    }

    internal fun artistMatchScore(candidateArtist: String, wantedArtist: String): Int? {
        val candFull = normalize(candidateArtist)
        val wantFull = normalize(wantedArtist)
        if (candFull.isEmpty() || wantFull.isEmpty()) return null
        if (candFull == wantFull) return ARTIST_EXACT

        val candSet = artistsOf(candidateArtist)
        val wantSet = artistsOf(wantedArtist)
        if (candSet.any { it in wantSet }) return ARTIST_SHARED

        // Guard against cover/tribute/fan-account channels matching the real artist.
        val candSpoof = candFull.split(' ').any { it in SPOOF_ARTIST_WORDS }
        val wantSpoof = wantFull.split(' ').any { it in SPOOF_ARTIST_WORDS }
        if (candSpoof != wantSpoof) return null

        // Whole-token prefix/match for multi-artist labels without separators
        // (e.g. "The Weeknd" vs "The Weeknd Daft Punk"), never matching "Imazee" to "Imazee Fan".
        for (c in candSet) {
            val cTokens = c.split(' ').filter { it.isNotEmpty() }
            for (w in wantSet) {
                val wTokens = w.split(' ').filter { it.isNotEmpty() }
                if (cTokens.isEmpty() || wTokens.isEmpty()) continue
                val (shorter, longer) = if (cTokens.size <= wTokens.size) cTokens to wTokens else wTokens to cTokens
                val extra = longer.filterNot { it in shorter.toSet() }
                if (extra.any { it in SPOOF_ARTIST_WORDS }) continue
                if (shorter.size >= 2 && shorter.all { it in longer.toSet() }) {
                    return ARTIST_PARTIAL
                }
                // Compact punctuation difference: "P!nk" / "AC/DC" -> "acdc" vs "ac dc".
                val cCompact = cTokens.joinToString("")
                val wCompact = wTokens.joinToString("")
                if (cCompact.length >= 3 && cCompact == wCompact) {
                    return ARTIST_SHARED
                }
            }
        }

        // Mixed-script artist names (e.g. "白鲨JAWS" vs "JAWS" or "白鲨").
        val candSegs = scriptSegments(candFull)
        val wantSegs = scriptSegments(wantFull)
        if (candSegs.size > 1 || wantSegs.size > 1) {
            val shared = candSegs.intersect(wantSegs)
            if (shared.any { seg -> (isCjk(seg) && seg.length >= 2) || (!isCjk(seg) && seg.length >= 3) }) {
                return ARTIST_PARTIAL
            }
        }

        return null
    }

    internal fun titleVariants(title: String, artist: String): Set<String> = buildSet {
        val cleaned = title.forLyricsSearch()
        add(coreTitle(title))
        add(coreTitle(cleaned))
        val normArtists = artistsOf(artist)
        for (sep in TITLE_DASH_SEPARATORS) {
            if (!cleaned.contains(sep)) continue
            val parts = cleaned.split(sep, limit = 2)
            if (parts.size != 2) continue
            val left = coreTitle(parts[0])
            val right = coreTitle(parts[1])
            if (left.isEmpty() || right.isEmpty()) continue
            if (left in normArtists) add(right)
            if (right in normArtists) add(left)
        }
        remove("")
    }

    internal fun coreTitle(title: String): String {
        val stripped = title
            .replace(BRACKETED, " ")
            .substringBefore(" | ")
            .substringBefore(" - ")
            .substringBefore(" – ")
            .substringBefore(" — ")
        return normalize(stripped).ifEmpty { normalize(title) }
    }

    internal fun versionWords(title: String): Set<String> {
        val extras = buildString {
            BRACKETED.findAll(title).forEach {
                append(' ')
                append(it.value)
            }
            for (sep in TITLE_DASH_SEPARATORS) {
                val after = title.substringAfter(sep, "")
                if (after.isNotEmpty()) {
                    append(' ')
                    append(after)
                }
            }
        }
        if (extras.isBlank()) return emptySet()
        val tokens = normalize(extras).split(' ').filter { it.isNotEmpty() }
        return tokens.mapNotNull { token ->
            when (token) {
                "remixed", "mix" -> "remix"
                "acapella" -> "cappella"
                "unplugged" -> "acoustic"
                "inst" -> "instrumental"
                "jpn", "jp" -> "japanese"
                "eng", "en" -> "english"
                "kor", "kr" -> "korean"
                "chn", "cn" -> "chinese"
                in VERSION_WORDS -> token
                else -> null
            }
        }.toSet()
    }

    internal fun artistsOf(artist: String): Set<String> = buildSet {
        val trimmed = artist.artistForLyricsSearch()
        val full = normalize(trimmed)
        if (full.isNotEmpty()) add(full)
        trimmed.split(ARTIST_SEPARATORS)
            .map(::normalize)
            .filter { it.isNotEmpty() }
            .forEach(::add)
    }

    /** NFKC + accent-stripped lowercase letters/digits, keeping CJK/Kana/Hangul intact. */
    fun normalize(value: String): String {
        val folded = Normalizer.normalize(value, Normalizer.Form.NFKC)
            .replace(APOSTROPHES, "")
        val decomposed = Normalizer.normalize(folded, Normalizer.Form.NFD)
            .replace(COMBINING_MARKS, "")
            .lowercase(Locale.ROOT)
        val out = StringBuilder(decomposed.length)
        var i = 0
        while (i < decomposed.length) {
            val cp = decomposed.codePointAt(i)
            if (Character.isLetterOrDigit(cp)) {
                out.appendCodePoint(cp)
            } else {
                out.append(' ')
            }
            i += Character.charCount(cp)
        }
        return out.toString().replace(WHITESPACE, " ").trim()
    }

    private fun scriptSegments(normalized: String): Set<String> {
        val result = linkedSetOf<String>()
        val buf = StringBuilder()
        var currentIsCjk: Boolean? = null
        fun flush() {
            if (buf.isNotEmpty()) {
                result.add(buf.toString())
                buf.setLength(0)
            }
        }
        var i = 0
        while (i < normalized.length) {
            val cp = normalized.codePointAt(i)
            i += Character.charCount(cp)
            if (Character.isWhitespace(cp)) {
                flush()
                currentIsCjk = null
                continue
            }
            val cjk = isCjkCodePoint(cp)
            if (currentIsCjk != null && currentIsCjk != cjk) {
                flush()
            }
            currentIsCjk = cjk
            buf.appendCodePoint(cp)
        }
        flush()
        return result
    }

    private fun isCjk(value: String): Boolean =
        value.isNotEmpty() && isCjkCodePoint(value.codePointAt(0))

    private fun isCjkCodePoint(cp: Int): Boolean {
        val script = Character.UnicodeScript.of(cp)
        return script == Character.UnicodeScript.HAN ||
            script == Character.UnicodeScript.HIRAGANA ||
            script == Character.UnicodeScript.KATAKANA ||
            script == Character.UnicodeScript.HANGUL
    }

    private const val TITLE_EXACT = 100
    private const val TITLE_CORE_EXACT = 80
    private const val TITLE_SUBSET = 45
    private const val ARTIST_EXACT = 50
    private const val ARTIST_SHARED = 40
    private const val ARTIST_PARTIAL = 25
    private const val MAX_SYNCED_OVERHANG_MS = 35_000L

    private val TITLE_DASH_SEPARATORS = listOf(" - ", " – ", " — ")
    private val BRACKETED = Regex("""[(\[（【《][^)\]）】》]*[)\]）】》]""")
    private val APOSTROPHES = Regex("""['’`ʼ]""")
    private val COMBINING_MARKS = Regex("""\p{Mn}+""")
    private val WHITESPACE = Regex("""\s+""")
    private val ARTIST_SEPARATORS = Regex(
        """\s*(?:,|&|;|、|・|×|\s+/\s+|\s+and\s+|\s+x\s+|\s+with\s+|\s+feat\.?\s+|\s+ft\.?\s+|\s+featuring\s+|\s+vs\.?\s+)\s*""",
        RegexOption.IGNORE_CASE,
    )
    private val VERSION_WORDS = setOf(
        "live", "remix", "acoustic", "instrumental", "karaoke", "cappella",
        "demo", "cover", "sped", "slowed", "reverb", "nightcore", "lofi",
        "orchestral", "extended", "dub", "club", "piano", "stripped", "parody",
        "japanese", "english", "korean", "chinese", "spanish", "indonesian",
        "french", "german", "thai", "vietnamese", "translation",
    )
    private val SPOOF_ARTIST_WORDS = setOf(
        "karaoke", "tribute", "fan", "parody", "lullaby", "ringtone", "8bit", "midi",
    )
}
