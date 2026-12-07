package com.oni3xe.opsync.data

import android.content.ContentResolver
import android.net.Uri
import java.io.IOException

/**
 * Reads an .ics the user picked or shared. ContentResolver only: no storage permission.
 * Only `content://` is accepted. `file://` and anything else is refused before the stream is opened,
 * so a shared URI cannot point at the app's own private files.
 */
object IcsFiles {
    const val ONLY_CONTENT = "Only a content:// file can be imported."

    class TooBig : IOException("ics larger than ${IcsParser.MAX_BYTES} bytes")
    class BadScheme(message: String) : IOException(message)

    /** Null when [scheme] may be read. Otherwise the HUD error to show. */
    fun rejectScheme(scheme: String?): String? = if (scheme == "content") null else ONLY_CONTENT

    fun read(resolver: ContentResolver, uri: Uri, max: Int = IcsParser.MAX_BYTES): ByteArray {
        rejectScheme(uri.scheme)?.let { throw BadScheme(it) }
        val input = resolver.openInputStream(uri) ?: throw IOException("unreadable")
        input.use { stream ->
            val buf = ByteArray(max + 1)
            var n = 0
            while (n < buf.size) {
                val r = stream.read(buf, n, buf.size - n)
                if (r < 0) break
                n += r
            }
            if (n > max) throw TooBig()
            return buf.copyOf(n)
        }
    }

    fun text(bytes: ByteArray): String = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
}
