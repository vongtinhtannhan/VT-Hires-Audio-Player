package hires.vppdangngoan.vthiresaudio.source.navidrome

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking

class CacheFilesTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun strictDoesNotTrustLegacyCacheWithoutOriginalRequestEvidence() {
        val directory = temp.newFolder()
        val identity = NavidromeIdentity.payload("https://nas", "user", "song")
        val file = File(directory, NavidromeDownloadManager.cacheKeyFor(identity) + ".audio").apply { writeText("audio") }
        val manager = NavidromeDownloadManager(directory)
        assertNotNull(manager.cachedFile(identity))
        assertNull(manager.cachedFile(identity, requireOriginal = true))
        File(file.path + ".original").writeText("raw-v1:${file.length()}")
        assertEquals(file, manager.cachedFile(identity, requireOriginal = true))
        file.appendText("different")
        assertNull(manager.cachedFile(identity, requireOriginal = true))
    }

    @Test fun legacyOfflineEntryUsesItsExistingCacheKeyForDisplayAndDeletion() {
        val directory = temp.newFolder()
        val key = NavidromeDownloadManager.cacheKeyFor("song-42")
        File(directory, "$key.audio").writeBytes(byteArrayOf(1, 2))
        File(directory, "$key.meta").writeText("My song\nArtist\nAlbum")
        val manager = NavidromeDownloadManager(directory)
        val entry = manager.cachedTracks().single()
        assertEquals("My song", entry.title)
        assertTrue(manager.deleteCachedTrack(entry))
        assertTrue(manager.cachedTracks().isEmpty())
    }

    @Test fun cachedManualDownloadRepairsMetadataWithoutNetworkAccess() = runBlocking {
        val directory = temp.newFolder()
        val identity = NavidromeIdentity.payload("https://invalid.invalid", "", "song")
        val key = NavidromeDownloadManager.cacheKeyFor(identity)
        File(directory, "$key.audio").writeText("already downloaded")
        val manager = NavidromeDownloadManager(directory)
        manager.download("https://invalid.invalid", "", "", "song", "Recovered title")
        assertEquals("Recovered title", manager.cachedTracks().single().title)
        assertEquals(identity, manager.cachedTracks().single().id)
    }

    @Test fun oversizedDownloadPreservesPreviousFileAndCleansPartial() {
        val directory = temp.newFolder()
        val target = File(directory, "track.audio").apply { writeText("old") }
        try { writeCacheFile(target, 3) { ByteArrayInputStream("oversized".toByteArray()) }; fail("Limit ignored") }
        catch (_: IOException) { }
        assertEquals("old", target.readText())
        assertEquals(listOf("track.audio"), directory.listFiles()!!.map { it.name })
    }

    @Test fun exactBudgetCommitsCompleteFile() {
        val target = File(temp.newFolder(), "track.audio")
        writeCacheFile(target, 4) { ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)) }
        assertEquals(4L, target.length())
    }

    @Test fun failedCopyDoesNotConsumeManualOfflineFile() {
        val directory = temp.newFolder()
        val offline = File(directory, "manual.audio").apply { writeText("keep offline") }
        val smart = File(directory, "smart.audio")
        try { writeCacheFile(smart, 2) { offline.inputStream() }; fail("Limit ignored") }
        catch (_: IOException) { }
        assertEquals("keep offline", offline.readText())
        assertFalse(smart.exists())
    }
}
