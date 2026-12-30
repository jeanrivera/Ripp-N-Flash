package com.otaripper.android

import android.content.Context
import android.os.StatFs
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile

enum class RootChannel(val id: String) {
    RELEASE("release"),
    BETA("beta"),
    DEV_CI("dev_ci");
}

enum class RootPatchKind { KSU, MAGISK, APATCH }

data class RootSolution(
    val id: String,
    val displayName: String,
    val kind: RootPatchKind,
    val repo: String,
    val channels: List<RootChannel>,
    val ciBranch: String,
    val supportsInitBoot: Boolean,
    val supportsBoot: Boolean = true,
) {
    val folderName: String
        get() = displayName.substringBefore(" (").trim().ifEmpty { id }
}

data class RootPatchOutcome(val savedPath: String?, val flashHash: String?)

data class BootImageProbe(
    val partition: String,
    val detectedKmi: String,
    val headerVersion: Int,
    val kernelSize: Long,
    val osVersion: String,
    val isVendorBoot: Boolean = false,
)

object RootSolutionCatalog {
    val all: List<RootSolution> = listOf(
        RootSolution(
            id = "ksu_next",
            displayName = "KernelSU-Next",
            kind = RootPatchKind.KSU,
            repo = "KernelSU-Next/KernelSU-Next",
            channels = listOf(RootChannel.RELEASE, RootChannel.DEV_CI),
            ciBranch = "dev",
            supportsInitBoot = true,
        ),
        RootSolution(
            id = "ksu",
            displayName = "KernelSU",
            kind = RootPatchKind.KSU,
            repo = "tiann/KernelSU",
            channels = listOf(RootChannel.RELEASE, RootChannel.DEV_CI),
            ciBranch = "main",
            supportsInitBoot = true,
        ),
        RootSolution(
            id = "bakasu",
            displayName = "BakaSU (ReSukiSU)",
            kind = RootPatchKind.KSU,
            repo = "Baka-SU/BakaSU",
            channels = listOf(RootChannel.RELEASE, RootChannel.DEV_CI),
            ciBranch = "dev",
            supportsInitBoot = true,
        ),
        RootSolution(
            id = "finasu",
            displayName = "FinaSU",
            kind = RootPatchKind.KSU,
            repo = "LyraVoid/FinaSU",
            channels = listOf(RootChannel.RELEASE, RootChannel.BETA, RootChannel.DEV_CI),
            ciBranch = "dev",
            supportsInitBoot = true,
        ),
        RootSolution(
            id = "sukisu_nova",
            displayName = "SukiSU-Nova",
            kind = RootPatchKind.KSU,
            repo = "SukiSU-Nova/SukiSU-Nova",
            channels = listOf(RootChannel.RELEASE, RootChannel.DEV_CI),
            ciBranch = "main",
            supportsInitBoot = true,
        ),
        RootSolution(
            id = "yukisu",
            displayName = "YukiSU",
            kind = RootPatchKind.KSU,
            repo = "Rouyashiki/YukiSU",
            channels = listOf(RootChannel.RELEASE, RootChannel.DEV_CI),
            ciBranch = "main",
            supportsInitBoot = true,
        ),
        RootSolution(
            id = "magisk",
            displayName = "Magisk",
            kind = RootPatchKind.MAGISK,
            repo = "topjohnwu/Magisk",
            channels = listOf(RootChannel.RELEASE, RootChannel.BETA, RootChannel.DEV_CI),
            ciBranch = "master",
            supportsInitBoot = true,
        ),
        RootSolution(
            id = "apatch",
            displayName = "APatch",
            kind = RootPatchKind.APATCH,
            repo = "bmax121/APatch",
            channels = listOf(RootChannel.RELEASE, RootChannel.DEV_CI),
            ciBranch = "main",
            supportsInitBoot = false,
        ),
    )

    fun byId(id: String): RootSolution = all.firstOrNull { it.id == id } ?: all.first()
}

object RootPatcher {
    private const val API = "https://api.github.com"
    private const val UA = "Ripp-N-Flash"

    private data class ApiCacheEntry(val etag: String?, val body: String, val time: Long)
    private val apiCache = java.util.concurrent.ConcurrentHashMap<String, ApiCacheEntry>()

    val knownKmis: List<String> = listOf(
        "android12-5.10",
        "android13-5.10",
        "android13-5.15",
        "android14-5.15",
        "android14-6.1",
        "android15-6.6",
        "android16-6.12",
        "android17-6.18-kg5",
        "android17-6.18-kg6",
    )

    private data class ReleaseAsset(val name: String, val url: String)
    private data class ReleaseInfo(val tag: String, val prerelease: Boolean, val assets: List<ReleaseAsset>)
    private data class CiArtifact(val id: Long, val name: String, val runId: Long, val created: String)
    private data class PreparedKsu(val ksud: File, val module: File?, val ksuinit: File?, val sourceLabel: String)

    fun channelLabel(context: Context, solution: RootSolution, channel: RootChannel): String {
        return when (channel) {
            RootChannel.RELEASE -> context.getString(R.string.channel_release)
            RootChannel.BETA -> context.getString(R.string.channel_beta)
            RootChannel.DEV_CI -> context.getString(R.string.channel_dev_ci, solution.ciBranch)
        }
    }

    private fun le32(b: ByteArray, off: Int): Long =
        (b[off].toLong() and 0xff) or
            ((b[off + 1].toLong() and 0xff) shl 8) or
            ((b[off + 2].toLong() and 0xff) shl 16) or
            ((b[off + 3].toLong() and 0xff) shl 24)

    private fun kmiFromKernelVersion(major: Int, minor: Int, androidMajor: Int): String = when {
        major == 5 && minor == 10 -> if (androidMajor >= 13) "android13-5.10" else "android12-5.10"
        major == 5 && minor == 15 -> if (androidMajor >= 14) "android14-5.15" else "android13-5.15"
        major == 6 && minor == 1 -> "android14-6.1"
        major == 6 && minor == 6 -> "android15-6.6"
        major == 6 && minor == 12 -> "android16-6.12"
        major == 6 && minor == 18 -> "android17-6.18-kg6"
        else -> ""
    }

    private fun normalizeKmiToken(token: String): String {
        val t = token.trim()
        if (Regex("^android\\d+-\\d+\\.\\d+(-kg\\d+)?$").matches(t)) return t
        return parseKmi(t).orEmpty()
    }

