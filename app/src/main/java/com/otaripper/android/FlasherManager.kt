package com.otaripper.android

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipFile

data class PartitionEntry(
    val name: String,
    val blockDevice: String,
    val logical: Boolean,
    val exists: Boolean,
)

data class SlotDetails(
    val suffix: String,
    val isActive: Boolean,
    val bootDevice: String?,
    val unbootable: Boolean?,
    val successful: Boolean?,
    val headerVersion: String?,
    val bootFmt: String?,
    val ramdiskFmt: String?,
    val ramdiskLocation: String?,
    val bootSha1: String?,
    val kernelVersion: String?,
    val availablePartitions: List<PartitionEntry>,
    val hasVendorDlkm: Boolean,
    val vendorDlkmMapped: Boolean,
    val vendorDlkmMounted: Boolean,
    val error: String? = null,
)

data class DeviceDetails(
    val model: String,
    val buildNumber: String,
    val kernelVersion: String,
    val slotSuffix: String,
    val isAb: Boolean,
    val halInfo: String,
    val susfsVersion: String,
    val hasRamoops: Boolean,
)

data class BackupInfo(
    val name: String,
    val type: String,
    val kernelVersion: String,
    val bootSha1: String?,
    val filename: String?,
    val hashes: Map<String, String>,
)

object FlasherManager {
    val partitionNames = listOf(
        "boot",
        "dtbo",
        "init_boot",
        "recovery",
        "system_dlkm",
        "vbmeta",
        "vendor_boot",
        "vendor_dlkm",
        "vendor_kernel_boot",
    )

    private fun helper(context: Context, name: String): String {
        Helpers.ensurePrepared(context)
        return RootShell.shellQuote(Helpers.helper(context, name))
    }

    private fun q(s: String): String = RootShell.shellQuote(s)

    private fun rootExists(path: String): Boolean {
        return RootShell.run("test -e ${q(path)}", timeoutSeconds = 15).code == 0
    }

    private fun fstabDump(context: Context, partition: String): JSONObject? {
        val r = RootShell.run("${helper(context, "httools_static")} dump ${q(partition)}", timeoutSeconds = 30)
        val line = r.output.lineSequence().map { it.trim() }.firstOrNull { it.startsWith("{") } ?: return null
        return try {
            JSONObject(line)
        } catch (_: Throwable) {
            null
        }
    }

    private class PartCtx(
        val fstab: Map<String, JSONObject?>,
        val existing: Set<String>,
    )

    private fun loadPartitionCtx(context: Context): PartCtx {
        val htt = q(Helpers.helper(context, "httools_static"))
        val cmd = "H=$htt; for p in boot dtbo init_boot recovery system_dlkm vbmeta vendor_boot vendor_dlkm vendor_kernel_boot; do " +
            "echo \"@@${'$'}p\"; ${'$'}H dump ${'$'}p 2>/dev/null; done; " +
            "echo \"@@BYNAME\"; ls /dev/block/by-name 2>/dev/null; echo \"@@MAPPER\"; ls /dev/block/mapper 2>/dev/null"
        val r = RootShell.run(cmd, timeoutSeconds = 45)
        val fstab = HashMap<String, JSONObject?>()
        val existing = HashSet<String>()
        var section = ""
        for (raw in r.output.lines()) {
            val line = raw.trim()
            if (line.startsWith("@@")) {
                section = line.removePrefix("@@")
                continue
            }
            if (line.isEmpty()) continue
            if (section == "BYNAME") {
                existing.add("/dev/block/by-name/$line")
            } else if (section == "MAPPER") {
                existing.add("/dev/block/mapper/$line")
            } else if (section in partitionNames) {
                if (line.startsWith("{")) {
                    try { fstab[section] = JSONObject(line) } catch (_: Throwable) { fstab[section] = null }
                }
            }
        }
        return PartCtx(fstab, existing)
    }

    private fun findBlockDeviceCtx(context: Context, partition: String, slotSuffix: String, ctx: PartCtx): String? {
        val targetName = "$partition$slotSuffix"
        val mapper = "/dev/block/mapper/$targetName"
        if (mapper in ctx.existing) return mapper
        val physical = "/dev/block/by-name/$targetName"
        if (physical in ctx.existing) return physical
        val entry = ctx.fstab[partition]
        if (entry != null) {
            val logical = entry.optJSONObject("fsMgrFlags")?.optBoolean("logical", false) ?: false
            var candidate: String? = null
            if (logical) {
                if (entry.optString("logicalPartitionName") == targetName) {
                    val blk = entry.optString("blkDevice")
                    if (blk.isNotEmpty()) candidate = blk
                }
            } else {
                val blk = entry.optString("blkDevice")
                if (blk.isNotEmpty()) {
                    val f = File(blk)
                    candidate = if (f.name != targetName) File(f.parentFile, targetName).path else blk
                }
            }
            if (candidate != null && (candidate in ctx.existing || rootExists(candidate))) return candidate
        }
        if (rootExists(physical)) return physical
        if (rootExists(mapper)) return mapper
        return null
    }

    fun isPartitionLogical(context: Context, partition: String): Boolean {
        val entry = fstabDump(context, partition) ?: return false
        val flags = entry.optJSONObject("fsMgrFlags") ?: return false
        return flags.optBoolean("logical", false)
    }

