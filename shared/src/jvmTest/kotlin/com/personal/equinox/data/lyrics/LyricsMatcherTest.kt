package com.personal.equinox.data.lyrics

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsMatcherTest {

    @Test
    fun `forLyricsSearch strips combined 4K official labels, pipes, and CJK OST tags`() {
        assertEquals("Back In Black", "Back In Black (Official 4K Video)".forLyricsSearch())
        assertEquals("Back In Black", "Back In Black [Official HD Music Video]".forLyricsSearch())
        assertEquals("VORTEX", "VORTEX(《时光代理人第二季》动画片头曲)".forLyricsSearch())
        assertEquals("ELEVEN", "ELEVEN | Official Music Video".forLyricsSearch())
        assertEquals("Tick-Tack", "Tick-Tack （Official M/V）".forLyricsSearch())
        // Recording-variant brackets remain intact.
        assertEquals("Dracula (JENNIE Remix)", "Dracula (JENNIE Remix)".forLyricsSearch())
        assertEquals("Everlong (Acoustic)", "Everlong (Acoustic)".forLyricsSearch())
        assertEquals("Song 2 (Live)", "Song 2 (Live)".forLyricsSearch())
    }

    @Test
    fun `BiniLyrics rejects unrelated fuzzy first hit so wrong ISRC cannot poison cache`() {
        val wrongOnly = listOf(
            BiniLyrics.Hit(
                trackName = "Totally Different Song",
                artistName = "Other Artist",
                duration = 200,
                isrc = "USXXX0000001",
                lyricsUrl = "https://lrc.red/s/USXXX0000001.ttml",
            ),
        )
        assertNull(BiniLyrics.best(wrongOnly, "Tick-Tack", "ILLIT", 129_000L))

        val mixed = wrongOnly + BiniLyrics.Hit(
            trackName = "Tick-Tack",
            artistName = "ILLIT",
            duration = 129,
            isrc = "USA2P2451111",
            lyricsUrl = "https://lrc.red/s/USA2P2451111.ttml",
        )
        assertEquals("USA2P2451111", BiniLyrics.best(mixed, "Tick-Tack", "ILLIT", 129_000L)?.isrc)
    }

    @Test
    fun `LrcLib rejects wrong song even when duration matches exactly`() {
        val hits = lyricsJson.parseToJsonElement(
            """
            [
              {"trackName":"Stay With Me","artistName":"Sam Smith","duration":141,"syncedLyrics":"[00:01.00]wrong"},
              {"trackName":"STAY","artistName":"Justin Bieber","duration":240,"syncedLyrics":"[00:01.00]wrong dur"},
              {"trackName":"STAY (Instrumental)","artistName":"The Kid LAROI & Justin Bieber","duration":141,"syncedLyrics":"[00:01.00]inst"}
            ]
            """.trimIndent(),
        ) as JsonArray
        assertNull(LrcLib.selectSearchHit(hits, "STAY", "The Kid LAROI, Justin Bieber", 141))

        val validHits = lyricsJson.parseToJsonElement(
            """
            [
              {"trackName":"Stay With Me","artistName":"Sam Smith","duration":141,"syncedLyrics":"[00:01.00]wrong"},
              {"trackName":"STAY","artistName":"The Kid LAROI & Justin Bieber","duration":142,"syncedLyrics":"[00:01.00]right"}
            ]
            """.trimIndent(),
        ) as JsonArray
        assertEquals(
            "[00:01.00]right",
            LrcLib.selectSearchHit(validHits, "STAY", "The Kid LAROI, Justin Bieber", 141),
        )
    }

    @Test
    fun `KuGou rejects random Chinese songs that only match duration`() {
        val infos = listOf(
            KuGou.SearchSongResponse.Info(hash = "BAD", duration = 255, songname = "随机中文歌", singername = "未知歌手"),
            KuGou.SearchSongResponse.Info(hash = "GOOD", duration = 256, songname = "Back In Black", singername = "AC/DC"),
        )
        assertEquals(listOf("GOOD"), KuGou.selectSongHashes(infos, "Back In Black", "AC/DC", 255_000L, 255))
        assertTrue(KuGou.selectSongHashes(infos.take(1), "Back In Black", "AC/DC", 255_000L, 255).isEmpty())

        val keywordCandidates = listOf(
            KuGou.Candidate(id = "1", accesskey = "a", song = "Wrong Song", singer = "Wrong", duration = 255_000L),
        )
        assertNull(KuGou.selectCandidate(keywordCandidates, "Back In Black", "AC/DC", 255_000L, requireMetadata = true))
    }

    @Test
    fun `Musixmatch returns null instead of picking negative-score wrong track`() {
        val tracks = listOf(
            Musixmatch.Track(trackId = 1L, trackName = "Completely Unrelated", artistName = "Random", trackLength = 300),
            Musixmatch.Track(trackId = 2L, trackName = "ELEVEN (Japanese Ver.)", artistName = "IVE", trackLength = 178),
        )
        assertNull(Musixmatch.selectBestTrack(tracks, "ELEVEN", "IVE", 178))

        val withRight = tracks + Musixmatch.Track(
            trackId = 3L,
            trackName = "ELEVEN",
            artistName = "IVE",
            trackLength = 179,
            hasRichSync = 1,
        )
        assertEquals(3L, Musixmatch.selectBestTrack(withRight, "ELEVEN", "IVE", 178)?.trackId)
    }

    @Test
    fun `PaxSenix never accepts a track on duration match alone`() {
        val appleJson = lyricsJson.parseToJsonElement(
            """
            {"results":{"songs":{"data":[
              {"id":"wrong","attributes":{"name":"Out of Touch","artistName":"Hall & Oates","durationInMillis":201000}}
            ]}}}
            """.trimIndent(),
        )
        assertNull(PaxSenix.bestCandidateId(appleJson, "Out of Time", "The Weeknd", 201_000L))

        val lrcGetWrongOnly = """
            {"lyrics":[
              {"id":"wrong","trackName":"Out of Touch","artistName":"Other","duration":201,
               "syncedLyrics":"[00:01.00]wrong"}
            ]}
        """.trimIndent()
        assertNull(PaxSenix.parseLrcGet(lrcGetWrongOnly, "Out of Time", "The Weeknd", 201_000L))
    }

    @Test
    fun `Genius requires both title and artist match and skips translations`() {
        val candidates = listOf(
            lyricsJson.parseToJsonElement(
                """{"title":"LOVE DIVE","artist_names":"IVE","path":"/Ive-love-dive-lyrics","url":"https://genius.com/wrong-song"}""",
            ) as JsonObject,
            lyricsJson.parseToJsonElement(
                """{"title":"ELEVEN (English Translation)","artist_names":"Genius English Translations","path":"/Genius-english-translations-ive-eleven-lyrics","url":"https://genius.com/trans"}""",
            ) as JsonObject,
            lyricsJson.parseToJsonElement(
                """{"title":"ELEVEN","artist_names":"Somebody Else","path":"/other-eleven-lyrics","url":"https://genius.com/wrong-artist"}""",
            ) as JsonObject,
        )
        assertNull(Genius.bestMatch(candidates, "ELEVEN", "IVE"))

        val withRight = candidates + (lyricsJson.parseToJsonElement(
            """{"title":"ELEVEN","artist_names":"IVE","path":"/Ive-eleven-lyrics","url":"https://genius.com/right"}""",
        ) as JsonObject)
        assertEquals(
            "https://genius.com/right",
            Genius.bestMatch(withRight, "ELEVEN", "IVE")?.get("url")?.toString()?.trim('"'),
        )
    }

    @Test
    fun `Unison, LyricsPlus, BetterLyrics, and Megalobiz validate candidate identity`() {
        assertFalse(Unison.matchesEntry(Unison.Entry(song = "Wrong", artist = "IVE"), "ELEVEN", "IVE"))
        assertTrue(Unison.matchesEntry(Unison.Entry(song = "ELEVEN", artist = "IVE"), "ELEVEN", "IVE"))

        assertFalse(LyricsPlus.matchesMetadata(LyricsPlus.Metadata(title = "Other", artist = "Other", duration = 200.0), "ELEVEN", "IVE", 178_000L))
        assertTrue(LyricsPlus.matchesMetadata(LyricsPlus.Metadata(title = "ELEVEN", artist = "IVE", duration = 179.0), "ELEVEN", "IVE", 178_000L))

        assertFalse(BetterLyrics.matchesEnvelopeMetadata("""{"title":"Wrong","artist":"Someone","ttml":"<tt/>"}""", "ELEVEN", "IVE", 178_000L))
        assertTrue(BetterLyrics.matchesEnvelopeMetadata("""{"ttml":"<tt/>"}""", "ELEVEN", "IVE", 178_000L))

        val html = """
            <a href="/lrc/maker/download/random-popular-song.1">Random Popular Song - Nobody</a>
            <a href="/lrc/maker/download/ive-eleven.2">IVE - ELEVEN</a>
        """.trimIndent()
        assertEquals("/lrc/maker/download/ive-eleven.2", Megalobiz.selectLink(html, "ELEVEN", "IVE"))
        assertNull(Megalobiz.selectLink(html, "Hype Boy", "NewJeans"))
    }

    @Test
    fun `supports accents, contractions, bilingual CJK artists, and rejects spoof fan channels`() {
        assertNotNull(LyricsMatcher.scoreCandidate("APT.", "ROSÉ & Bruno Mars", 170.0, "APT.", "ROSE, Bruno Mars", 170_000L))
        assertNotNull(LyricsMatcher.scoreCandidate("Dont Stop Me Now", "Queen", 209.0, "Don't Stop Me Now", "Queen", 209_000L))
        assertNotNull(LyricsMatcher.scoreCandidate("VORTEX", "JAWS", 195.0, "VORTEX(《时光代理人第二季》动画片头曲)", "白鲨JAWS", 195_000L))
        assertNull(LyricsMatcher.scoreCandidate("Tum Hi Ho", "Imazee Fan", 163.0, "Tum Hi Ho", "Imazee", 163_000L))
        assertNull(LyricsMatcher.scoreCandidate("Back In Black", "Karaoke Tribute Band", 255.0, "Back In Black", "AC/DC", 255_000L))
    }

    @Test
    fun `timestampsFitDuration rejects grossly overhanging synced lyrics while allowing long outros`() {
        val tooLong = listOf(LyricLine(10_000L, "start"), LyricLine(310_000L, "way past end"))
        assertFalse(LyricsMatcher.timestampsFitDuration(tooLong, 180_000L))

        val longOutro = listOf(LyricLine(5_000L, "brief vocal before instrumental outro"))
        assertTrue(LyricsMatcher.timestampsFitDuration(longOutro, 240_000L))

        val normal = listOf(LyricLine(12_000L, "first"), LyricLine(175_000L, "last"))
        assertTrue(LyricsMatcher.timestampsFitDuration(normal, 185_000L))

        val plainUnsynced = listOf(LyricLine(0L, "first"), LyricLine(0L, "second"))
        assertTrue(LyricsMatcher.timestampsFitDuration(plainUnsynced, 185_000L))
    }
}
