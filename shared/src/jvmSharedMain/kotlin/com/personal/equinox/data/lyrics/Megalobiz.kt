package com.personal.equinox.data.lyrics

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.net.URLDecoder

/** Line-synced community LRC scraped from Megalobiz. */
object Megalobiz {
    private const val BASE = "https://www.megalobiz.com"

    suspend fun lyrics(title: String, artist: String): List<LyricLine>? = withContext(Dispatchers.IO) {
        val search = "$BASE/searchall".toHttpUrl().newBuilder()
            .addQueryParameter("qry", "$artist $title".trim()).build()
        val results = lyricsGet(search.toString()) ?: return@withContext null
        val path = selectLink(results, title, artist) ?: return@withContext null
        val page = lyricsGet(BASE + path.replace("&amp;", "&")) ?: return@withContext null
        val raw = LRC_BODY.find(page)?.groupValues?.get(1) ?: return@withContext null
        val lrc = raw.replace(Regex("""(?i)<br\s*/?>"""), "\n")
            .replace(Regex("""<[^>]+>"""), "")
            .let(EnhancedLrc::decodeEntities)
        LrcLib.parseLrc(lrc).takeIf { lines -> lines.any { it.text.isNotBlank() } }
    }

    /** Picks only a download link whose anchor text or slug matches both title and artist. */
    internal fun selectLink(html: String, title: String, artist: String): String? =
        LRC_ANCHOR.findAll(html)
            .map { match ->
                val path = match.groupValues[1]
                val label = match.groupValues[2].replace(Regex("""<[^>]+>"""), " ")
                val decodedSlug = runCatching { URLDecoder.decode(path, "UTF-8") }.getOrDefault(path)
                path to "$label $decodedSlug"
            }
            .firstOrNull { (_, hay) -> LyricsMatcher.matchesLinkText(hay, title, artist) }
            ?.first

    private val LRC_ANCHOR = Regex(
        """<a\b[^>]*href=[\"'](/lrc/maker/download/[^\"']+)[\"'][^>]*>(.*?)</a>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val LRC_BODY = Regex(
        """id=[\"']lrc_[^\"']*_details[\"'][^>]*>(.*?)</span>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
}
