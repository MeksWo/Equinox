package com.personal.equinox.data.lyrics

/**
 * A YouTube title, as a lyrics database would have indexed it.
 *
 * Strips upload packaging and featured-artist credits that lyrics catalogues do
 * not index under, while preserving recording variants such as `(Remix)`,
 * `(Acoustic)`, `(Live)`, `(Remastered 2011)`, and `(Sped Up)` so a search does
 * not return lyrics for a different recording.
 */
fun String.forLyricsSearch(): String {
    var name = this
    PIPE_PACKAGING.let { name = it.replace(name, "") }
    CREDITS.forEach { pattern -> name = pattern.replace(name, " ") }
    return name.replace(WHITESPACE, " ").trim().trimEnd(',', '-', '–', '—', '|').trim()
        // A title that was *only* packaging is no title at all; better to ask
        // with what we were given than with nothing.
        .ifBlank { trim() }
}

/**
 * Trims auto-generated channel suffixes (such as `" - Topic"`) from a YouTube
 * Music artist string.
 */
fun String.artistForLyricsSearch(): String =
    removeSuffix(" - Topic").trim().ifBlank { trim() }

private val WHITESPACE = Regex("""\s+""")

private val PIPE_PACKAGING = Regex(
    """\s*\|\s*(?:(?:official|music|lyric(?:s|al)?|full|hd|hq|4k|8k|uhd|audio|video|m/?v|visuali[sz]er|prod\.?.*)\s*)+$""",
    RegexOption.IGNORE_CASE,
)

private val CREDITS = listOf(
    // Bracketed credits: (feat. X), [ft. X], (with X), including full-width brackets.
    Regex("""\s*[(\[（【]\s*(feat|ft|featuring|with)\b[^)\]）】]*[)\]）】]""", RegexOption.IGNORE_CASE),
    // The same, unbracketed and running to the end of the title.
    Regex("""\s+(feat|ft|featuring)\.?\s+.*$""", RegexOption.IGNORE_CASE),
    // Upload packaging labels, including combinations like "(Official 4K Video)" or "[Official HD M/V]".
    Regex(
        """\s*[(\[（【]\s*(?:(?:official|music|4k|8k|uhd|hd|hq|full|color\s+coded|eng\s+sub|indo\s+sub|sub\s+indo)\s+)*""" +
            """(?:video|audio|visuali[sz]er|lyrics?\s*video|lyrical(?:\s+video)?|lyrics?|m/?v|hd|hq|4k|8k|uhd|full\s*song|full\s*audio|performance\s*video)""" +
            """(?:\s+(?:4k|8k|uhd|hd|hq|video|audio|ver\.?))*\s*[)\]）】]""",
        RegexOption.IGNORE_CASE,
    ),
    Regex("""\s*[(\[（【]\s*official\s*[)\]）】]""", RegexOption.IGNORE_CASE),
    // Soundtrack / anime OP-ED annotations containing CJK book titles, e.g. "VORTEX(《时光代理人第二季》动画片头曲)".
    Regex("""\s*[(\[（【][^)\]）】]*《[^》]+》[^)\]）】]*[)\]）】]"""),
)