    /**
     * Validates a self-provided boot.img / init_boot.img and tries to read its partition type
     * and KMI version automatically.
     */
    fun probeBootImage(context: Context, file: File): BootImageProbe {
        if (!file.exists() || !file.canRead()) throw IllegalStateException("Selected file is not readable")
        if (file.length() < 4096) throw IllegalStateException("File is too small to be a boot image")
        val header = ByteArray(4096)
        val read = file.inputStream().use { it.read(header) }
        if (read < 48) throw IllegalStateException("File header is incomplete")
        val magic = String(header, 0, 8, Charsets.US_ASCII)
        if (magic.startsWith("VNDRBOOT")) {
            val headerVersion = le32(header, 8).toInt()
            if (headerVersion !in 1..4) {
                throw IllegalStateException("Unsupported vendor boot header version $headerVersion")
            }
            val vendorRamdiskSize = le32(header, 24)
            val lowerName = file.name.lowercase(Locale.US)
            val partition = if (lowerName.contains("vendor_kernel_boot")) "vendor_kernel_boot" else "vendor_boot"
            return BootImageProbe(partition, "", headerVersion, vendorRamdiskSize, "", isVendorBoot = true)
        }
        if (!magic.startsWith("ANDROID!")) {
            throw IllegalStateException("File magic is not ANDROID! or VNDRBOOT (unsupported image type)")
        }
        val kernelSize = le32(header, 8)
        val headerVersion = le32(header, 40).toInt()
        if (headerVersion !in 0..4) {
            throw IllegalStateException("Unsupported boot image header version $headerVersion")
        }
        val osRaw = if (headerVersion >= 3) le32(header, 16) else le32(header, 44)
        val androidMajor = ((osRaw ushr 25) and 0x7f).toInt()
        val osVersion = "${androidMajor}.${(osRaw ushr 18) and 0x7f}.${(osRaw ushr 11) and 0x7f}"
        val partition = if (kernelSize > 0L) "boot" else "init_boot"
        var detectedKmi = ""
        if (kernelSize > 0L) {
            val work = File(context.filesDir, "rootprobe")
            try {
                if (work.exists()) work.deleteRecursively()
                work.mkdirs()
                val mb = Helpers.helper(context, "magiskboot")
                val cmd = "cd ${q(work.absolutePath)} && $mb unpack ${q(file.absolutePath)} >/dev/null 2>&1; " +
                    "if [ -f kernel ]; then " +
                    "strings kernel 2>/dev/null | grep -aoE 'android[0-9]+-[0-9]+\\.[0-9]+(-kg[0-9]+)?' | head -1; " +
                    "echo '@@KVER@@'; " +
                    "strings kernel 2>/dev/null | grep -aoE 'Linux version [0-9]+\\.[0-9]+' | head -1; " +
                    "fi"
                val out = RootShell.run(cmd, timeoutSeconds = 120).output
                val lines = out.lines().map { it.trim() }
                val token = lines.firstOrNull { it.startsWith("android") }
                if (!token.isNullOrBlank()) {
                    detectedKmi = normalizeKmiToken(token)
                }
                if (detectedKmi.isBlank()) {
                    val kver = lines.firstOrNull { it.startsWith("Linux version ") }
                    val m = kver?.let { Regex("(\\d+)\\.(\\d+)").find(it) }
                    if (m != null) {
                        val major = m.groupValues[1].toIntOrNull() ?: 0
                        val minor = m.groupValues[2].toIntOrNull() ?: 0
                        detectedKmi = kmiFromKernelVersion(major, minor, androidMajor)
                    }
                }
            } catch (_: Throwable) {
                // KMI can still be chosen manually; partition detection above is enough.
            } finally {
                try {
                    RootShell.run("rm -rf ${q(work.absolutePath)}", timeoutSeconds = 20)
                } catch (_: Throwable) {}
            }
        }
        return BootImageProbe(partition, detectedKmi, headerVersion, kernelSize, osVersion)
    }

    /** Detects the device GKI KMI (for example android15-6.6 or android17-6.18-kg6). */
    fun detectKmi(): String {
        val uname = RootShell.run("uname -r", timeoutSeconds = 10, mountMaster = false).output
            .lineSequence().map { it.trim() }.firstOrNull().orEmpty()
        parseKmi(uname)?.let { return it }
        // Fallback: read vermagic from a vendor kernel module.
        val ko = RootShell.run(
            "f=\$(ls /vendor/lib/modules/*.ko 2>/dev/null | head -1); " +
                "if [ -n \"\$f\" ]; then strings \"\$f\" 2>/dev/null | grep -m1 '^vermagic='; fi",
            timeoutSeconds = 20,
            mountMaster = false
        ).output.lineSequence().map { it.trim() }.firstOrNull { it.startsWith("vermagic=") }.orEmpty()
        parseKmi(ko)?.let { return it }
        val rel = RootShell.run("uname -r", timeoutSeconds = 10, mountMaster = false).output
            .lineSequence().map { it.trim() }.firstOrNull().orEmpty()
        val kernel = Regex("(\\d+)\\.(\\d+)").find(rel) ?: return ""
        val major = kernel.groupValues[1].toIntOrNull() ?: return ""
        val minor = kernel.groupValues[2].toIntOrNull() ?: return ""
        val sdk = RootShell.run("getprop ro.build.version.release", timeoutSeconds = 10, mountMaster = false)
            .output.lineSequence().map { it.trim().toIntOrNull() }.firstOrNull { it != null } ?: 15
        return when {
            major == 5 && minor == 10 -> if (sdk >= 13) "android13-5.10" else "android12-5.10"
            major == 5 && minor == 15 -> if (sdk >= 14) "android14-5.15" else "android13-5.15"
            major == 6 && minor == 1 -> "android14-6.1"
            major == 6 && minor == 6 -> "android15-6.6"
            major == 6 && minor == 12 -> "android16-6.12"
            major == 6 && minor == 18 -> "android17-6.18-kg6"
            else -> ""
        }
    }

    private fun parseKmi(text: String): String? {
        val m = Regex("(\\d+\\.\\d+)(?:\\S+)?(android\\d+)(?:-(\\d+))?").find(text) ?: return null
        val kernel = m.groupValues[1]
        val android = m.groupValues[2]
        val generation = m.groupValues.getOrNull(3)?.toIntOrNull()
        return formatKmi(android, kernel, generation)
    }

    private fun formatKmi(android: String, kernel: String, generation: Int?): String {
        val kmi = "$android-$kernel"
        if (kmi != "android17-6.18") return kmi
        val gens = listOf(5, 6)
        val chosen = if (generation != null) {
            gens.lastOrNull { it <= generation } ?: gens.first()
        } else {
            gens.last()
        }
        return "$kmi-kg$chosen"
    }

