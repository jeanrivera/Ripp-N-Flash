package com.otaripper.android

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

/** ARB image/OTA scan and device ARB inspection state. */
internal class ArbController(
    private val vm: AppViewModel,
    private val app: android.app.Application,
) {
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
    fun clearArbLog() { vm.clearLog(vm._arbLog) }

    fun pickArbInputUri(uri: Uri) {
        vm.viewModelScope.launch(Dispatchers.IO) {
            try {
                val file = FileUtil.resolveUriToFile(app, uri, File(app.cacheDir, "incoming"))
                vm.onMain {
                    arbInput = file.absolutePath
                    vm.appendLog(vm._arbLog, "Selected: ${file.absolutePath}")
                }
            } catch (e: Throwable) {
                vm.onMain { vm.uiMessage = vm.s(R.string.msg_failed_open_file, e.message ?: "") }
            }
        }
    }

    fun runArbScan() {
        if (arbRunning) return
        val input = arbInput.trim()
        if (input.isEmpty()) { vm.uiMessage = vm.s(R.string.msg_select_arb_input); return }
        val cwd = vm.workingFolder.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.isDirectory } ?: app.filesDir
        arbRunning = true
        arbProcess = null
        vm.appendLog(vm._arbLog, "── Running ARB scan: $input")
        vm.beginJob("Scanning ARB metadata") { cancelArbScan() }
        vm.viewModelScope.launch(Dispatchers.IO) {
            try {
                val code = OtaripperRunner.run(
                    context = app,
                    args = listOf("arbscan", "-n", input),
                    workingDir = cwd,
                    onLine = { line -> vm.appendLog(vm._arbLog, line) },
                    registerProcess = { arbProcess = it }
                )
                vm.appendLog(vm._arbLog, "[exit code $code]")
                vm.onMain {
                    arbRunning = false
                    if (code == 0) vm.uiMessage = vm.s(R.string.msg_arb_ok) else vm.uiMessage = vm.s(R.string.msg_arb_failed, code)
                }
            } catch (e: Throwable) {
                vm.appendLog(vm._arbLog, "ERROR: ${e.message}")
                vm.onMain { arbRunning = false }
            } finally {
                arbProcess = null
                vm.endJob()
            }
        }
    }

    fun cancelArbScan() {
        try { arbProcess?.destroy() } catch (_: Throwable) {}
    }

    fun scanDeviceArb() {
        if (arbRunning) return
        if (vm.rootStatus != RootStatus.GRANTED) {
            vm.uiMessage = vm.s(R.string.msg_device_arb_root)
            return
        }
        arbRunning = true
        arbProcess = null
        deviceArbSummary = null
        deviceArbDetails = null
        deviceKernelArbDetected = null
        deviceKernelArbEvidence = null
        vm.appendLog(vm._arbLog, "── Checking device ARB on active slot")
        vm.beginJob("Checking device ARB") { cancelArbScan() }
        vm.viewModelScope.launch(Dispatchers.IO) {
            var tmp: File? = null
            try {
                val slotOut = RootShell.run("getprop ro.boot.slot_suffix", timeoutSeconds = 10, mountMaster = false).output
                val slot = slotOut.lines().map { it.trim() }.firstOrNull { it.startsWith("_") }.orEmpty()
                vm.onMain { vm.appendLog(vm._arbLog, "Active slot: ${slot.ifEmpty { "default" }}") }

                // Read-only detection of Oppo/OnePlus kernel-level ARB (TrustZone/RPMB rollback).
                // NEVER write to /sys/kernel/dload/update_arb: writing 1 advances the TZ rollback version.
                vm.onMain { vm.appendLog(vm._arbLog, "Checking kernel-level ARB mechanism (read-only)…") }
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
                vm.onMain {
                    deviceKernelArbDetected = kernelDetected
                    deviceKernelArbEvidence = kernelEvidenceText
                    if (kernelDetected) {
                        vm.appendLog(vm._arbLog, "Kernel-level ARB detected: $kernelEvidenceText")
                    } else {
                        vm.appendLog(vm._arbLog, "Kernel-level ARB not detected in current kernel.")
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
                    vm.onMain { vm.appendLog(vm._arbLog, "Reading $dev …") }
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
                        vm.onMain { vm.appendLog(vm._arbLog, "Failed reading $dev: ${e.message}") }
                        try { f.delete() } catch (_: Throwable) {}
                        tmp = null
                        continue
                    }
                    val code = proc.waitFor()
                    errThread.join(1000)
                    if (code != 0 || f.length() == 0L) {
                        vm.onMain { vm.appendLog(vm._arbLog, "Could not read $dev (exit $code): ${errBuf.toString().trim()}") }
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
                            vm.appendLog(vm._arbLog, line)
                        },
                        registerProcess = { arbProcess = it }
                    )
                    vm.appendLog(vm._arbLog, "[arbscan exit $rc]")
                    if (rc == 0) {
                        val full = synchronized(outLines) { outLines.joinToString("\n") }
                        val arb = Regex("ARB Index\\s*:\\s*(\\d+)").find(full)?.groupValues?.get(1)
                        val major = Regex("Major Version\\s*:\\s*(\\d+)").find(full)?.groupValues?.get(1)
                        val minor = Regex("Minor Version\\s*:\\s*(\\d+)").find(full)?.groupValues?.get(1)
                        if (arb != null) {
                            foundArb = arb
                            foundDetails = vm.s(R.string.arb_details, major ?: "?", minor ?: "?", dev.substringAfterLast('/'))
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
                vm.onMain {
                    if (arb != null) {
                        deviceArbSummary = "ARB $arb"
                        deviceArbDetails = det
                        vm.appendLog(vm._arbLog, "✔ Device ARB index: $arb (${det ?: ""})")
                    } else {
                        deviceArbSummary = null
                        deviceArbDetails = null
                        vm.appendLog(vm._arbLog, "ARB metadata not found in this device's bootloader partitions.")
                        vm.uiMessage = vm.s(R.string.msg_device_arb_not_found)
                    }
                    arbRunning = false
                }
            } catch (e: Throwable) {
                vm.appendLog(vm._arbLog, "ERROR: ${e.message}")
                vm.onMain { arbRunning = false; vm.uiMessage = vm.s(R.string.msg_device_arb_failed, e.message ?: "") }
            } finally {
                try { tmp?.delete() } catch (_: Throwable) {}
                arbProcess = null
                vm.endJob()
            }
        }
    }


}
