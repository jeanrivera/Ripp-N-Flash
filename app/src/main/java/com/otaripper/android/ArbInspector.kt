package com.otaripper.android

/**
 * Robust Qualcomm bootloader ARB metadata detection for modern OnePlus/OPPO firmware.
 *
 * Clean-room Kotlin implementation inspired by the detection approach documented in
 * Bartixxx32/OnePlus-antirollchecker (hash-table v8 layout and embedded ELF64 multi-image
 * scanning) and the original xbl_config ARB parsing concept from koaaN/arbextract.
 */
object ArbInspector {
    val candidatePartitions: List<String> = listOf(
        "xbl_config", "tz", "xbl", "abl", "uefi", "hyp", "keymaster", "xbl_ramdump"
    )

    const val MAX_PARTITION_BYTES: Int = 16 * 1024 * 1024

    private const val MAX_MAJOR = 10
    private const val MAX_MINOR = 10
    private const val MAX_ARB = 100
    private const val MAX_ELF_SCAN_HITS = 64
    private const val PT_NULL = 0
    private const val ELFCLASS64 = 2
    private const val ELFDATA2LSB = 1
    private val ELF_MAGIC = byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte())

    data class ArbMetadata(val arb: Int, val major: Int, val minor: Int)

    data class ArbPartitionResult(val partition: String, val metadata: ArbMetadata?)

    data class ArbScanOutcome(
        val best: ArbPartitionResult?,
        val results: List<ArbPartitionResult>,
        val exitCode: Int = 0,
        val usedLegacyFallback: Boolean = false,
        val completed: Boolean = true,
    )

    /**
     * Parses ARB metadata from an xbl_config/tz/xbl-style image. Scans all embedded
     * ELF64 images in multi-image containers and returns the highest ARB record found.
     */
    fun parse(data: ByteArray): ArbMetadata? {
        if (data.isEmpty()) return null
        var best: ArbMetadata? = null
        var offset = 0
        var scanned = 0
        while (scanned < MAX_ELF_SCAN_HITS) {
            val hit = indexOf(data, ELF_MAGIC, offset)
            if (hit < 0) break
            scanned++
            if (hit + 64 <= data.size && (data[hit + 4].toInt() and 0xff) == ELFCLASS64 &&
                (data[hit + 5].toInt() and 0xff) == ELFDATA2LSB
            ) {
                val parsed = parseElf64(data, hit)
                if (parsed != null && (best == null || parsed.arb > best.arb)) {
                    best = parsed
                }
            }
            offset = hit + 4
        }
        return best
    }

    fun bestOf(results: List<ArbPartitionResult>): ArbPartitionResult? {
        var best: ArbPartitionResult? = null
        for (result in results) {
            val meta = result.metadata ?: continue
            val currentBest = best?.metadata
            if (currentBest == null || meta.arb > currentBest.arb) {
                best = result
            }
        }
        return best
    }

    fun normalizedPartitionName(name: String): String {
        val base = name.substringAfterLast('/').substringAfterLast('\\')
        return when {
            base.endsWith(".img", ignoreCase = true) -> base.dropLast(4)
            base.endsWith(".elf", ignoreCase = true) -> base.dropLast(4)
            else -> base
        }
    }

    /** Human-readable source label for logs/UI: canonical candidate name when recognized. */
    fun partitionLabel(name: String): String {
        val normalized = normalizedPartitionName(name)
        return if (normalized.lowercase() in candidatePartitions) normalized.lowercase() else normalized
    }

    fun isCandidatePartition(name: String): Boolean {
        val normalized = normalizedPartitionName(name).lowercase()
        return normalized in candidatePartitions
    }

    private data class RawRecord(val major: Int, val minor: Int, val arb: Int, val reserved: Int)

    private fun parseElf64(data: ByteArray, base: Int): ArbMetadata? {
        val imageLen = data.size - base
        if (imageLen < 64) return null

        val phoff = readU64(data, base + 0x20) ?: return null
        val phentsize = readU16(data, base + 0x36)
        val phnum = readU16(data, base + 0x38)
        if (phentsize < 56 || phnum <= 0 || phnum > 256) return null

        var hashSegmentOffset = -1L
        var hashSegmentSize = 0L
        for (i in 0 until phnum) {
            val pos = phoff + i.toLong() * phentsize.toLong()
            if (pos < 0 || pos + 56 > imageLen.toLong()) break
            val pType = readU32(data, base + pos.toInt()) ?: break
            val pOffset = readU64(data, base + pos.toInt() + 8) ?: break
            val pFilesz = readU64(data, base + pos.toInt() + 32) ?: break
            if (pType == PT_NULL.toLong() && pFilesz > 0x100L) {
                hashSegmentOffset = pOffset
                hashSegmentSize = pFilesz
            }
        }
        if (hashSegmentOffset < 0 || hashSegmentSize <= 0) return null
        if (hashSegmentOffset >= imageLen.toLong() || hashSegmentSize > imageLen.toLong() - hashSegmentOffset) return null

        val hashStart = base + hashSegmentOffset.toInt()
        val hashLen = hashSegmentSize.toInt()
        val scanLimit = minOf(0x1000, maxOf(0, hashLen - 36))
        var headerOff = -1
        var common = 0L
        var qti = 0L
        var headerVersion = 0L
        var off = 0
        while (off <= scanLimit) {
            val pos = hashStart + off
            val version = readU32(data, pos) ?: break
            val cm = readU32(data, pos + 4) ?: break
            val qt = readU32(data, pos + 8) ?: break
            val oem = readU32(data, pos + 12) ?: break
            val hashTbl = readU32(data, pos + 16) ?: break
            if (version in 1L..10L &&
                cm <= 0x1000L &&
                qt <= 0x1000L &&
                oem <= 0x4000L &&
                hashTbl > 0L && hashTbl % 16L == 0L &&
                off.toLong() + 36L + cm + qt + oem <= hashLen.toLong()
            ) {
                headerOff = off
                headerVersion = version
                common = cm
                qti = qt
                break
            }
            off += 4
        }
        if (headerOff < 0) return null

        val headerSize = if (headerVersion >= 8L) 56 else 40
        val properOffset = hashStart.toLong() + (headerOff - 4) + headerSize + common + qti
        val proper = readRecord(data, properOffset)
        if (proper != null && plausible(proper) && (headerVersion < 8L || proper.major >= 1)) {
            return ArbMetadata(proper.arb, proper.major, proper.minor)
        }

        val classicOffset = hashStart.toLong() + headerOff + 36 + common + qti
        val classic = readRecord(data, classicOffset)
        if (classic != null && plausible(classic)) {
            return ArbMetadata(classic.arb, classic.major, classic.minor)
        }

        val limit = minOf(hashStart.toLong() + hashLen.toLong() - 16L, classicOffset + 0x400L)
        var scanPos = classicOffset + 16L
        while (scanPos <= limit) {
            val record = readRecord(data, scanPos)
            if (record != null && record.major in 1..MAX_MAJOR && record.minor in 0..MAX_MINOR &&
                record.arb in 0..MAX_ARB && record.reserved == 0
            ) {
                return ArbMetadata(record.arb, record.major, record.minor)
            }
            scanPos += 16L
        }
        return null
    }

    private fun plausible(record: RawRecord): Boolean =
        record.major in 0..MAX_MAJOR &&
            record.minor in 0..MAX_MINOR &&
            record.arb in 0..MAX_ARB &&
            record.reserved == 0

    private fun readRecord(data: ByteArray, offset: Long): RawRecord? {
        if (offset < 0 || offset + 16 > data.size.toLong()) return null
        val pos = offset.toInt()
        val major = readU32(data, pos)?.toInt() ?: return null
        val minor = readU32(data, pos + 4)?.toInt() ?: return null
        val arb = readU32(data, pos + 8)?.toInt() ?: return null
        val reserved = readU32(data, pos + 12)?.toInt() ?: return null
        return RawRecord(major, minor, arb, reserved)
    }

    private fun readU16(data: ByteArray, pos: Int): Int {
        if (pos < 0 || pos + 2 > data.size) return -1
        return (data[pos].toInt() and 0xff) or ((data[pos + 1].toInt() and 0xff) shl 8)
    }

    private fun readU32(data: ByteArray, pos: Int): Long? {
        if (pos < 0 || pos + 4 > data.size) return null
        return (data[pos].toLong() and 0xffL) or
            ((data[pos + 1].toLong() and 0xffL) shl 8) or
            ((data[pos + 2].toLong() and 0xffL) shl 16) or
            ((data[pos + 3].toLong() and 0xffL) shl 24)
    }

    private fun readU64(data: ByteArray, pos: Int): Long? {
        if (pos < 0 || pos + 8 > data.size) return null
        var value = 0L
        for (i in 0 until 8) {
            value = value or ((data[pos + i].toLong() and 0xffL) shl (8 * i))
        }
        return if (value < 0) null else value
    }

    private fun indexOf(data: ByteArray, pattern: ByteArray, start: Int): Int {
        if (pattern.isEmpty()) return start
        val last = data.size - pattern.size
        var i = start.coerceAtLeast(0)
        outer@ while (i <= last) {
            for (j in pattern.indices) {
                if (data[i + j] != pattern[j]) {
                    i++
                    continue@outer
                }
            }
            return i
        }
        return -1
    }
}
