package hires.vppdangngoan.vthiresaudio.feature.library

import hires.vppdangngoan.vthiresaudio.core.model.Track
import org.junit.Assert.*
import org.junit.Test

class CollectionLayoutTest {
    private fun track(id: Long, disc: Int? = null, ms: Long? = null) = Track(id = id, sourceId = 1, uri = "$id", title = "$id", discNumber = disc, durationMs = ms)

    @Test fun discHeadersAppearOnlyWhenAnAlbumHasSeveralDiscs() {
        assertEquals(emptyMap<Int, Int>(), discStarts(listOf(track(1, 1), track(2, 1))))
        assertEquals(emptyMap<Int, Int>(), discStarts(listOf(track(1), track(2))))
        assertEquals(mapOf(0 to 1, 2 to 2), discStarts(listOf(track(1, 1), track(2, 1), track(3, 2))))
    }

    @Test fun songsWithoutADiscNumberBelongToTheFirstDisc() {
        assertEquals(mapOf(0 to 1, 2 to 2), discStarts(listOf(track(1), track(2, 1), track(3, 2))))
    }

    @Test fun totalLengthIsReadable() {
        assertEquals("1 giờ 5 phút", totalDuration(listOf(track(1, ms = 3_600_000), track(2, ms = 300_000)), vi = true))
        assertEquals("1 hr 5 min", totalDuration(listOf(track(1, ms = 3_900_000)), vi = false))
        assertEquals("4 phút", totalDuration(listOf(track(1, ms = 220_000), track(2)), vi = true))
        assertNull("no song has a known length", totalDuration(listOf(track(1)), vi = true))
    }

    @Test fun selectionTogglesAndKeepsTheOrderOfTaps() {
        var chosen = emptyList<Long>()
        listOf(5L, 2L, 9L, 2L).forEach { chosen = chosen.toggled(it) }
        assertEquals(listOf(5L, 9L), chosen)
    }
}
