package hires.vppdangngoan.vthiresaudio.core.database

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DuplicateFinderTest {
    private var nextId = 1L
    private fun track(
        title: String, artist: String? = "Artist", durationMs: Long? = 200_000, quality: String = "Lossless",
        bitDepth: Int? = 16, sampleRate: Int? = 44_100, bitrate: Int? = 900, size: Long? = 30_000_000, source: Long = 1,
    ) = DuplicateCandidate(nextId++, source, "uri://${nextId}", title, artist, null, durationMs, "flac", bitrate, sampleRate, bitDepth, size, quality)

    @Test fun sameTitleArtistAndDurationAreGroupedBestFirst() {
        val lossy = track("Song", quality = "Lossy", bitDepth = null, sampleRate = 44_100, bitrate = 320, size = 8_000_000)
        val hires = track("Song", quality = "Hires", bitDepth = 24, sampleRate = 96_000, bitrate = 2800, size = 90_000_000)
        val cd = track("Song")
        val groups = DuplicateFinder.find(listOf(lossy, cd, hires))
        assertEquals(1, groups.size)
        assertEquals(listOf(hires.id, cd.id, lossy.id), groups.single().tracks.map { it.id })
        assertEquals(hires.id, groups.single().best.id)
    }

    @Test fun caseSpacingAndPunctuationDoNotMatter() {
        val groups = DuplicateFinder.find(listOf(track("Hello,  World!"), track("hello world")))
        assertEquals(1, groups.size)
    }

    @Test fun vietnameseDiacriticsAreKeptAndNfdMatchesNfc() {
        val nfd = java.text.Normalizer.normalize("Đặng Thái Sơn", java.text.Normalizer.Form.NFD)
        assertEquals(1, DuplicateFinder.find(listOf(track("Bài", artist = "Đặng Thái Sơn"), track("Bài", artist = nfd))).size)
        assertTrue(DuplicateFinder.find(listOf(track("Bài", artist = "Đặng"), track("Bài", artist = "Dang"))).isEmpty())
    }

    @Test fun differentVersionsAreNotDuplicates() {
        assertTrue(DuplicateFinder.find(listOf(track("Song"), track("Song (Live)"))).isEmpty())
        assertTrue(DuplicateFinder.find(listOf(track("Song"), track("Song - Remix"))).isEmpty())
    }

    @Test fun durationBeyondToleranceSplitsTheGroup() {
        assertTrue(DuplicateFinder.find(listOf(track("Song", durationMs = 200_000), track("Song", durationMs = 230_000))).isEmpty())
        assertEquals(1, DuplicateFinder.find(listOf(track("Song", durationMs = 200_000), track("Song", durationMs = 201_900))).size)
    }

    @Test fun twoSeparateVersionsInOneTitleFormTwoGroups() {
        val groups = DuplicateFinder.find(listOf(
            track("Song", durationMs = 200_000), track("Song", durationMs = 200_500),
            track("Song", durationMs = 260_000), track("Song", durationMs = 260_800),
        ))
        assertEquals(2, groups.size)
        assertTrue(groups.all { it.tracks.size == 2 })
    }

    @Test fun missingArtistOrDurationIsSkipped() {
        assertTrue(DuplicateFinder.find(listOf(track("Track 01", artist = null), track("Track 01", artist = null))).isEmpty())
        assertTrue(DuplicateFinder.find(listOf(track("Song", durationMs = null), track("Song", durationMs = null))).isEmpty())
        assertTrue(DuplicateFinder.find(listOf(track("Song", durationMs = 0), track("Song", durationMs = 0))).isEmpty())
    }

    @Test fun uniqueTracksProduceNoGroups() {
        assertTrue(DuplicateFinder.find(listOf(track("A"), track("B"), track("C", artist = "Other"))).isEmpty())
        assertTrue(DuplicateFinder.find(emptyList()).isEmpty())
    }

    @Test fun duplicatesAcrossSourcesAreFoundAndTiesAreStable() {
        val a = track("Song", source = 1)
        val b = track("Song", source = 2)
        val group = DuplicateFinder.find(listOf(b, a)).single()
        assertEquals(listOf(a.id, b.id), group.tracks.map { it.id })
    }

    @Test fun albumArtistIsUsedWhenPerformerIsMissing() {
        val a = track("Song", artist = null).copy(albumArtist = "Band")
        val b = track("Song", artist = "Band")
        assertEquals(1, DuplicateFinder.find(listOf(a, b)).size)
    }
}
