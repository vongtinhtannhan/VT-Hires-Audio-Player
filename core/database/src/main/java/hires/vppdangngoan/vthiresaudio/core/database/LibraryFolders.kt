package hires.vppdangngoan.vthiresaudio.core.database

import android.net.Uri
import hires.vppdangngoan.vthiresaudio.core.model.MetadataText

/**
 * `tracks.folderPath` identifies a folder inside its source: `/Album A/CD1`, or `/` for the source's
 * top level. `tracks.folder` is only the last name, for display. A path always starts with a slash and
 * a folder name never does, so an exclusion rule of kind "folder" can hold either: a path (new rules),
 * or a bare name (rules made before schema 18 and in old backups), which still hides every folder of
 * that name. When the path is not known yet the name takes its place until the next scan.
 */
fun folderPathOf(relativeDirectory: String): String = "/" + relativeDirectory.trim('/')

/** The folder of [uri] when the URI itself carries the path; null for opaque ids (MediaStore, Navidrome). */
fun folderPathFromUri(uri: String): String? {
    val scheme = uri.substringBefore("://", "")
    return when (scheme.lowercase()) {
        // Scanner URIs of network sources hold the raw path after the source id.
        "smb", "webdav" -> folderPathOf(uri.substringAfter("://").substringAfter('/', "").substringBeforeLast('/', ""))
        "file" -> folderPathOf(Uri.decode(uri.substringAfter("://")).substringBeforeLast('/', ""))
        "content" -> {
            // .../tree/<tree id>/document/<document id>, where file-based providers use "volume:path" ids.
            if ("/tree/" !in uri || "/document/" !in uri) return null
            val tree = Uri.decode(uri.substringAfter("/tree/").substringBefore('/'))
            val document = Uri.decode(uri.substringAfter("/document/"))
            val relative = when {
                tree.endsWith(':') && document.startsWith(tree) -> document.removePrefix(tree)
                document.startsWith("$tree/") -> document.removePrefix("$tree/")
                else -> return null
            }
            folderPathOf(relative.substringBeforeLast('/', ""))
        }
        else -> null
    }
}

/** Key of the track's folder inside its source; falls back to the folder name while the path is unknown. */
fun libraryFolderPath(track: TrackEntity): String = track.folderPath?.takeIf(String::isNotBlank)
    ?: folderPathFromUri(track.uri) ?: libraryFolderKey(track)

/** Readable form of a folder path for lists of hidden items. */
fun folderPathLabel(path: String, name: String): String = path.trim('/').ifBlank { name }

/** One folder of the library's folder tab: two sources can hold the same path. */
data class LibraryFolderRef(val sourceId: Long, val path: String) {
    companion object {
        /** Parses the folder [LibraryGroup.groupKey] ("source id:path"); null for a bare folder name. */
        fun parse(key: String): LibraryFolderRef? {
            val id = key.substringBefore(':', "").toLongOrNull() ?: return null
            return key.substringAfter(':').takeIf(String::isNotEmpty)?.let { LibraryFolderRef(id, it) }
        }
    }
}

/**
 * Orders library groups the way people read them (SQLite folds only ASCII, so "Đ" and "Á" came after
 * "Z") and names folders: a name used by several folders is shown with its parent ("Album A/CD1").
 * Years keep the order of the query, newest first.
 */
fun List<LibraryGroup>.forDisplay(kind: String, sourceNames: Map<Long, String> = emptyMap()): List<LibraryGroup> {
    if (kind == "year") return this
    val named = if (kind == "folder") withFolderLabels(sourceNames) else this
    return named.map { MetadataText.sortKey(it.title ?: it.groupKey) to it }
        .sortedWith(compareBy({ it.first }, { it.second.groupKey })).map { it.second }
}

private fun List<LibraryGroup>.withFolderLabels(sourceNames: Map<Long, String>): List<LibraryGroup> {
    val clashing = groupBy { MetadataText.sortKey(it.title) }.values.filter { it.size > 1 }.flatten().toHashSet()
    if (clashing.isEmpty()) return this
    val labelled = map { group ->
        if (group !in clashing) return@map group
        val parts = LibraryFolderRef.parse(group.groupKey.orEmpty())?.path.orEmpty().split('/').filter(String::isNotEmpty)
        if (parts.size < 2) group else group.copy(title = parts.takeLast(2).joinToString("/"))
    }
    // Still the same name: tell the folders apart by their whole path, and equal paths by their source.
    val paths = labelled.map { it.groupKey?.let(LibraryFolderRef::parse) }
    val twice = labelled.groupingBy { it.title }.eachCount()
    val samePath = paths.groupingBy { it?.path }.eachCount()
    return labelled.mapIndexed { index, group ->
        val ref = paths[index]
        if (ref == null || twice[group.title] == 1) group
        else {
            val full = folderPathLabel(ref.path, group.title.orEmpty())
            val source = sourceNames[ref.sourceId]
            group.copy(title = if (samePath[ref.path] == 1 || source == null) full else "$full · $source")
        }
    }
}
