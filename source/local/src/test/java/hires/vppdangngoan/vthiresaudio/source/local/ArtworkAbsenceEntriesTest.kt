package hires.vppdangngoan.vthiresaudio.source.local

import org.junit.Assert.*
import org.junit.Test

class ArtworkAbsenceEntriesTest {
    @Test fun expiryAndClockRollbackNeverSkipRetry() {
        val entries = ArtworkAbsenceEntries(capacity = 2, ttlMs = 100)
        entries.record("file-version", 1000)
        assertTrue(entries.contains("file-version", 1099))
        assertFalse(entries.contains("file-version", 1100))
        assertFalse(entries.contains("file-version", 999))
        assertFalse(entries.contains("changed-file-version", 1001))
    }

    @Test fun boundedEvictionAndRefreshKeepNewestResults() {
        val entries = ArtworkAbsenceEntries(capacity = 2, ttlMs = 100)
        entries.record("a", 1000)
        entries.record("b", 1001)
        entries.record("a", 1002)
        entries.record("c", 1003)
        assertTrue(entries.contains("a", 1004))
        assertFalse(entries.contains("b", 1004))
        assertEquals(setOf("a", "c"), entries.snapshot(1004).keys)
        assertTrue(entries.snapshot(1103).isEmpty())
    }

    @Test fun recoveredArtworkInvalidatesAbsence() {
        val entries = ArtworkAbsenceEntries()
        entries.record("file", 1000)
        assertTrue(entries.remove("file"))
        assertFalse(entries.contains("file", 1001))
    }
}
