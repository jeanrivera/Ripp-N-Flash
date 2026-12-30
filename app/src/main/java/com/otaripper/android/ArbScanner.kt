package com.otaripper.android

import android.content.Context
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile

/** Orchestrates robust ARB checks for files/URLs and on-device bootloader partitions. */
object ArbScanner {
    private val ELF_MAGIC = byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte())
    private val ZIP_MAGIC = byteArrayOf('P'.code.toByte(), 'K'.code.toByte(), 3, 4)

    fun scanInput(
        context: Context,
        input: String,
        cacheDir: File,
        log: (String) -> Unit,
        registerProcess: ((Process) -> Unit)?,
    ): ArbInspector.ArbScanOutcome {
        log("[ARB] Checking bootloader partitions: ${ArbInspector.candidatePartitions.joinToString(", ")}")
        val trimmed = input.trim()
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://", ignoreCase = true)) {
            scanRemote(context, trimmed, cacheDir, log, registerProcess)?.let { outcome ->
                logOutcome(outcome, log)
                return outcome
            }
            return legacyArbscan(context, trimmed, cacheDir, log, registerProcess)
        }

        val file = File(trimmed)
        if (file.isDirectory) {
            val outcome = scanLocalDirectory(file, log)
            logOutcome(outcome, log)
            return outcome
        }
        if (file.isFile) {
            val header = readFilePrefix(file, 8)
            if (header != null && startsWith(header, ELF_MAGIC)) {
                val bytes = readFileBytesCapped(file, ArbInspector.MAX_PARTITION_BYTES)
                val results = ArrayList<ArbInspector.ArbPartitionResult>()
                val meta = bytes?.let { ArbInspector.parse(it) }
                val label = ArbInspector.partitionLabel(file.name)
                results.add(ArbInspector.ArbPartitionResult(label, meta))
                logPartitionResult(label, meta, log)
                val outcome = ArbInspector.ArbScanOutcome(ArbInspector.bestOf(results), results)
                logOutcome(outcome, log)
                return outcome
            }
            if (header != null && startsWith(header, ZIP_MAGIC)) {
                scanLocalZipDirect(file, log)?.let { outcome ->
                    logOutcome(outcome, log)
                    return outcome
                }
            }
            extractViaOtaripper(context, trimmed, cacheDir, log, registerProcess)?.let { outcome ->
                logOutcome(outcome, log)
                return outcome
            }
        }

        val outcome = legacyArbscan(context, trimmed, cacheDir, log, registerProcess)
        logOutcome(outcome, log)
        return outcome
    }

    fun scanLocalDirectory(dir: File, log: (String) -> Unit): ArbInspector.ArbScanOutcome {
        val results = ArrayList<ArbInspector.ArbPartitionResult>()
        var foundAny = false
        try {
            dir.walkTopDown().maxDepth(8).forEach { file ->
                if (!file.isFile) return@forEach
                val name = file.name
                if (!ArbInspector.isCandidatePartition(name)) return@forEach
                val lower = name.lowercase()
                if (!(lower.endsWith(".img") || lower.endsWith(".elf") || !name.contains('.'))) return@forEach
                foundAny = true
                val label = ArbInspector.partitionLabel(name)
                val bytes = readFileBytesCapped(file, ArbInspector.MAX_PARTITION_BYTES)
                val meta = bytes?.let { ArbInspector.parse(it) }
                results.add(ArbInspector.ArbPartitionResult(label, meta))
                logPartitionResult(label, meta, log)
            }
        } catch (e: Throwable) {
            log("[ARB] Directory scan failed: ${e.message}")
        }
        if (!foundAny) {
            log("[ARB] No bootloader candidate image files found in directory.")
        }
        return ArbInspector.ArbScanOutcome(ArbInspector.bestOf(results), results, completed = true)
    }

    fun scanDevice(slot: String, log: (String) -> Unit): ArbInspector.ArbScanOutcome {
        val results = ArrayList<ArbInspector.ArbPartitionResult>()
        for (partition in ArbInspector.candidatePartitions) {
            val device = findBlockDevice(partition, slot)
            if (device == null) {
                log("[ARB] $partition: partition not found")
                continue
            }
            log("[ARB] Reading $device …")
            val bytes = readRootPartition(device)
            if (bytes == null || bytes.isEmpty()) {
                log("[ARB] $partition: could not read partition")
                continue
            }
            val meta = ArbInspector.parse(bytes)
            val label = ArbInspector.partitionLabel(partition)
            results.add(ArbInspector.ArbPartitionResult(label, meta))
            logPartitionResult(label, meta, log)
        }
        return ArbInspector.ArbScanOutcome(ArbInspector.bestOf(results), results, completed = true)
    }

    private fun scanLocalZipDirect(file: File, log: (String) -> Unit): ArbInspector.ArbScanOutcome? {
        val results = ArrayList<ArbInspector.ArbPartitionResult>()
        var foundAny = false
        try {
            ZipFile(file).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (entry.isDirectory) continue
                    val name = entry.name
                    val normalized = ArbInspector.partitionLabel(name)
                    if (!ArbInspector.isCandidatePartition(name)) continue
                    val lower = name.lowercase()
                    if (!(lower.endsWith(".img") || lower.endsWith(".elf") || !name.contains('.'))) continue
                    foundAny = true
                    val bytes = readStreamCapped(zip.getInputStream(entry), ArbInspector.MAX_PARTITION_BYTES)
                    val meta = bytes?.let { ArbInspector.parse(it) }
                    results.add(ArbInspector.ArbPartitionResult(normalized, meta))
                    logPartitionResult(normalized, meta, log)
                }
            }
        } catch (e: Throwable) {
            log("[ARB] ZIP inspection failed: ${e.message}")
            return null
        }
        if (!foundAny) return null
        return ArbInspector.ArbScanOutcome(ArbInspector.bestOf(results), results, completed = true)
    }

    private fun scanRemote(
        context: Context,
        url: String,
        cacheDir: File,
        log: (String) -> Unit,
        registerProcess: ((Process) -> Unit)?,
    ): ArbInspector.ArbScanOutcome? {
        val header = fetchUrlRange(url, 0, 7)
        if (header != null && startsWith(header, ELF_MAGIC)) {
            log("[ARB] Remote ELF image detected, downloading up to ${ArbInspector.MAX_PARTITION_BYTES / (1024 * 1024)} MiB…")
            val bytes = fetchUrlRange(url, 0, ArbInspector.MAX_PARTITION_BYTES - 1)
            val meta = bytes?.let { ArbInspector.parse(it) }
            val name = ArbInspector.partitionLabel(url.substringBefore('?').substringAfterLast('/').ifBlank { "remote.img" })
            val results = arrayListOf(ArbInspector.ArbPartitionResult(name, meta))
            logPartitionResult(name, meta, log)
            return ArbInspector.ArbScanOutcome(ArbInspector.bestOf(results), results, completed = true)
        }
        return extractViaOtaripper(context, url, cacheDir, log, registerProcess)
    }

    private fun extractViaOtaripper(
        context: Context,
        input: String,
        cacheDir: File,
        log: (String) -> Unit,
        registerProcess: ((Process) -> Unit)?,
    ): ArbInspector.ArbScanOutcome? {
        val listLines = ArrayList<String>()
        val listCode = OtaripperRunner.run(
            context = context,
            args = listOf("--list", "-n", input),
            workingDir = cacheDir,
            onLine = { line -> synchronized(listLines) { listLines.add(line) } },
            registerProcess = registerProcess
        )
        if (listCode != 0) return null

        val present = LinkedHashMap<String, String>()
        for (line in listLines) {
            val tokens = line.trim().split(Regex("\\s+"))
            if (tokens.size < 3) continue
            val type = tokens.last()
            if (type != "Full" && type != "Incremental") continue
            val actual = tokens.first()
            val normalized = ArbInspector.normalizedPartitionName(actual).lowercase()
            if (normalized in ArbInspector.candidatePartitions && normalized !in present) {
                present[normalized] = actual
            }
        }
        if (present.isEmpty()) return null

        val ordered = ArbInspector.candidatePartitions.filter { present.containsKey(it) }
        val argNames = ordered.map { present[it]!! }
        log("[ARB] Candidate partitions present: ${ordered.joinToString(", ")}")
        val tempBase = File(cacheDir, "arb_extract_${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            val extractLines = ArrayList<String>()
            val rc = OtaripperRunner.run(
                context = context,
                args = listOf(input, "-p", argNames.joinToString(","), "-o", tempBase.absolutePath, "-n"),
                workingDir = cacheDir,
                onLine = { line -> synchronized(extractLines) { extractLines.add(line) } },
                registerProcess = registerProcess
            )
            if (rc != 0) {
                log("[ARB] Candidate extraction failed (exit $rc)")
                extractLines.takeLast(4).forEach { log("  $it") }
                return null
            }
            val extractedFiles = tempBase.walkTopDown()
                .filter { it.isFile && it.name.endsWith(".img", ignoreCase = true) }
                .toList()
            val results = ArrayList<ArbInspector.ArbPartitionResult>()
            for (part in ordered) {
                val extracted = extractedFiles.firstOrNull {
                    ArbInspector.normalizedPartitionName(it.name).equals(part, ignoreCase = true)
                }
                if (extracted == null) {
                    log("[ARB] $part: extracted image missing")
                    results.add(ArbInspector.ArbPartitionResult(part, null))
                    continue
                }
                val bytes = readFileBytesCapped(extracted, ArbInspector.MAX_PARTITION_BYTES)
                val meta = bytes?.let { ArbInspector.parse(it) }
                results.add(ArbInspector.ArbPartitionResult(part, meta))
                logPartitionResult(part, meta, log)
            }
            return ArbInspector.ArbScanOutcome(ArbInspector.bestOf(results), results, completed = true)
        } finally {
            try { tempBase.deleteRecursively() } catch (_: Throwable) {}
        }
    }

    private fun legacyArbscan(
        context: Context,
        input: String,
        cacheDir: File,
        log: (String) -> Unit,
        registerProcess: ((Process) -> Unit)?,
    ): ArbInspector.ArbScanOutcome {
        log("[ARB] Using legacy otaripper arbscan for this input…")
        val lines = ArrayList<String>()
        val code = OtaripperRunner.run(
            context = context,
            args = listOf("arbscan", "-n", input),
            workingDir = cacheDir,
            onLine = { line ->
                synchronized(lines) { lines.add(line) }
                log(line)
            },
            registerProcess = registerProcess
        )
        val full = synchronized(lines) { lines.joinToString("\n") }
        val arb = Regex("ARB Index\\s*:\\s*(\\d+)").find(full)?.groupValues?.get(1)?.toIntOrNull()
        val major = Regex("Major Version\\s*:\\s*(\\d+)").find(full)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val minor = Regex("Minor Version\\s*:\\s*(\\d+)").find(full)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val best = if (arb != null) {
            ArbInspector.ArbPartitionResult("xbl_config", ArbInspector.ArbMetadata(arb, major, minor))
        } else {
            null
        }
        return ArbInspector.ArbScanOutcome(
            best = best,
            results = if (best != null) listOf(best) else emptyList(),
            exitCode = code,
            usedLegacyFallback = true,
            completed = code == 0 || best != null
        )
    }

    private fun logOutcome(outcome: ArbInspector.ArbScanOutcome, log: (String) -> Unit) {
        if (outcome.usedLegacyFallback && outcome.best != null) {
            val meta = outcome.best.metadata!!
            log("[ARB] ARB ${meta.arb} (Major ${meta.major}, Minor ${meta.minor})")
            return
        }
        val best = outcome.best
        val meta = best?.metadata
        if (meta != null) {
            log("[ARB] ✔ Highest ARB: ${meta.arb} (Major ${meta.major} • Minor ${meta.minor} • source: ${best.partition})")
        } else if (outcome.completed) {
            log("[ARB] ⚠ No parseable ARB metadata found — unknown, do not treat as safe.")
        }
    }

    private fun logPartitionResult(name: String, meta: ArbInspector.ArbMetadata?, log: (String) -> Unit) {
        if (meta != null) {
            log("[ARB] $name: ARB ${meta.arb} (Major ${meta.major}, Minor ${meta.minor})")
        } else {
            log("[ARB] $name: no parseable ARB metadata")
        }
    }

    private fun findBlockDevice(partition: String, slot: String): String? {
        val names = ArrayList<String>()
        if (slot.isNotEmpty()) names.add("/dev/block/by-name/$partition$slot")
        names.add("/dev/block/by-name/$partition")
        for (dev in names) {
            val exists = RootShell.run("test -e ${RootShell.shellQuote(dev)}", timeoutSeconds = 5, mountMaster = false)
            if (exists.code == 0) return dev
        }
        return null
    }

    private fun readRootPartition(device: String, maxBytes: Int = ArbInspector.MAX_PARTITION_BYTES): ByteArray? {
        val proc = try {
            RootShell.openBinaryReadRange(device, 0, maxBytes)
        } catch (_: Throwable) {
            return null
        }
        return try {
            val out = ByteArrayOutputStream()
            proc.inputStream.use { input ->
                val buf = ByteArray(256 * 1024)
                var total = 0
                while (total < maxBytes) {
                    val n = input.read(buf, 0, minOf(buf.size, maxBytes - total))
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    total += n
                }
            }
            try { proc.errorStream.use { it.readBytes() } } catch (_: Throwable) {}
            if (!proc.waitFor(5, TimeUnit.SECONDS)) proc.destroyForcibly()
            val data = out.toByteArray()
            if (data.isEmpty()) null else data
        } catch (_: Throwable) {
            try { proc.destroyForcibly() } catch (_: Throwable) {}
            null
        }
    }

    private fun readFilePrefix(file: File, length: Int): ByteArray? {
        return try {
            file.inputStream().use { input ->
                val buf = ByteArray(length)
                val n = input.read(buf)
                if (n <= 0) null else buf.copyOf(n)
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun readFileBytesCapped(file: File, maxBytes: Int): ByteArray? {
        return try {
            file.inputStream().use { readStreamCapped(it, maxBytes) }
        } catch (_: Throwable) {
            null
        }
    }

    private fun readStreamCapped(input: java.io.InputStream, maxBytes: Int): ByteArray? {
        return try {
            input.use { stream ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(256 * 1024)
                var total = 0
                while (total < maxBytes) {
                    val n = stream.read(buf, 0, minOf(buf.size, maxBytes - total))
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    total += n
                }
                out.toByteArray()
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun fetchUrlRange(url: String, start: Int, end: Int): ByteArray? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15000
                readTimeout = 30000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "otaripper/" + BuildConfig.VERSION_NAME)
                setRequestProperty("Range", "bytes=$start-$end")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                return null
            }
            val maxBytes = (end - start + 1).coerceAtLeast(0)
            if (maxBytes == 0) return ByteArray(0)
            conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(64 * 1024)
                var total = 0
                while (total < maxBytes) {
                    val n = input.read(buf, 0, minOf(buf.size, maxBytes - total))
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    total += n
                }
                out.toByteArray()
            }
        } catch (_: Throwable) {
            null
        } finally {
            try { conn?.disconnect() } catch (_: Throwable) {}
        }
    }

    private fun startsWith(data: ByteArray, prefix: ByteArray): Boolean {
        if (data.size < prefix.size) return false
        for (i in prefix.indices) if (data[i] != prefix[i]) return false
        return true
    }
}
