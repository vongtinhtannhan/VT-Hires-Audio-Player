package hires.vppdangngoan.vthiresaudio.core.database

import hires.vppdangngoan.vthiresaudio.core.model.MetadataText

/** A source that suddenly lists nothing is unavailable far more often than truly emptied. */
fun isSuspiciousEmptyScan(found: Int, existing: Int): Boolean = found == 0 && existing > 0

fun TrackEntity.matchesScanFingerprint(size: Long, mtime: Long, sidecars: String?): Boolean =
    metadataVersion == MetadataText.VERSION && size > 0 && mtime > 0 && sidecars != null &&
        fileSize == size && modifiedAt == mtime && sidecarFingerprint == sidecars
