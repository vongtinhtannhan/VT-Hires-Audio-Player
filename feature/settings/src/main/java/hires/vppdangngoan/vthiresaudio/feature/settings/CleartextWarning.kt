package hires.vppdangngoan.vthiresaudio.feature.settings

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

internal fun isCleartextServer(server: String): Boolean = server.trim().startsWith("http://", ignoreCase = true)

/** Cleartext is allowed for LAN and VPN servers, so the risk must be visible where it is chosen. */
@Composable
internal fun CleartextWarning(server: String) {
    if (!isCleartextServer(server)) return
    val context = LocalContext.current
    val vietnamese = remember(context) {
        context.getSharedPreferences("app_preferences", Context.MODE_PRIVATE).getBoolean("vietnamese", true)
    }
    Text(
        if (vietnamese) "Kết nối HTTP không được mã hóa: người khác trên cùng mạng có thể xem nhạc đang phát và lấy thông tin đăng nhập. Chỉ dùng trong mạng tin cậy như LAN hoặc VPN."
        else "HTTP is not encrypted: others on the same network can see what you play and capture your login. Use it only on a trusted network such as a LAN or VPN.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
    )
}
