package hires.vppdangngoan.vthiresaudio.source.local

/** Title tag, or the file name without its extension when the file has no title. */
internal fun scannedTitle(tag: String?, fileName: String?): String =
    tag?.takeIf(String::isNotBlank) ?: fileName.orEmpty().substringBeforeLast('.')

/**
 * Earlier versions titled an untagged file with its whole document id ("primary:Music/CD1/song.flac").
 * Such a row is read again even though its file did not change.
 */
fun isDocumentPathTitle(title: String, fileName: String): Boolean =
    ':' in title && title.length > fileName.length && title.endsWith(fileName)