    fun patchAndFlash(
        context: Context,
        workingFolder: String?,
        slot: SlotDetails,
        solution: RootSolution,
        channel: RootChannel,
        targetPartition: String,
        kmi: String,
        githubToken: String,
        apatchSuperkey: String,
        log: (String) -> Unit,
        onProgress: ((String, Int?) -> Unit)? = null,
        autoBackup: Boolean = true,
        flash: Boolean = true,
        sourceImage: File? = null,
    ): RootPatchOutcome {
        require(targetPartition in listOf("boot", "init_boot", "vendor_boot", "vendor_kernel_boot")) {
            "Unsupported target partition: $targetPartition"
        }
        if (!flash && workingFolder.isNullOrBlank()) {
            throw IllegalStateException("Working folder is required for patch-only mode.")
        }
        if (solution.kind == RootPatchKind.APATCH && targetPartition != "boot") {
            throw IllegalStateException("APatch can only patch the boot partition.")
        }
        if (sourceImage != null) {
            if (!sourceImage.exists()) throw IllegalStateException("Selected image file does not exist")
        } else if (slot.availablePartitions.none { it.name == targetPartition }) {
            throw IllegalStateException("Partition $targetPartition${slot.suffix} is not available on this slot.")
        }
        if (solution.kind == RootPatchKind.KSU && targetPartition != "boot" && kmi.isBlank()) {
            throw IllegalStateException("KMI version is required for $targetPartition images.")
        }
        if (channel == RootChannel.DEV_CI && githubToken.isBlank()) {
            throw IllegalStateException("Dev / CI builds require a GitHub token.")
        }
        if (solution.kind == RootPatchKind.APATCH && apatchSuperkey.isBlank()) {
            throw IllegalStateException("APatch SuperKey is required.")
        }
        val work = File(context.filesDir, "rootpatch")
        if (work.exists()) work.deleteRecursively()
        if (!work.mkdirs()) throw IOException("Unable to create root patch workspace")
        try {
            log("Root solution: ${solution.displayName} • ${channelLabel(context, solution, channel)}")
            if (kmi.isNotBlank()) log("KMI: $kmi") else if (solution.kind == RootPatchKind.KSU) log("KMI: auto-detect from boot image")

            // 1. Prepare the patcher and its artifacts.
            val patchImage = when (solution.kind) {
                RootPatchKind.KSU -> {
                    val ksud = prepareKsu(context, solution, channel, kmi, githubToken, work, log, onProgress)
                    // 2. Stage the unpatched image (user-provided file or device partition).
                    val stock = stageStockImage(context, sourceImage, targetPartition, slot.suffix, File(work, "stock.img"), log)
                    val outDir = File(work, "out").apply { mkdirs() }
                    val cmd = buildString {
                        append("cd ${q(work.absolutePath)} && ./ksud boot-patch")
                        append(" --boot ${q(stock.absolutePath)} --out out")
                        if (kmi.isNotBlank()) append(" --kmi ${q(kmi)}")
                        if (ksud.module != null) append(" --module ${q(ksud.module.name)}")
                        if (ksud.ksuinit != null) append(" --init ${q(ksud.ksuinit.name)}")
                    }
                    progress(context, onProgress, context.getString(R.string.notification_patching, targetPartition), null)
                    log("Running ${solution.displayName} ksud boot-patch (${ksud.sourceLabel})…")
                    val r = RootShell.runStreaming(cmd, onLine = { line ->
                        val clean = RootShell.sanitize(line).trimEnd()
                        if (clean.isNotBlank()) log(clean)
                    }, mountMaster = true)
                    if (r.code != 0 || r.output.contains("Patch Error", ignoreCase = true)) {
                        throw IllegalStateException("ksud boot-patch failed (exit ${r.code})")
                    }
                    val patched = outDir.listFiles()?.filter { it.isFile && it.name.endsWith(".img") }
                        ?.maxByOrNull { it.lastModified() }
                        ?: throw IllegalStateException("ksud did not write a patched image")
                    patched
                }

                RootPatchKind.MAGISK -> {
                    val apk = resolveMagiskApk(context, solution, channel, githubToken, work, log, onProgress)
                    prepareMagisk(apk, work)
                    val stock = stageStockImage(context, sourceImage, targetPartition, slot.suffix, File(work, "stock.img"), log)
                    progress(context, onProgress, context.getString(R.string.notification_patching, targetPartition), null)
                    log("Running Magisk boot_patch.sh…")
                    val cmd = "cd ${q(work.absolutePath)} && BOOTMODE=true MAGISKBIN=${q(work.absolutePath)} " +
                        "TMPDIR=${q(work.absolutePath)} /system/bin/sh ./boot_patch.sh ${q(stock.absolutePath)}"
                    val r = RootShell.runStreaming(cmd, onLine = { line ->
                        val clean = RootShell.sanitize(line).trimEnd()
                        if (clean.isNotBlank()) log(clean)
                    }, mountMaster = true)
                    val out = File(work, "new-boot.img")
                    if (r.code != 0 || !out.exists()) {
                        throw IllegalStateException("Magisk boot_patch.sh failed (exit ${r.code})")
                    }
                    out
                }

                RootPatchKind.APATCH -> {
                    val apk = resolveApatchApk(context, solution, channel, githubToken, work, log, onProgress)
                    prepareApatch(apk, work)
                    val stock = stageStockImage(context, sourceImage, targetPartition, slot.suffix, File(work, "stock.img"), log)
                    progress(context, onProgress, context.getString(R.string.notification_patching, targetPartition), null)
                    log("Running APatch boot_patch.sh…")
                    val cmd = "cd ${q(work.absolutePath)} && BOOTMODE=true ASH_STANDALONE=1 " +
                        "./busybox sh ./boot_patch.sh ${q(apatchSuperkey)} ${q(stock.absolutePath)}"
                    val r = RootShell.runStreaming(cmd, onLine = { line ->
                        val clean = RootShell.sanitize(line).trimEnd()
                        if (clean.isNotBlank()) log(clean)
                    }, mountMaster = true)
                    val out = File(work, "new-boot.img")
                    if (r.code != 0 || !out.exists()) {
                        throw IllegalStateException("APatch boot_patch.sh failed (exit ${r.code})")
                    }
                    out
                }
            }

            validateBootImage(patchImage)
            val targetLabel = if (sourceImage != null) "$targetPartition (user image)" else "$targetPartition${slot.suffix}"
            log("Patched ${patchImage.length()} byte $targetLabel image.")

            // Check working-folder free space before saving a copy / auto-backup.
            if (!workingFolder.isNullOrBlank()) {
                var needed = patchImage.length()
                if (flash && autoBackup) {
                    val dev = FlasherManager.findBlockDevice(context, targetPartition, slot.suffix)
                    if (dev != null) {
                        val size = RootShell.run("wc -c < ${q(dev)}", timeoutSeconds = 20).output
                            .let { Regex("\\d+").find(it)?.value?.toLongOrNull() ?: 0L }
                        if (size > 0L) needed += size
                    }
                }
                ensureFreeSpace(workingFolder, needed, log)
            }

            // Save a copy of the patched image in a method-named folder in the working folder.
            var savedPath: String? = null
            if (!workingFolder.isNullOrBlank()) {
                try {
                    val dir = File(workingFolder, solution.folderName)
                    if (dir.exists() || dir.mkdirs()) {
                        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                        val namePart = if (sourceImage != null) "${targetPartition}_user" else "${targetPartition}${slot.suffix}"
                        val copy = File(dir, "${solution.id}_${channel.id}_${namePart}_$stamp.img")
                        patchImage.copyTo(copy, overwrite = false)
                        savedPath = copy.absolutePath
                        log("Patched image saved to ${copy.absolutePath}")
                    }
                } catch (e: Throwable) {
                    log("Could not save patched image copy: ${e.message}")
                }
            }

            if (!flash) {
                val saved = savedPath ?: throw IllegalStateException("Failed to save patched image to the working folder")
                log("Patch only complete; image was not flashed.")
                return RootPatchOutcome(saved, null)
            }

            // 3. Backup and flash.
            if (autoBackup) {
                if (workingFolder.isNullOrBlank()) {
                    log("Working folder not set; skipping auto-backup.")
                } else {
                    log("Auto-backup before flash: $targetPartition")
                    FlasherManager.createBackup(
                        context, workingFolder, slot, setOf(targetPartition),
                        log = log,
                        onProgress = null
                    )
                }
            }
            progress(context, onProgress, context.getString(R.string.notification_flashing, targetPartition, 0), 0)
            val hash = FlasherManager.flashImageFile(
                context = context,
                image = patchImage,
                partition = targetPartition,
                slotSuffix = slot.suffix,
                log = log,
                onProgress = { done, total ->
                    val pct = if (total > 0) ((done * 100) / total).toInt().coerceIn(0, 99) else null
                    val text = context.getString(R.string.notification_flashing, targetPartition, pct ?: 0)
                    onProgress?.invoke(text, pct)
                }
            )
            log("Flash complete (SHA-256 $hash).")
            return RootPatchOutcome(savedPath, hash)
        } finally {
            try { work.deleteRecursively() } catch (_: Throwable) {}
        }
    }

