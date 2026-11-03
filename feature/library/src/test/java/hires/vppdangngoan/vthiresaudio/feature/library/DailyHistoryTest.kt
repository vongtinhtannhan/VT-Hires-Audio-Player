package hires.vppdangngoan.vthiresaudio.feature.library

import hires.vppdangngoan.vthiresaudio.core.database.DailyHistorySummary
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class DailyHistoryTest {
    private fun timestamp(zone: TimeZone, year: Int, month: Int, day: Int, hour: Int): Long =
        Calendar.getInstance(zone).apply {
            clear()
            set(year, month - 1, day, hour, 0, 0)
        }.timeInMillis

    @Test fun windowUsesLocalMidnightsAndIncludesEmptyDays() {
        val zone = TimeZone.getTimeZone("Asia/Ho_Chi_Minh")
        val window = historyWindow(timestamp(zone, 2026, 10, 27, 10), 3, zone)
        assertEquals(listOf("2026-10-25", "2026-10-26", "2026-10-27"), window.days.map { it.key })
        assertEquals(timestamp(zone, 2026, 10, 25, 0), window.startMs)
        assertEquals(timestamp(zone, 2026, 10, 28, 0), window.endMs)
        val rows = listOf(DailyHistorySummary("2026-10-26", 2, 1, 1, 12_000))
        val filled = fillHistoryDays(window, rows)
        assertEquals(listOf(0, 2, 0), filled.map { it.plays })
        assertEquals(1, filled[1].uniqueTracks)
        assertEquals(0L, filled.last().progressMs)
    }

    @Test fun windowUsesCalendarDaysAcrossDaylightSaving() {
        val zone = TimeZone.getTimeZone("America/New_York")
        val window = historyWindow(timestamp(zone, 2026, 3, 9, 12), 3, zone)
        assertEquals(listOf("2026-03-07", "2026-03-08", "2026-03-09"), window.days.map { it.key })
        assertEquals(23 * 3_600_000L, window.days[2].startMs - window.days[1].startMs)
        assertEquals(timestamp(zone, 2026, 3, 10, 0), window.endMs)
    }

    @Test fun progressFormattingKeepsSecondsAndDoesNotInventNegativeTime() {
        assertEquals("0 giây", formatRecordedProgress(-1))
        assertEquals("1 giờ 2 phút 3 giây", formatRecordedProgress(3_723_000))
        assertEquals("07/03/2026", displayHistoryDate("2026-03-07"))
    }
}
