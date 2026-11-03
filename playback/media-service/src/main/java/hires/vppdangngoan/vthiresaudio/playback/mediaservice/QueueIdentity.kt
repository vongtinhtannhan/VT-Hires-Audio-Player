package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import android.os.Bundle
import androidx.media3.common.MediaItem
import java.util.UUID

const val QUEUE_ENTRY_ID = "vt_queue_entry_id"

/** Identifies an occurrence, so two copies of the same song remain distinct. */
fun MediaItem.withQueueIdentity(fresh: Boolean = false): MediaItem {
    if (!fresh && !mediaMetadata.extras?.getString(QUEUE_ENTRY_ID).isNullOrEmpty()) return this
    val extras = Bundle(mediaMetadata.extras ?: Bundle.EMPTY).apply {
        putString(QUEUE_ENTRY_ID, UUID.randomUUID().toString())
    }
    return buildUpon().setMediaMetadata(mediaMetadata.buildUpon().setExtras(extras).build()).build()
}
