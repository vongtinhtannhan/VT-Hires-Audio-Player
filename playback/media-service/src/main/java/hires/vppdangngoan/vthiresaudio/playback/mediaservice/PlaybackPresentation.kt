package hires.vppdangngoan.vthiresaudio.playback.mediaservice

/** Maps transport failures to a short action-oriented message for player surfaces. */
object PlaybackPresentation {
    const val EXTRA_OPEN_NOW_PLAYING = "hires.vthiresaudio.extra.OPEN_NOW_PLAYING"

    /** Remote items also need the Wi-Fi lock; on-device files only need the CPU awake. */
    fun wakeMode(mediaId: String?): Int {
        val value = mediaId.orEmpty()
        val onDevice = value.isEmpty() || value.startsWith("content://") || value.startsWith("file://")
        return if (onDevice) androidx.media3.common.C.WAKE_MODE_LOCAL else androidx.media3.common.C.WAKE_MODE_NETWORK
    }

    fun outputDeviceLabel(type: Int, name: String): String = when (type) {
        android.media.AudioDeviceInfo.TYPE_USB_DEVICE, android.media.AudioDeviceInfo.TYPE_USB_HEADSET -> "USB DAC/AMP · $name"
        android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        android.media.AudioDeviceInfo.TYPE_BLE_HEADSET, android.media.AudioDeviceInfo.TYPE_BLE_SPEAKER -> "Bluetooth · $name"
        android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Loa thiết bị · $name"
        android.media.AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Loa thoại · $name"
        android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET, android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Tai nghe có dây · $name"
        else -> name
    }
    fun friendlyError(message: String?, uri: String?): String {
        val text = message.orEmpty().lowercase()
        return when {
            "permission" in text || "securityexception" in text -> "Không thể đọc tệp nhạc. Hãy cấp lại quyền Âm thanh."
            "404" in text || "not found" in text || "filenotfound" in text -> "Không tìm thấy tệp nhạc trên nguồn đã chọn."
            "timeout" in text || "timed out" in text -> sourceName(uri)?.let { "Máy chủ $it không phản hồi. Hãy kiểm tra kết nối." }
                ?: "Máy chủ nhạc không phản hồi. Hãy kiểm tra kết nối."
            "unknownhost" in text || "network" in text || "connect" in text -> sourceName(uri)?.let { "Không thể kết nối $it. Hãy kiểm tra mạng." }
                ?: "Không thể kết nối nguồn nhạc. Hãy kiểm tra mạng."
            text.isNotBlank() -> "Không thể phát bài này: ${message.orEmpty().take(120)}"
            else -> "Không thể phát bài này."
        }
    }

    fun sourceLabel(type: String?, uri: String?): String = when (type?.lowercase()) {
        "local" -> "Bộ nhớ thiết bị"
        "navidrome" -> "Navidrome"
        "smb" -> "SMB"
        "webdav" -> "WebDAV"
        else -> sourceName(uri) ?: "Nguồn nhạc"
    }

    fun transportLabel(type: String?, uri: String?, buffering: Boolean): String = when {
        buffering -> "Đang tải dữ liệu"
        type.equals("local", true) || uri.orEmpty().startsWith("content://") || uri.orEmpty().startsWith("file://") -> "Phát từ thiết bị"
        else -> "Đang phát trực tuyến"
    }

    /** Retry only transient remote transport failures; missing or local files cannot recover by retrying. */
    fun shouldRetry(uri: String?, message: String?): Boolean {
        val value = uri.orEmpty().lowercase()
        val error = message.orEmpty().lowercase()
        val isRemote = value.startsWith("navidrome://") || value.startsWith("smb://") ||
            value.startsWith("webdav://") || value.startsWith("http://") || value.startsWith("https://")
        val isPermanent = "404" in error || "not found" in error || "filenotfound" in error ||
            "permission" in error || "securityexception" in error || "unsupported" in error
        return isRemote && !isPermanent
    }

    private fun sourceName(uri: String?): String? = when {
        uri.orEmpty().startsWith("navidrome://") -> "Navidrome"
        uri.orEmpty().startsWith("smb://") -> "SMB"
        uri.orEmpty().startsWith("webdav://") -> "WebDAV"
        else -> null
    }
}
