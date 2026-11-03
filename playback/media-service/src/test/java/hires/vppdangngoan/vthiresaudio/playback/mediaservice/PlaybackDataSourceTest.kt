package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import android.net.Uri
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class PlaybackDataSourceTest {
    @Test fun blockedNetworkOpenDoesNotHoldTheGlobalCacheLock() {
        val entered = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val upstream = object : DataSource {
            override fun open(dataSpec: DataSpec): Long { entered.countDown(); check(release.await(5, java.util.concurrent.TimeUnit.SECONDS)); return 0 }
            override fun read(buffer: ByteArray, offset: Int, length: Int) = -1
            override fun getUri(): Uri? = null
            override fun addTransferListener(transferListener: TransferListener) {}
            override fun close() {}
        }
        val source = PlaybackDataSource(upstream) { it }
        val worker = Thread { source.open(DataSpec.Builder().setUri("https://nas/song").build()) }.apply { start() }
        try {
            assertTrue(entered.await(5, java.util.concurrent.TimeUnit.SECONDS))
            val future = java.util.concurrent.CompletableFuture.supplyAsync { PlaybackCacheFiles.inUse(java.io.File("unused")) }
            assertFalse(future.get(1, java.util.concurrent.TimeUnit.SECONDS))
        } finally { release.countDown(); worker.join(5000); source.close() }
    }
    @Test fun resolvesOnlyTheItemOpenedAndPreservesSeekPosition() {
        val resolved = mutableListOf<String>()
        var opened: DataSpec? = null
        val upstream = object : DataSource {
            override fun open(dataSpec: DataSpec): Long { opened = dataSpec; return 0 }
            override fun read(buffer: ByteArray, offset: Int, length: Int) = -1
            override fun getUri(): Uri? = opened?.uri
            override fun addTransferListener(transferListener: TransferListener) {}
            override fun close() {}
        }
        val source = PlaybackDataSource(upstream) { uri -> resolved += uri.toString(); Uri.parse("https://nas/song") }
        assertTrue(resolved.isEmpty())
        source.open(DataSpec.Builder().setUri("smb://1/album/song.flac").setPosition(123).build())
        assertEquals(listOf("smb://1/album/song.flac"), resolved)
        assertEquals(123L, opened!!.position)
        assertEquals("https://nas/song", opened!!.uri.toString())
        source.close()
    }
}