    private fun progress(context: Context, cb: ((String, Int?) -> Unit)?, text: String, pct: Int?) {
        try { cb?.invoke(text, pct) } catch (_: Throwable) {}
    }

    private fun q(s: String): String = RootShell.shellQuote(s)

    private fun stageStockImage(
        context: Context,
        sourceImage: File?,
        partition: String,
        slotSuffix: String,
        dest: File,
        log: (String) -> Unit,
    ): File {
        if (sourceImage != null) {
            log("Using user-provided image ${sourceImage.name} (${sourceImage.length()} bytes) as $partition")
            if (!sourceImage.exists() || sourceImage.length() < 4096) throw IllegalStateException("Selected image is empty")
            val head = ByteArray(8)
            sourceImage.inputStream().use { it.read(head) }
            val magic = String(head, Charsets.US_ASCII)
            if (!magic.startsWith("ANDROID!") && !magic.startsWith("VNDRBOOT")) {
                throw IllegalStateException("Selected file is not a valid boot / vendor_boot image")
            }
            return sourceImage
        }
        dumpPartition(context, partition, slotSuffix, dest, log)
        return dest
    }

    private fun ensureFreeSpace(workingFolder: String, neededBytes: Long, log: (String) -> Unit) {
        if (neededBytes <= 0L) return
        try {
            val avail = StatFs(workingFolder).availableBytes
            val reserve = 16L * 1024 * 1024
            if (avail < neededBytes + reserve) {
                val needMiB = (neededBytes + 1024 * 1024 - 1) / (1024 * 1024)
                val availMiB = avail / (1024 * 1024)
                val msg = "Not enough free space in working folder: need ${needMiB} MiB, available ${availMiB} MiB"
                log(msg)
                throw IllegalStateException(msg)
            }
        } catch (e: IllegalStateException) {
            throw e
        } catch (_: Throwable) {
        }
    }

    private fun dumpPartition(
        context: Context,
        partition: String,
        slotSuffix: String,
        dest: File,
        log: (String) -> Unit,
    ) {
        val device = FlasherManager.findBlockDevice(context, partition, slotSuffix)
            ?: throw IllegalStateException("Partition $partition$slotSuffix not found")
        log("Reading $partition$slotSuffix from $device…")
        val proc = RootShell.openBinaryRead(device)
        val err = StringBuilder()
        val errThread = Thread {
            try {
                proc.errorStream.bufferedReader().use { br ->
                    var line: String?
                    while (br.readLine().also { line = it } != null) err.append(line).append('\n')
                }
            } catch (_: Throwable) {}
        }
        errThread.start()
        try {
            proc.inputStream.use { input ->
                FileOutputStream(dest).use { output -> input.copyTo(output, 1024 * 1024) }
            }
            val finished = proc.waitFor(240, TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                throw IllegalStateException("Timed out reading $device")
            }
            errThread.join(1500)
            if (proc.exitValue() != 0) {
                throw IllegalStateException("Failed reading $device (exit ${proc.exitValue()}): ${err.toString().trim()}")
            }
            if (!dest.exists() || dest.length() < 4096) {
                throw IllegalStateException("Dumped $partition image is empty")
            }
        } catch (e: Throwable) {
            try { proc.destroyForcibly() } catch (_: Throwable) {}
            try { dest.delete() } catch (_: Throwable) {}
            throw e
        }
    }

    private fun validateBootImage(file: File) {
        if (!file.exists() || file.length() < 4096) {
            throw IllegalStateException("Patched image is missing or too small")
        }
        val head = ByteArray(8)
        file.inputStream().use { input -> input.read(head) }
        val magic = String(head, Charsets.US_ASCII)
        if (!magic.startsWith("ANDROID!") && !magic.startsWith("VNDRBOOT")) {
            throw IllegalStateException("Patched output is not a valid boot/vendor_boot image (magic '$magic')")
        }
    }

    private fun validateElf(file: File, minSize: Long = 1024) {
        if (!file.exists() || file.length() < minSize) throw IOException("${file.name} is missing or too small")
        val head = ByteArray(4)
        file.inputStream().use { input -> input.read(head) }
        if (head[0] != 0x7f.toByte() || head[1] != 'E'.code.toByte() ||
            head[2] != 'L'.code.toByte() || head[3] != 'F'.code.toByte()
        ) {
            throw IOException("${file.name} is not a valid ELF binary")
        }
    }

    private fun chmodExec(file: File) {
        file.setReadable(true, false)
        file.setExecutable(true, false)
        file.setWritable(false, false)
    }

    // ---------- GitHub helpers ----------

