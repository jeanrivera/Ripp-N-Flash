package com.otaripper.android

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File
import java.util.IdentityHashMap
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

data class PartitionItem(val name: String, val size: String, val type: String, val bytes: Long)

fun formatBytes(bytes: Long): String {
    if (bytes < 0) return "Unknown"
    if (bytes < 1024) return "$bytes B"
    val units = arrayOf("KiB", "MiB", "GiB", "TiB", "PiB")
    var value = bytes.toDouble()
    var idx = -1
    while (value >= 1024.0 && idx < units.size - 1) {
        value /= 1024.0
        idx++
    }
    return String.format(Locale.US, "%.2f %s", value, units[idx])
}

private fun parseHumanBytes(text: String): Long {
    val t = text.trim()
    val m = Regex("^([0-9]+(?:\\.[0-9]+)?)\\s*([KMGTPE]?i?B|B)?$", RegexOption.IGNORE_CASE).find(t) ?: return 0L
    val value = m.groupValues[1].toDoubleOrNull() ?: return 0L
    val unit = m.groupValues[2].uppercase(Locale.US)
    val mult = when (unit) {
        "", "B" -> 1.0
        "KB" -> 1000.0
        "KIB" -> 1024.0
        "MB" -> 1000.0 * 1000.0
        "MIB" -> 1024.0 * 1024.0
        "GB" -> 1000.0 * 1000.0 * 1000.0
        "GIB" -> 1024.0 * 1024.0 * 1024.0
        "TB" -> 1e12
        "TIB" -> 1024.0 * 1024.0 * 1024.0 * 1024.0
        else -> 1.0
    }
    return (value * mult).toLong()
}

private fun rebootDestRes(dest: String): Int = when (dest) {
    "system" -> R.string.reboot_system
    "recovery" -> R.string.reboot_recovery
    "bootloader" -> R.string.reboot_bootloader
    "download" -> R.string.reboot_download
    "edl" -> R.string.reboot_edl
    else -> R.string.reboot_system
}

private fun dirSizeBytes(dir: File): Long {
    return try {
        dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    } catch (_: Throwable) {
        0L
    }
}

