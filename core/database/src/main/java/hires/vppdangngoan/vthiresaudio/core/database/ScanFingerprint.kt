package hires.vppdangngoan.vthiresaudio.core.database

import hires.vppdangngoan.vthiresaudio.core.model.MetadataText

fun TrackEntity.matchesScanFingerprint(size: Long, mtime: Long, sidecars: String?): Boolean =
    metadataVersion == MetadataText.VERSION && size > 0 && mtime > 0 && sidecars != null &&
        fileSize == size && modifiedAt == mtime && sidecarFingerprint == sidecars
