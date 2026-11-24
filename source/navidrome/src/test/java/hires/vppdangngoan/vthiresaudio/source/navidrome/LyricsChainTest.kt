package hires.vppdangngoan.vthiresaudio.source.navidrome

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

class LyricsChainTest {
    private class Fake(override val id: String, private val answer: () -> OnlineLyricsResult?) : LyricsProvider {
        var calls = 0
        override suspend fun find(request: LyricsRequest): OnlineLyricsResult? { calls++; return answer() }
    }

    private val request = LyricsRequest("content://x/1", "Song", "Artist", 200)
    private val synced = OnlineLyricsResult(syncedLyrics = "[00:01.00]synced")
    private val plain = OnlineLyricsResult(plainLyrics = "plain")

    private fun find(vararg providers: LyricsProvider) = runBlocking { LyricsChain(providers.toList()).find(request) }

    @Test fun firstSyncedResultWinsAndStopsTheSearch() {
        val first = Fake("a") { synced }
        val second = Fake("b") { OnlineLyricsResult(syncedLyrics = "[00:09.00]other") }
        val lookup = find(first, second)!!
        assertEquals("a", lookup.providerId)
        assertEquals(0, second.calls)
    }

    @Test fun aLaterSyncedLyricBeatsAnEarlierPlainOne() {
        val lookup = find(Fake("a") { plain }, Fake("b") { synced })!!
        assertEquals("b", lookup.providerId)
        assertEquals("[00:01.00]synced", lookup.result.syncedLyrics)
    }

    @Test fun withNoSyncedLyricTheFirstPlainOneIsKept() {
        val lookup = find(Fake("a") { plain }, Fake("b") { OnlineLyricsResult(plainLyrics = "other plain") })!!
        assertEquals("a", lookup.providerId)
        assertEquals("plain", lookup.result.plainLyrics)
    }

    @Test fun aFailingOrEmptyProviderIsSkipped() {
        val lookup = find(Fake("a") { throw java.io.IOException("offline") }, Fake("b") { OnlineLyricsResult() }, Fake("c") { plain })!!
        assertEquals("c", lookup.providerId)
    }

    @Test fun nothingFoundIsNull() {
        assertNull(find(Fake("a") { null }, Fake("b") { OnlineLyricsResult(plainLyrics = "  ") }))
        assertNull(find())
    }

    @Test fun cancellationIsNotSwallowed() {
        try {
            find(Fake("a") { throw CancellationException("stop") })
            fail()
        } catch (_: CancellationException) { }
    }

    @Test fun orderParsingKeepsKnownIdsOnceAndAppendsMissingOnes() {
        assertEquals(listOf("lrclib", "embedded"), LyricsProviders.parseOrder("lrclib,embedded"))
        assertEquals(listOf("lrclib", "embedded"), LyricsProviders.parseOrder("lrclib"))
        assertEquals(listOf("embedded", "lrclib"), LyricsProviders.parseOrder(null))
        assertEquals(listOf("embedded", "lrclib"), LyricsProviders.parseOrder("bogus, embedded ,embedded,,lrclib"))
    }

    @Test fun disabledParsingIgnoresUnknownIds() {
        assertEquals(setOf("lrclib"), LyricsProviders.parseDisabled("lrclib,bogus"))
        assertEquals(emptySet<String>(), LyricsProviders.parseDisabled(null))
        assertEquals(emptySet<String>(), LyricsProviders.parseDisabled(""))
    }
}
