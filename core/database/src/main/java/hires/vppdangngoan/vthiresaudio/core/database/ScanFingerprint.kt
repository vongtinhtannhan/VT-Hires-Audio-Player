package hires.vppdangngoan.vthiresaudio.core.database

import hires.vppdangngoan.vthiresaudio.core.model.MetadataText

/** A source that suddenly lists nothing is unavailable far more often than truly emptied. */
fun isSuspiciousEmptyScan(found: Int, existing: Int): Boolean = found == 0 && existing > 0

data class ScanSnapshotRow(
    val uri: String,
    val fileSize: Long?,
    val modifiedAt: Long,
    val sidecarFingerprint: String?,
    val metadataVersion: Int,
    val title: String,
    val artworkId: Long?,
    val id: Long = 0,
    val folder: String? = null,
    val folderPath: String? = null,
)

/** Same rule as [TrackEntity.matchesScanFingerprint], for the lightweight rescan snapshot. */
fun ScanSnapshotRow.matchesScanFingerprint(size: Long, mtime: Long, sidecars: String?): Boolean =
    metadataVersion == MetadataText.VERSION && size > 0 && mtime > 0 && sidecars != null &&
        fileSize == size && modifiedAt == mtime && sidecarFingerprint == sidecars

fun TrackEntity.matchesScanFingerprint(size: Long, mtime: Long, sidecars: String?): Boolean =
    metadataVersion == MetadataText.VERSION && size > 0 && mtime > 0 && sidecars != null &&
        fileSize == size && modifiedAt == mtime && sidecarFingerprint == sidecars
