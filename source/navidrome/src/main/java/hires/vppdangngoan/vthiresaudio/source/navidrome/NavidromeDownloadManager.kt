package hires.vppdangngoan.vthiresaudio.source.navidrome

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.security.MessageDigest

class NavidromeDownloadManager internal constructor(private val cacheDirectory: File) {
    constructor(context: Context) : this(File(context.filesDir, "navidrome-cache"))
    data class CachedTrack(val id: String, val title: String, val artist: String?, val album: String?, val cacheKey: String = cacheKeyFor(id))
    private val directory get() = cacheDirectory.also { it.mkdirs() }

    suspend fun download(server: String, username: String, password: String, trackId: String, title: String = trackId, artist: String? = null, album: String? = null): File = withContext(Dispatchers.IO) {
        val identity = NavidromeIdentity.payload(server, username, trackId)
        val target = fileFor(identity, "audio")
        if (!target.exists() || target.length() == 0L) downloadTo(server, username, password, trackId, target)
        fileFor(identity, "meta").writeText(listOf(title, artist.orEmpty(), album.orEmpty(), identity).joinToString("\n"))
        target
    }

    /** Smart cache downloads into its own directory without owning manual offline files. */
    suspend fun downloadTo(server: String, username: String, password: String, trackId: String, target: File, maxBytes: Long = Long.MAX_VALUE): File = withContext(Dispatchers.IO) {
        val identity = NavidromeIdentity.payload(server, username, trackId)
        val remoteId = NavidromeIdentity.remoteId(server, username, identity)
        val request = Request.Builder().url(navidromeStreamUrl(server, username, password, remoteId)).build()
        NavidromeHttp.downloadClient.newCall(request).useCancellable { response ->
            check(response.isSuccessful) { "Download failed: HTTP ${response.code}" }
            val body = response.body ?: error("Empty response")
            writeCacheFile(target, maxBytes) { body.byteStream() }
            File(target.path + ".original").writeText("raw-v1:${target.length()}")
            target
        }
    }

    suspend fun downloadArtwork(server: String, username: String, password: String, coverArtId: String): File = withContext(Dispatchers.IO) {
        val target = fileFor(NavidromeIdentity.payload(server, username, coverArtId), "jpg")
        if (target.exists() && target.length() > 0) return@withContext target
        val temp = File(directory, target.name + ".part")
        val request = Request.Builder().url(navidromeCoverUrl(server, username, password, coverArtId)).build()
        NavidromeHttp.client.newCall(request).useCancellable { response ->
            check(response.isSuccessful) { "Artwork download failed: HTTP ${response.code}" }
            response.body?.byteStream()?.use { input -> temp.outputStream().use { output -> input.copyTo(output); output.fd.sync() } } ?: error("Empty artwork response")
        }
        check(temp.exists() && temp.length() > 0) { "Empty artwork response" }
        check(temp.renameTo(target)) { "Cannot finalize artwork" }
        target
    }

    fun cachedFile(trackId: String, requireOriginal: Boolean = false): File? = fileFor(trackId, "audio").takeIf {
        NavidromeIdentity.parse(trackId) != null && it.exists() && it.length() > 0 && (!requireOriginal || hasOriginalRequest(it))
    }

    fun cachedFiles(): List<File> = directory.listFiles()?.filter { it.isFile } ?: emptyList()
    fun metadata(trackId: String): CachedTrack? = runCatching {
        val values = File(directory, fileFor(trackId, "meta").name).readLines()
        CachedTrack(trackId, values.getOrNull(0) ?: trackId, values.getOrNull(1), values.getOrNull(2))
    }.getOrNull()

    fun cachedTracks(): List<CachedTrack> = cachedFiles().filter { it.extension == "audio" }.map { file ->
        val values = runCatching { File(directory, file.nameWithoutExtension + ".meta").readLines() }.getOrDefault(emptyList())
        CachedTrack(values.getOrNull(3) ?: "", values.getOrNull(0) ?: file.nameWithoutExtension,
            values.getOrNull(1), values.getOrNull(2), file.nameWithoutExtension)
    }

    fun deleteCachedTrack(track: CachedTrack): Boolean {
        require(track.cacheKey.matches(Regex("[a-f0-9]{64}"))) { "Invalid cache key" }
        File(directory, track.cacheKey + ".meta").delete()
        File(directory, track.cacheKey + ".audio.original").delete()
        return File(directory, track.cacheKey + ".audio").delete()
    }

    fun cacheSizeBytes(): Long = cachedFiles().sumOf { it.length() }

    fun delete(trackId: String): Boolean { fileFor(trackId, "meta").delete(); File(fileFor(trackId, "audio").path + ".original").delete(); return fileFor(trackId, "audio").delete() }

    fun clearCache() { check(directory.deleteRecursively()) { "Cannot clear offline cache" }; check(directory.mkdirs() || directory.isDirectory) }

    private fun fileFor(id: String, extension: String): File {
        return File(directory, "${cacheKeyFor(id.removePrefix("navidrome://"))}.$extension")
    }

    companion object {
        fun hasOriginalRequest(file: File): Boolean = runCatching {
            File(file.path + ".original").readText() == "raw-v1:${file.length()}"
        }.getOrDefault(false)
        fun cacheKeyFor(id: String): String = MessageDigest.getInstance("SHA-256").digest(id.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }
}
