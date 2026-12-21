package com.otaripper.android

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

/** Kernel Flasher slot/device state, backup/restore, flashing, logs, and reboot actions. */
internal class FlasherController(
    private val vm: AppViewModel,
    private val app: android.app.Application,
) {
    // ---------- Kernel Flasher state ----------
    var deviceDetails by mutableStateOf<DeviceDetails?>(null)
        private set
    var slotA by mutableStateOf<SlotDetails?>(null)
        internal set
    var slotB by mutableStateOf<SlotDetails?>(null)
        internal set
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


    fun setAutoBackup(v: Boolean) { autoBackupBeforeFlash = v }

    fun selectSlot(suffix: String) {
        selectedSlotSuffix = suffix
        if (vm.rootStatus != RootStatus.GRANTED || vm.flasherRefreshing || vm.flasherRunning) return
        val details = deviceDetails ?: return
        val loaded = when (suffix) {
            "_b" -> slotB
            else -> slotA
        }
        if (loaded != null) return
        vm.flasherRefreshing = true
        vm.appendLog(vm._flasherLog, "Inspecting slot ${suffix.ifEmpty { "default" }}…")
        vm.viewModelScope.launch(Dispatchers.IO) {
            val d = try { FlasherManager.refreshSlot(app, suffix, details.slotSuffix) } catch (e: Throwable) {
                null
            }
            vm.onMain {
                if (d != null) {
                    if (d.error != null) vm.appendLog(vm._flasherLog, "Slot ${suffix.ifEmpty { "default" }}: ${d.error}")
                    if (suffix == "_b") slotB = d else slotA = d
                }
                vm.flasherRefreshing = false
            }
        }
    }
    fun clearFlasherLog() { vm.clearLog(vm._flasherLog) }
    fun clearFlasherResult() { flasherResult = null }

    fun currentSlot(): SlotDetails? = when (selectedSlotSuffix) {
        "_a" -> slotA
        "_b" -> slotB
        else -> slotA
    }

    fun loadFlasherData() {
        if (vm.rootStatus != RootStatus.GRANTED) return
        if (vm.flasherRefreshing) return
        vm.flasherRefreshing = true
        vm.appendLog(vm._flasherLog, "Inspecting device and partitions…")
        vm.viewModelScope.launch(Dispatchers.IO) {
            try {
                try {
                    Helpers.ensurePrepared(app)
                } catch (e: Throwable) {
                    vm.appendLog(vm._flasherLog, "Helper setup failed: ${e.message}")
                    throw e
                }
                val details = FlasherManager.readDeviceDetails(app)
                val kmi = try { RootPatcher.detectKmi() } catch (_: Throwable) { "" }
                vm.onMain {
                    vm.rootKmi = kmi
                    vm.refreshRootOnlineInfo()
                }
                val suffixes = if (details.isAb) listOf("_a", "_b") else listOf("")
                val defaultSuffix = if (details.isAb) {
                    if (details.slotSuffix == "_a") "_b" else "_a"
                } else ""
                val targetSuffix = if (selectedSlotSuffix in suffixes) selectedSlotSuffix else defaultSuffix
                val selectedDetails = FlasherManager.refreshSlot(app, targetSuffix, details.slotSuffix)
                if (selectedDetails.error != null) {
                    vm.appendLog(vm._flasherLog, "Slot ${targetSuffix.ifEmpty { "default" }}: ${selectedDetails.error}")
                }
                val bk = if (vm.workingFolder.isNotBlank()) {
                    try { FlasherManager.listBackups(vm.workingFolder) } catch (_: Throwable) { emptyList() }
                } else emptyList()
                vm.onMain {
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
                    vm.flasherRefreshing = false
                    vm.appendLog(vm._flasherLog, "Device info refreshed.")
                }
            } catch (e: Throwable) {
                vm.appendLog(vm._flasherLog, "Refresh error: ${e.message}")
                vm.onMain { vm.flasherRefreshing = false }
            }
        }
    }

    fun refreshFlasher() {
        if (vm.rootStatus != RootStatus.GRANTED) { vm.refreshRoot(); return }
        loadFlasherData()
    }

    internal fun refreshBackupsOnly() {
        if (vm.workingFolder.isBlank()) { vm.onMain { backups = emptyList() }; return }
        vm.viewModelScope.launch(Dispatchers.IO) {
            val bk = try { FlasherManager.listBackups(vm.workingFolder) } catch (_: Throwable) { emptyList() }
            vm.onMain { backups = bk }
        }
    }

    internal fun loadBackupsOnly() = refreshBackupsOnly()

    internal fun requireRoot(): Boolean {
        if (vm.rootStatus != RootStatus.GRANTED) {
            vm.appendLog(vm._flasherLog, "Root access required.")
            vm.uiMessage = vm.s(R.string.msg_root_required_flasher)
            return false
        }
        return true
    }

    private fun runFlasherJob(title: String, block: () -> String?) {
        if (vm.flasherRunning) { vm.uiMessage = vm.s(R.string.msg_another_flasher_job); return }
        if (!requireRoot()) return
        vm.flasherRunning = true
        flasherResult = null
        vm.appendLog(vm._flasherLog, "── $title")
        vm.beginJob(title)
        vm.viewModelScope.launch(Dispatchers.IO) {
            var result: String? = null
            try {
                result = block()
            } catch (e: Throwable) {
                vm.appendLog(vm._flasherLog, "ERROR: ${e.message}")
                result = vm.s(R.string.msg_flash_failed, e.message ?: "")
            } finally {
                val finalResult = result
                vm.onMain {
                    vm.flasherRunning = false
                    if (finalResult != null) flasherResult = finalResult
                }
                vm.endJob()
            }
        }
    }

    private fun autoBackupParts(parts: Set<String>, slot: SlotDetails): Boolean {
        if (!autoBackupBeforeFlash) return true
        if (vm.workingFolder.isBlank()) {
            vm.appendLog(vm._flasherLog, "Working folder not set; skipping auto-backup.")
            return true
        }
        val available = slot.availablePartitions.map { it.name }.toSet()
        val toBackup = parts.filter { it in available }.toSet()
        if (toBackup.isEmpty()) return true
        vm.appendLog(vm._flasherLog, "Auto-backup before flash: ${toBackup.joinToString(", ")}")
        FlasherManager.createBackup(
            app, vm.workingFolder, slot, toBackup,
            log = { vm.appendLog(vm._flasherLog, it) },
            onProgress = null
        )
        refreshBackupsOnly()
        return true
    }

    fun flashAk3Uri(uri: Uri, useMkbootfs: Boolean) {
        if (!requireRoot()) return
        if (vm.flasherRunning) { vm.uiMessage = vm.s(R.string.msg_another_flasher_job); return }
        vm.viewModelScope.launch(Dispatchers.IO) {
            var file: File? = null
            var temp = false
            try {
                file = FileUtil.resolveUriToFile(app, uri, File(app.cacheDir, "incoming"))
                temp = file.absolutePath.startsWith(app.cacheDir.absolutePath + File.separator)
                val f = file
                vm.onMain { lastAk3Name = f.name }
                runFlasherJobOnCurrentThread("Flashing AK3 zip ${f.name}", f, temp, useMkbootfs)
            } catch (e: Throwable) {
                vm.onMain { vm.uiMessage = vm.s(R.string.msg_open_ak3_failed, e.message ?: "") }
            }
        }
    }

    private fun runFlasherJobOnCurrentThread(title: String, zip: File, temp: Boolean, useMkbootfs: Boolean) {
        val slot = currentSlot()
        val details = deviceDetails
        if (slot == null || details == null) { vm.uiMessage = vm.s(R.string.msg_device_info_not_ready); return }
        vm.flasherRunning = true
        flasherResult = null
        vm.appendLog(vm._flasherLog, "── $title")
        vm.beginJob(title)
        var result: String? = null
        try {
            lastAk3File = zip
            val parts = setOf("boot", "dtbo", "init_boot", "recovery", "vbmeta", "vendor_boot", "vendor_kernel_boot")
            if (autoBackupBeforeFlash) autoBackupParts(parts, slot)
            val ok = FlasherManager.flashAk3(
                context = app,
                workingFolder = vm.workingFolder.takeIf { it.isNotBlank() },
                zip = zip,
                slotSuffix = selectedSlotSuffix,
                activeSuffix = details.slotSuffix,
                useMkbootfs = useMkbootfs,
                log = { vm.appendLog(vm._flasherLog, it) },
                autoBackup = false,
                slot = slot,
            )
            if (ok) {
                result = if (selectedSlotSuffix != details.slotSuffix && details.isAb) {
                    vm.s(R.string.msg_ak3_inactive, selectedSlotSuffix)
                } else vm.s(R.string.msg_ak3_ok)
            } else result = vm.s(R.string.msg_ak3_failed)
            if (ok) {
                vm.appendLog(vm._flasherLog, "Refreshing slot info…")
                val refreshed = FlasherManager.refreshSlot(app, selectedSlotSuffix, details.slotSuffix)
                vm.onMain {
                    if (selectedSlotSuffix == "_b") slotB = refreshed else slotA = refreshed
                }
            }
        } catch (e: Throwable) {
            vm.appendLog(vm._flasherLog, "ERROR: ${e.message}")
            result = vm.s(R.string.msg_flash_failed, e.message ?: "")
        } finally {
            if (temp) try { zip.delete() } catch (_: Throwable) {}
            val finalResult = result
            vm.onMain {
                vm.flasherRunning = false
                if (finalResult != null) flasherResult = finalResult
            }
            vm.endJob()
        }
    }

    fun flashAk3FromBackup(backup: BackupInfo) {
        if (vm.workingFolder.isBlank()) { vm.uiMessage = vm.s(R.string.msg_select_folder_first); return }
        val file = File("$vm.workingFolder/KernelFlasher/backups/${backup.name}/${backup.filename ?: "ak3.zip"}")
        if (!file.exists()) { vm.uiMessage = vm.s(R.string.msg_backup_ak3_missing); return }
        runFlasherJob("Flashing AK3 zip from backup ${backup.name}") {
            val slot = currentSlot() ?: throw IllegalStateException("Slot info not ready")
            val details = deviceDetails ?: throw IllegalStateException("Device info not ready")
            lastAk3File = file
            vm.onMain { lastAk3Name = file.name }
            val ok = FlasherManager.flashAk3(
                app, vm.workingFolder, file, selectedSlotSuffix, details.slotSuffix, false,
                { vm.appendLog(vm._flasherLog, it) }, null, false, slot
            )
            if (ok) vm.s(R.string.msg_ak3_ok) else vm.s(R.string.msg_ak3_failed)
        }
    }

    fun saveLastAk3AsBackup() {
        val f = lastAk3File
        if (f == null || !f.exists()) { vm.uiMessage = vm.s(R.string.msg_no_ak3_session); return }
        if (vm.workingFolder.isBlank()) { vm.uiMessage = vm.s(R.string.msg_select_folder_first); return }
        runFlasherJob("Saving AK3 zip as backup") {
            val slot = currentSlot() ?: throw IllegalStateException("Slot info not ready")
            FlasherManager.backupAk3Zip(app, vm.workingFolder, slot, f) { vm.appendLog(vm._flasherLog, it) }
            refreshBackupsOnly()
            vm.s(R.string.msg_ak3_backup_saved)
        }
    }

    fun flashImageUri(partition: String, uri: Uri) {
        if (!requireRoot()) return
        if (vm.flasherRunning) { vm.uiMessage = vm.s(R.string.msg_another_flasher_job); return }
        vm.viewModelScope.launch(Dispatchers.IO) {
            var file: File? = null
            var temp = false
            try {
                file = FileUtil.resolveUriToFile(app, uri, File(app.cacheDir, "incoming"))
                temp = file.absolutePath.startsWith(app.cacheDir.absolutePath + File.separator)
                val f = file
                val slot = currentSlot()
                val details = deviceDetails
                if (slot == null || details == null) { vm.onMain { vm.uiMessage = vm.s(R.string.msg_device_info_not_ready_simple) }; return@launch }
                vm.flasherRunning = true
                flasherResult = null
                vm.appendLog(vm._flasherLog, "── Flashing $partition to slot ${selectedSlotSuffix.ifEmpty { "default" }} (${f.name})")
                vm.beginJob("Flashing $partition")
                var result: String? = null
                try {
                    if (autoBackupBeforeFlash) autoBackupParts(setOf(partition), slot)
                    val hash = FlasherManager.flashImageFile(
                        app, f, partition, selectedSlotSuffix,
                        log = { vm.appendLog(vm._flasherLog, it) },
                        onProgress = null
                    )
                    vm.appendLog(vm._flasherLog, "Flash complete (SHA-256 $hash).")
                    result = vm.s(R.string.msg_part_flashed, partition, if (selectedSlotSuffix.isEmpty()) vm.s(R.string.default_lower) else selectedSlotSuffix)
                    if (selectedSlotSuffix != details.slotSuffix && details.isAb) {
                        result = vm.s(R.string.msg_part_flashed_inactive, partition, selectedSlotSuffix)
                    }
                } catch (e: Throwable) {
                    vm.appendLog(vm._flasherLog, "ERROR: ${e.message}")
                    result = vm.s(R.string.msg_flash_failed, e.message ?: "")
                } finally {
                    if (temp) try { f.delete() } catch (_: Throwable) {}
                    val finalResult = result
                    vm.onMain {
                        vm.flasherRunning = false
                        if (finalResult != null) flasherResult = finalResult
                    }
                    vm.endJob()
                }
            } catch (e: Throwable) {
                vm.onMain { vm.uiMessage = vm.s(R.string.msg_open_image_failed, e.message ?: "") }
            }
        }
    }

    fun flashKsuDriverUri(uri: Uri) {
        if (!requireRoot()) return
        if (vm.flasherRunning) { vm.uiMessage = vm.s(R.string.msg_another_flasher_job); return }
        vm.viewModelScope.launch(Dispatchers.IO) {
            var file: File? = null
            var temp = false
            try {
                file = FileUtil.resolveUriToFile(app, uri, File(app.cacheDir, "incoming"))
                temp = file.absolutePath.startsWith(app.cacheDir.absolutePath + File.separator)
                val f = file
                val slot = currentSlot() ?: run { vm.onMain { vm.uiMessage = vm.s(R.string.msg_device_info_not_ready_simple) }; return@launch }
                val details = deviceDetails ?: run { vm.onMain { vm.uiMessage = vm.s(R.string.msg_device_info_not_ready_simple) }; return@launch }
                vm.flasherRunning = true
                flasherResult = null
                vm.appendLog(vm._flasherLog, "── Flashing KernelSU LKM driver ${f.name}")
                vm.beginJob("Patching boot with KernelSU")
                var result: String? = null
                try {
                    val ok = FlasherManager.flashKsuDriver(
                        app, vm.workingFolder.takeIf { it.isNotBlank() }, f, slot, details.slotSuffix,
                        { vm.appendLog(vm._flasherLog, it) }
                    )
                    result = if (ok) vm.s(R.string.msg_ksu_ok) else vm.s(R.string.msg_ksu_failed)
                } catch (e: Throwable) {
                    vm.appendLog(vm._flasherLog, "ERROR: ${e.message}")
                    result = vm.s(R.string.msg_flash_failed, e.message ?: "")
                } finally {
                    if (temp) try { f.delete() } catch (_: Throwable) {}
                    val finalResult = result
                    vm.onMain {
                        vm.flasherRunning = false
                        if (finalResult != null) flasherResult = finalResult
                    }
                    vm.endJob()
                }
            } catch (e: Throwable) {
                vm.onMain { vm.uiMessage = vm.s(R.string.msg_open_driver_failed, e.message ?: "") }
            }
        }
    }


    fun backupSelected(partitions: Set<String>) {
        if (vm.workingFolder.isBlank()) { vm.uiMessage = vm.s(R.string.msg_select_folder_first); return }
        if (partitions.isEmpty()) { vm.uiMessage = vm.s(R.string.msg_select_partition); return }
        runFlasherJob("Backing up selected partitions") {
            val slot = currentSlot() ?: throw IllegalStateException("Slot info not ready")
            val info = FlasherManager.createBackup(
                app, vm.workingFolder, slot, partitions,
                log = { vm.appendLog(vm._flasherLog, it) },
                onProgress = null
            )
            refreshBackupsOnly()
            vm.s(R.string.msg_backup_saved, info.name)
        }
    }

    fun restoreBackup(backup: BackupInfo, partitions: Set<String>) {
        if (vm.workingFolder.isBlank()) { vm.uiMessage = vm.s(R.string.msg_select_folder_first); return }
        if (partitions.isEmpty()) { vm.uiMessage = vm.s(R.string.msg_select_partition_restore); return }
        runFlasherJob("Restoring backup ${backup.name}") {
            val details = deviceDetails ?: throw IllegalStateException("Device info not ready")
            FlasherManager.restoreBackup(
                app, vm.workingFolder, backup, selectedSlotSuffix, partitions,
                log = { vm.appendLog(vm._flasherLog, it) },
                onProgress = null
            )
            val refreshed = FlasherManager.refreshSlot(app, selectedSlotSuffix, details.slotSuffix)
            vm.onMain { if (selectedSlotSuffix == "_b") slotB = refreshed else slotA = refreshed }
            vm.s(R.string.msg_backup_restored, backup.name)
        }
    }

    fun deleteBackup(backup: BackupInfo) {
        if (vm.workingFolder.isBlank()) return
        if (vm.flasherRunning) return
        runFlasherJob("Deleting backup ${backup.name}") {
            FlasherManager.deleteBackup(vm.workingFolder, backup)
            refreshBackupsOnly()
            vm.s(R.string.msg_backup_deleted, backup.name)
        }
    }

    fun vendorDlkmAction(action: String) {
        runFlasherJob("Vendor DLKM: $action") {
            val details = deviceDetails ?: throw IllegalStateException("Device info not ready")
            FlasherManager.vendorDlkmAction(app, selectedSlotSuffix, action) { vm.appendLog(vm._flasherLog, it) }
            val refreshed = FlasherManager.refreshSlot(app, selectedSlotSuffix, details.slotSuffix)
            vm.onMain { if (selectedSlotSuffix == "_b") slotB = refreshed else slotA = refreshed }
            "vendor_dlkm $action done."
        }
    }

    fun switchActiveSlot() {
        val details = deviceDetails ?: return
        if (!details.isAb) { vm.uiMessage = vm.s(R.string.msg_not_ab); return }
        val target = if (details.slotSuffix == "_a") "b" else "a"
        runFlasherJob("Switching active slot to $target") {
            val ok = FlasherManager.switchSlot(app, target) { vm.appendLog(vm._flasherLog, it) }
            if (ok) vm.s(R.string.msg_slot_switched, target) else vm.s(R.string.msg_slot_switch_failed)
        }
    }

    fun saveToolLog(tool: String) {
        if (vm.workingFolder.isBlank()) { vm.uiMessage = vm.s(R.string.msg_select_folder_first); return }
        runFlasherJob("Saving $tool log") {
            val path = when (tool) {
                "dmesg" -> FlasherManager.saveDmesg(vm.workingFolder) { vm.appendLog(vm._flasherLog, it) }
                "logcat" -> FlasherManager.saveLogcat(vm.workingFolder) { vm.appendLog(vm._flasherLog, it) }
                "ramoops" -> FlasherManager.saveRamoops(vm.workingFolder) { vm.appendLog(vm._flasherLog, it) }
                else -> throw IllegalArgumentException("Unknown log type")
            }
            vm.s(R.string.msg_log_saved, path)
        }
    }

    fun saveFlasherLog() {
        if (vm.workingFolder.isBlank()) { vm.uiMessage = vm.s(R.string.msg_select_folder_first); return }
        try {
            val path = FlasherManager.saveTextLog(vm.workingFolder, "flasher-log", vm._flasherLog.joinToString("\n"))
            vm.appendLog(vm._flasherLog, "Log saved to $path")
            vm.uiMessage = vm.s(R.string.msg_log_saved_plain, path)
        } catch (e: Throwable) {
            vm.uiMessage = vm.s(R.string.msg_save_log_failed, e.message ?: "")
        }
    }

    fun saveExtractorLog() {
        if (vm.workingFolder.isBlank()) { vm.uiMessage = vm.s(R.string.msg_select_folder_first); return }
        try {
            val path = FlasherManager.saveTextLog(vm.workingFolder, "otaripper-log", vm._otaripperLog.joinToString("\n"))
            vm.uiMessage = vm.s(R.string.msg_log_saved_plain, path)
        } catch (e: Throwable) {
            vm.uiMessage = vm.s(R.string.msg_save_log_failed, e.message ?: "")
        }
    }

    fun reboot(destination: String) {
        if (!requireRoot()) return
        vm.appendLog(vm._flasherLog, "Rebooting to ${if (destination == "system") "system" else destination}…")
        FlasherManager.reboot(destination)
        flasherResult = vm.s(R.string.msg_reboot_requested, LocaleHelper.wrap(app).getString(rebootDestRes(destination)))
    }


}
