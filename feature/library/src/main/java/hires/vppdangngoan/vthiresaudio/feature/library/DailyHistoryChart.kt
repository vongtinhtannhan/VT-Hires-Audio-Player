package hires.vppdangngoan.vthiresaudio.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import hires.vppdangngoan.vthiresaudio.core.database.DailyHistorySummary
import hires.vppdangngoan.vthiresaudio.core.database.PlaybackHistoryDao
import java.util.TimeZone
import kotlinx.coroutines.delay

@Composable
internal fun DailyHistoryChart(dao: PlaybackHistoryDao) {
    var period by rememberSaveable { mutableIntStateOf(30) }
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(60_000)
            value = System.currentTimeMillis()
        }
    }
    val zone = TimeZone.getDefault()
    // Recreate the query only when the local date, timezone, or selected range changes.
    val today = historyWindow(now, 1, zone).days.single().key
    val window = remember(period, today, zone.id) { historyWindow(now, period, zone) }
    val rows by produceState<List<DailyHistorySummary>?>(null, dao, window.startMs, window.endMs) {
        value = null
        dao.observeDailyHistory(window.startMs, window.endMs).collect { value = it }
    }
    val days = remember(window, rows) { fillHistoryDays(window, rows.orEmpty()) }
    var selectedDay by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(window.startMs, window.endMs) { selectedDay = window.days.last().key }
    val selectedSummary = days.firstOrNull { it.day == selectedDay } ?: days.last()
    val scroll = rememberScrollState()
    LaunchedEffect(window.startMs, window.endMs, rows != null) {
        if (rows != null) {
            withFrameNanos { }
            scroll.scrollTo(scroll.maxValue)
        }
    }
    val scheme = MaterialTheme.colorScheme

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(7, 30, 90).forEach { count ->
            FilterChip(
                selected = period == count,
                onClick = { period = count },
                label = { Text("$count ngày") },
                shape = CircleShape,
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = scheme.primary.copy(alpha = .18f),
                    selectedLabelColor = scheme.primary,
                ),
            )
        }
    }

    if (rows == null) {
        Box(Modifier.fillMaxWidth().height(400.dp), contentAlignment = Alignment.Center) {
            Text("Đang tải lịch sử…", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        }
        return
    }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        HistoryMetric(Modifier.weight(1f), days.sumOf { it.plays }.toString(), "Lượt phát")
        HistoryMetric(Modifier.weight(1f), days.count { it.plays > 0 }.toString(), "Ngày có nghe")
    }
    Text("Lượt phát mỗi ngày · chạm một cột để xem chi tiết", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
    val maxPlays = (days.maxOfOrNull { it.plays } ?: 0).coerceAtLeast(1)
    Row(Modifier.fillMaxWidth().horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        days.forEach { day ->
            val isSelected = day.day == selectedSummary.day
            Column(
                Modifier.width(38.dp).clip(RoundedCornerShape(10.dp))
                    .background(if (isSelected) scheme.primary.copy(alpha = .12f) else scheme.surfaceContainerHigh)
                    .clickable(role = Role.Button) { selectedDay = day.day }
                    .semantics(mergeDescendants = true) {
                        selected = isSelected
                        contentDescription = "${displayHistoryDate(day.day)}, ${day.plays} lượt phát, ${day.uniqueTracks} bài khác nhau, ${day.completed} lượt hoàn thành"
                    }.padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(day.plays.toString(), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, maxLines = 1)
                Box(Modifier.height(108.dp).width(24.dp), contentAlignment = Alignment.BottomCenter) {
                    val height = if (day.plays == 0) 2.dp else (104f * day.plays / maxPlays).coerceAtLeast(4f).dp
                    Box(Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp))
                        .background(if (day.plays == 0) Brush.verticalGradient(listOf(scheme.outlineVariant, scheme.outlineVariant))
                        else Brush.verticalGradient(listOf(scheme.tertiary, scheme.primary))))
                }
                Text(shortHistoryDate(day.day), style = MaterialTheme.typography.labelSmall, color = if (isSelected) scheme.primary else scheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(scheme.surfaceContainerHigh).padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(displayHistoryDate(selectedSummary.day), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Text("${selectedSummary.plays} lượt phát · ${selectedSummary.uniqueTracks} bài khác nhau · ${selectedSummary.completed} lượt hoàn thành", style = MaterialTheme.typography.bodyMedium)
        Text("Tổng tiến độ ghi nhận: ${formatRecordedProgress(selectedSummary.progressMs)}", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        if (selectedSummary.plays == 0) Text("Chưa có lượt phát trong ngày này", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
    }
    Text("Tiến độ là tổng vị trí phát được ghi cho từng lượt, có thể khác thời gian nghe thực tế khi tua hoặc nghe lại.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
}

@Composable
private fun HistoryMetric(modifier: Modifier, value: String, label: String) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(12.dp)) {
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Start)
    }
}

internal fun shortHistoryDate(key: String): String = "${key.substring(8, 10)}/${key.substring(5, 7)}"
internal fun displayHistoryDate(key: String): String = "${shortHistoryDate(key)}/${key.substring(0, 4)}"

internal fun formatRecordedProgress(milliseconds: Long): String {
    val seconds = milliseconds.coerceAtLeast(0) / 1_000
    val hours = seconds / 3_600
    val minutes = seconds % 3_600 / 60
    val remainder = seconds % 60
    return buildList {
        if (hours > 0) add("$hours giờ")
        if (minutes > 0) add("$minutes phút")
        if (remainder > 0 || isEmpty()) add("$remainder giây")
    }.joinToString(" ")
}
