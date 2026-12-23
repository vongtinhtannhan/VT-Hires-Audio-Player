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
    fun friendlyError(error: androidx.media3.common.PlaybackException, uri: String?): String {
        val source = sourceName(uri)
        return when (PlaybackFailure.of(error)) {
            PlaybackFailure.PERMISSION -> source?.let { "$it từ chối quyền đọc tệp nhạc. Hãy kiểm tra tài khoản và quyền thư mục." }
                ?: "Không thể đọc tệp nhạc. Hãy cấp lại quyền Âm thanh."
            PlaybackFailure.AUTH -> "${source ?: "Máy chủ nhạc"} từ chối truy cập. Hãy kiểm tra lại đăng nhập."
            PlaybackFailure.NOT_FOUND -> "Không tìm thấy tệp nhạc trên nguồn đã chọn."
            PlaybackFailure.TIMEOUT -> "Máy chủ ${source ?: "nhạc"} không phản hồi. Hãy kiểm tra kết nối."
            PlaybackFailure.NETWORK -> "Không thể kết nối ${source ?: "nguồn nhạc"}. Hãy kiểm tra mạng."
            PlaybackFailure.SERVER -> "Máy chủ ${source ?: "nhạc"} đang gặp lỗi. Hãy thử lại sau."
            PlaybackFailure.UNSUPPORTED -> "Tệp nhạc bị hỏng hoặc máy không hỗ trợ định dạng này."
            PlaybackFailure.OUTPUT -> "Thiết bị âm thanh không phát được bài này."
            // Never the raw message: HTTP exception text may carry the stream URL and its token.
            PlaybackFailure.OTHER -> "Không thể phát bài này (${error.errorCodeName.removePrefix("ERROR_CODE_")})."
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

    private fun sourceName(uri: String?): String? = when {
        uri.orEmpty().startsWith("navidrome://") -> "Navidrome"
        uri.orEmpty().startsWith("smb://") -> "SMB"
        uri.orEmpty().startsWith("webdav://") -> "WebDAV"
        else -> null
    }
}
