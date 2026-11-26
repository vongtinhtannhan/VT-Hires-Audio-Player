package hires.vppdangngoan.vthiresaudio.source.local

import android.content.Context
import android.net.Uri
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import hires.vppdangngoan.vthiresaudio.core.database.MusicSourceEntity
import java.util.UUID

object LocalScanScheduler {
    private const val PREFS = "local_sources"
    private const val URI_KEY = "tree_uri"

    fun rememberTree(context: Context, uri: Uri) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(URI_KEY, uri.toString()).apply()
    }

    fun rememberedTree(context: Context): Uri? = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(URI_KEY, null)?.let(Uri::parse)

    /** Checks the runtime permission or persisted SAF grant without touching the provider. */
    fun hasReadPermission(context: Context, uri: Uri): Boolean {
        if (uri.scheme == "mediastore") {
            // Without this permission MediaStore lists nothing rather than throwing.
            val permission = if (android.os.Build.VERSION.SDK_INT >= 33) android.Manifest.permission.READ_MEDIA_AUDIO
                else android.Manifest.permission.READ_EXTERNAL_STORAGE
            return context.checkSelfPermission(permission) == android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        if (uri.scheme != "content") return true
        return runCatching {
            context.contentResolver.persistedUriPermissions.any {
                it.uri == uri && it.isReadPermission
            }
        }.getOrDefault(false)
    }

    fun uniqueName(sourceId: Long) = "local-scan-$sourceId"

    fun schedule(context: Context, source: MusicSourceEntity, ignoredDirectories: Set<String> = emptySet()): UUID {
        val request = OneTimeWorkRequestBuilder<LocalScanWorker>()
            .setInputData(Data.Builder().putString(LocalScanWorker.KEY_TREE_URI, source.rootUri).putLong(LocalScanWorker.KEY_SOURCE_ID, source.id).putStringArray(LocalScanWorker.KEY_IGNORED_DIRS, ignoredDirectories.toTypedArray()).build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(uniqueName(source.id), ExistingWorkPolicy.REPLACE, request)
        return request.id
    }
}
