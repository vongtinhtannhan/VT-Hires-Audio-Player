package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider
import java.io.File
import java.io.FileNotFoundException
import kotlinx.coroutines.runBlocking

/**
 * Read-only cover thumbnails for Android Auto. Car hosts load browse artwork in
 * their own process, so file paths are useless to them; the session grants
 * each content URI to the controller that receives it.
 */
class ArtworkProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("Artwork is read-only")
        val context = context ?: throw FileNotFoundException(uri.toString())
        val id = uri.pathSegments.takeIf { it.size == 2 && it[0] == PATH }?.get(1)?.toLongOrNull()
            ?: throw FileNotFoundException(uri.toString())
        val entity = runBlocking { MusicDatabaseProvider.get(context).artworkDao().findById(id) }
        val directory = File(context.filesDir, "artwork").canonicalFile
        // Only files owned by ArtworkFileStore may leave the process.
        val file = entity?.thumbnailPath?.let(::File)?.canonicalFile
            ?.takeIf { it.parentFile == directory && it.isFile }
            ?: throw FileNotFoundException(uri.toString())
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String = "image/jpeg"
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()

    companion object {
        private const val PATH = "artwork"

        fun uri(context: Context, artworkId: Long): Uri = Uri.Builder()
            .scheme("content")
            .authority("${context.packageName}.artwork")
            .appendPath(PATH)
            .appendPath(artworkId.toString())
            .build()

        /** Grants are per URI; our own process never needs one. */
        fun grant(context: Context, uri: Uri, packages: Collection<String>) {
            packages.filter { it != context.packageName }.forEach { packageName ->
                runCatching { context.grantUriPermission(packageName, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            }
        }
    }
}