    fun findBlockDevice(context: Context, partition: String, slotSuffix: String): String? {
        val targetName = "$partition$slotSuffix"
        val entry = fstabDump(context, partition)
        if (entry != null) {
            val logical = entry.optJSONObject("fsMgrFlags")?.optBoolean("logical", false) ?: false
            var candidate: String? = null
            if (logical) {
                if (entry.optString("logicalPartitionName") == targetName) {
                    val blk = entry.optString("blkDevice")
                    if (blk.isNotEmpty()) candidate = blk
                }
            } else {
                val blk = entry.optString("blkDevice")
                if (blk.isNotEmpty()) {
                    val f = File(blk)
                    candidate = if (f.name != targetName) File(f.parentFile, targetName).path else blk
                }
            }
            if (candidate != null && rootExists(candidate)) return candidate
        }
        val physical = "/dev/block/by-name/$targetName"
        if (rootExists(physical)) return physical
        val logical = "/dev/block/mapper/$targetName"
        if (rootExists(logical)) return logical
        return null
    }

    fun listAvailablePartitions(context: Context, slotSuffix: String): List<PartitionEntry> {
        val ctx = loadPartitionCtx(context)
        return listAvailablePartitionsCtx(context, slotSuffix, ctx)
    }

    private fun listAvailablePartitionsCtx(context: Context, slotSuffix: String, ctx: PartCtx): List<PartitionEntry> {
        val out = ArrayList<PartitionEntry>()
        for (p in partitionNames) {
            val blk = findBlockDeviceCtx(context, p, slotSuffix, ctx)
            if (blk != null) {
                val entry = ctx.fstab[p]
                val logical = if (entry != null) {
                    entry.optJSONObject("fsMgrFlags")?.optBoolean("logical", false) == true
                } else {
                    blk.startsWith("/dev/block/mapper/")
                }
                out.add(PartitionEntry(p, blk, logical, true))
            }
        }
        return out
    }

    fun readDeviceDetails(context: Context): DeviceDetails {
        val script = """
            echo "MODEL=${'$'}(getprop ro.product.model)"
            echo "BUILD=${'$'}(getprop ro.build.display.id)"
            echo "SLOT=${'$'}(getprop ro.boot.slot_suffix)"
            echo "KERNEL=${'$'}(uname -r) ${'$'}(uname -v)"
            echo "HAL=${'$'}(${helper(context, "bootctl")} hal-info 2>/dev/null | head -1)"
            echo "SUSFS=${'$'}((susfsd version 2>/dev/null || ksu_susfs show version 2>/dev/null) | head -1)"
        """.trimIndent()
        val r = RootShell.run(script, timeoutSeconds = 30)
        val map = HashMap<String, String>()
        for (line in r.output.lines()) {
            val idx = line.indexOf('=')
            if (idx > 0) map[line.substring(0, idx).trim()] = line.substring(idx + 1).trim()
        }
        val slot = map["SLOT"].orEmpty()
        return DeviceDetails(
            model = map["MODEL"].orEmpty(),
            buildNumber = map["BUILD"].orEmpty(),
            kernelVersion = map["KERNEL"].orEmpty(),
            slotSuffix = slot,
            isAb = slot.isNotEmpty(),
            halInfo = map["HAL"].orEmpty().substringAfter("HAL Version:").trim(),
            susfsVersion = map["SUSFS"].orEmpty(),
            hasRamoops = rootExists("/sys/fs/pstore/console-ramoops-0"),
        )
    }

    private fun parseTag(output: String, key: String): String? {
        val re = Regex(Regex.escape(key) + "\\s*\\[([^\\]]+)]")
        return re.find(output)?.groupValues?.get(1)
    }

    private fun parseVendorRamdisk(output: String): String? {
        val re = Regex("VND_RAMDISK.*fmt=\\[([^\\]]+)]")
        return re.find(output)?.groupValues?.get(1)
    }

    private fun magiskUnpack(context: Context, workDir: File, device: String): String {
        val cmd = "cd ${q(workDir.absolutePath)} && rm -rf ./* 2>/dev/null; " +
            "${helper(context, "magiskboot")} unpack ${q(device)}"
        val r = RootShell.run(cmd, timeoutSeconds = 180)
        return r.output
    }

    private fun magiskCleanup(context: Context, workDir: File) {
        RootShell.run(
            "cd ${q(workDir.absolutePath)} && ${helper(context, "magiskboot")} cleanup 2>/dev/null; " +
                "rm -rf ${q(workDir.absolutePath)}",
            timeoutSeconds = 30
        )
    }

