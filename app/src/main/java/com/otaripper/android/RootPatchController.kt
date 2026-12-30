package com.otaripper.android

import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File

/** Root solution selection, online source lookup, image selection, patching, and manager APK actions. */
internal class RootPatchController(
    private val vm: AppViewModel,
    private val app: android.app.Application,
    private val prefs: SharedPreferences,
) {
    // ---------- Root solution patching state ----------
    var rootSolutionId by mutableStateOf(
        prefs.getString("root_solution_id", RootSolutionCatalog.all.first().id) ?: RootSolutionCatalog.all.first().id
    )
        private set
    var rootChannelId by mutableStateOf(prefs.getString("root_channel_id", "release") ?: "release")
        private set
    var rootTargetPartition by mutableStateOf(prefs.getString("root_target_partition", "init_boot") ?: "init_boot")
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
        val kmi = vm.rootKmi
        rootOnlineJob?.cancel()
        if (channel == RootChannel.DEV_CI && token.isBlank()) {
            rootOnlineChecking = false
            rootOnlineInfo = vm.s(R.string.root_online_ci_token)
            return
        }
        rootOnlineChecking = true
        rootOnlineInfo = vm.s(R.string.root_online_checking)
        rootOnlineJob = vm.viewModelScope.launch(Dispatchers.IO) {
            val self = coroutineContext[Job]
            try {
                val summary = RootPatcher.fetchChannelSummary(solution, channel, token, kmi, useCache = !force)
                vm.onMain {
                    if (rootSolution.id == solution.id && rootChannel == channel) {
                        rootOnlineInfo = vm.s(R.string.root_online_ready, summary)
                        rootOnlineChecking = false
                    }
                }
            } catch (e: CancellationException) {
                // A cancelled refresh must not leave the spinner stuck; only
                // reset when no newer refresh job replaced this one.
                vm.onMain {
                    if (rootOnlineJob === self && rootSolution.id == solution.id && rootChannel == channel) {
                        rootOnlineChecking = false
                    }
                }
                throw e
            } catch (e: Throwable) {
                vm.onMain {
                    if (rootSolution.id == solution.id && rootChannel == channel) {
                        rootOnlineInfo = vm.s(R.string.root_online_failed, e.message ?: "")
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
        vm.viewModelScope.launch(Dispatchers.IO) {
            try {
                val file = FileUtil.resolveUriToFile(app, uri, File(app.cacheDir, "root_input"))
                val probe = RootPatcher.probeBootImage(app, file)
                vm.appendLog(vm._flasherLog, "Selected image ${file.name}: ${probe.partition}" +
                    (if (probe.detectedKmi.isNotBlank()) ", KMI ${probe.detectedKmi}" else ", KMI not detected"))
                vm.onMain {
                    rootSourceImagePath = file.absolutePath
                    rootSourceImageName = file.name
                    rootSourcePartition = probe.partition
                    rootSourceIsVendor = probe.isVendorBoot
                    rootFileKmi = probe.detectedKmi
                    rootKmiManual = ""
                    rootFileProbing = false
                }
            } catch (e: Throwable) {
                vm.onMain {
                    rootFileProbing = false
                    vm.uiMessage = vm.s(R.string.msg_root_invalid_image, e.message ?: "")
                }
            }
        }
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
        if (!vm.requireRoot()) return
        if (vm.flasherRunning) { vm.uiMessage = vm.s(R.string.msg_another_flasher_job); return }
        if (!flash && vm.workingFolder.isBlank()) {
            vm.uiMessage = vm.s(R.string.msg_select_folder_first)
            return
        }
        val solution = rootSolution
        val channel = rootChannel
        if (channel == RootChannel.DEV_CI && githubToken.isBlank()) {
            vm.uiMessage = vm.s(R.string.msg_root_token_required)
            return
        }
        if (solution.kind == RootPatchKind.APATCH && apatchSuperkey.isBlank()) {
            vm.uiMessage = vm.s(R.string.msg_root_superkey_required)
            return
        }
        val sourceImage = if (rootImageSource == "file") rootSourceImagePath?.let { File(it) } else null
        if (rootImageSource == "file" && sourceImage == null) {
            vm.uiMessage = vm.s(R.string.msg_root_image_missing)
            return
        }
        if (sourceImage != null && !sourceImage.exists()) {
            vm.uiMessage = vm.s(R.string.msg_root_image_missing)
            return
        }
        val effectivePartition = if (sourceImage != null) rootSourcePartition.ifBlank { "boot" } else partition
        if (effectivePartition !in listOf("boot", "init_boot", "vendor_boot", "vendor_kernel_boot")) {
            vm.uiMessage = vm.s(R.string.msg_root_invalid_image, "unsupported partition")
            return
        }
        if (solution.kind == RootPatchKind.APATCH && effectivePartition != "boot") {
            vm.uiMessage = vm.s(R.string.root_patch_requires_boot)
            return
        }
        val slot = vm.currentSlot() ?: run { vm.uiMessage = vm.s(R.string.msg_device_info_not_ready_simple); return }
        if (sourceImage == null || flash) {
            if (slot.availablePartitions.none { it.name == effectivePartition }) {
                vm.uiMessage = vm.s(R.string.msg_root_partition_unavailable)
                return
            }
        }
        val fileKmi = rootKmiManual.ifBlank { rootFileKmi }
        if (solution.kind == RootPatchKind.KSU && sourceImage != null && fileKmi.isBlank()) {
            vm.uiMessage = vm.s(R.string.msg_root_kmi_required)
            return
        }
        val details = vm.deviceDetails
        val knownDeviceKmi = vm.rootKmi
        val token = githubToken
        val superkey = apatchSuperkey
        val sourceName = if (sourceImage != null) " (${sourceImage.name})" else ""
        val jobTitle = if (flash) "Patching $effectivePartition$sourceName with ${solution.displayName}"
            else "Patching $effectivePartition$sourceName with ${solution.displayName} (patch only)"
        vm.flasherRunning = true
        vm.flasherResult = null
        vm.appendLog(vm._flasherLog, "── $jobTitle")
        vm.beginJob(jobTitle)
        JobForegroundService.update(app, vm.s(R.string.root_patch_title), vm.s(R.string.notification_patching, effectivePartition), null)
        vm.viewModelScope.launch(Dispatchers.IO) {
            var result: String? = null
            try {
                val kmi = if (solution.kind == RootPatchKind.KSU) {
                    if (sourceImage != null) fileKmi else knownDeviceKmi.ifBlank { RootPatcher.detectKmi() }.also {
                        if (it.isBlank()) throw IllegalStateException("Could not detect device KMI")
                        vm.onMain { vm.rootKmi = it }
                    }
                } else ""
                val outcome = RootPatcher.patchAndFlash(
                    context = app,
                    workingFolder = vm.workingFolder.takeIf { it.isNotBlank() },
                    slot = slot,
                    solution = solution,
                    channel = channel,
                    targetPartition = effectivePartition,
                    kmi = kmi,
                    githubToken = token,
                    apatchSuperkey = superkey,
                    log = { vm.appendLog(vm._flasherLog, it) },
                    onProgress = { text, pct ->
                        JobForegroundService.update(app, vm.s(R.string.root_patch_title), text, pct)
                    },
                    autoBackup = vm.autoBackupBeforeFlash,
                    flash = flash,
                    sourceImage = sourceImage,
                )
                if (flash) {
                    if (details != null) {
                        vm.appendLog(vm._flasherLog, "Refreshing slot info…")
                        val refreshed = FlasherManager.refreshSlot(app, vm.selectedSlotSuffix, details.slotSuffix)
                        vm.onMain { if (vm.selectedSlotSuffix == "_b") vm.slotB = refreshed else vm.slotA = refreshed }
                    }
                    vm.refreshBackupsOnly()
                    result = if (details != null && details.isAb && vm.selectedSlotSuffix != details.slotSuffix) {
                        vm.s(R.string.msg_root_patch_ok) + " " + vm.s(R.string.msg_part_flashed_inactive, effectivePartition, vm.selectedSlotSuffix)
                    } else {
                        vm.s(R.string.msg_root_patch_ok)
                    }
                } else {
                    result = vm.s(R.string.msg_root_patch_only_ok, outcome.savedPath ?: vm.workingFolder)
                }
            } catch (e: Throwable) {
                vm.appendLog(vm._flasherLog, "ERROR: ${e.message}")
                val detail = e.message?.trim().orEmpty()
                result = if (detail.isEmpty()) vm.s(R.string.msg_root_patch_failed)
                else vm.s(R.string.msg_root_patch_failed) + " " + detail
            } finally {
                val finalResult = result
                vm.onMain {
                    vm.flasherRunning = false
                    if (finalResult != null) vm.flasherResult = finalResult
                }
                vm.endJob()
            }
        }
    }
    fun downloadAndInstallManagerApk() {
        if (vm.flasherRunning) { vm.uiMessage = vm.s(R.string.msg_another_flasher_job); return }
        val solution = rootSolution
        val channel = rootChannel
        if (channel == RootChannel.DEV_CI && githubToken.isBlank()) {
            vm.uiMessage = vm.s(R.string.msg_root_token_required)
            return
        }
        val token = githubToken
        val title = "Downloading ${solution.displayName} manager APK"
        vm.flasherRunning = true
        vm.appendLog(vm._flasherLog, "── $title")
        vm.beginJob(title)
        JobForegroundService.update(app, vm.s(R.string.root_manager_install_button), vm.s(R.string.notification_working), null)
        vm.viewModelScope.launch(Dispatchers.IO) {
            try {
                val file = RootPatcher.downloadManagerApk(
                    context = app,
                    solution = solution,
                    channel = channel,
                    token = token,
                    log = { vm.appendLog(vm._flasherLog, it) },
                    onProgress = { text, pct ->
                        JobForegroundService.update(app, vm.s(R.string.root_manager_install_button), text, pct)
                    },
                )
                vm.appendLog(vm._flasherLog, "Manager APK ready: ${file.absolutePath}")
                vm.onMain {
                    vm.flasherRunning = false
                    val started = try { UpdateManager.installApk(app, file) } catch (_: Throwable) { false }
                    vm.uiMessage = if (started) vm.s(R.string.msg_root_manager_ready, solution.displayName)
                    else vm.s(R.string.msg_allow_unknown_sources)
                }
            } catch (e: Throwable) {
                vm.appendLog(vm._flasherLog, "ERROR: ${e.message}")
                vm.onMain {
                    vm.flasherRunning = false
                    val detail = e.message?.trim().orEmpty()
                    vm.uiMessage = if (detail.isEmpty()) vm.s(R.string.msg_root_manager_failed)
                    else vm.s(R.string.msg_root_manager_failed) + " " + detail
                }
            } finally {
                vm.endJob()
            }
        }
    }

}
