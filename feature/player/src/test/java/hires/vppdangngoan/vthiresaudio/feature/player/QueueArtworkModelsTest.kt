package hires.vppdangngoan.vthiresaudio.feature.player

import org.junit.Assert.assertEquals
import org.junit.Test

class QueueArtworkModelsTest {
    @Test
    fun updatesReplaceAndRefreshEntriesWithoutDroppingOtherCachedTracks() {
        val cached = linkedMapOf<String, Any?>("a" to "old-a", "b" to null)

        val merged = mergeQueueArtworkModels(
            cached,
            linkedMapOf("a" to "new-a", "c" to "new-c"),
            capacity = 3,
        )

        assertEquals(listOf("b", "a", "c"), merged.keys.toList())
        assertEquals("new-a", merged["a"])
        assertEquals("new-c", merged["c"])
        assertEquals(true, merged.containsKey("b"))
        assertEquals(null, merged["b"])
    }

    @Test
    fun cacheDropsOldestUrisWhenItReachesItsBound() {
        val merged = mergeQueueArtworkModels(
            current = linkedMapOf("a" to "a", "b" to "b"),
            updates = linkedMapOf("c" to "c", "d" to "d"),
            capacity = 3,
        )

        assertEquals(listOf("b", "c", "d"), merged.keys.toList())
    }
}
