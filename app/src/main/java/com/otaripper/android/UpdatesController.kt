package com.otaripper.android

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Helper/helper-update and APK update state. */
internal class UpdatesController(
    private val vm: AppViewModel,
    private val app: android.app.Application,
    private val prefs: SharedPreferences,
) {
    // ---------- Updates state ----------
    var updateRunning by mutableStateOf(false)
        private set
    var helperStatus by mutableStateOf("")
        private set
    var apkUpdateSource by mutableStateOf(prefs.getString("apk_update_source", "").orEmpty())
        private set

    fun clearUpdateLog() { vm.clearLog(vm._updateLog) }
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
            vm.appendLog(vm._updateLog, "Restored bundled KernelFlasher helpers.")
            vm.uiMessage = vm.s(R.string.msg_bundled_restored)
        } catch (e: Throwable) {
            vm.uiMessage = vm.s(R.string.msg_restore_helpers_failed, e.message ?: "")
        }
    }

    fun updateKernelFlasherHelpers() {
        if (updateRunning) { vm.uiMessage = vm.s(R.string.msg_update_running); return }
        updateRunning = true
        vm.appendLog(vm._updateLog, "── Updating KernelFlasher helpers")
        vm.beginJob("Updating KernelFlasher helpers")
        vm.viewModelScope.launch(Dispatchers.IO) {
            try {
                val msg = UpdateManager.updateHelpers(
                    app,
                    log = { vm.appendLog(vm._updateLog, it) }
                )
                refreshUpdateInfo()
                vm.appendLog(vm._updateLog, msg)
                vm.onMain { updateRunning = false; vm.uiMessage = msg }
            } catch (e: Throwable) {
                vm.appendLog(vm._updateLog, "ERROR: ${e.message}")
                vm.onMain { updateRunning = false; vm.uiMessage = vm.s(R.string.msg_helper_update_failed, e.message ?: "") }
            } finally {
                vm.endJob()
            }
        }
    }

    fun downloadAndInstallApkUpdate() {
        if (updateRunning) { vm.uiMessage = vm.s(R.string.msg_update_running); return }
        if (apkUpdateSource.isBlank()) {
            vm.uiMessage = vm.s(R.string.msg_enter_source)
            return
        }
        updateRunning = true
        var lastProgressLog = 0L
        vm.appendLog(vm._updateLog, "── Checking APK update: ${apkUpdateSource.trim()}")
        vm.beginJob("Downloading Ripp-N-Flash update")
        vm.viewModelScope.launch(Dispatchers.IO) {
            try {
                val (file, label) = UpdateManager.downloadApkUpdate(
                    app,
                    apkUpdateSource,
                    log = { vm.appendLog(vm._updateLog, it) },
                    onProgress = { done, total ->
                        val mb = done / (1024 * 1024)
                        if (mb != lastProgressLog) {
                            lastProgressLog = mb
                            if (total > 0) vm.appendLog(vm._updateLog, "Downloaded $mb / ${total / (1024 * 1024)} MiB")
                            else vm.appendLog(vm._updateLog, "Downloaded $mb MiB")
                        }
                    }
                )
                vm.appendLog(vm._updateLog, "Saved update to ${file.absolutePath} ($label)")
                val started = UpdateManager.installApk(app, file)
                vm.onMain {
                    updateRunning = false
                    if (started) {
                        vm.uiMessage = vm.s(R.string.msg_update_ready, label)
                    } else {
                        vm.uiMessage = vm.s(R.string.msg_allow_unknown_sources)
                    }
                }
            } catch (e: Throwable) {
                vm.appendLog(vm._updateLog, "ERROR: ${e.message}")
                vm.onMain { updateRunning = false; vm.uiMessage = vm.s(R.string.msg_update_failed, e.message ?: "") }
            } finally {
                vm.endJob()
            }
        }
    }
}