    fun refreshSlot(context: Context, slotSuffix: String, activeSuffix: String): SlotDetails {
        Helpers.ensurePrepared(context)
        val isActive = slotSuffix == activeSuffix
        val ctx = try { loadPartitionCtx(context) } catch (e: Throwable) {
            return SlotDetails(
                slotSuffix, isActive, null, null, null, null, null, null, null, null, null,
                emptyList(), false, false, false, "Failed to inspect partitions: ${e.message}"
            )
        }
        val available = try {
            listAvailablePartitionsCtx(context, slotSuffix, ctx)
        } catch (e: Throwable) {
            return SlotDetails(
                slotSuffix, isActive, null, null, null, null, null, null, null, null, null,
                emptyList(), false, false, false, "Failed to inspect partitions: ${e.message}"
            )
        }
        val bootDevice = findBlockDeviceCtx(context, "boot", slotSuffix, ctx)
            ?: return SlotDetails(
                slotSuffix, isActive, null, null, null, null, null, null, null, null, null,
                available, false, false, false, "boot partition not found for slot ${slotSuffix.ifEmpty { "default" }}"
            )
        val work = File(context.filesDir, "slotwork_${slotSuffix.ifEmpty { "main" }}")
        work.mkdirs()
        try {
            var unbootable: Boolean? = null
            var successful: Boolean? = null
            val idx = when (slotSuffix) { "_a" -> "0"; "_b" -> "1"; else -> null }
            if (idx != null) {
                val bootctl = helper(context, "bootctl")
                val r1 = RootShell.run("$bootctl is-slot-bootable $idx", timeoutSeconds = 15)
                unbootable = r1.code != 0
                val r2 = RootShell.run("$bootctl is-slot-marked-successful $idx", timeoutSeconds = 15)
                successful = r2.code == 0
            }

            val bootOut = magiskUnpack(context, work, bootDevice)
            val headerVersion = parseTag(bootOut, "HEADER_VER")
            val bootFmt = parseTag(bootOut, "KERNEL_FMT")
            var ramdiskFmt = parseTag(bootOut, "RAMDISK_FMT")
            var ramdiskLocation: String? = if (ramdiskFmt != null) "boot.img" else null
            var kernelVersion: String? = null

            val kernelFile = File(work, "kernel")
            if (kernelFile.exists()) {
                val rk = RootShell.run(
                    "cd ${q(work.absolutePath)} && strings kernel 2>/dev/null | grep -E -m1 'Linux version.*#' | cut -d' ' -f3-",
                    timeoutSeconds = 20
                )
                val raw = rk.output.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }
                if (raw != null) {
                    kernelVersion = raw.replace(Regex("\\(.+\\)"), "").replace(Regex("\\s+"), " ").trim()
                }
            }

            val initBootDevice = findBlockDeviceCtx(context, "init_boot", slotSuffix, ctx)
            if (ramdiskFmt == null && initBootDevice != null) {
                val out = magiskUnpack(context, work, initBootDevice)
                val fmt = parseTag(out, "RAMDISK_FMT")
                if (fmt != null) {
                    ramdiskFmt = fmt
                    ramdiskLocation = "init_boot.img"
                }
                if (kernelFile.exists() && kernelVersion == null) {
                    val rk = RootShell.run(
                        "cd ${q(work.absolutePath)} && strings kernel 2>/dev/null | grep -E -m1 'Linux version.*#' | cut -d' ' -f3-",
                        timeoutSeconds = 20
                    )
                    val raw = rk.output.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }
                    if (raw != null) {
                        kernelVersion = raw.replace(Regex("\\(.+\\)"), "").replace(Regex("\\s+"), " ").trim()
                    }
                }
            }
            if (ramdiskFmt == null) {
                for (vendorPart in listOf("vendor_boot", "vendor_kernel_boot")) {
                    val vendorDevice = findBlockDeviceCtx(context, vendorPart, slotSuffix, ctx) ?: continue
                    val out = magiskUnpack(context, work, vendorDevice)
                    val fmt = parseVendorRamdisk(out)
                    if (fmt != null) {
                        ramdiskFmt = fmt
                        ramdiskLocation = "$vendorPart.img"
                        break
                    }
                }
            }

