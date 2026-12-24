package app.mellowbrowser.core

import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream

fun safeFilename(value: String): String = value.substringAfterLast('/').substringAfterLast('\\')
    .filterNot { it.isISOControl() || it in '\u202A'..'\u202E' || it in '\u2066'..'\u2069' }
    .trim().trimStart('.').take(180).trimEnd().ifBlank { "download" }

/** The caller owns both streams. No cookie, URL or origin ever goes to a second HTTP client. */
fun copyDownload(source: InputStream, target: OutputStream, expected: Long?, progress: (Long) -> Unit): Long {
    val buffer = ByteArray(64 * 1024)
    var total = 0L
    while (true) {
        val n = source.read(buffer)
        if (n < 0) break
        if (n == 0) continue
        total += n
        if (expected != null && total > expected) throw EOFException()
        target.write(buffer, 0, n)
        progress(total)
    }
    if (expected != null && total != expected) throw EOFException()
    return total
}