class AppViewModel(private val app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("otaripper_prefs", Context.MODE_PRIVATE)
    private val mainHandler = Handler(Looper.getMainLooper())

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else mainHandler.post(block)
    }

    private val _otaripperLog = mutableStateListOf<String>()
    val otaripperLog: List<String> get() = _otaripperLog
    private val _arbLog = mutableStateListOf<String>()
    val arbLog: List<String> get() = _arbLog
    private val _flasherLog = mutableStateListOf<String>()
    val flasherLog: List<String> get() = _flasherLog

    private val logFlushLock = Any()
    private val pendingLogs = IdentityHashMap<MutableList<String>, MutableList<String>>()
    private var logFlushScheduled = false
    private val logFlushRunnable = Runnable {
        var batch: Map<MutableList<String>, List<String>>? = null
        synchronized(logFlushLock) {
            logFlushScheduled = false
            if (pendingLogs.isNotEmpty()) {
                val copy = IdentityHashMap<MutableList<String>, List<String>>()
                for ((k, v) in pendingLogs) if (v.isNotEmpty()) copy[k] = v.toList()
                pendingLogs.clear()
                batch = copy
            }
        }
        batch?.forEach { (list, lines) ->
            for (line in lines) {
                list.add(line)
                while (list.size > 600) list.removeAt(0)
            }
        }
    }

    private fun appendLog(list: MutableList<String>, line: String) {
        val clean = RootShell.sanitize(line).trimEnd()
        if (clean.isEmpty()) return
        synchronized(logFlushLock) {
            pendingLogs.getOrPut(list) { ArrayList() }.add(clean)
            if (!logFlushScheduled) {
                logFlushScheduled = true
                mainHandler.postDelayed(logFlushRunnable, 160L)
            }
        }
    }

    private fun clearLog(list: MutableList<String>) {
        synchronized(logFlushLock) { pendingLogs.remove(list) }
        list.clear()
    }

    // ---------- Shared state ----------
    var workingFolder by mutableStateOf(prefs.getString("working_folder", "").orEmpty())
        private set
    var allFilesAccess by mutableStateOf(FileUtil.hasAllFilesAccess())
        private set
    var uiMessage by mutableStateOf<String?>(null)
    var themeMode by mutableStateOf(prefs.getString("theme_mode", "system") ?: "system")
        private set
    var fontMode by mutableStateOf(prefs.getString("font_mode", "jetbrains_mono") ?: "jetbrains_mono")
        private set
    var languageMode by mutableStateOf(prefs.getString("language_mode", "system") ?: "system")
        private set
    var freeSpaceBytes by mutableStateOf(0L)
        private set
    var freeSpacePath by mutableStateOf("")
        private set

    fun clearMessage() { uiMessage = null }
    fun showMessage(msg: String) { uiMessage = msg }
    fun selectThemeMode(mode: String) {
        themeMode = mode
        prefs.edit().putString("theme_mode", mode).apply()
    }
    fun selectFontMode(mode: String) {
        fontMode = mode
        prefs.edit().putString("font_mode", mode).apply()
    }
    fun selectLanguage(mode: String) {
        languageMode = mode
        prefs.edit().putString("language_mode", mode).apply()
    }

    private fun s(id: Int, vararg args: Any): String =
        LocaleHelper.wrap(app).getString(id, *args)

    fun refreshPermissions() {
        allFilesAccess = FileUtil.hasAllFilesAccess()
        refreshFreeSpace()
    }

    fun refreshFreeSpace() {
        val path = when {
            workingFolder.isNotBlank() && File(workingFolder).exists() -> workingFolder
            else -> try { android.os.Environment.getExternalStorageDirectory().absolutePath } catch (_: Throwable) { "/data" }
        }
        try {
            val stat = StatFs(path)
            freeSpaceBytes = stat.availableBytes
            freeSpacePath = path
        } catch (_: Throwable) {
            try {
                val stat = StatFs("/data")
                freeSpaceBytes = stat.availableBytes
                freeSpacePath = "/data"
            } catch (_: Throwable) {
                freeSpaceBytes = 0L
                freeSpacePath = path
            }
        }
    }

    fun applyWorkingFolder(path: String) {
        workingFolder = path
        prefs.edit().putString("working_folder", path).apply()
        appendLog(_otaripperLog, "Working folder set: $path")
        refreshFreeSpace()
        if (rootStatus == RootStatus.GRANTED) loadBackupsOnly()
    }

    // ---------- Root state ----------
    var rootStatus by mutableStateOf(RootStatus.CHECKING)
        private set
    var flasherRefreshing by mutableStateOf(false)
        private set
    var flasherRunning by mutableStateOf(false)
        private set

    init {
        refreshFreeSpace()
        refreshRoot()
    }

    fun refreshRoot() {
        if (rootStatus == RootStatus.CHECKING && rootCheckInFlight) return
        rootCheckInFlight = true
        rootStatus = RootStatus.CHECKING
        if (RootShell.preferredSu == null) {
            RootShell.preferredSu = prefs.getString("su_binary", null)
        }
        viewModelScope.launch(Dispatchers.IO) {
            val status = RootShell.checkRoot()
            onMain {
                rootStatus = status
                rootCheckInFlight = false
                if (status == RootStatus.GRANTED) {
                    RootShell.preferredSu?.let { prefs.edit().putString("su_binary", it).apply() }
                    appendLog(_flasherLog, "Root access granted.")
                    loadFlasherData()
                } else {
                    val reason = RootShell.lastError
                    appendLog(_flasherLog, "Root access not available. Kernel Flasher is locked." + if (reason.isNotBlank()) " ($reason)" else "")
                }
            }
        }
    }
    private var rootCheckInFlight = false

    // ---------- Extractor state ----------
    var inputMode by mutableStateOf("local") // local | url
        private set
    var localInputPath by mutableStateOf<String?>(null)
        private set
    var localInputDisplay by mutableStateOf("")
        private set
    var inputUrl by mutableStateOf("")
        private set
    var partitionsText by mutableStateOf("")
        private set
    var listedPartitions by mutableStateOf<List<PartitionItem>>(emptyList())
        private set
    var selectedListedPartitions by mutableStateOf<Set<String>>(emptySet())
        private set
    var threadsText by mutableStateOf("0")
        private set
    var strictMode by mutableStateOf(false)
        private set
    var noVerify by mutableStateOf(false)
        private set
    var printHash by mutableStateOf(false)
        private set
    var sanityCheck by mutableStateOf(false)
        private set
    var showStats by mutableStateOf(false)
        private set
    var otaripperRunning by mutableStateOf(false)
        private set
    private var extractProcess: Process? = null

    fun updateInputMode(mode: String) {
        if (mode != inputMode) {
            listedPartitions = emptyList()
            selectedListedPartitions = emptySet()
        }
        inputMode = mode
    }
    fun updateInputUrl(url: String) { inputUrl = url }
    fun setThreads(v: String) { threadsText = v }
    fun setStrict(v: Boolean) { strictMode = v; if (v) noVerify = false }
    fun updateNoVerify(v: Boolean) { noVerify = v; if (v) strictMode = false }
    fun updatePrintHash(v: Boolean) { printHash = v }
    fun setSanity(v: Boolean) { sanityCheck = v }
    fun updateShowStats(v: Boolean) { showStats = v }
    fun updatePartitionsText(v: String) { partitionsText = v }
    fun toggleListedPartition(name: String) {
        selectedListedPartitions = if (name in selectedListedPartitions) selectedListedPartitions - name else selectedListedPartitions + name
    }
    fun clearListedSelection() { selectedListedPartitions = emptySet() }
    fun selectAllListed() { selectedListedPartitions = listedPartitions.map { it.name }.toSet() }
    fun clearOtaripperLog() { clearLog(_otaripperLog) }

    fun pickLocalInputUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val file = FileUtil.resolveUriToFile(app, uri, File(app.cacheDir, "incoming"))
                onMain {
                    localInputPath = file.absolutePath
                    localInputDisplay = file.absolutePath
                    inputMode = "local"
                    listedPartitions = emptyList()
                    selectedListedPartitions = emptySet()
                    appendLog(_otaripperLog, "Input selected: ${file.absolutePath}")
                    listPartitions()
                }
            } catch (e: Throwable) {
                onMain { uiMessage = s(R.string.msg_failed_open_file, e.message ?: "") }
            }
        }
    }

    private fun currentInput(): String? {
        return if (inputMode == "url") inputUrl.trim().ifEmpty { null } else localInputPath
    }

    private var jobActive = false
    private var jobStartedAt = 0L
    @Volatile
    private var pendingStopRunnable: Runnable? = null

    private fun beginJob(title: String, cancel: (() -> Unit)? = null) {
        pendingStopRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingStopRunnable = null
        jobActive = true
        jobStartedAt = SystemClock.elapsedRealtime()
        JobCancelReceiver.handler = cancel
        JobForegroundService.start(app, title)
        try {
            val pm = app.getSystemService(Context.POWER_SERVICE) as PowerManager
            jobWakeLock?.let { if (it.isHeld) it.release() }
            jobWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "OtaRipper:job").also {
                it.setReferenceCounted(false)
                it.acquire(6 * 60 * 60 * 1000L)
            }
        } catch (_: Throwable) {
        }
    }
    private var jobWakeLock: PowerManager.WakeLock? = null

    private fun endJob() {
        jobActive = false
        JobCancelReceiver.handler = null
        try { jobWakeLock?.let { if (it.isHeld) it.release() } } catch (_: Throwable) {}
        jobWakeLock = null
        // Give the foreground service a moment to actually call startForeground
        // even when a tiny job finishes in milliseconds.
        val elapsed = SystemClock.elapsedRealtime() - jobStartedAt
        val delay = if (elapsed < 1800L) 1800L - elapsed + 100L else 0L
        if (delay > 0L) {
            val stopRunnable = Runnable {
                pendingStopRunnable = null
                if (!jobActive) JobForegroundService.stop(app)
            }
            pendingStopRunnable = stopRunnable
            mainHandler.postDelayed(stopRunnable, delay)
        } else {
            pendingStopRunnable = null
            JobForegroundService.stop(app)
        }
    }

    fun listPartitions() {
        if (otaripperRunning) return
        val input = currentInput() ?: run { uiMessage = s(R.string.msg_select_ota); return }
        val cwd = workingFolder.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.isDirectory }
            ?: app.filesDir
        otaripperRunning = true
        extractProcess = null
        listedPartitions = emptyList()
        selectedListedPartitions = emptySet()
        appendLog(_otaripperLog, "── Listing partitions: $input")
        beginJob("Listing partitions") { cancelOtaripper() }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val found = LinkedHashMap<String, PartitionItem>()
                val nameRe = Regex("^[A-Za-z0-9_.-]+$")
                val code = OtaripperRunner.run(
                    context = app,
                    args = listOf("--list", input),
                    workingDir = cwd,
                    onLine = { line ->
                        appendLog(_otaripperLog, line)
                        val clean = RootShell.sanitize(line).trim()
                        if (clean.isNotEmpty()) {
                            val tokens = clean.split(Regex("\\s+"))
                            if (tokens.size >= 3 && (tokens.last() == "Full" || tokens.last() == "Incremental")) {
                                val name = tokens.first()
                                if (nameRe.matches(name)) {
                                    val size = tokens.subList(1, tokens.size - 1).joinToString(" ")
                                    found[name] = PartitionItem(name, size, tokens.last(), parseHumanBytes(size))
                                }
                            }
                        }
                    },
                    registerProcess = { extractProcess = it }
                )
                appendLog(_otaripperLog, "[exit code $code]")
                onMain {
                    listedPartitions = found.values.toList()
                    selectedListedPartitions = found.keys.toSet()
                    otaripperRunning = false
                    if (found.isNotEmpty()) {
                        appendLog(_otaripperLog, "Loaded ${found.size} partition(s); all selected by default.")
                    }
                    refreshFreeSpace()
                }
            } catch (e: Throwable) {
                appendLog(_otaripperLog, "ERROR: ${e.message}")
                onMain { otaripperRunning = false }
            } finally {
                extractProcess = null
                endJob()
            }
        }
    }

    fun extract() {
        if (otaripperRunning) return
        if (workingFolder.isBlank()) { uiMessage = s(R.string.msg_select_folder_first); return }
        val wd = File(workingFolder)
        if (!wd.exists() || !wd.isDirectory) { uiMessage = s(R.string.msg_folder_missing, workingFolder); return }
        val input = currentInput() ?: run { uiMessage = s(R.string.msg_select_ota); return }
        val threads = threadsText.trim().toIntOrNull() ?: 0
        if (threadsText.isNotBlank() && (threads < 0 || threads > 256)) {
            uiMessage = s(R.string.msg_threads_invalid); return
        }
        val args = ArrayList<String>()
        args.add(input)
        args.add("-o"); args.add(workingFolder)
        args.add("-n")
        val manual = partitionsText.trim()
        if (manual.isEmpty() && listedPartitions.isNotEmpty() && selectedListedPartitions.isEmpty()) {
            otaripperRunning = false
            uiMessage = s(R.string.msg_select_at_least_one)
            return
        }
        val parts = manual.takeIf { it.isNotEmpty() }
            ?: selectedListedPartitions.takeIf { it.isNotEmpty() }?.joinToString(",")
        if (manual.isEmpty() && listedPartitions.isNotEmpty()) {
            val needed = listedPartitions.filter { it.name in selectedListedPartitions }.sumOf { it.bytes }
            refreshFreeSpace()
            if (needed > 0L && freeSpaceBytes > 0L && needed > freeSpaceBytes) {
                otaripperRunning = false
                uiMessage = s(R.string.msg_not_enough_space, workingFolder, formatBytes(needed), formatBytes(freeSpaceBytes))
                return
            }
        }
        if (parts != null) { args.add("-p"); args.add(parts) }
        if (threads > 0) { args.add("-t"); args.add(threads.toString()) }
        if (strictMode) args.add("--strict")
        if (noVerify) args.add("--no-verify")
        if (printHash) args.add("--print-hash")
        if (sanityCheck) args.add("--sanity")
        if (showStats) args.add("--stats")
        val existingExtractDirs = wd.listFiles { f -> f.isDirectory && f.name.startsWith("extracted_") }
            ?.map { it.name }?.toSet() ?: emptySet()
        val expectedBytes = when {
            manual.isNotEmpty() -> manual.split(',').sumOf { name ->
                listedPartitions.firstOrNull { it.name == name.trim() }?.bytes ?: 0L
            }
            listedPartitions.isNotEmpty() -> listedPartitions
                .filter { it.name in selectedListedPartitions }.sumOf { it.bytes }
            else -> 0L
        }
        otaripperRunning = true
        extractProcess = null
        appendLog(_otaripperLog, "── Starting extraction")
        appendLog(_otaripperLog, "> otaripper ${args.joinToString(" ")}")
        beginJob("Extracting partitions") { cancelOtaripper() }
        val progressRunning = AtomicBoolean(true)
        val progressThread = Thread {
            var lastText = ""
            while (progressRunning.get()) {
                try {
                    val dirs = wd.listFiles { f -> f.isDirectory && f.name.startsWith("extracted_") }
                        ?.toList().orEmpty()
                    val target = dirs.filter { it.name !in existingExtractDirs }.maxByOrNull { it.lastModified() }
                        ?: dirs.maxByOrNull { it.lastModified() }
                    val done = if (target != null) dirSizeBytes(target) else 0L
                    val pct = if (expectedBytes > 0L) {
                        ((done * 100L) / expectedBytes).coerceIn(0L, 99L).toInt()
                    } else null
                    val text = if (expectedBytes > 0L) {
                        s(R.string.notification_extracting_progress, formatBytes(done), formatBytes(expectedBytes), pct ?: 0)
                    } else {
                        s(R.string.notification_extracting_size, formatBytes(done))
                    }
                    if (text != lastText) {
                        lastText = text
                        JobForegroundService.update(app, s(R.string.notification_extracting), text, pct)
                    }
                    Thread.sleep(1500)
                } catch (_: InterruptedException) {
                    break
                } catch (_: Throwable) {
                    try { Thread.sleep(500) } catch (_: InterruptedException) { break }
                }
            }
        }.also { it.start() }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val code = OtaripperRunner.run(
                    context = app,
                    args = args,
                    workingDir = wd,
                    onLine = { line -> appendLog(_otaripperLog, line) },
                    registerProcess = { extractProcess = it }
                )
                appendLog(_otaripperLog, "[exit code $code]")
                onMain {
                    otaripperRunning = false
                    refreshFreeSpace()
                    if (code == 0) {
                        uiMessage = s(R.string.msg_extraction_ok)
                        JobForegroundService.notifyExtractionSuccess(
                            app,
                            s(R.string.notification_extraction_success_title),
                            s(R.string.notification_extraction_success_text)
                        )
                    } else {
                        uiMessage = s(R.string.msg_extraction_failed, code)
                    }
                }
            } catch (e: Throwable) {
                appendLog(_otaripperLog, "ERROR: ${e.message}")
                onMain { otaripperRunning = false; uiMessage = s(R.string.msg_extraction_error, e.message ?: "") }
            } finally {
                progressRunning.set(false)
                progressThread.interrupt()
                try { progressThread.join(1000) } catch (_: InterruptedException) {}
                extractProcess = null
                endJob()
            }
        }
    }

    fun cancelOtaripper() {
        val p = extractProcess
        if (p != null) {
            appendLog(_otaripperLog, "Cancelling…")
            try { p.destroy() } catch (_: Throwable) {}
        }
    }

    fun cleanExtracted() {
        if (otaripperRunning) return
        if (workingFolder.isBlank()) { uiMessage = s(R.string.msg_select_folder_first); return }
        val wd = File(workingFolder)
        if (!wd.exists() || !wd.isDirectory) { uiMessage = s(R.string.msg_folder_missing_simple); return }
        otaripperRunning = true
        appendLog(_otaripperLog, "── Cleaning extracted_* folders in $workingFolder")
        beginJob("Cleaning extracted folders")
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val code = OtaripperRunner.run(
                    context = app,
                    args = listOf("clean", "-o", workingFolder),
                    workingDir = wd,
                    feedStdin = "y\n",
                    onLine = { line -> appendLog(_otaripperLog, line) }
                )
                appendLog(_otaripperLog, "[exit code $code]")
                onMain { otaripperRunning = false; refreshFreeSpace() }
            } catch (e: Throwable) {
                appendLog(_otaripperLog, "ERROR: ${e.message}")
                onMain { otaripperRunning = false }
            } finally {
                endJob()
            }
        }
    }

    // ---------- ARB Scan ----------
    var arbInput by mutableStateOf("")
        private set
    var arbRunning by mutableStateOf(false)
        private set
    private var arbProcess: Process? = null
    var deviceArbSummary by mutableStateOf<String?>(null)
        private set
    var deviceArbDetails by mutableStateOf<String?>(null)
        private set
    var deviceKernelArbDetected by mutableStateOf<Boolean?>(null)
        private set
    var deviceKernelArbEvidence by mutableStateOf<String?>(null)
        private set

    fun updateArbInput(v: String) { arbInput = v }
    fun clearArbLog() { clearLog(_arbLog) }

    fun pickArbInputUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val file = FileUtil.resolveUriToFile(app, uri, File(app.cacheDir, "incoming"))
                onMain {
                    arbInput = file.absolutePath
                    appendLog(_arbLog, "Selected: ${file.absolutePath}")
                }
            } catch (e: Throwable) {
                onMain { uiMessage = s(R.string.msg_failed_open_file, e.message ?: "") }
            }
        }
    }

    fun runArbScan() {
        if (arbRunning) return
        val input = arbInput.trim()
        if (input.isEmpty()) { uiMessage = s(R.string.msg_select_arb_input); return }
        val cwd = workingFolder.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.isDirectory } ?: app.filesDir
        arbRunning = true
        arbProcess = null
        appendLog(_arbLog, "── Running ARB scan: $input")
        beginJob("Scanning ARB metadata") { cancelArbScan() }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val code = OtaripperRunner.run(
                    context = app,
                    args = listOf("arbscan", "-n", input),
                    workingDir = cwd,
                    onLine = { line -> appendLog(_arbLog, line) },
                    registerProcess = { arbProcess = it }
                )
                appendLog(_arbLog, "[exit code $code]")
                onMain {
                    arbRunning = false
                    if (code == 0) uiMessage = s(R.string.msg_arb_ok) else uiMessage = s(R.string.msg_arb_failed, code)
                }
            } catch (e: Throwable) {
                appendLog(_arbLog, "ERROR: ${e.message}")
                onMain { arbRunning = false }
            } finally {
                arbProcess = null
                endJob()
            }
        }
    }

    fun cancelArbScan() {
        try { arbProcess?.destroy() } catch (_: Throwable) {}
    }

    fun scanDeviceArb() {
        if (arbRunning) return
        if (rootStatus != RootStatus.GRANTED) {
            uiMessage = s(R.string.msg_device_arb_root)
            return
        }
        arbRunning = true
        arbProcess = null
        deviceArbSummary = null
        deviceArbDetails = null
        deviceKernelArbDetected = null
        deviceKernelArbEvidence = null
        appendLog(_arbLog, "── Checking device ARB on active slot")
        beginJob("Checking device ARB") { cancelArbScan() }
        viewModelScope.launch(Dispatchers.IO) {
            var tmp: File? = null
            try {
                val slotOut = RootShell.run("getprop ro.boot.slot_suffix", timeoutSeconds = 10, mountMaster = false).output
                val slot = slotOut.lines().map { it.trim() }.firstOrNull { it.startsWith("_") }.orEmpty()
                onMain { appendLog(_arbLog, "Active slot: ${slot.ifEmpty { "default" }}") }

                // Read-only detection of Oppo/OnePlus kernel-level ARB (TrustZone/RPMB rollback).
                // NEVER write to /sys/kernel/dload/update_arb: writing 1 advances the TZ rollback version.
                onMain { appendLog(_arbLog, "Checking kernel-level ARB mechanism (read-only)…") }
                val kernelEvidence = ArrayList<String>()
                if (RootShell.run("test -e /sys/kernel/dload/update_arb", timeoutSeconds = 10).code == 0) {
                    kernelEvidence.add("/sys/kernel/dload/update_arb")
                }
                val kallOut = RootShell.run(
                    "grep -E -m2 '(qcom_scm_update_rollback_version|update_arb_store)' /proc/kallsyms 2>/dev/null",
                    timeoutSeconds = 15
                ).output
                for (sym in listOf("qcom_scm_update_rollback_version", "update_arb_store")) {
                    if (kallOut.contains(sym)) kernelEvidence.add(sym)
                }
                val kernelDetected = kernelEvidence.isNotEmpty()
                val kernelEvidenceText = if (kernelDetected) kernelEvidence.joinToString(", ") else null
                onMain {
                    deviceKernelArbDetected = kernelDetected
                    deviceKernelArbEvidence = kernelEvidenceText
                    if (kernelDetected) {
                        appendLog(_arbLog, "Kernel-level ARB detected: $kernelEvidenceText")
                    } else {
                        appendLog(_arbLog, "Kernel-level ARB not detected in current kernel.")
                    }
                }
                val candidates = LinkedHashSet<String>()
                if (slot.isNotEmpty()) {
                    candidates.add("/dev/block/by-name/xbl_config$slot")
                    candidates.add("/dev/block/by-name/xbl$slot")
                }
                candidates.add("/dev/block/by-name/xbl_config")
                candidates.add("/dev/block/by-name/xbl")
                var foundArb: String? = null
                var foundDetails: String? = null
                for (dev in candidates) {
                    val exists = RootShell.run("test -e ${RootShell.shellQuote(dev)}", timeoutSeconds = 10).code == 0
                    if (!exists) continue
                    onMain { appendLog(_arbLog, "Reading $dev …") }
                    val f = File(app.cacheDir, "device_arb_scan.img")
                    tmp = f
                    if (f.exists()) f.delete()
                    val proc = RootShell.openBinaryRead(dev)
                    val errBuf = StringBuilder()
                    val errThread = Thread {
                        try {
                            proc.errorStream.bufferedReader().use { br ->
                                var line: String?
                                while (br.readLine().also { line = it } != null) errBuf.append(line).append('\n')
                            }
                        } catch (_: Throwable) {}
                    }
                    errThread.start()
                    try {
                        proc.inputStream.use { input ->
                            f.outputStream().use { output -> input.copyTo(output) }
                        }
                    } catch (e: Throwable) {
                        try { proc.destroyForcibly() } catch (_: Throwable) {}
                        onMain { appendLog(_arbLog, "Failed reading $dev: ${e.message}") }
                        try { f.delete() } catch (_: Throwable) {}
                        tmp = null
                        continue
                    }
                    val code = proc.waitFor()
                    errThread.join(1000)
                    if (code != 0 || f.length() == 0L) {
                        onMain { appendLog(_arbLog, "Could not read $dev (exit $code): ${errBuf.toString().trim()}") }
                        try { f.delete() } catch (_: Throwable) {}
                        tmp = null
                        continue
                    }
                    val outLines = ArrayList<String>()
                    val rc = OtaripperRunner.run(
                        context = app,
                        args = listOf("arbscan", "-n", f.absolutePath),
                        workingDir = app.cacheDir,
                        onLine = { line ->
                            synchronized(outLines) { outLines.add(line) }
                            appendLog(_arbLog, line)
                        },
                        registerProcess = { arbProcess = it }
                    )
                    appendLog(_arbLog, "[arbscan exit $rc]")
                    if (rc == 0) {
                        val full = synchronized(outLines) { outLines.joinToString("\n") }
                        val arb = Regex("ARB Index\\s*:\\s*(\\d+)").find(full)?.groupValues?.get(1)
                        val major = Regex("Major Version\\s*:\\s*(\\d+)").find(full)?.groupValues?.get(1)
                        val minor = Regex("Minor Version\\s*:\\s*(\\d+)").find(full)?.groupValues?.get(1)
                        if (arb != null) {
                            foundArb = arb
                            foundDetails = s(R.string.arb_details, major ?: "?", minor ?: "?", dev.substringAfterLast('/'))
                            try { f.delete() } catch (_: Throwable) {}
                            tmp = null
                            break
                        }
                    }
                    try { f.delete() } catch (_: Throwable) {}
                    tmp = null
                }
                val arb = foundArb
                val det = foundDetails
                onMain {
                    if (arb != null) {
                        deviceArbSummary = "ARB $arb"
                        deviceArbDetails = det
                        appendLog(_arbLog, "✔ Device ARB index: $arb (${det ?: ""})")
                    } else {
                        deviceArbSummary = null
                        deviceArbDetails = null
                        appendLog(_arbLog, "ARB metadata not found in this device's bootloader partitions.")
                        uiMessage = s(R.string.msg_device_arb_not_found)
                    }
                    arbRunning = false
                }
            } catch (e: Throwable) {
                appendLog(_arbLog, "ERROR: ${e.message}")
                onMain { arbRunning = false; uiMessage = s(R.string.msg_device_arb_failed, e.message ?: "") }
            } finally {
                try { tmp?.delete() } catch (_: Throwable) {}
                arbProcess = null
                endJob()
            }
        }
    }

    // ---------- Kernel Flasher state ----------
    var deviceDetails by mutableStateOf<DeviceDetails?>(null)
        private set
    var slotA by mutableStateOf<SlotDetails?>(null)
        private set
    var slotB by mutableStateOf<SlotDetails?>(null)
        private set
    var selectedSlotSuffix by mutableStateOf("")
        private set
    var backups by mutableStateOf<List<BackupInfo>>(emptyList())
        private set
    var autoBackupBeforeFlash by mutableStateOf(true)
        private set
    var flasherResult by mutableStateOf<String?>(null)
    private var lastAk3File: File? = null
    var lastAk3Name by mutableStateOf<String?>(null)
        private set

    // ---------- Root solution patching state ----------
    var rootSolutionId by mutableStateOf(
        prefs.getString("root_solution_id", RootSolutionCatalog.all.first().id) ?: RootSolutionCatalog.all.first().id
    )
        private set
    var rootChannelId by mutableStateOf(prefs.getString("root_channel_id", "release") ?: "release")
        private set
    var rootTargetPartition by mutableStateOf(prefs.getString("root_target_partition", "init_boot") ?: "init_boot")
        private set
    var rootKmi by mutableStateOf("")
        private set
    var rootImageSource by mutableStateOf("device")
        private set
    var rootSourceImagePath by mutableStateOf<String?>(null)
        private set
    var rootSourceImageName by mutableStateOf("")
        private set
    var rootSourcePartition by mutableStateOf("")
        private set
    var rootSourceIsVendor by mutableStateOf(false)
        private set
    var rootFileKmi by mutableStateOf("")
        private set
    var rootKmiManual by mutableStateOf("")
        private set
    var rootFileProbing by mutableStateOf(false)
        private set
    var apatchSuperkey by mutableStateOf("")
        private set
    var githubToken by mutableStateOf(TokenStore.load(app))
        private set

    var rootOnlineInfo by mutableStateOf("")
        private set
    var rootOnlineChecking by mutableStateOf(false)
        private set
    private var rootOnlineJob: Job? = null

    val rootSolution: RootSolution get() = RootSolutionCatalog.byId(rootSolutionId)
    val rootChannel: RootChannel
        get() {
            val sol = rootSolution
            return sol.channels.firstOrNull { it.id == rootChannelId } ?: sol.channels.first()
        }

    fun refreshRootOnlineInfo(force: Boolean = false) {
        val solution = rootSolution
        val channel = rootChannel
        val token = githubToken
        val kmi = rootKmi
        rootOnlineJob?.cancel()
        if (channel == RootChannel.DEV_CI && token.isBlank()) {
            rootOnlineChecking = false
            rootOnlineInfo = s(R.string.root_online_ci_token)
            return
        }
        rootOnlineChecking = true
        rootOnlineInfo = s(R.string.root_online_checking)
        rootOnlineJob = viewModelScope.launch(Dispatchers.IO) {
            val self = coroutineContext[Job]
            try {
                val summary = RootPatcher.fetchChannelSummary(solution, channel, token, kmi, useCache = !force)
                onMain {
                    if (rootSolution.id == solution.id && rootChannel == channel) {
                        rootOnlineInfo = s(R.string.root_online_ready, summary)
                        rootOnlineChecking = false
                    }
                }
            } catch (e: CancellationException) {
                // A cancelled refresh must not leave the spinner stuck; only
                // reset when no newer refresh job replaced this one.
                onMain {
                    if (rootOnlineJob === self && rootSolution.id == solution.id && rootChannel == channel) {
                        rootOnlineChecking = false
                    }
                }
                throw e
            } catch (e: Throwable) {
                onMain {
                    if (rootSolution.id == solution.id && rootChannel == channel) {
                        rootOnlineInfo = s(R.string.root_online_failed, e.message ?: "")
                        rootOnlineChecking = false
                    }
                }
            }
        }
    }

    fun selectRootSolution(id: String) {
        val sol = RootSolutionCatalog.byId(id)
        rootSolutionId = sol.id
        if (sol.channels.none { it.id == rootChannelId }) {
            rootChannelId = sol.channels.first().id
            prefs.edit().putString("root_channel_id", rootChannelId).apply()
        }
        prefs.edit().putString("root_solution_id", sol.id).apply()
        refreshRootOnlineInfo()
    }

    fun selectRootChannel(channel: RootChannel) {
        rootChannelId = channel.id
        prefs.edit().putString("root_channel_id", channel.id).apply()
        refreshRootOnlineInfo()
    }

    fun selectRootPartition(partition: String) {
        rootTargetPartition = partition
        prefs.edit().putString("root_target_partition", partition).apply()
    }

    fun selectRootImageSource(source: String) {
        rootImageSource = if (source == "file") "file" else "device"
    }

    fun selectRootKmi(kmi: String) {
        rootKmiManual = kmi
    }

    fun selectRootSourcePartition(partition: String) {
        if (partition == "vendor_boot" || partition == "vendor_kernel_boot") {
            rootSourcePartition = partition
        }
    }

    fun pickRootImageUri(uri: Uri) {
        rootFileProbing = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val file = FileUtil.resolveUriToFile(app, uri, File(app.cacheDir, "root_input"))
                val probe = RootPatcher.probeBootImage(app, file)
                appendLog(_flasherLog, "Selected image ${file.name}: ${probe.partition}" +
                    (if (probe.detectedKmi.isNotBlank()) ", KMI ${probe.detectedKmi}" else ", KMI not detected"))
                onMain {
                    rootSourceImagePath = file.absolutePath
                    rootSourceImageName = file.name
                    rootSourcePartition = probe.partition
                    rootSourceIsVendor = probe.isVendorBoot
                    rootFileKmi = probe.detectedKmi
                    rootKmiManual = ""
                    rootFileProbing = false
                }
            } catch (e: Throwable) {
                onMain {
                    rootFileProbing = false
                    uiMessage = s(R.string.msg_root_invalid_image, e.message ?: "")
                }
            }
        }
    }

    fun setAutoBackup(v: Boolean) { autoBackupBeforeFlash = v }

    fun selectSlot(suffix: String) {
        selectedSlotSuffix = suffix
        if (rootStatus != RootStatus.GRANTED || flasherRefreshing || flasherRunning) return
        val details = deviceDetails ?: return
        val loaded = when (suffix) {
            "_b" -> slotB
            else -> slotA
        }
        if (loaded != null) return
        flasherRefreshing = true
        appendLog(_flasherLog, "Inspecting slot ${suffix.ifEmpty { "default" }}…")
        viewModelScope.launch(Dispatchers.IO) {
            val d = try { FlasherManager.refreshSlot(app, suffix, details.slotSuffix) } catch (e: Throwable) {
                null
            }
            onMain {
                if (d != null) {
                    if (d.error != null) appendLog(_flasherLog, "Slot ${suffix.ifEmpty { "default" }}: ${d.error}")
                    if (suffix == "_b") slotB = d else slotA = d
                }
                flasherRefreshing = false
            }
        }
    }
    fun clearFlasherLog() { clearLog(_flasherLog) }
    fun clearFlasherResult() { flasherResult = null }

    fun currentSlot(): SlotDetails? = when (selectedSlotSuffix) {
        "_a" -> slotA
        "_b" -> slotB
        else -> slotA
    }

    fun updateApatchSuperkey(v: String) { apatchSuperkey = v }

    fun updateGithubToken(v: String) {
        githubToken = v
        TokenStore.save(app, v)
    }

    fun clearGithubToken() {
        githubToken = ""
        TokenStore.clear(app)
    }

    fun patchBootWithRoot(partition: String, flash: Boolean = true) {
        if (!requireRoot()) return
        if (flasherRunning) { uiMessage = s(R.string.msg_another_flasher_job); return }
        if (!flash && workingFolder.isBlank()) {
            uiMessage = s(R.string.msg_select_folder_first)
            return
        }
        val solution = rootSolution
        val channel = rootChannel
        if (channel == RootChannel.DEV_CI && githubToken.isBlank()) {
            uiMessage = s(R.string.msg_root_token_required)
            return
        }
        if (solution.kind == RootPatchKind.APATCH && apatchSuperkey.isBlank()) {
            uiMessage = s(R.string.msg_root_superkey_required)
            return
        }
        val sourceImage = if (rootImageSource == "file") rootSourceImagePath?.let { File(it) } else null
        if (rootImageSource == "file" && sourceImage == null) {
            uiMessage = s(R.string.msg_root_image_missing)
            return
        }
        if (sourceImage != null && !sourceImage.exists()) {
            uiMessage = s(R.string.msg_root_image_missing)
            return
        }
        val effectivePartition = if (sourceImage != null) rootSourcePartition.ifBlank { "boot" } else partition
        if (effectivePartition !in listOf("boot", "init_boot", "vendor_boot", "vendor_kernel_boot")) {
            uiMessage = s(R.string.msg_root_invalid_image, "unsupported partition")
            return
        }
        if (solution.kind == RootPatchKind.APATCH && effectivePartition != "boot") {
            uiMessage = s(R.string.root_patch_requires_boot)
            return
        }
        val slot = currentSlot() ?: run { uiMessage = s(R.string.msg_device_info_not_ready_simple); return }
        if (sourceImage == null || flash) {
            if (slot.availablePartitions.none { it.name == effectivePartition }) {
                uiMessage = s(R.string.msg_root_partition_unavailable)
                return
            }
        }
        val fileKmi = rootKmiManual.ifBlank { rootFileKmi }
        if (solution.kind == RootPatchKind.KSU && sourceImage != null && fileKmi.isBlank()) {
            uiMessage = s(R.string.msg_root_kmi_required)
            return
        }
        val details = deviceDetails
        val knownDeviceKmi = rootKmi
        val token = githubToken
        val superkey = apatchSuperkey
        val sourceName = if (sourceImage != null) " (${sourceImage.name})" else ""
        val jobTitle = if (flash) "Patching $effectivePartition$sourceName with ${solution.displayName}"
            else "Patching $effectivePartition$sourceName with ${solution.displayName} (patch only)"
        flasherRunning = true
        flasherResult = null
        appendLog(_flasherLog, "── $jobTitle")
        beginJob(jobTitle)
        JobForegroundService.update(app, s(R.string.root_patch_title), s(R.string.notification_patching, effectivePartition), null)
        viewModelScope.launch(Dispatchers.IO) {
            var result: String? = null
            try {
                val kmi = if (solution.kind == RootPatchKind.KSU) {
                    if (sourceImage != null) fileKmi else knownDeviceKmi.ifBlank { RootPatcher.detectKmi() }.also {
                        if (it.isBlank()) throw IllegalStateException("Could not detect device KMI")
                        onMain { rootKmi = it }
                    }
                } else ""
                val outcome = RootPatcher.patchAndFlash(
                    context = app,
                    workingFolder = workingFolder.takeIf { it.isNotBlank() },
                    slot = slot,
                    solution = solution,
                    channel = channel,
                    targetPartition = effectivePartition,
                    kmi = kmi,
                    githubToken = token,
                    apatchSuperkey = superkey,
                    log = { appendLog(_flasherLog, it) },
                    onProgress = { text, pct ->
                        JobForegroundService.update(app, s(R.string.root_patch_title), text, pct)
                    },
                    autoBackup = autoBackupBeforeFlash,
                    flash = flash,
                    sourceImage = sourceImage,
                )
                if (flash) {
                    if (details != null) {
                        appendLog(_flasherLog, "Refreshing slot info…")
                        val refreshed = FlasherManager.refreshSlot(app, selectedSlotSuffix, details.slotSuffix)
                        onMain { if (selectedSlotSuffix == "_b") slotB = refreshed else slotA = refreshed }
                    }
                    refreshBackupsOnly()
                    result = if (details != null && details.isAb && selectedSlotSuffix != details.slotSuffix) {
                        s(R.string.msg_root_patch_ok) + " " + s(R.string.msg_part_flashed_inactive, effectivePartition, selectedSlotSuffix)
                    } else {
                        s(R.string.msg_root_patch_ok)
                    }
                } else {
                    result = s(R.string.msg_root_patch_only_ok, outcome.savedPath ?: workingFolder)
                }
            } catch (e: Throwable) {
                appendLog(_flasherLog, "ERROR: ${e.message}")
                val detail = e.message?.trim().orEmpty()
                result = if (detail.isEmpty()) s(R.string.msg_root_patch_failed)
                else s(R.string.msg_root_patch_failed) + " " + detail
            } finally {
                val finalResult = result
                onMain {
                    flasherRunning = false
                    if (finalResult != null) flasherResult = finalResult
                }
                endJob()
            }
        }
    }

    private fun loadFlasherData() {
        if (rootStatus != RootStatus.GRANTED) return
        if (flasherRefreshing) return
        flasherRefreshing = true
        appendLog(_flasherLog, "Inspecting device and partitions…")
        viewModelScope.launch(Dispatchers.IO) {
            try {
                try {
                    Helpers.ensurePrepared(app)
                } catch (e: Throwable) {
                    appendLog(_flasherLog, "Helper setup failed: ${e.message}")
                    throw e
                }
                val details = FlasherManager.readDeviceDetails(app)
                val kmi = try { RootPatcher.detectKmi() } catch (_: Throwable) { "" }
                onMain {
                    rootKmi = kmi
                    refreshRootOnlineInfo()
                }
                val suffixes = if (details.isAb) listOf("_a", "_b") else listOf("")
                val defaultSuffix = if (details.isAb) {
                    if (details.slotSuffix == "_a") "_b" else "_a"
                } else ""
                val targetSuffix = if (selectedSlotSuffix in suffixes) selectedSlotSuffix else defaultSuffix
                val selectedDetails = FlasherManager.refreshSlot(app, targetSuffix, details.slotSuffix)
                if (selectedDetails.error != null) {
                    appendLog(_flasherLog, "Slot ${targetSuffix.ifEmpty { "default" }}: ${selectedDetails.error}")
                }
                val bk = if (workingFolder.isNotBlank()) {
                    try { FlasherManager.listBackups(workingFolder) } catch (_: Throwable) { emptyList() }
                } else emptyList()
                onMain {
                    deviceDetails = details
                    selectedSlotSuffix = targetSuffix
                    if (targetSuffix == "_b") {
                        slotA = null
                        slotB = selectedDetails
                    } else {
                        slotA = selectedDetails
                        slotB = null
                    }
                    backups = bk
                    flasherRefreshing = false
                    appendLog(_flasherLog, "Device info refreshed.")
                }
            } catch (e: Throwable) {
                appendLog(_flasherLog, "Refresh error: ${e.message}")
                onMain { flasherRefreshing = false }
            }
        }
    }

    fun refreshFlasher() {
        if (rootStatus != RootStatus.GRANTED) { refreshRoot(); return }
        loadFlasherData()
    }

    private fun refreshBackupsOnly() {
        if (workingFolder.isBlank()) { onMain { backups = emptyList() }; return }
        viewModelScope.launch(Dispatchers.IO) {
            val bk = try { FlasherManager.listBackups(workingFolder) } catch (_: Throwable) { emptyList() }
            onMain { backups = bk }
        }
    }

    private fun loadBackupsOnly() = refreshBackupsOnly()

    private fun requireRoot(): Boolean {
        if (rootStatus != RootStatus.GRANTED) {
            appendLog(_flasherLog, "Root access required.")
            uiMessage = s(R.string.msg_root_required_flasher)
            return false
        }
        return true
    }

    private fun runFlasherJob(title: String, block: () -> String?) {
        if (flasherRunning) { uiMessage = s(R.string.msg_another_flasher_job); return }
        if (!requireRoot()) return
        flasherRunning = true
        flasherResult = null
        appendLog(_flasherLog, "── $title")
        beginJob(title)
        viewModelScope.launch(Dispatchers.IO) {
            var result: String? = null
            try {
                result = block()
            } catch (e: Throwable) {
                appendLog(_flasherLog, "ERROR: ${e.message}")
                result = s(R.string.msg_flash_failed, e.message ?: "")
            } finally {
                val finalResult = result
                onMain {
                    flasherRunning = false
                    if (finalResult != null) flasherResult = finalResult
                }
                endJob()
            }
        }
    }

    private fun autoBackupParts(parts: Set<String>, slot: SlotDetails): Boolean {
        if (!autoBackupBeforeFlash) return true
        if (workingFolder.isBlank()) {
            appendLog(_flasherLog, "Working folder not set; skipping auto-backup.")
            return true
        }
        val available = slot.availablePartitions.map { it.name }.toSet()
        val toBackup = parts.filter { it in available }.toSet()
        if (toBackup.isEmpty()) return true
        appendLog(_flasherLog, "Auto-backup before flash: ${toBackup.joinToString(", ")}")
        FlasherManager.createBackup(
            app, workingFolder, slot, toBackup,
            log = { appendLog(_flasherLog, it) },
            onProgress = null
        )
        refreshBackupsOnly()
        return true
    }

    fun flashAk3Uri(uri: Uri, useMkbootfs: Boolean) {
        if (!requireRoot()) return
        if (flasherRunning) { uiMessage = s(R.string.msg_another_flasher_job); return }
        viewModelScope.launch(Dispatchers.IO) {
            var file: File? = null
            var temp = false
            try {
                file = FileUtil.resolveUriToFile(app, uri, File(app.cacheDir, "incoming"))
                temp = file.absolutePath.startsWith(app.cacheDir.absolutePath + File.separator)
                val f = file
                onMain { lastAk3Name = f.name }
                runFlasherJobOnCurrentThread("Flashing AK3 zip ${f.name}", f, temp, useMkbootfs)
            } catch (e: Throwable) {
                onMain { uiMessage = s(R.string.msg_open_ak3_failed, e.message ?: "") }
            }
        }
    }

    private fun runFlasherJobOnCurrentThread(title: String, zip: File, temp: Boolean, useMkbootfs: Boolean) {
        val slot = currentSlot()
        val details = deviceDetails
        if (slot == null || details == null) { uiMessage = s(R.string.msg_device_info_not_ready); return }
        flasherRunning = true
        flasherResult = null
        appendLog(_flasherLog, "── $title")
        beginJob(title)
        var result: String? = null
        try {
            lastAk3File = zip
            val parts = setOf("boot", "dtbo", "init_boot", "recovery", "vbmeta", "vendor_boot", "vendor_kernel_boot")
            if (autoBackupBeforeFlash) autoBackupParts(parts, slot)
            val ok = FlasherManager.flashAk3(
                context = app,
                workingFolder = workingFolder.takeIf { it.isNotBlank() },
                zip = zip,
                slotSuffix = selectedSlotSuffix,
                activeSuffix = details.slotSuffix,
                useMkbootfs = useMkbootfs,
                log = { appendLog(_flasherLog, it) },
                autoBackup = false,
                slot = slot,
            )
            if (ok) {
                result = if (selectedSlotSuffix != details.slotSuffix && details.isAb) {
                    s(R.string.msg_ak3_inactive, selectedSlotSuffix)
                } else s(R.string.msg_ak3_ok)
            } else result = s(R.string.msg_ak3_failed)
            if (ok) {
                appendLog(_flasherLog, "Refreshing slot info…")
                val refreshed = FlasherManager.refreshSlot(app, selectedSlotSuffix, details.slotSuffix)
                onMain {
                    if (selectedSlotSuffix == "_b") slotB = refreshed else slotA = refreshed
                }
            }
        } catch (e: Throwable) {
            appendLog(_flasherLog, "ERROR: ${e.message}")
            result = s(R.string.msg_flash_failed, e.message ?: "")
        } finally {
            if (temp) try { zip.delete() } catch (_: Throwable) {}
            val finalResult = result
            onMain {
                flasherRunning = false
                if (finalResult != null) flasherResult = finalResult
            }
            endJob()
        }
    }

    fun flashAk3FromBackup(backup: BackupInfo) {
        if (workingFolder.isBlank()) { uiMessage = s(R.string.msg_select_folder_first); return }
        val file = File("$workingFolder/KernelFlasher/backups/${backup.name}/${backup.filename ?: "ak3.zip"}")
        if (!file.exists()) { uiMessage = s(R.string.msg_backup_ak3_missing); return }
        runFlasherJob("Flashing AK3 zip from backup ${backup.name}") {
            val slot = currentSlot() ?: throw IllegalStateException("Slot info not ready")
            val details = deviceDetails ?: throw IllegalStateException("Device info not ready")
            lastAk3File = file
            onMain { lastAk3Name = file.name }
            val ok = FlasherManager.flashAk3(
                app, workingFolder, file, selectedSlotSuffix, details.slotSuffix, false,
                { appendLog(_flasherLog, it) }, null, false, slot
            )
            if (ok) s(R.string.msg_ak3_ok) else s(R.string.msg_ak3_failed)
        }
    }

    fun saveLastAk3AsBackup() {
        val f = lastAk3File
        if (f == null || !f.exists()) { uiMessage = s(R.string.msg_no_ak3_session); return }
        if (workingFolder.isBlank()) { uiMessage = s(R.string.msg_select_folder_first); return }
        runFlasherJob("Saving AK3 zip as backup") {
            val slot = currentSlot() ?: throw IllegalStateException("Slot info not ready")
            FlasherManager.backupAk3Zip(app, workingFolder, slot, f) { appendLog(_flasherLog, it) }
            refreshBackupsOnly()
            s(R.string.msg_ak3_backup_saved)
        }
    }

    fun flashImageUri(partition: String, uri: Uri) {
        if (!requireRoot()) return
        if (flasherRunning) { uiMessage = s(R.string.msg_another_flasher_job); return }
        viewModelScope.launch(Dispatchers.IO) {
            var file: File? = null
            var temp = false
            try {
                file = FileUtil.resolveUriToFile(app, uri, File(app.cacheDir, "incoming"))
                temp = file.absolutePath.startsWith(app.cacheDir.absolutePath + File.separator)
                val f = file
                val slot = currentSlot()
                val details = deviceDetails
                if (slot == null || details == null) { onMain { uiMessage = s(R.string.msg_device_info_not_ready_simple) }; return@launch }
                flasherRunning = true
                flasherResult = null
                appendLog(_flasherLog, "── Flashing $partition to slot ${selectedSlotSuffix.ifEmpty { "default" }} (${f.name})")
                beginJob("Flashing $partition")
                var result: String? = null
                try {
                    if (autoBackupBeforeFlash) autoBackupParts(setOf(partition), slot)
                    val hash = FlasherManager.flashImageFile(
                        app, f, partition, selectedSlotSuffix,
                        log = { appendLog(_flasherLog, it) },
                        onProgress = null
                    )
                    appendLog(_flasherLog, "Flash complete (SHA-256 $hash).")
                    result = s(R.string.msg_part_flashed, partition, if (selectedSlotSuffix.isEmpty()) s(R.string.default_lower) else selectedSlotSuffix)
                    if (selectedSlotSuffix != details.slotSuffix && details.isAb) {
                        result = s(R.string.msg_part_flashed_inactive, partition, selectedSlotSuffix)
                    }
                } catch (e: Throwable) {
                    appendLog(_flasherLog, "ERROR: ${e.message}")
                    result = s(R.string.msg_flash_failed, e.message ?: "")
                } finally {
                    if (temp) try { f.delete() } catch (_: Throwable) {}
                    val finalResult = result
                    onMain {
                        flasherRunning = false
                        if (finalResult != null) flasherResult = finalResult
                    }
                    endJob()
                }
            } catch (e: Throwable) {
                onMain { uiMessage = s(R.string.msg_open_image_failed, e.message ?: "") }
            }
        }
    }

    fun flashKsuDriverUri(uri: Uri) {
        if (!requireRoot()) return
        if (flasherRunning) { uiMessage = s(R.string.msg_another_flasher_job); return }
        viewModelScope.launch(Dispatchers.IO) {
            var file: File? = null
            var temp = false
            try {
                file = FileUtil.resolveUriToFile(app, uri, File(app.cacheDir, "incoming"))
                temp = file.absolutePath.startsWith(app.cacheDir.absolutePath + File.separator)
                val f = file
                val slot = currentSlot() ?: run { onMain { uiMessage = s(R.string.msg_device_info_not_ready_simple) }; return@launch }
                val details = deviceDetails ?: run { onMain { uiMessage = s(R.string.msg_device_info_not_ready_simple) }; return@launch }
                flasherRunning = true
                flasherResult = null
                appendLog(_flasherLog, "── Flashing KernelSU LKM driver ${f.name}")
                beginJob("Patching boot with KernelSU")
                var result: String? = null
                try {
                    val ok = FlasherManager.flashKsuDriver(
                        app, workingFolder.takeIf { it.isNotBlank() }, f, slot, details.slotSuffix,
                        { appendLog(_flasherLog, it) }
                    )
                    result = if (ok) s(R.string.msg_ksu_ok) else s(R.string.msg_ksu_failed)
                } catch (e: Throwable) {
                    appendLog(_flasherLog, "ERROR: ${e.message}")
                    result = s(R.string.msg_flash_failed, e.message ?: "")
                } finally {
                    if (temp) try { f.delete() } catch (_: Throwable) {}
                    val finalResult = result
                    onMain {
                        flasherRunning = false
                        if (finalResult != null) flasherResult = finalResult
                    }
                    endJob()
                }
            } catch (e: Throwable) {
                onMain { uiMessage = s(R.string.msg_open_driver_failed, e.message ?: "") }
            }
        }
    }


    fun downloadAndInstallManagerApk() {
        if (flasherRunning) { uiMessage = s(R.string.msg_another_flasher_job); return }
        val solution = rootSolution
        val channel = rootChannel
        if (channel == RootChannel.DEV_CI && githubToken.isBlank()) {
            uiMessage = s(R.string.msg_root_token_required)
            return
        }
        val token = githubToken
        val title = "Downloading ${solution.displayName} manager APK"
        flasherRunning = true
        appendLog(_flasherLog, "── $title")
        beginJob(title)
        JobForegroundService.update(app, s(R.string.root_manager_install_button), s(R.string.notification_working), null)
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val file = RootPatcher.downloadManagerApk(
                    context = app,
                    solution = solution,
                    channel = channel,
                    token = token,
                    log = { appendLog(_flasherLog, it) },
                    onProgress = { text, pct ->
                        JobForegroundService.update(app, s(R.string.root_manager_install_button), text, pct)
                    },
                )
                appendLog(_flasherLog, "Manager APK ready: ${file.absolutePath}")
                onMain {
                    flasherRunning = false
                    val started = try { UpdateManager.installApk(app, file) } catch (_: Throwable) { false }
                    uiMessage = if (started) s(R.string.msg_root_manager_ready, solution.displayName)
                    else s(R.string.msg_allow_unknown_sources)
                }
            } catch (e: Throwable) {
                appendLog(_flasherLog, "ERROR: ${e.message}")
                onMain {
                    flasherRunning = false
                    val detail = e.message?.trim().orEmpty()
                    uiMessage = if (detail.isEmpty()) s(R.string.msg_root_manager_failed)
                    else s(R.string.msg_root_manager_failed) + " " + detail
                }
            } finally {
                endJob()
            }
        }
    }

    fun backupSelected(partitions: Set<String>) {
        if (workingFolder.isBlank()) { uiMessage = s(R.string.msg_select_folder_first); return }
        if (partitions.isEmpty()) { uiMessage = s(R.string.msg_select_partition); return }
        runFlasherJob("Backing up selected partitions") {
            val slot = currentSlot() ?: throw IllegalStateException("Slot info not ready")
            val info = FlasherManager.createBackup(
                app, workingFolder, slot, partitions,
                log = { appendLog(_flasherLog, it) },
                onProgress = null
            )
            refreshBackupsOnly()
            s(R.string.msg_backup_saved, info.name)
        }
    }

    fun restoreBackup(backup: BackupInfo, partitions: Set<String>) {
        if (workingFolder.isBlank()) { uiMessage = s(R.string.msg_select_folder_first); return }
        if (partitions.isEmpty()) { uiMessage = s(R.string.msg_select_partition_restore); return }
        runFlasherJob("Restoring backup ${backup.name}") {
            val details = deviceDetails ?: throw IllegalStateException("Device info not ready")
            FlasherManager.restoreBackup(
                app, workingFolder, backup, selectedSlotSuffix, partitions,
                log = { appendLog(_flasherLog, it) },
                onProgress = null
            )
            val refreshed = FlasherManager.refreshSlot(app, selectedSlotSuffix, details.slotSuffix)
            onMain { if (selectedSlotSuffix == "_b") slotB = refreshed else slotA = refreshed }
            s(R.string.msg_backup_restored, backup.name)
        }
    }

    fun deleteBackup(backup: BackupInfo) {
        if (workingFolder.isBlank()) return
        if (flasherRunning) return
        runFlasherJob("Deleting backup ${backup.name}") {
            FlasherManager.deleteBackup(workingFolder, backup)
            refreshBackupsOnly()
            s(R.string.msg_backup_deleted, backup.name)
        }
    }

    fun vendorDlkmAction(action: String) {
        runFlasherJob("Vendor DLKM: $action") {
            val details = deviceDetails ?: throw IllegalStateException("Device info not ready")
            FlasherManager.vendorDlkmAction(app, selectedSlotSuffix, action) { appendLog(_flasherLog, it) }
            val refreshed = FlasherManager.refreshSlot(app, selectedSlotSuffix, details.slotSuffix)
            onMain { if (selectedSlotSuffix == "_b") slotB = refreshed else slotA = refreshed }
            "vendor_dlkm $action done."
        }
    }

    fun switchActiveSlot() {
        val details = deviceDetails ?: return
        if (!details.isAb) { uiMessage = s(R.string.msg_not_ab); return }
        val target = if (details.slotSuffix == "_a") "b" else "a"
        runFlasherJob("Switching active slot to $target") {
            val ok = FlasherManager.switchSlot(app, target) { appendLog(_flasherLog, it) }
            if (ok) s(R.string.msg_slot_switched, target) else s(R.string.msg_slot_switch_failed)
        }
    }

    fun saveToolLog(tool: String) {
        if (workingFolder.isBlank()) { uiMessage = s(R.string.msg_select_folder_first); return }
        runFlasherJob("Saving $tool log") {
            val path = when (tool) {
                "dmesg" -> FlasherManager.saveDmesg(workingFolder) { appendLog(_flasherLog, it) }
                "logcat" -> FlasherManager.saveLogcat(workingFolder) { appendLog(_flasherLog, it) }
                "ramoops" -> FlasherManager.saveRamoops(workingFolder) { appendLog(_flasherLog, it) }
                else -> throw IllegalArgumentException("Unknown log type")
            }
            s(R.string.msg_log_saved, path)
        }
    }

    fun saveFlasherLog() {
        if (workingFolder.isBlank()) { uiMessage = s(R.string.msg_select_folder_first); return }
        try {
            val path = FlasherManager.saveTextLog(workingFolder, "flasher-log", _flasherLog.joinToString("\n"))
            appendLog(_flasherLog, "Log saved to $path")
            uiMessage = s(R.string.msg_log_saved_plain, path)
        } catch (e: Throwable) {
            uiMessage = s(R.string.msg_save_log_failed, e.message ?: "")
        }
    }

    fun saveExtractorLog() {
        if (workingFolder.isBlank()) { uiMessage = s(R.string.msg_select_folder_first); return }
        try {
            val path = FlasherManager.saveTextLog(workingFolder, "otaripper-log", _otaripperLog.joinToString("\n"))
            uiMessage = s(R.string.msg_log_saved_plain, path)
        } catch (e: Throwable) {
            uiMessage = s(R.string.msg_save_log_failed, e.message ?: "")
        }
    }

    fun reboot(destination: String) {
        if (!requireRoot()) return
        appendLog(_flasherLog, "Rebooting to ${if (destination == "system") "system" else destination}…")
        FlasherManager.reboot(destination)
        flasherResult = s(R.string.msg_reboot_requested, LocaleHelper.wrap(app).getString(rebootDestRes(destination)))
    }

    // ---------- Updates state ----------
    private val _updateLog = mutableStateListOf<String>()
    val updateLog: List<String> get() = _updateLog
    var updateRunning by mutableStateOf(false)
        private set
    var helperStatus by mutableStateOf("")
        private set
    var apkUpdateSource by mutableStateOf(prefs.getString("apk_update_source", "").orEmpty())
        private set

    fun clearUpdateLog() { clearLog(_updateLog) }
    fun updateApkSource(v: String) {
        apkUpdateSource = v
        prefs.edit().putString("apk_update_source", v).apply()
    }

    fun refreshUpdateInfo() {
        helperStatus = UpdateManager.helperStatus(app)
    }

    fun restoreBundledHelpers() {
        if (updateRunning) return
        try {
            UpdateManager.restoreBundledHelpers(app)
            refreshUpdateInfo()
            appendLog(_updateLog, "Restored bundled KernelFlasher helpers.")
            uiMessage = s(R.string.msg_bundled_restored)
        } catch (e: Throwable) {
            uiMessage = s(R.string.msg_restore_helpers_failed, e.message ?: "")
        }
    }

    fun updateKernelFlasherHelpers() {
        if (updateRunning) { uiMessage = s(R.string.msg_update_running); return }
        updateRunning = true
        appendLog(_updateLog, "── Updating KernelFlasher helpers")
        beginJob("Updating KernelFlasher helpers")
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val msg = UpdateManager.updateHelpers(
                    app,
                    log = { appendLog(_updateLog, it) }
                )
                refreshUpdateInfo()
                appendLog(_updateLog, msg)
                onMain { updateRunning = false; uiMessage = msg }
            } catch (e: Throwable) {
                appendLog(_updateLog, "ERROR: ${e.message}")
                onMain { updateRunning = false; uiMessage = s(R.string.msg_helper_update_failed, e.message ?: "") }
            } finally {
                endJob()
            }
        }
    }

    fun downloadAndInstallApkUpdate() {
        if (updateRunning) { uiMessage = s(R.string.msg_update_running); return }
        if (apkUpdateSource.isBlank()) {
            uiMessage = s(R.string.msg_enter_source)
            return
        }
        updateRunning = true
        var lastProgressLog = 0L
        appendLog(_updateLog, "── Checking APK update: ${apkUpdateSource.trim()}")
        beginJob("Downloading Ripp-N-Flash update")
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val (file, label) = UpdateManager.downloadApkUpdate(
                    app,
                    apkUpdateSource,
                    log = { appendLog(_updateLog, it) },
                    onProgress = { done, total ->
                        val mb = done / (1024 * 1024)
                        if (mb != lastProgressLog) {
                            lastProgressLog = mb
                            if (total > 0) appendLog(_updateLog, "Downloaded $mb / ${total / (1024 * 1024)} MiB")
                            else appendLog(_updateLog, "Downloaded $mb MiB")
                        }
                    }
                )
                appendLog(_updateLog, "Saved update to ${file.absolutePath} ($label)")
                val started = UpdateManager.installApk(app, file)
                onMain {
                    updateRunning = false
                    if (started) {
                        uiMessage = s(R.string.msg_update_ready, label)
                    } else {
                        uiMessage = s(R.string.msg_allow_unknown_sources)
                    }
                }
            } catch (e: Throwable) {
                appendLog(_updateLog, "ERROR: ${e.message}")
                onMain { updateRunning = false; uiMessage = s(R.string.msg_update_failed, e.message ?: "") }
            } finally {
                endJob()
            }
        }
    }
}
