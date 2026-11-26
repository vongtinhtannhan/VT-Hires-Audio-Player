package hires.vppdangngoan.vthiresaudio.feature.library

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider

@Composable
fun StatisticsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val database = remember(context) { MusicDatabaseProvider.get(context) }
    val dao = database.libraryDao()
    val historyDao = database.playbackHistoryDao()

    val tracks by dao.observeTrackCount().collectAsStateWithLifecycle(0)
    val albums by dao.observeAlbumCount().collectAsStateWithLifecycle(0)
    val artists by dao.observeArtistCount().collectAsStateWithLifecycle(0)
    val duration by dao.observeTotalDurationMs().collectAsStateWithLifecycle(0L)
    val codecs by dao.observeCodecCounts().collectAsStateWithLifecycle(emptyList())
    val sampleRates by dao.observeSampleRateCounts().collectAsStateWithLifecycle(emptyList())
    val bitDepths by dao.observeBitDepthCounts().collectAsStateWithLifecycle(emptyList())

    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val output = remember { audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull() }

    val playCount by historyDao.observePlayCount().collectAsStateWithLifecycle(0)
    val listeningMs by historyDao.observeListeningTimeMs().collectAsStateWithLifecycle(0L)
    val topTracks by historyDao.observeTopTracks().collectAsStateWithLifecycle(emptyList())
    val skipRate by historyDao.observeSkipRate().collectAsStateWithLifecycle(0.0)
    val completionRate by historyDao.observeCompletionRate().collectAsStateWithLifecycle(0.0)

    val chartColors = listOf(StatViolet, StatCyan, StatRose, StatGold, StatTeal, StatOrange)

    Column(modifier.fillMaxSize().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Spacer(modifier = Modifier.height(16.dp))
        Column {
            Text("PHÂN TÍCH", style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp), color = MaterialTheme.colorScheme.primary)
            Text("Thống kê chi tiết", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onBackground)
        }

        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            KpiCard("Bài hát", tracks.toString(), Icons.Outlined.MusicNote, StatViolet)
            KpiCard("Album", albums.toString(), Icons.Outlined.Album, StatCyan)
            KpiCard("Nghệ sĩ", artists.toString(), Icons.Outlined.Person, StatRose)
            KpiCard("Nghe", "${listeningMs / 3_600_000}h", Icons.Outlined.Headphones, StatGold)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatBox(Modifier.weight(1f), "Nghe dở", "${(skipRate * 100).toInt()}%", Icons.Outlined.SkipNext, StatOrange)
            StatBox(Modifier.weight(1f), "Hoàn thành", "${(completionRate * 100).toInt()}%", Icons.Outlined.CheckCircle, StatTeal)
            StatBox(Modifier.weight(1f), "Lượt phát", playCount.toString(), Icons.Outlined.PlayArrow, StatCyan)
        }

        ChartCard("Đầu ra âm thanh (DAC)", Icons.Outlined.Speaker) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(Modifier.size(48.dp).background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary)), CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.AudioFile, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
                }
                Column {
                    Text(output?.productName?.toString() ?: "Không rõ thiết bị", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Kết nối: ${outputType(output?.type)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                }
            }
        }

        if (codecs.isNotEmpty()) {
            ChartCard("Phân bổ định dạng", Icons.Outlined.PieChart) {
                DonutChartWithLegend(codecs.map { (it.codec?.uppercase() ?: "UNKNOWN") to it.count }, chartColors)
            }
        }

        if (sampleRates.isNotEmpty()) {
            ChartCard("Tần số lấy mẫu (Sample Rate)", Icons.Outlined.GraphicEq) {
                DonutChartWithLegend(sampleRates.map { "${it.value / 1000.0} kHz" to it.count }, chartColors.reversed())
            }
        }

        if (bitDepths.isNotEmpty()) {
            ChartCard("Độ sâu bit (Bit Depth)", Icons.Outlined.Memory) {
                DonutChartWithLegend(bitDepths.map { "${it.value}-bit" to it.count }, listOf(StatCyan, StatRose, StatViolet))
            }
        }

        ChartCard("Nghe nhiều nhất", Icons.Outlined.Star) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                topTracks.take(5).forEachIndexed { index, track ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(28.dp).background(if (index == 0) Brush.linearGradient(listOf(StatGold, StatOrange)) else Brush.linearGradient(listOf(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.surfaceContainerHighest)), CircleShape), contentAlignment = Alignment.Center) {
                            Text("${index + 1}", style = MaterialTheme.typography.labelLarge, color = if (index == 0) Color(0xFF3A2600) else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(track.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            Text("${track.count} lượt phát", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        ChartCard("Lịch sử theo ngày", Icons.Outlined.BarChart) {
            DailyHistoryChart(historyDao)
        }
        Spacer(modifier = Modifier.height(32.dp))
    }
}

@Composable
private fun ChartCard(title: String, icon: ImageVector, content: @Composable () -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f)),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(32.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = .14f), RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                }
                Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            }
            content()
        }
    }
}

