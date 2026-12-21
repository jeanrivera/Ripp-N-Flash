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

internal fun parseHumanBytes(text: String): Long {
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

internal fun rebootDestRes(dest: String): Int = when (dest) {
    "system" -> R.string.reboot_system
    "recovery" -> R.string.reboot_recovery
    "bootloader" -> R.string.reboot_bootloader
    "download" -> R.string.reboot_download
    "edl" -> R.string.reboot_edl
    else -> R.string.reboot_system
}

internal fun dirSizeBytes(dir: File): Long {
    return try {
        dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    } catch (_: Throwable) {
        0L
    }
}

class AppViewModel(internal val app: Application) : AndroidViewModel(app) {
    internal val prefs = app.getSharedPreferences("otaripper_prefs", Context.MODE_PRIVATE)
    private val mainHandler = Handler(Looper.getMainLooper())

    internal fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else mainHandler.post(block)
    }

    internal val _otaripperLog = mutableStateListOf<String>()
    val otaripperLog: List<String> get() = _otaripperLog
    internal val _arbLog = mutableStateListOf<String>()
    val arbLog: List<String> get() = _arbLog
    internal val _flasherLog = mutableStateListOf<String>()
    val flasherLog: List<String> get() = _flasherLog

    internal val rootPatch = RootPatchController(this, app, prefs)
    val rootSolutionId: String get() = rootPatch.rootSolutionId
    val rootChannelId: String get() = rootPatch.rootChannelId
    val rootTargetPartition: String get() = rootPatch.rootTargetPartition
    val rootImageSource: String get() = rootPatch.rootImageSource
    val rootSourceImagePath: String? get() = rootPatch.rootSourceImagePath
    val rootSourceImageName: String get() = rootPatch.rootSourceImageName
    val rootSourcePartition: String get() = rootPatch.rootSourcePartition
    val rootSourceIsVendor: Boolean get() = rootPatch.rootSourceIsVendor
    val rootFileKmi: String get() = rootPatch.rootFileKmi
    val rootKmiManual: String get() = rootPatch.rootKmiManual
    val rootFileProbing: Boolean get() = rootPatch.rootFileProbing
    val apatchSuperkey: String get() = rootPatch.apatchSuperkey
    val githubToken: String get() = rootPatch.githubToken
    val rootOnlineInfo: String get() = rootPatch.rootOnlineInfo
    val rootOnlineChecking: Boolean get() = rootPatch.rootOnlineChecking
    val rootSolution: RootSolution get() = rootPatch.rootSolution
    val rootChannel: RootChannel get() = rootPatch.rootChannel
    fun refreshRootOnlineInfo(force: Boolean = false) = rootPatch.refreshRootOnlineInfo(force)
    fun selectRootSolution(id: String) = rootPatch.selectRootSolution(id)
    fun selectRootChannel(channel: RootChannel) = rootPatch.selectRootChannel(channel)
    fun selectRootPartition(partition: String) = rootPatch.selectRootPartition(partition)
    fun selectRootImageSource(source: String) = rootPatch.selectRootImageSource(source)
    fun selectRootKmi(kmi: String) = rootPatch.selectRootKmi(kmi)
    fun selectRootSourcePartition(partition: String) = rootPatch.selectRootSourcePartition(partition)
    fun pickRootImageUri(uri: Uri) = rootPatch.pickRootImageUri(uri)
    fun updateApatchSuperkey(v: String) = rootPatch.updateApatchSuperkey(v)
    fun updateGithubToken(v: String) = rootPatch.updateGithubToken(v)
    fun clearGithubToken() = rootPatch.clearGithubToken()
    fun patchBootWithRoot(partition: String, flash: Boolean = true) = rootPatch.patchBootWithRoot(partition, flash)
    fun downloadAndInstallManagerApk() = rootPatch.downloadAndInstallManagerApk()

    internal val extractor = ExtractorController(this, app, prefs)
    internal val arb = ArbController(this, app)

    // ---------- Extractor forwarding properties/actions ----------
    val inputMode: String get() = extractor.inputMode
    val localInputPath: String? get() = extractor.localInputPath
    val localInputDisplay: String get() = extractor.localInputDisplay
    val inputUrl: String get() = extractor.inputUrl
    val partitionsText: String get() = extractor.partitionsText
    val listedPartitions: List<PartitionItem> get() = extractor.listedPartitions
    val selectedListedPartitions: Set<String> get() = extractor.selectedListedPartitions
    val threadsText: String get() = extractor.threadsText
    val strictMode: Boolean get() = extractor.strictMode
    val noVerify: Boolean get() = extractor.noVerify
    val printHash: Boolean get() = extractor.printHash
    val sanityCheck: Boolean get() = extractor.sanityCheck
    val showStats: Boolean get() = extractor.showStats
    val otaripperRunning: Boolean get() = extractor.otaripperRunning
    fun updateInputMode(mode: String) = extractor.updateInputMode(mode)
    fun updateInputUrl(url: String) = extractor.updateInputUrl(url)
    fun setThreads(v: String) = extractor.setThreads(v)
    fun setStrict(v: Boolean) = extractor.setStrict(v)
    fun updateNoVerify(v: Boolean) = extractor.updateNoVerify(v)
    fun updatePrintHash(v: Boolean) = extractor.updatePrintHash(v)
    fun setSanity(v: Boolean) = extractor.setSanity(v)
    fun updateShowStats(v: Boolean) = extractor.updateShowStats(v)
    fun updatePartitionsText(v: String) = extractor.updatePartitionsText(v)
    fun toggleListedPartition(name: String) = extractor.toggleListedPartition(name)
    fun clearListedSelection() = extractor.clearListedSelection()
    fun selectAllListed() = extractor.selectAllListed()
    fun clearOtaripperLog() = extractor.clearOtaripperLog()
    fun pickLocalInputUri(uri: Uri) = extractor.pickLocalInputUri(uri)
    fun listPartitions() = extractor.listPartitions()
    fun extract() = extractor.extract()
    fun cancelOtaripper() = extractor.cancelOtaripper()
    fun cleanExtracted() = extractor.cleanExtracted()

    // ---------- ARB forwarding properties/actions ----------
    val arbInput: String get() = arb.arbInput
    val arbRunning: Boolean get() = arb.arbRunning
    val deviceArbSummary: String? get() = arb.deviceArbSummary
    val deviceArbDetails: String? get() = arb.deviceArbDetails
    val deviceKernelArbDetected: Boolean? get() = arb.deviceKernelArbDetected
    val deviceKernelArbEvidence: String? get() = arb.deviceKernelArbEvidence
    fun updateArbInput(v: String) = arb.updateArbInput(v)
    fun clearArbLog() = arb.clearArbLog()
    fun pickArbInputUri(uri: Uri) = arb.pickArbInputUri(uri)
    fun runArbScan() = arb.runArbScan()
    fun cancelArbScan() = arb.cancelArbScan()
    fun scanDeviceArb() = arb.scanDeviceArb()

    internal val flasher = FlasherController(this, app)
    val deviceDetails: DeviceDetails? get() = flasher.deviceDetails
    var slotA: SlotDetails?
        get() = flasher.slotA
        internal set(value) { flasher.slotA = value }
    var slotB: SlotDetails?
        get() = flasher.slotB
        internal set(value) { flasher.slotB = value }
    val selectedSlotSuffix: String get() = flasher.selectedSlotSuffix
    val backups: List<BackupInfo> get() = flasher.backups
    val autoBackupBeforeFlash: Boolean get() = flasher.autoBackupBeforeFlash
    var flasherResult: String?
        get() = flasher.flasherResult
        internal set(value) { flasher.flasherResult = value }
    val lastAk3Name: String? get() = flasher.lastAk3Name
    fun setAutoBackup(v: Boolean) = flasher.setAutoBackup(v)
    fun selectSlot(suffix: String) = flasher.selectSlot(suffix)
    fun clearFlasherLog() = flasher.clearFlasherLog()
    fun clearFlasherResult() = flasher.clearFlasherResult()
    fun currentSlot(): SlotDetails? = flasher.currentSlot()
    fun refreshFlasher() = flasher.refreshFlasher()
    internal fun loadFlasherData() = flasher.loadFlasherData()
    internal fun refreshBackupsOnly() = flasher.refreshBackupsOnly()
    internal fun loadBackupsOnly() = flasher.loadBackupsOnly()
    internal fun requireRoot(): Boolean = flasher.requireRoot()
    fun flashAk3Uri(uri: Uri, useMkbootfs: Boolean) = flasher.flashAk3Uri(uri, useMkbootfs)
    fun flashAk3FromBackup(backup: BackupInfo) = flasher.flashAk3FromBackup(backup)
    fun saveLastAk3AsBackup() = flasher.saveLastAk3AsBackup()
    fun flashImageUri(partition: String, uri: Uri) = flasher.flashImageUri(partition, uri)
    fun flashKsuDriverUri(uri: Uri) = flasher.flashKsuDriverUri(uri)
    fun backupSelected(partitions: Set<String>) = flasher.backupSelected(partitions)
    fun restoreBackup(backup: BackupInfo, partitions: Set<String>) = flasher.restoreBackup(backup, partitions)
    fun deleteBackup(backup: BackupInfo) = flasher.deleteBackup(backup)
    fun vendorDlkmAction(action: String) = flasher.vendorDlkmAction(action)
    fun switchActiveSlot() = flasher.switchActiveSlot()
    fun saveToolLog(tool: String) = flasher.saveToolLog(tool)
    fun saveFlasherLog() = flasher.saveFlasherLog()
    fun saveExtractorLog() = flasher.saveExtractorLog()
    fun reboot(destination: String) = flasher.reboot(destination)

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

    internal fun appendLog(list: MutableList<String>, line: String) {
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

    internal fun clearLog(list: MutableList<String>) {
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

    internal fun s(id: Int, vararg args: Any): String =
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
        internal set
    var flasherRunning by mutableStateOf(false)
        internal set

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

    private var jobActive = false
    private var jobStartedAt = 0L
    @Volatile
    private var pendingStopRunnable: Runnable? = null

    internal fun beginJob(title: String, cancel: (() -> Unit)? = null) {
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

    internal fun endJob() {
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

    var rootKmi by mutableStateOf("")
        internal set

    internal val _updateLog = mutableStateListOf<String>()
    val updateLog: List<String> get() = _updateLog
    internal val updates = UpdatesController(this, app, prefs)
    val updateRunning: Boolean get() = updates.updateRunning
    val helperStatus: String get() = updates.helperStatus
    val apkUpdateSource: String get() = updates.apkUpdateSource
    fun clearUpdateLog() = updates.clearUpdateLog()
    fun updateApkSource(v: String) = updates.updateApkSource(v)
    fun refreshUpdateInfo() = updates.refreshUpdateInfo()
    fun restoreBundledHelpers() = updates.restoreBundledHelpers()
    fun updateKernelFlasherHelpers() = updates.updateKernelFlasherHelpers()
    fun downloadAndInstallApkUpdate() = updates.downloadAndInstallApkUpdate()

}
