package hires.vppdangngoan.vthiresaudio.feature.player

import androidx.compose.ui.graphics.Color

internal data class UsbCallbackPresentation(
    val shortText: String,
    val detail: String,
    val containerColor: Color,
)

internal fun usbCallbackPresentation(status: String): UsbCallbackPresentation {
    val profile = Regex("(?:nguồn )?(\\d+) Hz · (\\d+) ch").find(status)
    val profileLabel = profile?.let {
        val khz = it.groupValues[1].toIntOrNull()?.let { rate ->
            if (rate % 1000 == 0) "${rate / 1000} kHz" else "${rate / 1000.0} kHz"
        } ?: it.groupValues[1]
        "$khz · ${it.groupValues[2]} ch"
    }
    return when {
        status.startsWith("AAudio PCM beta callback queue") && status.contains("underrun 0") ->
            UsbCallbackPresentation(
                shortText = "AAudio PCM · ${profileLabel ?: "đang chạy"} · ổn định",
                detail = "Callback PCM đang phát · không thiếu dữ liệu (underrun 0)",
                containerColor = Color(0xFF17853D),
            )
        status.startsWith("AAudio PCM beta callback queue") -> UsbCallbackPresentation(
            shortText = "AAudio PCM · ${profileLabel ?: "đang chạy"}",
            detail = status,
            containerColor = Color(0xFF9A6700),
        )
        status.contains("fallback", ignoreCase = true) || status.contains("lỗi", ignoreCase = true) -> UsbCallbackPresentation(
            shortText = "AAudio fallback Media3",
            detail = status,
            containerColor = Color(0xFFB3261E),
        )
        else -> UsbCallbackPresentation(
            shortText = "AAudio đang chờ cấu hình",
            detail = status,
            containerColor = Color(0xFF9A6700),
        )
    }
}