            // SHA1 matches KernelFlasher's boot identifier.
            var sha1: String? = null
            val ramdiskFile = File(work, "ramdisk.cpio")
            val kernelExists = File(work, "kernel").exists()
            val magisk = helper(context, "magiskboot")
            if (ramdiskFile.exists()) {
                val test = RootShell.run(
                    "cd ${q(work.absolutePath)} && $magisk cpio ramdisk.cpio test",
                    timeoutSeconds = 120
                )
                sha1 = when (test.code) {
                    0 -> RootShell.run("$magisk sha1 ${q(bootDevice)}", timeoutSeconds = 120).output
                        .lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }
                    1 -> RootShell.run(
                        "cd ${q(work.absolutePath)} && $magisk cpio ramdisk.cpio sha1",
                        timeoutSeconds = 120
                    ).output.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }
                    else -> null
                }
            } else if (kernelExists) {
                sha1 = RootShell.run("$magisk sha1 ${q(bootDevice)}", timeoutSeconds = 120).output
                    .lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }
            }
            if (headerVersion == "4" && ramdiskLocation == null) {
                ramdiskLocation = "boot.img"
                ramdiskFmt = "lz4_legacy"
            }

            var hasVendor = false
            var vendorMapped = false
            var vendorMounted = false
            val vendorDlkm = findBlockDeviceCtx(context, "vendor_dlkm", slotSuffix, ctx)
            if (vendorDlkm != null) {
                hasVendor = true
                vendorMapped = rootExists(vendorDlkm)
                if (vendorMapped) {
                    val dmPath = RootShell.run("readlink -f ${q(vendorDlkm)}", timeoutSeconds = 10)
                        .output.lineSequence().map { it.trim() }.firstOrNull().orEmpty()
                    if (dmPath.isNotEmpty()) {
                        vendorMounted = RootShell.run("mount | grep -w ${q(dmPath)}", timeoutSeconds = 10)
                            .output.isNotBlank()
                    }
                    if (!vendorMounted && rootExists("/dev/block/mapper/vendor_dlkm-verity")) {
                        val dm2 = RootShell.run("readlink -f /dev/block/mapper/vendor_dlkm-verity", timeoutSeconds = 10)
                            .output.lineSequence().map { it.trim() }.firstOrNull().orEmpty()
                        if (dm2.isNotEmpty()) {
                            vendorMounted = RootShell.run("mount | grep -w ${q(dm2)}", timeoutSeconds = 10)
                                .output.isNotBlank()
                        }
                    }
                }
            }

            return SlotDetails(
                suffix = slotSuffix,
                isActive = isActive,
                bootDevice = bootDevice,
                unbootable = unbootable,
                successful = successful,
                headerVersion = headerVersion,
                bootFmt = bootFmt,
                ramdiskFmt = ramdiskFmt,
                ramdiskLocation = ramdiskLocation,
                bootSha1 = sha1,
                kernelVersion = kernelVersion,
                availablePartitions = available,
                hasVendorDlkm = hasVendor,
                vendorDlkmMapped = vendorMapped,
                vendorDlkmMounted = vendorMounted,
                error = null,
            )
        } catch (e: Throwable) {
            return SlotDetails(
                slotSuffix, isActive, bootDevice, null, null, null, null, null, null, null, null,
                available, false, false, false, e.message ?: "Failed to inspect slot"
            )
        } finally {
            try { magiskCleanup(context, work) } catch (_: Throwable) {}
        }
    }

    private fun sha256Hex(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(1024 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun backupBlockDeviceToFile(
        device: String,
        dest: File,
        log: (String) -> Unit,
        onProgress: ((Long, Long) -> Unit)?,
    ): String {
        val total = RootShell.run("wc -c < ${q(device)}", timeoutSeconds = 20).output
            .let { Regex("\\d+").find(it)?.value?.toLongOrNull() ?: -1L }
        val process = RootShell.openBinaryRead(device)
        val errBuf = StringBuilder()
        val errThread = Thread {
            try {
                process.errorStream.bufferedReader().use { br ->
                    var line: String?
                    while (br.readLine().also { line = it } != null) errBuf.append(line).append('\n')
                }
            } catch (_: Throwable) {}
        }
        errThread.start()
        val md = MessageDigest.getInstance("SHA-256")
        var written = 0L
        try {
            process.inputStream.use { input ->
                dest.outputStream().use { output ->
                    val buf = ByteArray(1024 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                        md.update(buf, 0, n)
                        written += n
                        if (total > 0) onProgress?.invoke(written, total)
                    }
                    output.flush()
                }
            }
        } catch (e: Throwable) {
            dest.delete()
            try { process.destroyForcibly() } catch (_: Throwable) {}
            throw e
        }
        val code = process.waitFor()
        errThread.join(1000)
        if (code != 0) {
            dest.delete()
            throw IllegalStateException("Failed reading $device (exit $code): ${errBuf.toString().trim()}")
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun timestamp(): String =
        SimpleDateFormat("yyyy-MM-dd--HH-mm-ss", Locale.US).format(Date())

    private fun backupsRoot(workingFolder: String): File =
        File(workingFolder, "KernelFlasher/backups")

    private fun logsRoot(workingFolder: String): File =
        File(workingFolder, "KernelFlasher/logs")

    fun createBackup(
        context: Context,
        workingFolder: String,
        slot: SlotDetails,
        selectedPartitions: Set<String>,
        log: (String) -> Unit,
        onProgress: ((Long, Long) -> Unit)?,
    ): BackupInfo {
        Helpers.ensurePrepared(context)
        val root = backupsRoot(workingFolder)
        if (!root.exists() && !root.mkdirs()) throw IllegalStateException("Unable to create ${root.absolutePath}")
        val name = timestamp() + slot.suffix
        val dir = File(root, name)
        if (!dir.mkdirs()) throw IllegalStateException("Unable to create backup directory $name")
        val hashes = LinkedHashMap<String, String>()
        val timestampStr = timestamp()
        log("Saving backup $name")
        try {
            for (part in partitionNames) {
                if (part !in selectedPartitions) continue
                val device = findBlockDevice(context, part, slot.suffix) ?: continue
                log("Saving $part")
                val hash = backupBlockDeviceToFile(device, File(dir, "$part.img"), log, onProgress)
                hashes[part] = hash
                log("  $part SHA-256: $hash")
            }
            if (hashes.isEmpty()) throw IllegalStateException("No partitions saved")
            val json = JSONObject()
            json.put("name", name)
            json.put("type", "raw")
            json.put("kernelVersion", slot.kernelVersion ?: System.getProperty("os.version") ?: "")
            if (slot.bootSha1 != null) json.put("bootSha1", slot.bootSha1)
            val h = JSONObject()
            for ((k, v) in hashes) h.put(k, v)
            json.put("hashes", h)
            json.put("hashAlgorithm", "SHA-256")
            File(dir, "backup.json").writeText(json.toString(2))
            log("Backup $name saved to ${dir.absolutePath}")
            return BackupInfo(name, "raw", slot.kernelVersion ?: "", slot.bootSha1, null, hashes)
        } catch (e: Throwable) {
            try { dir.deleteRecursively() } catch (_: Throwable) {}
            throw e
        }
    }

    fun backupAk3Zip(
        context: Context,
        workingFolder: String,
        slot: SlotDetails,
        zip: File,
        log: (String) -> Unit,
    ): BackupInfo {
        val root = backupsRoot(workingFolder)
        if (!root.exists() && !root.mkdirs()) throw IllegalStateException("Unable to create backups directory")
        val name = timestamp() + slot.suffix
        val dir = File(root, name)
        if (!dir.mkdirs()) throw IllegalStateException("Unable to create backup directory $name")
        val filename = zip.name.ifBlank { "ak3.zip" }
        zip.inputStream().use { input ->
            File(dir, filename).outputStream().use { output -> input.copyTo(output) }
        }
        val json = JSONObject()
        json.put("name", name)
        json.put("type", "ak3")
        json.put("kernelVersion", slot.kernelVersion ?: "")
        json.put("filename", filename)
        File(dir, "backup.json").writeText(json.toString(2))
        log("AK3 zip saved as backup $name")
        return BackupInfo(name, "ak3", slot.kernelVersion ?: "", null, filename, emptyMap())
    }

    fun listBackups(workingFolder: String): List<BackupInfo> {
        val root = backupsRoot(workingFolder)
        if (!root.exists() || !root.isDirectory) return emptyList()
        val list = ArrayList<BackupInfo>()
        val children = root.listFiles()?.sortedByDescending { it.name } ?: return emptyList()
        for (child in children) {
            if (!child.isDirectory) continue
            val f = File(child, "backup.json")
            if (!f.exists()) continue
            try {
                val j = JSONObject(f.readText())
                val hashes = LinkedHashMap<String, String>()
                j.optJSONObject("hashes")?.let { h ->
                    for (k in h.keys()) hashes[k] = h.optString(k)
                }
                list.add(
                    BackupInfo(
                        name = j.optString("name", child.name),
                        type = j.optString("type", "raw"),
                        kernelVersion = j.optString("kernelVersion", ""),
                        bootSha1 = if (j.has("bootSha1") && !j.isNull("bootSha1")) j.optString("bootSha1") else null,
                        filename = if (j.has("filename") && !j.isNull("filename")) j.optString("filename") else null,
                        hashes = hashes,
                    )
                )
            } catch (_: Throwable) {
            }
        }
        return list
    }

    fun deleteBackup(workingFolder: String, backup: BackupInfo) {
        val root = backupsRoot(workingFolder).canonicalFile
        val dir = File(root, backup.name).canonicalFile
        if (!dir.path.startsWith(root.path + File.separator)) {
            throw IllegalStateException("Refusing to delete outside backups directory")
        }
        if (!dir.deleteRecursively()) throw IllegalStateException("Failed to delete backup ${backup.name}")
    }

    fun restoreBackup(
        context: Context,
        workingFolder: String,
        backup: BackupInfo,
        slotSuffix: String,
        selectedPartitions: Set<String>,
        log: (String) -> Unit,
        onProgress: ((Long, Long) -> Unit)?,
    ) {
        if (backup.type == "ak3") {
            throw IllegalStateException("This is an AK3 zip backup; use Flash AK3 from backup instead.")
        }
        val root = backupsRoot(workingFolder).canonicalFile
        val dir = File(root, backup.name).canonicalFile
        if (!dir.path.startsWith(root.path + File.separator)) {
            throw IllegalStateException("Refusing to restore from outside the backups directory")
        }
        if (!dir.exists()) throw IllegalStateException("Backup ${backup.name} does not exist")
        var restored = 0
        for (part in partitionNames) {
            if (part !in selectedPartitions) continue
            val image = File(dir, "$part.img")
            if (!image.exists()) continue
            if (backup.hashes.isNotEmpty()) {
                val expected = backup.hashes[part]
                if (!expected.isNullOrBlank()) {
                    log("Verifying $part.img hash…")
                    val actual = sha256Hex(image)
                    if (!actual.equals(expected, ignoreCase = true)) {
                        throw IllegalStateException("Hash mismatch for $part.img! Expected $expected, got $actual")
                    }
                    log("  $part.img hash OK")
                }
            }
            log("Restoring $part to slot ${slotSuffix.ifEmpty { "default" }}")
            flashImageFile(context, image, part, slotSuffix, log, onProgress)
            restored++
        }
        if (restored == 0) throw IllegalStateException("No matching partitions found in backup")
        log("Backup ${backup.name} restored ($restored partition(s))")
    }

    private fun flashBlockDevice(
        image: File,
        blockDevice: String,
        log: (String) -> Unit,
        onProgress: ((Long, Long) -> Unit)?,
    ): String {
        val total = image.length()
        log("Writing ${image.name} (${total} bytes) to $blockDevice")
        val process = RootShell.openBinaryWrite(blockDevice)
        val outBuf = StringBuilder()
        val errThread = Thread {
            try {
                process.inputStream.bufferedReader().use { br ->
                    var line: String?
                    while (br.readLine().also { line = it } != null) outBuf.append(line).append('\n')
                }
            } catch (_: Throwable) {}
        }
        errThread.start()
        val md = MessageDigest.getInstance("SHA-256")
        var copied = 0L
        try {
            FileInputStream(image).use { input ->
                process.outputStream.use { output ->
                    val buf = ByteArray(1024 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                        md.update(buf, 0, n)
                        copied += n
                        if (total > 0) onProgress?.invoke(copied, total)
                    }
                    output.flush()
                }
            }
        } catch (e: Throwable) {
            try { process.destroyForcibly() } catch (_: Throwable) {}
            throw e
        }
        val code = process.waitFor()
        errThread.join(1500)
        val tail = outBuf.toString().trim()
        if (tail.isNotEmpty()) log(tail.lines().last().trim())
        if (code != 0) {
            throw IllegalStateException("Failed writing $blockDevice (exit $code): $tail")
        }
        RootShell.run("sync", timeoutSeconds = 60)
        val hash = md.digest().joinToString("") { "%02x".format(it) }
        log("Write complete. SHA-256: $hash")
        return hash
    }

    fun flashImageFile(
        context: Context,
        image: File,
        partition: String,
        slotSuffix: String,
        log: (String) -> Unit,
        onProgress: ((Long, Long) -> Unit)? = null,
    ): String {
        Helpers.ensurePrepared(context)
        if (!image.exists()) throw IllegalStateException("Image file not found: ${image.absolutePath}")
        val logical = isPartitionLogical(context, partition)
        val blockDevice = findBlockDevice(context, partition, slotSuffix)
            ?: throw IllegalStateException("Partition $partition${slotSuffix} not found")
        if (logical) {
            return flashLogicalPartition(context, image, blockDevice, partition, slotSuffix, log, onProgress)
        }
        val imageSize = image.length()
        val partSize = RootShell.run("wc -c < ${q(blockDevice)}", timeoutSeconds = 30).output
            .let { Regex("\\d+").find(it)?.value?.toLongOrNull() ?: -1L }
        if (partSize in 0 until imageSize) {
            throw IllegalStateException("Partition ${File(blockDevice).name} ($partSize bytes) is smaller than image ($imageSize bytes)")
        }
        if (partSize > imageSize) {
            // Zero only the region after the image: the image write that
            // follows overwrites everything before it, and a bounded dd can
            // no longer be killed mid-way by the timeout and leave the device
            // half-zeroed before flashing proceeds on top of it.
            log("Partition is larger than image; zero-filling the tail first…")
            val blockSize = 4096L
            val skipBlocks = imageSize / blockSize
            val zeroBlocks = (partSize - skipBlocks * blockSize) / blockSize
            if (zeroBlocks > 0) {
                val z = RootShell.run(
                    "dd bs=$blockSize if=/dev/zero of=${q(blockDevice)} seek=$skipBlocks count=$zeroBlocks conv=notrunc 2>/dev/null && sync",
                    timeoutSeconds = 900
                )
                if (z.code != 0) throw IllegalStateException("Failed to zero-fill $blockDevice: ${z.output}")
            }
        }
        return flashBlockDevice(image, blockDevice, log, onProgress)
    }

    private fun flashLogicalPartition(
        context: Context,
        image: File,
        blockDevice: String,
        partition: String,
        slotSuffix: String,
        log: (String) -> Unit,
        onProgress: ((Long, Long) -> Unit)?,
    ): String {
        val lpt = helper(context, "lptools_static")
        val htt = helper(context, "httools_static")
        val size = image.length()
        val tempName = "${partition}_kf"
        RootShell.run("$lpt remove $tempName", timeoutSeconds = 60)
        val create = RootShell.run("$lpt create $tempName $size", timeoutSeconds = 120)
        if (create.code == 0) {
            if (RootShell.run("$lpt unmap $tempName", timeoutSeconds = 60).code != 0)
                throw IllegalStateException("Unmapping $tempName failed")
            if (RootShell.run("$lpt map $tempName", timeoutSeconds = 60).code != 0)
                throw IllegalStateException("Mapping $tempName failed")
            val tempDevice = "/dev/block/mapper/$tempName"
            if (!rootExists(tempDevice)) throw IllegalStateException("Mapped device $tempDevice not found")
            val hash = flashBlockDevice(image, tempDevice, log, onProgress)
            val replace = RootShell.run("$lpt replace $tempName $partition$slotSuffix", timeoutSeconds = 120)
            if (replace.code != 0) throw IllegalStateException("Replacing $partition$slotSuffix failed: ${replace.output}")
            return hash
        }
        log("Creating $tempName failed. Attempting to resize $partition$slotSuffix…")
        if (RootShell.run("$htt umount $partition", timeoutSeconds = 60).code != 0)
            throw IllegalStateException("Unmounting $partition failed")
        val verity = "/dev/block/mapper/${partition}-verity"
        if (rootExists(verity)) {
            if (RootShell.run("$lpt unmap ${partition}-verity", timeoutSeconds = 60).code != 0)
                throw IllegalStateException("Unmapping ${partition}-verity failed")
        }
        if (RootShell.run("$lpt unmap $partition$slotSuffix", timeoutSeconds = 60).code != 0)
            throw IllegalStateException("Unmapping $partition$slotSuffix failed")
        if (RootShell.run("$lpt resize $partition$slotSuffix $size", timeoutSeconds = 120).code != 0)
            throw IllegalStateException("Resizing $partition$slotSuffix failed")
        if (RootShell.run("$lpt map $partition$slotSuffix", timeoutSeconds = 60).code != 0)
            throw IllegalStateException("Remapping $partition$slotSuffix failed")
        val hash = flashBlockDevice(image, blockDevice, log, onProgress)
        if (RootShell.run("$htt mount $partition", timeoutSeconds = 60).code != 0)
            throw IllegalStateException("Mounting $partition failed")
        return hash
    }

    fun flashAk3(
        context: Context,
        workingFolder: String?,
        zip: File,
        slotSuffix: String,
        activeSuffix: String,
        useMkbootfs: Boolean,
        log: (String) -> Unit,
        registerProcess: ((Process) -> Unit)? = null,
        autoBackup: Boolean = false,
        slot: SlotDetails? = null,
    ): Boolean {
        Helpers.ensurePrepared(context)
        if (!zip.exists()) throw IllegalStateException("AK3 zip not found: ${zip.absolutePath}")
        try {
            ZipFile(zip).use { zf ->
                if (zf.getEntry("anykernel.sh") == null) throw IllegalStateException("Invalid AK3 zip (anykernel.sh missing)")
            }
        } catch (e: IllegalStateException) {
            throw e
        } catch (e: Throwable) {
            throw IllegalStateException("Invalid AK3 zip: ${e.message}")
        }
        val localZip = File(context.filesDir, "ak3_flash.zip")
        if (zip.canonicalPath != localZip.canonicalPath) {
            zip.inputStream().use { input ->
                localZip.outputStream().use { output -> input.copyTo(output) }
            }
        }
        localZip.setReadable(true, false)

        if (autoBackup && workingFolder != null && slot != null) {
            try {
                val available = slot.availablePartitions.map { it.name }.toSet()
                if (available.isNotEmpty()) {
                    log("Auto-backup before AK3 flash: ${available.joinToString(", ")}")
                    createBackup(context, workingFolder, slot, available, log, null)
                }
            } catch (e: Throwable) {
                log("Auto-backup failed: ${e.message}")
                throw IllegalStateException("Auto-backup failed; aborting flash: ${e.message}")
            }
        }

        val spoofed = slotSuffix.isNotEmpty() && slotSuffix != activeSuffix
        if (spoofed) {
            log("Target slot is inactive; temporarily setting ro.boot.slot_suffix=$slotSuffix")
            RootShell.run("resetprop -n ro.boot.slot_suffix $slotSuffix", timeoutSeconds = 20)
        }
        val script = Helpers.helper(context, if (useMkbootfs) "flash_ak3_mkbootfs.sh" else "flash_ak3.sh")
        val cmd = "F=${q(context.filesDir.absolutePath)} Z=${q(localZip.absolutePath)} /system/bin/sh ${q(script)}"
        var success = false
        try {
            val r = RootShell.runStreaming(
                cmd,
                onLine = { line ->
                    val clean = RootShell.sanitize(line).trimEnd()
                    if (clean.isNotBlank()) log(clean)
                },
                mountMaster = true,
                registerProcess = registerProcess,
            )
            val tail = r.output.lines().takeLast(5).joinToString("\n")
            val fakeFail = tail.contains("sched_setattr: not found") && tail.contains("Done!") && r.code == 127
            success = r.code == 0 || fakeFail
            log(if (success) "AnyKernel Zip flashed successfully" else "Failed to flash zip (exit ${r.code})")
        } finally {
            if (spoofed) {
                RootShell.run("resetprop -n ro.boot.slot_suffix $activeSuffix", timeoutSeconds = 20)
                log("Restored ro.boot.slot_suffix=$activeSuffix")
            }
        }
        return success
    }

    fun flashKsuDriver(
        context: Context,
        workingFolder: String?,
        driverFile: File,
        slot: SlotDetails,
        activeSuffix: String,
        log: (String) -> Unit,
        registerProcess: ((Process) -> Unit)? = null,
    ): Boolean {
        Helpers.ensurePrepared(context)
        val slotSuffix = slot.suffix
        val partitionName = (slot.ramdiskLocation ?: "boot.img").removeSuffix(".img")
        val device = findBlockDevice(context, partitionName, slotSuffix)
            ?: throw IllegalStateException("Partition $partitionName$slotSuffix not found")
        val driver = File(context.filesDir, "kernelsu.ko")
        driverFile.inputStream().use { input -> driver.outputStream().use { output -> input.copyTo(output) } }
        driver.setReadable(true, false)
        log("Copied driver to ${driver.name}")

        if (autoBackupHelper(context, workingFolder, slot, setOf(partitionName), log)) {
            log("Auto-backup complete")
        }

        val work = File(context.filesDir, "ksupatch")
        work.deleteRecursively()
        work.mkdirs()
        val magisk = helper(context, "magiskboot")
        val ksuinit = Helpers.helper(context, "ksuinit")
        try {
            log("Unpacking $partitionName$slotSuffix")
            val rUnpack = RootShell.run(
                "cd ${q(work.absolutePath)} && $magisk unpack ${q(device)}",
                timeoutSeconds = 180
            )
            log(rUnpack.output.trim())
            var ramdisk = File(work, "ramdisk.cpio")
            if (partitionName == "vendor_boot") {
                val a = File(work, "vendor_ramdisk/ramdisk.cpio")
                val b = File(work, "vendor_ramdisk/init_boot.cpio")
                ramdisk = if (a.exists()) a else b
            }
            if (!ramdisk.exists()) throw IllegalStateException("Ramdisk not found after unpacking $partitionName")
            log("Patching ramdisk")
            val exists = RootShell.run(
                "$magisk cpio ${q(ramdisk.absolutePath)} 'exists kernelsu.ko'",
                timeoutSeconds = 60
            )
            val patchCmd = if (exists.code == 0) {
                "$magisk cpio ${q(ramdisk.absolutePath)} " +
                    "'rm init' 'add 0755 init ${ksuinit}' 'rm kernelsu.ko' 'add 0755 kernelsu.ko ${driver.absolutePath}'"
            } else {
                "$magisk cpio ${q(ramdisk.absolutePath)} " +
                    "'mv init init.real' 'add 0755 init ${ksuinit}' 'add 0755 kernelsu.ko ${driver.absolutePath}'"
            }
            val patch = RootShell.run(patchCmd, timeoutSeconds = 120)
            if (patch.code != 0) throw IllegalStateException("Patching ramdisk failed: ${patch.output}")
            log("Repacking $partitionName")
            val repack = RootShell.run(
                "cd ${q(work.absolutePath)} && $magisk repack ${q(device)}",
                timeoutSeconds = 180
            )
            if (repack.code != 0) throw IllegalStateException("Repack failed: ${repack.output}")
            val newImg = File(work, "new-boot.img")
            if (!newImg.exists()) throw IllegalStateException("Repacked image new-boot.img not found")
            log("Flashing patched image to $partitionName$slotSuffix")
            flashImageFile(context, newImg, partitionName, slotSuffix, log, null)
            log("KernelSU LKM driver flashed successfully")
            return true
        } finally {
            RootShell.run("cd ${q(work.absolutePath)} && $magisk cleanup 2>/dev/null", timeoutSeconds = 30)
            work.deleteRecursively()
            driver.delete()
        }
    }

    private fun autoBackupHelper(
        context: Context,
        workingFolder: String?,
        slot: SlotDetails,
        partitions: Set<String>,
        log: (String) -> Unit,
    ): Boolean {
        if (workingFolder == null) return false
        return try {
            log("Auto-backup before flash: ${partitions.joinToString(", ")}")
            createBackup(context, workingFolder, slot, partitions, log, null)
            true
        } catch (e: Throwable) {
            log("Auto-backup failed: ${e.message}")
            throw IllegalStateException("Auto-backup failed; aborting flash: ${e.message}")
        }
    }

    fun vendorDlkmAction(context: Context, slotSuffix: String, action: String, log: (String) -> Unit): Boolean {
        Helpers.ensurePrepared(context)
        val htt = helper(context, "httools_static")
        val lpt = helper(context, "lptools_static")
        val slot = slotSuffix
        val r = when (action) {
            "mount" -> RootShell.run("$htt mount vendor_dlkm", timeoutSeconds = 60)
            "unmount" -> RootShell.run("$htt umount vendor_dlkm", timeoutSeconds = 60)
            "map" -> RootShell.run("$lpt map vendor_dlkm$slot", timeoutSeconds = 60)
            "unmap" -> {
                val mapper = "/dev/block/mapper/vendor_dlkm$slot"
                if (rootExists(mapper)) {
                    if (rootExists("/dev/block/mapper/vendor_dlkm-verity")) {
                        RootShell.run("$lpt unmap vendor_dlkm-verity", timeoutSeconds = 60)
                    } else {
                        RootShell.run("$lpt unmap vendor_dlkm$slot", timeoutSeconds = 60)
                    }
                } else {
                    ExecResult(0, "vendor_dlkm is not mapped")
                }
            }
            else -> ExecResult(1, "Unknown action")
        }
        if (r.output.isNotBlank()) log(r.output.trim())
        log("vendor_dlkm $action: ${if (r.code == 0) "success" else "failed (exit ${r.code})"}")
        return r.code == 0
    }

    fun switchSlot(context: Context, targetSlotWithoutUnderscore: String, log: (String) -> Unit): Boolean {
        Helpers.ensurePrepared(context)
        val bootctl = helper(context, "bootctl")
        val r = RootShell.run("$bootctl set-active-boot-slot $targetSlotWithoutUnderscore", timeoutSeconds = 30)
        if (r.output.isNotBlank()) log(r.output.trim())
        val ok = r.code == 0
        log(if (ok) "Slot switched to $targetSlotWithoutUnderscore" else "Failed to switch slot (exit ${r.code})")
        return ok
    }

    fun saveDmesg(workingFolder: String, log: (String) -> Unit): String {
        val dir = logsRoot(workingFolder)
        dir.mkdirs()
        val out = File(dir, "dmesg--${timestamp()}.log")
        val r = RootShell.run("dmesg > ${q(out.absolutePath)}", timeoutSeconds = 60)
        if (r.code != 0 || !out.exists()) throw IllegalStateException("Failed to save dmesg: ${r.output}")
        log("Saved dmesg to ${out.absolutePath}")
        return out.absolutePath
    }

    fun saveLogcat(workingFolder: String, log: (String) -> Unit): String {
        val dir = logsRoot(workingFolder)
        dir.mkdirs()
        val out = File(dir, "logcat--${timestamp()}.log")
        val r = RootShell.run("logcat -d > ${q(out.absolutePath)}", timeoutSeconds = 120)
        if (r.code != 0 || !out.exists()) throw IllegalStateException("Failed to save logcat: ${r.output}")
        log("Saved logcat to ${out.absolutePath}")
        return out.absolutePath
    }

    fun saveRamoops(workingFolder: String, log: (String) -> Unit): String {
        val dir = logsRoot(workingFolder)
        dir.mkdirs()
        val out = File(dir, "console-ramoops--${timestamp()}.log")
        val r = RootShell.run("cp /sys/fs/pstore/console-ramoops-0 ${q(out.absolutePath)}", timeoutSeconds = 60)
        if (r.code != 0 || !out.exists()) throw IllegalStateException("Failed to save ramoops: ${r.output}")
        log("Saved ramoops to ${out.absolutePath}")
        return out.absolutePath
    }

    fun saveTextLog(workingFolder: String, prefix: String, content: String): String {
        val dir = logsRoot(workingFolder)
        dir.mkdirs()
        val out = File(dir, "${prefix}--${timestamp()}.log")
        out.writeText(content)
        return out.absolutePath
    }

    fun reboot(destination: String) {
        val realDest = when (destination) {
            "system" -> ""
            else -> destination
        }
        try {
            val cmd = "/system/bin/svc power reboot $realDest || /system/bin/reboot $realDest"
            val p = ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start()
            // Don't wait indefinitely: the device is going down.
            Thread {
                try { p.inputStream.use { it.readBytes() } } catch (_: Throwable) {}
            }.start()
        } catch (_: Throwable) {
        }
    }
}
