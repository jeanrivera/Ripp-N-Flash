package com.otaripper.android

import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/** Extractor selection, partition listing, extraction, cancellation, and cleanup state. */
internal class ExtractorController(
    private val vm: AppViewModel,
    private val app: android.app.Application,
    private val prefs: SharedPreferences,
) {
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
    fun clearOtaripperLog() { vm.clearLog(vm._otaripperLog) }

    fun pickLocalInputUri(uri: Uri) {
        vm.viewModelScope.launch(Dispatchers.IO) {
            try {
                val file = FileUtil.resolveUriToFile(app, uri, File(app.cacheDir, "incoming"))
                vm.onMain {
                    localInputPath = file.absolutePath
                    localInputDisplay = file.absolutePath
                    inputMode = "local"
                    listedPartitions = emptyList()
                    selectedListedPartitions = emptySet()
                    vm.appendLog(vm._otaripperLog, "Input selected: ${file.absolutePath}")
                    listPartitions()
                }
            } catch (e: Throwable) {
                vm.onMain { vm.uiMessage = vm.s(R.string.msg_failed_open_file, e.message ?: "") }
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

    fun listPartitions() {
        if (otaripperRunning) return
        val input = currentInput() ?: run { vm.uiMessage = vm.s(R.string.msg_select_ota); return }
        val cwd = vm.workingFolder.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.isDirectory }
            ?: app.filesDir
        otaripperRunning = true
        extractProcess = null
        listedPartitions = emptyList()
        selectedListedPartitions = emptySet()
        vm.appendLog(vm._otaripperLog, "── Listing partitions: $input")
        vm.beginJob("Listing partitions") { cancelOtaripper() }
        vm.viewModelScope.launch(Dispatchers.IO) {
            try {
                val found = LinkedHashMap<String, PartitionItem>()
                val nameRe = Regex("^[A-Za-z0-9_.-]+$")
                val code = OtaripperRunner.run(
                    context = app,
                    args = listOf("--list", input),
                    workingDir = cwd,
                    onLine = { line ->
                        vm.appendLog(vm._otaripperLog, line)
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
                vm.appendLog(vm._otaripperLog, "[exit code $code]")
                vm.onMain {
                    listedPartitions = found.values.toList()
                    selectedListedPartitions = found.keys.toSet()
                    otaripperRunning = false
                    if (found.isNotEmpty()) {
                        vm.appendLog(vm._otaripperLog, "Loaded ${found.size} partition(s); all selected by default.")
                    }
                    vm.refreshFreeSpace()
                }
            } catch (e: Throwable) {
                vm.appendLog(vm._otaripperLog, "ERROR: ${e.message}")
                vm.onMain { otaripperRunning = false }
            } finally {
                extractProcess = null
                vm.endJob()
            }
        }
    }

    fun extract() {
        if (otaripperRunning) return
        if (vm.workingFolder.isBlank()) { vm.uiMessage = vm.s(R.string.msg_select_folder_first); return }
        val wd = File(vm.workingFolder)
        if (!wd.exists() || !wd.isDirectory) { vm.uiMessage = vm.s(R.string.msg_folder_missing, vm.workingFolder); return }
        val input = currentInput() ?: run { vm.uiMessage = vm.s(R.string.msg_select_ota); return }
        val threads = threadsText.trim().toIntOrNull() ?: 0
        if (threadsText.isNotBlank() && (threads < 0 || threads > 256)) {
            vm.uiMessage = vm.s(R.string.msg_threads_invalid); return
        }
        val args = ArrayList<String>()
        args.add(input)
        args.add("-o"); args.add(vm.workingFolder)
        args.add("-n")
        val manual = partitionsText.trim()
        if (manual.isEmpty() && listedPartitions.isNotEmpty() && selectedListedPartitions.isEmpty()) {
            otaripperRunning = false
            vm.uiMessage = vm.s(R.string.msg_select_at_least_one)
            return
        }
        val parts = manual.takeIf { it.isNotEmpty() }
            ?: selectedListedPartitions.takeIf { it.isNotEmpty() }?.joinToString(",")
        if (manual.isEmpty() && listedPartitions.isNotEmpty()) {
            val needed = listedPartitions.filter { it.name in selectedListedPartitions }.sumOf { it.bytes }
            vm.refreshFreeSpace()
            if (needed > 0L && vm.freeSpaceBytes > 0L && needed > vm.freeSpaceBytes) {
                otaripperRunning = false
                vm.uiMessage = vm.s(R.string.msg_not_enough_space, vm.workingFolder, formatBytes(needed), formatBytes(vm.freeSpaceBytes))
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
        vm.appendLog(vm._otaripperLog, "── Starting extraction")
        vm.appendLog(vm._otaripperLog, "> otaripper ${args.joinToString(" ")}")
        vm.beginJob("Extracting partitions") { cancelOtaripper() }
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
                        vm.s(R.string.notification_extracting_progress, formatBytes(done), formatBytes(expectedBytes), pct ?: 0)
                    } else {
                        vm.s(R.string.notification_extracting_size, formatBytes(done))
                    }
                    if (text != lastText) {
                        lastText = text
                        JobForegroundService.update(app, vm.s(R.string.notification_extracting), text, pct)
                    }
                    Thread.sleep(1500)
                } catch (_: InterruptedException) {
                    break
                } catch (_: Throwable) {
                    try { Thread.sleep(500) } catch (_: InterruptedException) { break }
                }
            }
        }.also { it.start() }
        vm.viewModelScope.launch(Dispatchers.IO) {
            try {
                val code = OtaripperRunner.run(
                    context = app,
                    args = args,
                    workingDir = wd,
                    onLine = { line -> vm.appendLog(vm._otaripperLog, line) },
                    registerProcess = { extractProcess = it }
                )
                vm.appendLog(vm._otaripperLog, "[exit code $code]")
                vm.onMain {
                    otaripperRunning = false
                    vm.refreshFreeSpace()
                    if (code == 0) {
                        vm.uiMessage = vm.s(R.string.msg_extraction_ok)
                        JobForegroundService.notifyExtractionSuccess(
                            app,
                            vm.s(R.string.notification_extraction_success_title),
                            vm.s(R.string.notification_extraction_success_text)
                        )
                    } else {
                        vm.uiMessage = vm.s(R.string.msg_extraction_failed, code)
                    }
                }
            } catch (e: Throwable) {
                vm.appendLog(vm._otaripperLog, "ERROR: ${e.message}")
                vm.onMain { otaripperRunning = false; vm.uiMessage = vm.s(R.string.msg_extraction_error, e.message ?: "") }
            } finally {
                progressRunning.set(false)
                progressThread.interrupt()
                try { progressThread.join(1000) } catch (_: InterruptedException) {}
                extractProcess = null
                vm.endJob()
            }
        }
    }

    fun cancelOtaripper() {
        val p = extractProcess
        if (p != null) {
            vm.appendLog(vm._otaripperLog, "Cancelling…")
            try { p.destroy() } catch (_: Throwable) {}
        }
    }

    fun cleanExtracted() {
        if (otaripperRunning) return
        if (vm.workingFolder.isBlank()) { vm.uiMessage = vm.s(R.string.msg_select_folder_first); return }
        val wd = File(vm.workingFolder)
        if (!wd.exists() || !wd.isDirectory) { vm.uiMessage = vm.s(R.string.msg_folder_missing_simple); return }
        otaripperRunning = true
        vm.appendLog(vm._otaripperLog, "── Cleaning extracted_* folders in $vm.workingFolder")
        vm.beginJob("Cleaning extracted folders")
        vm.viewModelScope.launch(Dispatchers.IO) {
            try {
                val code = OtaripperRunner.run(
                    context = app,
                    args = listOf("clean", "-o", vm.workingFolder),
                    workingDir = wd,
                    feedStdin = "y\n",
                    onLine = { line -> vm.appendLog(vm._otaripperLog, line) }
                )
                vm.appendLog(vm._otaripperLog, "[exit code $code]")
                vm.onMain { otaripperRunning = false; vm.refreshFreeSpace() }
            } catch (e: Throwable) {
                vm.appendLog(vm._otaripperLog, "ERROR: ${e.message}")
                vm.onMain { otaripperRunning = false }
            } finally {
                vm.endJob()
            }
        }
    }


}
