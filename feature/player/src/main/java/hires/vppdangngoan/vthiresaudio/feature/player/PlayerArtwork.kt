package hires.vppdangngoan.vthiresaudio.feature.player

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import hires.vppdangngoan.vthiresaudio.core.common.BoundedArtworkDecoder
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabase
import hires.vppdangngoan.vthiresaudio.core.database.TrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext

@Composable
internal fun rememberCurrentTrack(database: MusicDatabase, uri: String?): TrackEntity? {
    val flow = remember(database, uri) { uri?.let(database.trackDao()::observeByUri) ?: flowOf(null) }
    return flow.collectAsStateWithLifecycle(initialValue = null).value
}

/** Decode work belongs off the composition thread. Rendered images are owned by GC. */
@Composable
internal fun rememberDecodedArtwork(bytes: ByteArray?, maxEdge: Int): Bitmap? {
    val bitmap by produceState<Bitmap?>(null, bytes, maxEdge) {
        value = null
        value = withContext(Dispatchers.Default) { BoundedArtworkDecoder.decode(bytes, maxEdge) }
    }
    return bitmap
}
