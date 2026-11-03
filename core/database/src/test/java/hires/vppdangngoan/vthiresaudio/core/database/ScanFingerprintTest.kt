package hires.vppdangngoan.vthiresaudio.core.database

import org.junit.Assert.*
import org.junit.Test

class ScanFingerprintTest {
    private val scanned = TrackEntity(sourceId = 1, uri = "song", title = "Song", fileSize = 100,
        modifiedAt = 200, metadataVersion = hires.vppdangngoan.vthiresaudio.core.model.MetadataText.VERSION, sidecarFingerprint = "none")

    @Test fun emptyListingNeverDeletesAnExistingLibrary() {
        assertTrue(isSuspiciousEmptyScan(found = 0, existing = 5))
        assertFalse(isSuspiciousEmptyScan(found = 0, existing = 0))
        assertFalse(isSuspiciousEmptyScan(found = 1, existing = 5))
    }

    @Test fun addedOrModifiedSidecarInvalidatesAnUnchangedSong() {
        assertTrue(scanned.matchesScanFingerprint(100, 200, "none"))
        assertFalse(scanned.matchesScanFingerprint(100, 200, "new-lrc"))
        assertFalse(scanned.matchesScanFingerprint(100, 200, "new-cover"))
        assertFalse(scanned.matchesScanFingerprint(100, 201, "none"))
    }

    @Test fun incompleteMetadataOrUnknownFingerprintsMustBeRetried() {
        assertFalse(scanned.copy(metadataVersion = 0).matchesScanFingerprint(100, 200, "none"))
        assertFalse(scanned.matchesScanFingerprint(100, 0, "none"))
        assertFalse(scanned.matchesScanFingerprint(100, 200, null))
    }
}
