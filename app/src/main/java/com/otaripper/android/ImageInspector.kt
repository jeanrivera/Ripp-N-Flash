package com.otaripper.android

/** Pure lightweight parser/detector for Android boot and vendor boot image headers. */
object ImageInspector {
    data class Header(
        val magic: String,
        val headerVersion: Int,
        val kernelSize: Long,
        val ramdiskSize: Long,
        val pageSize: Int,
        val headerSize: Int,
        val isVendor: Boolean,
    )

    fun le32(b: ByteArray, off: Int): Long =
        (b[off].toLong() and 0xff) or
            ((b[off + 1].toLong() and 0xff) shl 8) or
            ((b[off + 2].toLong() and 0xff) shl 16) or
            ((b[off + 3].toLong() and 0xff) shl 24)

    fun alignUp(value: Long, page: Int): Long {
        val p = page.coerceAtLeast(1).toLong()
        return ((value + p - 1) / p) * p
    }

    fun parseHeader(h: ByteArray): Header? {
        if (h.size < 64) return null
        val magic = String(h, 0, 8, Charsets.US_ASCII)
        if (magic == "VNDRBOOT") {
            if (h.size < 2128) return null
            val version = le32(h, 8).toInt()
            val page = le32(h, 12).toInt().let { if (it in 2048..65536) it else 4096 }
            val ramdiskSize = le32(h, 24)
            val headerSize = le32(h, 2096).toInt().let { if (it > 0) it else 2112 }
            return Header("VNDRBOOT", version, 0L, ramdiskSize, page, headerSize, true)
        }
        if (magic.startsWith("ANDROID!")) {
            val version = le32(h, 40).toInt()
            val page = if (version >= 3) 4096 else le32(h, 36).toInt().let { if (it in 2048..65536) it else 4096 }
            val kernelSize = le32(h, 8)
            val ramdiskSize = if (version >= 3) le32(h, 12) else le32(h, 16)
            val headerSize = if (version >= 3) le32(h, 20).toInt().let { if (it > 0) it else 1584 } else page
            return Header("ANDROID!", version, kernelSize, ramdiskSize, page, headerSize, false)
        }
        return null
    }

    fun detectCompression(bytes: ByteArray): String? {
        if (bytes.size < 2) return null
        val b0 = bytes[0].toInt() and 0xff
        val b1 = bytes[1].toInt() and 0xff
        if (b0 == 0x1f && b1 == 0x8b) return "gzip"
        if (b0 == 0x42 && b1 == 0x5a && bytes.size >= 3 && (bytes[2].toInt() and 0xff) == 0x68) return "bzip2"
        if (bytes.size >= 4) {
            val b2 = bytes[2].toInt() and 0xff
            val b3 = bytes[3].toInt() and 0xff
            if (b0 == 0x02 && b1 == 0x21 && b2 == 0x4c && b3 == 0x18) return "lz4_legacy"
            if (b0 == 0x04 && b1 == 0x22 && b2 == 0x4d && b3 == 0x18) return "lz4"
            if (b0 == 0x28 && b1 == 0xb5 && b2 == 0x2f && b3 == 0xfd) return "zstd"
        }
        if (bytes.size >= 6 && b0 == 0xfd && b1 == 0x37 &&
            (bytes[2].toInt() and 0xff) == 0x7a && (bytes[3].toInt() and 0xff) == 0x58 &&
            (bytes[4].toInt() and 0xff) == 0x5a
        ) return "xz"
        return null
    }

    private fun findAscii(hay: ByteArray, needle: String): Int {
        val nb = needle.toByteArray(Charsets.US_ASCII)
        if (nb.isEmpty() || hay.size < nb.size) return -1
        val first = nb[0]
        var i = 0
        while (i <= hay.size - nb.size) {
            if (hay[i] == first) {
                var j = 1
                while (j < nb.size && hay[i + j] == nb[j]) j++
                if (j == nb.size) return i
            }
            i++
        }
        return -1
    }

    fun extractKernelVersionBanner(bytes: ByteArray): String? {
        val idx = findAscii(bytes, "Linux version ")
        if (idx < 0) return null
        val sb = StringBuilder()
        var i = idx
        while (i < bytes.size && sb.length < 300) {
            val c = bytes[i].toInt() and 0xff
            if (c == 0 || c == 10 || c == 13) break
            if (c in 32..126) sb.append(c.toChar()) else if (sb.isNotEmpty()) break
            i++
        }
        val line = sb.toString().trim()
        if (line.length < 20) return null
        val version = line.removePrefix("Linux version ").trim()
        if (version.length < 4) return null
        return version.substringBefore(" (").substringBefore("(").substringBefore(" #").trim()
    }
}