    private fun open(url: String, token: String, accept: String = "application/vnd.github+json", ifNoneMatch: String? = null): HttpURLConnection {
        var current = URL(url)
        var redirects = 0
        while (true) {
            val conn = current.openConnection() as HttpURLConnection
            conn.connectTimeout = 20000
            conn.readTimeout = 90000
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("User-Agent", UA)
            conn.setRequestProperty("Accept", accept)
            if (!ifNoneMatch.isNullOrBlank()) conn.setRequestProperty("If-None-Match", ifNoneMatch)
            if (token.isNotBlank() && current.host.equals("api.github.com", ignoreCase = true)) {
                conn.setRequestProperty("Authorization", "Bearer ${token.trim()}")
            }
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_NOT_MODIFIED) return conn
            if (code in 300..399) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank() || ++redirects > 8) throw IOException("Too many redirects for $url")
                current = URL(current, loc)
                continue
            }
            if (code !in 200..299) {
                val err = try {
                    conn.errorStream?.bufferedReader()?.use { it.readText() }?.take(300).orEmpty()
                } catch (_: Throwable) { "" }
                conn.disconnect()
                throw IOException("HTTP $code for ${url.substringBefore('?')} ${err.trim()}")
            }
            return conn
        }
    }

    private fun httpGetString(url: String, token: String, useCache: Boolean = false, ttlMs: Long = 120_000L): String {
        val key = url + "|" + (if (token.isBlank()) "anon" else "auth")
        val cached = if (useCache) apiCache[key] else null
        val now = System.currentTimeMillis()
        if (useCache && cached != null && now - cached.time < ttlMs) return cached.body
        val conn = open(url, token, ifNoneMatch = if (useCache) cached?.etag else null)
        try {
            if (conn.responseCode == HttpURLConnection.HTTP_NOT_MODIFIED && cached != null) {
                apiCache[key] = cached.copy(time = now)
                return cached.body
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            if (useCache) {
                apiCache[key] = ApiCacheEntry(conn.getHeaderField("ETag"), body, now)
            }
            return body
        } finally {
            conn.disconnect()
        }
    }

    private fun downloadFile(
        context: Context,
        url: String,
        dest: File,
        token: String,
        label: String,
        log: (String) -> Unit,
        onProgress: ((String, Int?) -> Unit)?,
        accept: String = "application/octet-stream",
    ) {
        dest.parentFile?.mkdirs()
        val tmp = File(dest.parentFile, dest.name + ".part")
        if (tmp.exists()) tmp.delete()
        val conn = open(url, token, accept)
        try {
            val total = conn.contentLengthLong
            var done = 0L
            var lastLogged = -1
            conn.inputStream.use { input ->
                tmp.outputStream().use { output ->
                    val buf = ByteArray(256 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                        done += n
                        val pct = if (total > 0) ((done * 100) / total).toInt().coerceIn(0, 100) else null
                        val text = context.getString(R.string.notification_downloading, label, pct ?: 0)
                        progress(context, onProgress, text, pct)
                        if (pct != null && pct / 25 != lastLogged / 25) {
                            lastLogged = pct
                            log("  $label: $pct% (${done / 1024} KiB)")
                        }
                    }
                    output.flush()
                }
            }
            if (done == 0L) throw IOException("Downloaded empty file for $label")
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
            log("Downloaded $label (${dest.length() / 1024} KiB)")
        } catch (e: Throwable) {
            try { tmp.delete() } catch (_: Throwable) {}
            throw e
        } finally {
            conn.disconnect()
        }
    }

    private data class ReleaseAssetRef(val name: String, val url: String)

    private fun fetchRelease(repo: String, channel: RootChannel, token: String, log: (String) -> Unit, useCache: Boolean = false): ReleaseInfo {
        val json = httpGetString("$API/repos/$repo/releases?per_page=30", token, useCache = useCache)
        val arr = JSONArray(json)
        val releases = (0 until arr.length()).map { arr.getJSONObject(it) }.filter { !it.optBoolean("draft", false) }
        val chosen = when (channel) {
            RootChannel.RELEASE -> releases.firstOrNull { !it.optBoolean("prerelease", false) }
            RootChannel.BETA -> releases.firstOrNull { it.optBoolean("prerelease", false) }
            RootChannel.DEV_CI -> null
        } ?: throw IllegalStateException(
            when (channel) {
                RootChannel.RELEASE -> "No stable release found for $repo"
                RootChannel.BETA -> "No beta / pre-release found for $repo"
                RootChannel.DEV_CI -> "CI channel does not use releases"
            }
        )
        val assetsArr = chosen.optJSONArray("assets") ?: JSONArray()
        val assets = (0 until assetsArr.length()).map { i ->
            val a = assetsArr.getJSONObject(i)
            ReleaseAssetRef(a.optString("name"), a.optString("browser_download_url"))
        }
        val tag = chosen.optString("tag_name", "?")
        log("Using ${repo} release $tag")
        return ReleaseInfo(tag, chosen.optBoolean("prerelease", false), assets.map { ReleaseAsset(it.name, it.url) })
    }

    private fun findAsset(assets: List<ReleaseAsset>, predicate: (String) -> Boolean): ReleaseAsset? =
        assets.firstOrNull { predicate(it.name) }

    private fun findLkmAsset(assets: List<ReleaseAsset>, kmi: String): ReleaseAsset? {
        return findAsset(assets) { name ->
            name == "${kmi}_kernelsu.ko" ||
                name == "aarch64_${kmi}_kernelsu.ko" ||
                name == "lkm-aarch64-${kmi}_kernelsu.ko" ||
                name == "aarch64-${kmi}_kernelsu.ko" ||
                (name.endsWith("${kmi}_kernelsu.ko") && name.contains("aarch64") && !name.contains("x86"))
        }
    }

    private fun findKsuinitAsset(assets: List<ReleaseAsset>): ReleaseAsset? {
        return findAsset(assets) { name ->
            !name.endsWith(".sig") && (
                name == "ksuinit-aarch64" ||
                    name == "aarch64_ksuinit" ||
                    name == "ksuinit-aarch64-linux-android" ||
                    (name.contains("ksuinit") && name.contains("aarch64"))
                )
        }
    }

    private fun pickSolutionManagerAsset(solution: RootSolution, assets: List<ReleaseAsset>): ReleaseAsset? {
        return when (solution.kind) {
            RootPatchKind.MAGISK -> assets.firstOrNull { it.name.startsWith("Magisk-v") && it.name.endsWith(".apk") }
                ?: assets.firstOrNull { it.name == "app-release.apk" }
                ?: pickManagerApk(assets)
            RootPatchKind.APATCH, RootPatchKind.KSU -> pickManagerApk(assets)
        }
    }

    private fun pickManagerApk(assets: List<ReleaseAsset>): ReleaseAsset? {
        val apks = assets.filter { it.name.endsWith(".apk", ignoreCase = true) }
        val preferred = apks.filter {
            !it.name.contains("spoofed", ignoreCase = true) && !it.name.contains("debug", ignoreCase = true)
        }
        val pool = if (preferred.isNotEmpty()) preferred else apks
        return pool.firstOrNull { it.name.contains("arm64-v8a") }
            ?: pool.firstOrNull { !it.name.contains("x86") && !it.name.contains("armeabi-v7a") && !it.name.contains("riscv") }
            ?: pool.firstOrNull()
    }

    // ---------- CI artifacts ----------

    private fun listCiArtifacts(repo: String, branch: String, token: String, useCache: Boolean = false): List<CiArtifact> {
        val out = ArrayList<CiArtifact>()
        val seen = HashSet<Long>()
        for (page in 1..6) {
            val json = httpGetString("$API/repos/$repo/actions/artifacts?per_page=100&page=$page", token, useCache = useCache)
            val arr = JSONObject(json).optJSONArray("artifacts") ?: break
            if (arr.length() == 0) break
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (o.optBoolean("expired", false)) continue
                val wr = o.optJSONObject("workflow_run") ?: continue
                if (wr.optString("head_branch") != branch) continue
                val id = o.optLong("id")
                if (!seen.add(id)) continue
                out.add(
                    CiArtifact(
                        id = id,
                        name = o.optString("name"),
                        runId = wr.optLong("id"),
                        created = o.optString("created_at"),
                    )
                )
            }
            if (arr.length() < 100) break
        }
        return out.sortedByDescending { it.created }
    }

    private fun selectCiRun(artifacts: List<CiArtifact>, predicate: (List<CiArtifact>) -> Boolean): List<CiArtifact> {
        val grouped = LinkedHashMap<Long, MutableList<CiArtifact>>()
        for (a in artifacts) grouped.getOrPut(a.runId) { ArrayList() }.add(a)
        for ((_, group) in grouped) {
            if (predicate(group)) return group
        }
        return emptyList()
    }

    private fun sha256Short(text: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        return bytesToHex(md.digest(text.toByteArray(Charsets.UTF_8))).take(24)
    }

    private fun isValidElf(file: File, minSize: Long = 1024L): Boolean = try {
        validateElf(file, minSize); true
    } catch (_: Throwable) { false }

    private fun isValidApk(file: File): Boolean = try {
        validateApk(file); true
    } catch (_: Throwable) { false }

    private fun isValidZip(file: File): Boolean = try {
        file.length() > 64 && ZipFile(file).use { zf -> zf.entries().asSequence().any { !it.isDirectory } }
    } catch (_: Throwable) { false }

    private fun downloadCached(
        context: Context,
        url: String,
        fileName: String,
        token: String,
        label: String,
        log: (String) -> Unit,
        onProgress: ((String, Int?) -> Unit)?,
        validate: (File) -> Boolean,
        accept: String = "application/octet-stream",
    ): File {
        val cacheDir = File(context.cacheDir, "rootpatch_cache").apply { mkdirs() }
        val safeName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val dest = File(cacheDir, "${sha256Short(url)}_$safeName")
        if (dest.exists() && dest.length() > 0L) {
            if (validate(dest)) {
                log("Using cached $label")
                return dest
            }
            dest.delete()
        }
        val tmp = File(cacheDir, dest.name + ".dl")
        if (tmp.exists()) tmp.delete()
        downloadFile(context, url, tmp, token, label, log, onProgress, accept)
        try {
            if (!validate(tmp)) throw IOException("Downloaded $label failed validation")
        } catch (e: Throwable) {
            tmp.delete()
            throw e
        }
        if (dest.exists()) dest.delete()
        if (!tmp.renameTo(dest)) {
            tmp.copyTo(dest, overwrite = true)
            tmp.delete()
        }
        return dest
    }

    private fun downloadArtifactZip(
        context: Context,
        repo: String,
        artifact: CiArtifact,
        token: String,
        log: (String) -> Unit,
        onProgress: ((String, Int?) -> Unit)?,
    ): File {
        return downloadCached(
            context,
            "$API/repos/$repo/actions/artifacts/${artifact.id}/zip",
            "${artifact.name}.zip",
            token,
            artifact.name,
            log,
            onProgress,
            { isValidZip(it) },
            accept = "application/vnd.github+json",
        )
    }

    private fun extractZipEntry(zipFile: File, dest: File, predicate: (String, Long) -> Boolean): Boolean {
        ZipFile(zipFile).use { zf ->
            val entries = zf.entries().toList().filter { !it.isDirectory }
            val match = entries.filter { predicate(it.name, it.size) }.maxByOrNull { it.size } ?: return false
            dest.parentFile?.mkdirs()
            zf.getInputStream(match).use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }
            return true
        }
    }

    /** Queries GitHub live to describe the currently selected channel. No artifacts are bundled. */
    fun fetchChannelSummary(solution: RootSolution, channel: RootChannel, token: String, kmi: String, useCache: Boolean = true): String {
        if (channel == RootChannel.DEV_CI) {
            val artifacts = listCiArtifacts(solution.repo, solution.ciBranch, token, useCache = useCache)
            val managerNames = managerArtifactNames(solution)
            val grouped = LinkedHashMap<Long, MutableList<CiArtifact>>()
            for (a in artifacts) grouped.getOrPut(a.runId) { ArrayList() }.add(a)
            for ((runId, group) in grouped) {
                val names = group.map { it.name }
                val hasManager = names.any { it in managerNames || (solution.kind == RootPatchKind.APATCH && it.startsWith("APatch-Release")) }
                val hasKsud = solution.kind != RootPatchKind.KSU || names.any { isKsudArtifact(it) }
                if (hasManager && hasKsud) {
                    return "${solution.ciBranch} CI run $runId • ${group.size} artifacts"
                }
            }
            if (grouped.isNotEmpty()) {
                val (runId, group) = grouped.entries.first()
                return "${solution.ciBranch} CI run $runId • ${group.size} artifacts"
            }
            return "no CI artifacts found on ${solution.ciBranch}"
        }
        val rel = fetchRelease(solution.repo, channel, token, {}, useCache = useCache)
        val parts = ArrayList<String>()
        parts.add(rel.tag)
        val apk = pickSolutionManagerAsset(solution, rel.assets)
        if (apk != null) parts.add("APK: ${apk.name}")
        if (solution.kind == RootPatchKind.KSU) {
            val ksud = findAsset(rel.assets) { it == "ksud-aarch64-linux-android" }
            parts.add(if (ksud != null) "ksud" else "embedded ksud")
            if (kmi.isNotBlank()) {
                val lkm = findLkmAsset(rel.assets, kmi)
                if (lkm != null) parts.add(lkm.name) else parts.add("embedded LKM")
            }
        }
        return parts.joinToString(" • ")
    }

    // ---------- Manager APK download ----------

    fun downloadManagerApk(
        context: Context,
        solution: RootSolution,
        channel: RootChannel,
        token: String,
        log: (String) -> Unit,
        onProgress: ((String, Int?) -> Unit)? = null,
    ): File {
        if (channel == RootChannel.DEV_CI && token.isBlank()) {
            throw IllegalStateException("Dev / CI builds require a GitHub token.")
        }
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val dest = File(dir, "ripp-${solution.id}-${channel.id}-manager.apk")
        val tmp = File(dir, "ripp-${solution.id}-${channel.id}-manager.part")
        if (tmp.exists()) tmp.delete()
        try {
            if (channel == RootChannel.DEV_CI) {
                val artifacts = listCiArtifacts(solution.repo, solution.ciBranch, token)
                val candidates = managerArtifactNames(solution)
                val isManager = { n: String -> n in candidates || (solution.kind == RootPatchKind.APATCH && n.startsWith("APatch-Release")) }
                val group = selectCiRun(artifacts) { list ->
                    val names = list.map { it.name }
                    names.any(isManager) && (solution.kind != RootPatchKind.KSU || names.any { isKsudArtifact(it) })
                }.ifEmpty {
                    selectCiRun(artifacts) { list -> list.any { it.name in candidates || (solution.kind == RootPatchKind.APATCH && it.name.startsWith("APatch-Release")) } }
                }
                if (group.isEmpty()) throw IllegalStateException("No manager APK CI artifact found for ${solution.repo}@${solution.ciBranch}")
                val art = candidates.firstNotNullOfOrNull { name -> group.firstOrNull { it.name == name } }
                    ?: group.firstOrNull { solution.kind == RootPatchKind.APATCH && it.name.startsWith("APatch-Release") }
                    ?: throw IllegalStateException("No manager APK CI artifact found")
                log("Using ${solution.displayName} CI manager artifact ${art.name} (run ${art.runId})")
                val zip = downloadArtifactZip(context, solution.repo, art, token, log, onProgress)
                extractManagerApkFromZip(zip, tmp)
            } else {
                val rel = fetchRelease(solution.repo, channel, token, log)
                val asset = pickSolutionManagerAsset(solution, rel.assets)
                    ?: throw IllegalStateException("No manager APK asset found for ${solution.repo} ${rel.tag}")
                log("Using ${solution.displayName} manager APK ${asset.name} (${rel.tag})")
                val cached = downloadCached(
                    context, asset.url, asset.name, token, asset.name, log, onProgress,
                    { isValidApk(it) }
                )
                cached.copyTo(tmp, overwrite = true)
            }
            validateApk(tmp)
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
            log("Manager APK saved to ${dest.absolutePath}")
            return dest
        } catch (e: Throwable) {
            try { tmp.delete() } catch (_: Throwable) {}
            throw e
        }
    }

    private fun managerArtifactNames(solution: RootSolution): List<String> = when (solution.id) {
        "ksu_next" -> listOf("manager", "manager-spoofed")
        "ksu" -> listOf("manager")
        "bakasu" -> listOf("Manager-release", "Manager-debug")
        "finasu" -> listOf("manager")
        "sukisu_nova" -> listOf("Manager", "Manager-spoofed")
        "yukisu" -> listOf("Manager-arm64-v8a-v2", "Manager-arm64-v8a")
        "magisk" -> listOf("app-release.apk", "app-debug.apk")
        "apatch" -> listOf("APatch-Release")
        else -> emptyList()
    }

    private fun extractManagerApkFromZip(zip: File, dest: File) {
        ZipFile(zip).use { zf ->
            val apks = zf.entries().toList().filter { !it.isDirectory && it.name.endsWith(".apk", ignoreCase = true) }
            if (apks.isEmpty()) throw IllegalStateException("CI artifact did not contain a manager APK")
            val preferred = apks.filter { !it.name.contains("spoofed", ignoreCase = true) }
            val pool = if (preferred.isNotEmpty()) preferred else apks
            val chosen = pool.firstOrNull { it.name.contains("arm64-v8a", ignoreCase = true) && !it.name.contains("debug", ignoreCase = true) }
                ?: pool.firstOrNull { it.name == "app-release.apk" }
                ?: pool.firstOrNull { !it.name.contains("debug", ignoreCase = true) && !it.name.contains("x86") && !it.name.contains("armeabi-v7a") && !it.name.contains("riscv") }
                ?: pool.maxByOrNull { it.size }
                ?: throw IllegalStateException("CI artifact did not contain a manager APK")
            zf.getInputStream(chosen).use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }
        }
    }

    private fun validateApk(file: File) {
        if (!file.exists() || file.length() < 1024) throw IllegalStateException("Manager APK is empty")
        val head = ByteArray(4)
        file.inputStream().use { input -> input.read(head) }
        if (head[0] != 'P'.code.toByte() || head[1] != 'K'.code.toByte()) {
            throw IllegalStateException("Downloaded manager file is not an APK")
        }
    }

    // ---------- KSU family ----------

    private fun prepareKsu(
        context: Context,
        solution: RootSolution,
        channel: RootChannel,
        kmi: String,
        token: String,
        work: File,
        log: (String) -> Unit,
        onProgress: ((String, Int?) -> Unit)?,
    ): PreparedKsu {
        val downloads = File(work, "downloads").apply { mkdirs() }
        var ksud: File? = null
        var module: File? = null
        var ksuinit: File? = null
        var label = ""

        if (channel == RootChannel.DEV_CI) {
            if (token.isBlank()) throw IllegalStateException("Dev / CI builds require a GitHub token.")
            val artifacts = listCiArtifacts(solution.repo, solution.ciBranch, token)
            if (artifacts.isEmpty()) throw IllegalStateException("No CI artifacts found for ${solution.repo}@${solution.ciBranch}")
            val group = selectCiRun(artifacts) { list ->
                list.any { isKsudArtifact(it.name) }
            }
            if (group.isEmpty()) throw IllegalStateException("No aarch64 ksud artifact found for ${solution.repo}@${solution.ciBranch}")
            val ksudArt = group.first { isKsudArtifact(it.name) }
            log("Using CI run ${ksudArt.runId} on ${solution.ciBranch}")
            val zd = downloadArtifactZip(context, solution.repo, ksudArt, token, log, onProgress)
            val ksudFile = File(work, "ksud")
            if (!extractZipEntry(zd, ksudFile) { name, _ ->
                    name == "ksud" || name.endsWith("/ksud")
                }
            ) {
                throw IllegalStateException("ksud artifact did not contain a ksud binary")
            }
            validateElf(ksudFile)
            ksud = ksudFile
            label = "${solution.ciBranch} CI run ${ksudArt.runId}"

            val lkmArt = group.firstOrNull { isLkmArtifact(it.name, kmi) }
            if (lkmArt != null) {
                val zl = downloadArtifactZip(context, solution.repo, lkmArt, token, log, onProgress)
                val mod = File(work, "module.ko")
                if (extractZipEntry(zl, mod) { name, _ -> name.endsWith("_kernelsu.ko") }) {
                    validateElf(mod, 4096)
                    module = mod
                } else {
                    log("LKM artifact did not contain a kernel module; using embedded module if available")
                }
            } else {
                log("No matching KMI ($kmi) LKM artifact in CI run; relying on embedded module")
            }
            val initArt = group.firstOrNull { isKsuinitArtifact(it.name) }
            if (initArt != null) {
                val zi = downloadArtifactZip(context, solution.repo, initArt, token, log, onProgress)
                val init = File(work, "ksuinit")
                if (extractZipEntry(zi, init) { name, _ -> name == "ksuinit" || name.endsWith("/ksuinit") }) {
                    validateElf(init)
                    ksuinit = init
                }
            }
        } else {
            val rel = fetchRelease(solution.repo, channel, token, log)
            label = rel.tag
            val ksudAsset = findAsset(rel.assets) { it == "ksud-aarch64-linux-android" }
            if (ksudAsset != null) {
                val cached = downloadCached(
                    context, ksudAsset.url, "ksud", token, ksudAsset.name, log, onProgress,
                    { isValidElf(it) }
                )
                val f = File(work, "ksud")
                cached.copyTo(f, overwrite = true)
                validateElf(f)
                ksud = f
                val lkmAsset = findLkmAsset(rel.assets, kmi)
                if (lkmAsset != null) {
                    val cachedLkm = downloadCached(
                        context, lkmAsset.url, "module.ko", token, lkmAsset.name, log, onProgress,
                        { isValidElf(it, 4096) }
                    )
                    val m = File(work, "module.ko")
                    cachedLkm.copyTo(m, overwrite = true)
                    validateElf(m, 4096)
                    module = m
                } else {
                    log("No standalone KMI ($kmi) module asset; relying on embedded module")
                }
                val initAsset = findKsuinitAsset(rel.assets)
                if (initAsset != null) {
                    val cachedInit = downloadCached(
                        context, initAsset.url, "ksuinit", token, initAsset.name, log, onProgress,
                        { isValidElf(it) }
                    )
                    val i = File(work, "ksuinit")
                    cachedInit.copyTo(i, overwrite = true)
                    validateElf(i)
                    ksuinit = i
                } else {
                    log("No standalone ksuinit asset; relying on embedded ksuinit")
                }
            } else {
                // Some forks (BakaSU, FinaSU) ship ksud only inside the manager APK.
                val apkAsset = pickManagerApk(rel.assets)
                    ?: throw IllegalStateException("No ksud or manager APK asset found for ${solution.repo} ${rel.tag}")
                val cachedApk = downloadCached(
                    context, apkAsset.url, apkAsset.name, token, apkAsset.name, log, onProgress,
                    { isValidApk(it) }
                )
                val apk = File(downloads, "manager.apk")
                cachedApk.copyTo(apk, overwrite = true)
                val ksudFile = File(work, "ksud")
                extractLargestArm64Lib(apk, ksudFile)
                validateElf(ksudFile, 1024 * 1024)
                ksud = ksudFile
                log("Extracted ksud from ${apkAsset.name}")
                val lkmAsset = findLkmAsset(rel.assets, kmi)
                if (lkmAsset != null) {
                    val cachedLkm = downloadCached(
                        context, lkmAsset.url, "module.ko", token, lkmAsset.name, log, onProgress,
                        { isValidElf(it, 4096) }
                    )
                    val m = File(work, "module.ko")
                    cachedLkm.copyTo(m, overwrite = true)
                    validateElf(m, 4096)
                    module = m
                } else {
                    log("No standalone KMI ($kmi) module asset; relying on embedded module")
                }
                val initAsset = findKsuinitAsset(rel.assets)
                if (initAsset != null) {
                    val cachedInit = downloadCached(
                        context, initAsset.url, "ksuinit", token, initAsset.name, log, onProgress,
                        { isValidElf(it) }
                    )
                    val i = File(work, "ksuinit")
                    cachedInit.copyTo(i, overwrite = true)
                    validateElf(i)
                    ksuinit = i
                }
            }
        }
        val ksudFile: File = ksud
        chmodExec(ksudFile)
        module?.let { chmodExec(it) }
        ksuinit?.let { chmodExec(it) }
        log("KernelSU patch tool ready: ${ksudFile.length()} bytes, module=${module?.name ?: "embedded"}, ksuinit=${ksuinit?.name ?: "embedded"}")
        return PreparedKsu(ksudFile, module, ksuinit, label)
    }

    internal fun isKsudArtifact(name: String): Boolean {
        if (!name.contains("ksud", ignoreCase = true) || !name.contains("aarch64", ignoreCase = true)) return false
        if (name.contains("x86", ignoreCase = true) || name.contains("riscv", ignoreCase = true) ||
            name.contains("apple", ignoreCase = true) || name.contains("darwin", ignoreCase = true) ||
            name.contains("windows", ignoreCase = true) || name.contains("musl", ignoreCase = true)
        ) return false
        return name.contains("android", ignoreCase = true) || name == "ksud-aarch64"
    }

    private fun isLkmArtifact(name: String, kmi: String): Boolean {
        if (!name.contains(kmi)) return false
        if (!name.contains("lkm", ignoreCase = true)) return false
        if (name.contains("susfs", ignoreCase = true)) return false
        if (name.contains("x86") || name.contains("armv7") || name.contains("riscv") || name.contains("apple") || name.contains("windows")) return false
        return true
    }

    private fun isKsuinitArtifact(name: String): Boolean =
        name.contains("ksuinit", ignoreCase = true) &&
            (name.contains("aarch64", ignoreCase = true) || name == "ksuinit")

    private fun extractLargestArm64Lib(apk: File, dest: File) {
        ZipFile(apk).use { zf ->
            val candidates = zf.entries().toList()
                .filter { !it.isDirectory && it.name.startsWith("lib/arm64-v8a/") && it.name.endsWith(".so") }
                .sortedByDescending { it.size }
            val entry = candidates.firstOrNull { it.size > 1024 * 1024 }
                ?: throw IllegalStateException("APK does not contain an arm64 ksud library")
            dest.parentFile?.mkdirs()
            zf.getInputStream(entry).use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }
        }
    }

    // ---------- Magisk ----------

    private fun resolveMagiskApk(
        context: Context,
        solution: RootSolution,
        channel: RootChannel,
        token: String,
        work: File,
        log: (String) -> Unit,
        onProgress: ((String, Int?) -> Unit)?,
    ): File {
        val downloads = File(work, "downloads").apply { mkdirs() }
        val apk = File(work, "manager.apk")
        if (channel == RootChannel.DEV_CI) {
            val artifacts = listCiArtifacts(solution.repo, solution.ciBranch, token)
            val group = selectCiRun(artifacts) { list ->
                list.any { it.name == "app-release.apk" || it.name == "app-debug.apk" }
            }
            val art = group.firstOrNull { it.name == "app-release.apk" }
                ?: group.firstOrNull { it.name == "app-debug.apk" }
                ?: throw IllegalStateException("No Magisk CI APK artifact found on ${solution.ciBranch}")
            log("Using Magisk CI run ${art.runId} on ${solution.ciBranch}")
            val zip = downloadArtifactZip(context, solution.repo, art, token, log, onProgress)
            if (!extractZipEntry(zip, apk) { name, _ -> name.endsWith(".apk", ignoreCase = true) }) {
                throw IllegalStateException("Magisk CI artifact did not contain an APK")
            }
        } else {
            val rel = fetchRelease(solution.repo, channel, token, log)
            val asset = rel.assets.firstOrNull { it.name.startsWith("Magisk-v") && it.name.endsWith(".apk") }
                ?: rel.assets.firstOrNull { it.name == "app-release.apk" }
                ?: pickManagerApk(rel.assets)
                ?: throw IllegalStateException("No Magisk APK asset found in ${rel.tag}")
            val cached = downloadCached(
                context, asset.url, asset.name, token, asset.name, log, onProgress,
                { isValidApk(it) }
            )
            cached.copyTo(apk, overwrite = true)
        }
        if (!apk.exists() || apk.length() < 1024) throw IllegalStateException("Magisk APK is empty")
        return apk
    }

    private fun prepareMagisk(apk: File, work: File) {
        val files = listOf(
            "assets/boot_patch.sh" to "boot_patch.sh",
            "assets/util_functions.sh" to "util_functions.sh",
            "lib/arm64-v8a/libmagiskboot.so" to "magiskboot",
            "lib/arm64-v8a/libmagisk.so" to "magisk",
            "lib/arm64-v8a/libmagiskinit.so" to "magiskinit",
            "lib/arm64-v8a/libinit-ld.so" to "init-ld",
        )
        ZipFile(apk).use { zf ->
            for ((entryName, outName) in files) {
                val e = zf.getEntry(entryName)
                    ?: throw IllegalStateException("Magisk APK is missing $entryName")
                val dst = File(work, outName)
                zf.getInputStream(e).use { input ->
                    dst.outputStream().use { output -> input.copyTo(output) }
                }
                if (outName.endsWith(".sh")) {
                    dst.setReadable(true, false)
                } else {
                    chmodExec(dst)
                }
            }
        }
        validateElf(File(work, "magiskboot"))
        validateElf(File(work, "magisk"))
        validateElf(File(work, "magiskinit"))
    }

    // ---------- APatch ----------

    private fun resolveApatchApk(
        context: Context,
        solution: RootSolution,
        channel: RootChannel,
        token: String,
        work: File,
        log: (String) -> Unit,
        onProgress: ((String, Int?) -> Unit)?,
    ): File {
        val downloads = File(work, "downloads").apply { mkdirs() }
        val apk = File(work, "manager.apk")
        if (channel == RootChannel.DEV_CI) {
            val artifacts = listCiArtifacts(solution.repo, solution.ciBranch, token)
            val group = selectCiRun(artifacts) { list ->
                list.any { it.name.startsWith("APatch-Release") || (it.name.contains("APatch") && it.name.contains("Release")) }
            }
            val art = group.firstOrNull { it.name.startsWith("APatch-Release") }
                ?: group.firstOrNull { it.name.contains("APatch") && it.name.contains("Release") }
                ?: throw IllegalStateException("No APatch CI APK artifact found on ${solution.ciBranch}")
            log("Using APatch CI run ${art.runId} on ${solution.ciBranch}")
            val zip = downloadArtifactZip(context, solution.repo, art, token, log, onProgress)
            if (!extractZipEntry(zip, apk) { name, _ -> name.endsWith(".apk", ignoreCase = true) }) {
                throw IllegalStateException("APatch CI artifact did not contain an APK")
            }
        } else {
            val rel = fetchRelease(solution.repo, channel, token, log)
            val asset = pickManagerApk(rel.assets)
                ?: throw IllegalStateException("No APatch APK asset found in ${rel.tag}")
            val cached = downloadCached(
                context, asset.url, asset.name, token, asset.name, log, onProgress,
                { isValidApk(it) }
            )
            cached.copyTo(apk, overwrite = true)
        }
        if (!apk.exists() || apk.length() < 1024) throw IllegalStateException("APatch APK is empty")
        return apk
    }

    private fun prepareApatch(apk: File, work: File) {
        val files = listOf(
            "assets/boot_patch.sh" to "boot_patch.sh",
            "assets/util_functions.sh" to "util_functions.sh",
            "assets/kpimg" to "kpimg",
            "lib/arm64-v8a/libkptools.so" to "kptools",
            "lib/arm64-v8a/libbusybox.so" to "busybox",
        )
        ZipFile(apk).use { zf ->
            for ((entryName, outName) in files) {
                val e = zf.getEntry(entryName)
                    ?: throw IllegalStateException("APatch APK is missing $entryName")
                val dst = File(work, outName)
                zf.getInputStream(e).use { input ->
                    dst.outputStream().use { output -> input.copyTo(output) }
                }
                if (outName.endsWith(".sh")) {
                    dst.setReadable(true, false)
                } else {
                    chmodExec(dst)
                }
            }
        }
        validateElf(File(work, "kptools"))
        validateElf(File(work, "busybox"))
    }
}
