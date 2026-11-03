package hires.vppdangngoan.vthiresaudio

import android.content.ContentProvider
import android.content.ContentResolver
import android.content.ContentValues
import android.content.ContextWrapper
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import hires.vppdangngoan.vthiresaudio.core.model.Track
import hires.vppdangngoan.vthiresaudio.feature.library.buildPlaybackQueue
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 29)
class LibrarySelectionLatencyTest {
    @Test fun selectionDoesNotOpenEveryFileInTheLibrary() = runBlocking {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("queue-probe-", ".audio", target.cacheDir)
        try {
            file.writeBytes(byteArrayOf(0))
            val opened = mutableListOf<String>()
            val provider = object : ContentProvider() {
                override fun onCreate() = true
                override fun getType(uri: Uri) = "audio/flac"
                override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
                override fun insert(uri: Uri, values: ContentValues?): Uri? = null
                override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
                override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
                override fun openAssetFile(uri: Uri, mode: String): AssetFileDescriptor {
                    opened += uri.toString()
                    // A provider round trip costs time even when every file is local.
                    Thread.sleep(5)
                    return AssetFileDescriptor(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY), 0, file.length())
                }
            }
            val resolver = ContentResolver.wrap(provider)
            val context = object : ContextWrapper(target) {
                override fun getContentResolver() = resolver
            }
            val tracks = (0 until 657).map { Track(id = it.toLong(), sourceId = 1, uri = "content://queue-latency/audio/$it", title = "Song $it", codec = "FLAC") }
            val selected = 400
            val started = SystemClock.elapsedRealtime()
            val queue = buildPlaybackQueue(context, tracks, selected)
            val elapsed = SystemClock.elapsedRealtime() - started
            android.util.Log.i("VTQueueLatencyTest", "tracks=657 opened=${opened.size} buildMs=$elapsed")
            assertEquals("Full queue must remain available", 657, queue.items.size)
            assertEquals(tracks[selected].uri, queue.items[queue.startIndex].mediaId)
            assertTrue("Selecting one song opened ${opened.size} files and took ${elapsed}ms; only the selected file may be probed", opened.size <= 1)
            assertEquals(listOf(tracks[selected].uri), opened)
        } finally { file.delete() }
    }
}
