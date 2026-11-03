package hires.vppdangngoan.vthiresaudio.feature.library

import hires.vppdangngoan.vthiresaudio.core.database.DailyHistorySummary
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

internal data class HistoryDay(val key: String, val startMs: Long)
internal data class HistoryWindow(val startMs: Long, val endMs: Long, val days: List<HistoryDay>)

/** Calendar arithmetic preserves local midnights across daylight-saving changes. */
internal fun historyWindow(nowMs: Long, count: Int, zone: TimeZone): HistoryWindow {
    require(count > 0)
    val calendar = Calendar.getInstance(zone).apply {
        timeInMillis = nowMs
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        add(Calendar.DAY_OF_YEAR, 1 - count)
    }
    val start = calendar.timeInMillis
    val formatter = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = zone }
    val days = List(count) {
        HistoryDay(formatter.format(calendar.time), calendar.timeInMillis).also {
            calendar.add(Calendar.DAY_OF_YEAR, 1)
        }
    }
    return HistoryWindow(start, calendar.timeInMillis, days)
}

internal fun fillHistoryDays(window: HistoryWindow, rows: List<DailyHistorySummary>): List<DailyHistorySummary> {
    val byDay = rows.associateBy { it.day }
    return window.days.map { day -> byDay[day.key] ?: DailyHistorySummary(day.key, 0, 0, 0, 0) }
}
