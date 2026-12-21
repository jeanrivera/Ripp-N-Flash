package com.otaripper.android

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.File

object FileUtil {
    fun hasAllFilesAccess(): Boolean = Environment.isExternalStorageManager()

    /** Resolve a SAF tree URI to a real filesystem path when it lives on external/primary storage. */
    fun treeUriToPath(uri: Uri): String? {
        return try {
            val docId = DocumentsContract.getTreeDocumentId(uri)
            documentIdToPath(docId)
        } catch (_: Throwable) {
            null
        }
    }

    private fun documentIdToPath(docId: String): String? {
        val raw = if (docId.startsWith("raw:")) docId.removePrefix("raw:") else docId
        val trimmed = if (docId.startsWith("raw:")) raw else raw
        val idx = trimmed.indexOf(':')
        if (idx < 0) {
            if (trimmed.startsWith("/")) return trimmed
            return null
        }
        val volume = trimmed.substring(0, idx)
        val rel = trimmed.substring(idx + 1).trimStart('/')
        val base = when (volume) {
            "primary" -> "/storage/emulated/0"
            else -> "/storage/$volume"
        }
        return if (rel.isEmpty()) base else "$base/$rel"
    }

    fun displayName(context: Context, uri: Uri): String {
        if (uri.scheme == "file") return File(uri.path ?: "file").name
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c ->
                    if (c.moveToFirst()) {
                        val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (i >= 0) return c.getString(i) ?: "file"
                    }
                }
        } catch (_: Throwable) {
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "file"
    }

    /**
     * Returns a readable real File for the URI. If the URI maps to accessible external storage,
     * returns that path directly (no copy). Otherwise copies the content into tempDir.
     */
    fun resolveUriToFile(context: Context, uri: Uri, tempDir: File): File {
        if (uri.scheme == "file") {
            val f = File(uri.path ?: "")
            if (f.exists()) return f
        }
        val directPath = try {
            val docId = DocumentsContract.getDocumentId(uri)
            documentIdToPath(docId)
        } catch (_: Throwable) {
            null
        }
        if (directPath != null) {
            val f = File(directPath)
            if (f.exists() && f.canRead()) return f
        }
        tempDir.mkdirs()
        val name = displayName(context, uri).replace(Regex("[^A-Za-z0-9._()\\- ]"), "_")
        val out = File(tempDir, name.ifBlank { "input.bin" })
        context.contentResolver.openInputStream(uri).use { input ->
            if (input == null) throw IllegalStateException("Unable to open input stream for $uri")
            out.outputStream().use { output -> input.copyTo(output) }
        }
        return out
    }

    /** Resolve a tree URI selectable from the Android folder picker, verifying write access. */
    fun resolveWorkingFolder(uri: Uri): String? {
        val path = treeUriToPath(uri) ?: return null
        val dir = File(path)
        if (!dir.exists() || !dir.isDirectory) return null
        return try {
            val probe = File(dir, ".otaripper_write_test")
            probe.writeText("ok")
            probe.delete()
            dir.absolutePath
        } catch (_: Throwable) {
            null
        }
    }
}

private const val HEX_DIGITS = "0123456789abcdef"

/** Hex-encode via a lookup table; avoids the per-byte String allocation of "%02x".format. */
internal fun bytesToHex(bytes: ByteArray): String {
    val out = CharArray(bytes.size * 2)
    for (i in bytes.indices) {
        val v = bytes[i].toInt() and 0xFF
        out[i * 2] = HEX_DIGITS[v ushr 4]
        out[i * 2 + 1] = HEX_DIGITS[v and 0x0F]
    }
    return String(out)
}