@Composable
private fun DonutChartWithLegend(values: List<Pair<String, Int>>, colors: List<Color>) {
    val total = values.sumOf { it.second }.coerceAtLeast(1)
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Box(modifier = Modifier.size(120.dp), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeWidth = 32f
                val radius = size.width / 2 - strokeWidth / 2
                drawCircle(trackColor, radius = radius, style = Stroke(width = strokeWidth))
                var currentAngle = -90f
                values.forEachIndexed { index, pair ->
                    val sweepAngle = 360f * pair.second / total
                    drawArc(
                        color = colors[index % colors.size],
                        startAngle = currentAngle,
                        sweepAngle = sweepAngle,
                        useCenter = false,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Butt),
                        size = Size(radius * 2, radius * 2),
                        topLeft = Offset(strokeWidth / 2, strokeWidth / 2)
                    )
                    currentAngle += sweepAngle
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(total.toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("TỔNG", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
            values.take(5).forEachIndexed { index, (label, count) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(12.dp).background(colors[index % colors.size], CircleShape))
                    Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text("${(count * 100f / total).toInt()}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun KpiCard(label: String, value: String, icon: ImageVector, color: Color) {
    val shape = RoundedCornerShape(24.dp)
    Box(
        Modifier
            .width(140.dp)
            .padding(vertical = 6.dp)
            .shadow(12.dp, shape, ambientColor = color.copy(alpha = .4f), spotColor = color.copy(alpha = .5f))
            .clip(shape)
            .background(Brush.linearGradient(listOf(color, color.copy(red = color.red * .7f, green = color.green * .7f, blue = color.blue * .7f))))
    ) {
        // Gloss sheen and rim highlight.
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to Color.White.copy(alpha = .24f), .5f to Color.Transparent)))
        Box(Modifier.matchParentSize().border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = .45f), Color.White.copy(alpha = .05f))), shape))
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { 
            Box(Modifier.background(Color.White.copy(alpha = 0.2f), CircleShape).padding(8.dp)) {
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
            }
            Column {
                Text(value, style = MaterialTheme.typography.headlineSmall, color = Color.White)
                Text(label, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.8f))
            }
        }
    }
}

@Composable
private fun StatBox(modifier: Modifier, label: String, value: String, icon: ImageVector, color: Color) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f)),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(color.copy(alpha = .14f), Color.Transparent))).padding(vertical = 14.dp, horizontal = 10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(icon, contentDescription = null, tint = color)
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private val StatViolet = Color(0xFF8B7CFF)
private val StatCyan = Color(0xFF4FC3F7)
private val StatRose = Color(0xFFFF7EB6)
private val StatGold = Color(0xFFF5C451)
private val StatTeal = Color(0xFF4FD1A5)
private val StatOrange = Color(0xFFFF9F6B)

private fun outputType(type: Int?): String = when (type) {
    AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> "USB DAC"
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET -> "Bluetooth"
    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Loa ngoài"
    AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Tai nghe có dây"
    else -> "Khác"
}
