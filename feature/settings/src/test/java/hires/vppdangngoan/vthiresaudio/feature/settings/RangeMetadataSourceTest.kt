package hires.vppdangngoan.vthiresaudio.feature.settings

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class RangeMetadataSourceTest {
    @Test fun largeFileTailCanBeReadWithoutFetchingItsBodyAndBlocksAreReused() {
        val calls = mutableListOf<Pair<Long, Int>>()
        val length = 5L * 1024 * 1024 * 1024
        RangeMetadataSource(length) { position, count ->
            calls += position to count
            ByteArray(count) { 42 }
        }.use { source ->
            val buffer = ByteArray(16)
            assertEquals(16, source.readAt(length - 32, buffer, 0, 16))
            assertEquals(16, source.readAt(length - 16, buffer, 0, 16))
            assertEquals(1, calls.size)
            assertEquals(RangeMetadataSource.BLOCK_BYTES, calls.single().second)
            assertEquals(-1, source.readAt(length, buffer, 0, 16))
        }
    }

    @Test fun pathologicalParserCannotExceedNetworkBudget() {
        var bytes = 0L
        RangeMetadataSource(Long.MAX_VALUE) { _, count -> bytes += count; ByteArray(count) }.use { source ->
            try {
                repeat(600) { source.readAt(it * RangeMetadataSource.BLOCK_BYTES.toLong(), ByteArray(1), 0, 1) }
                fail("Budget not enforced")
            } catch (_: IOException) { }
            assertTrue(source.budgetExceeded)
            assertEquals(RangeMetadataSource.MAX_TRANSFER_BYTES, bytes)
        }
    }
}
