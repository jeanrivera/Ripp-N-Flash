package com.otaripper.android

import android.util.Log
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

enum class RootStatus { CHECKING, GRANTED, DENIED }

data class ExecResult(val code: Int, val output: String)

object RootShell {
    private const val PATH_PREFIX =
        "export PATH=\"\$PATH:/data/adb/ksu/bin:/data/adb/magisk:/data/adb/ap/bin\"; "

    @Volatile
    private var mountMasterSupported: Boolean? = null
    @Volatile
    var lastError: String = ""
        private set

    private fun suArgs(command: String, mountMaster: Boolean): List<String> {
        val bin = suBinary ?: "su"
        return if (mountMaster && mountMasterSupported == true) {
            listOf(bin, "--mount-master", "-c", command)
        } else {
            listOf(bin, "-c", command)
        }
    }

    fun shellQuote(s: String): String = "'" + s.replace("'", "'\\''") + "'"

    private const val LOG_TAG = "RippNF"
    private val rootCandidates = listOf("su", "/system/bin/su", "/system/xbin/su", "/debug_ramdisk/su", "/data/adb/ksu/bin/su", "/data/adb/magisk/su")

    fun checkRoot(): RootStatus {
        try {
            val pathEnv = System.getenv("PATH") ?: ""
            Log.d(LOG_TAG, "checkRoot PATH=$pathEnv")
            for (p in rootCandidates) {
                if (p.startsWith("/")) {
                    val f = java.io.File(p)
                    Log.d(LOG_TAG, "candidate $p exists=${f.exists()} canRead=${f.canRead()} canExec=${f.canExecute()} len=${f.length()}")
                }
            }
        } catch (_: Throwable) {}
        val errors = ArrayList<String>()
        val candidates = ArrayList<String>()
        preferredSu?.takeIf { it.isNotBlank() }?.let { if (it !in candidates) candidates.add(it) }
        for (c in rootCandidates) if (c !in candidates) candidates.add(c)
        for (candidate in candidates) {
            try {
                val probe = ProcessBuilder(candidate, "-c", "id")
                    .redirectErrorStream(true)
                    .start()
                val out = probe.inputStream.bufferedReader().use { it.readText() }
                val finished = probe.waitFor(20, TimeUnit.SECONDS)
                if (!finished) {
                    probe.destroyForcibly()
                    errors.add("$candidate: timeout")
                    continue
                }
                val code = probe.exitValue()
                if (code == 0 && out.contains("uid=0")) {
                    lastError = ""
                    Log.d(LOG_TAG, "checkRoot granted using $candidate")
                    if (mountMasterSupported == null) detectMountMaster(candidate)
                    suBinary = candidate
                    preferredSu = candidate
                    return RootStatus.GRANTED
                }
                errors.add("$candidate: exit=$code out=${out.trim().take(120)}")
            } catch (e: Throwable) {
                errors.add("$candidate: ${e.javaClass.simpleName}: ${e.message}")
            }
        }
        lastError = errors.joinToString("; ").take(400)
        Log.d(LOG_TAG, "checkRoot denied: $lastError")
        return RootStatus.DENIED
    }

    @Volatile
    private var suBinary: String? = null

    @Volatile
    var preferredSu: String? = null

    private fun isRootGrantedOutput(out: String): Boolean = out.contains("uid=0")


    private fun detectMountMaster(candidate: String = suBinary ?: "su") {
        mountMasterSupported = try {
            val p = ProcessBuilder(candidate, "--mount-master", "-c", "id")
                .redirectErrorStream(true)
                .start()
            val out = p.inputStream.bufferedReader().use { it.readText() }
            val ok = p.waitFor(8, TimeUnit.SECONDS) && p.exitValue() == 0 && out.contains("uid=0")
            if (!ok && p.isAlive) p.destroyForcibly()
            Log.d(LOG_TAG, "mount-master supported=$ok using $candidate")
            ok
        } catch (_: Throwable) {
            false
        }
    }

    fun run(command: String, timeoutSeconds: Long = 120, mountMaster: Boolean = true): ExecResult {
        val full = PATH_PREFIX + command
        val p = ProcessBuilder(suArgs(full, mountMaster))
            .redirectErrorStream(true)
            .start()
        val sb = StringBuffer()
        val reader = Thread {
            try {
                p.inputStream.bufferedReader().use { br ->
                    var line: String?
                    while (br.readLine().also { line = it } != null) {
                        sb.append(line).append('\n')
                    }
                }
            } catch (_: Throwable) {
            }
        }
        reader.start()
        val finished = p.waitFor(timeoutSeconds, TimeUnit.SECONDS)
        if (!finished) {
            p.destroyForcibly()
            reader.join(1000)
            return ExecResult(-1, sb.toString() + "\n[timed out after ${timeoutSeconds}s]")
        }
        reader.join(2000)
        return ExecResult(p.exitValue(), sb.toString())
    }

    fun runStreaming(
        command: String,
        onLine: (String) -> Unit,
        mountMaster: Boolean = true,
        registerProcess: ((Process) -> Unit)? = null,
        timeoutSeconds: Long = 3600,
    ): ExecResult {
        val full = PATH_PREFIX + command
        val p = ProcessBuilder(suArgs(full, mountMaster))
            .redirectErrorStream(true)
            .start()
        registerProcess?.invoke(p)
        val lines = ArrayList<String>()
        // Hang backstop: a su command that never finishes would otherwise
        // block the caller forever. Killing the process at the deadline makes
        // the read loop see EOF so runStreaming returns with a timeout marker.
        val timedOut = AtomicBoolean(false)
        val watchdog = Thread {
            try {
                Thread.sleep(timeoutSeconds * 1000)
            } catch (_: InterruptedException) {
                return@Thread
            }
            timedOut.set(true)
            try { if (p.isAlive) p.destroyForcibly() } catch (_: Throwable) {}
        }.apply { isDaemon = true }
        watchdog.start()
        try {
            p.inputStream.bufferedReader().use { br ->
                var line: String?
                while (br.readLine().also { line = it } != null) {
                    val l = line.orEmpty()
                    synchronized(lines) { lines.add(l) }
                    onLine(l)
                }
            }
        } catch (e: Throwable) {
            onLine("[stream error] ${e.message}")
        }
        val code = p.waitFor()
        watchdog.interrupt()
        val output = lines.joinToString("\n")
        return if (timedOut.get()) {
            ExecResult(code, output + "\n[timed out after ${timeoutSeconds}s]")
        } else {
            ExecResult(code, output)
        }
    }

    /** Opens a root process whose stdout is raw binary data (stderr is not merged). */
    fun openBinaryRead(blockPath: String): Process {
        val cmd = PATH_PREFIX + "cat " + shellQuote(blockPath)
        return ProcessBuilder(suArgs(cmd, false))
            .redirectErrorStream(false)
            .start()
    }

    /** Opens a root process that reads a byte range from a block device (4096-byte aligned read). */
    fun openBinaryReadRange(blockPath: String, offsetBytes: Long, lengthBytes: Int): Process {
        val bs = 4096L
        val aligned = (offsetBytes / bs) * bs
        val skip = aligned / bs
        val prefix = offsetBytes - aligned
        val count = ((prefix + lengthBytes + bs - 1) / bs).coerceAtLeast(1L)
        val cmd = PATH_PREFIX + "dd if=" + shellQuote(blockPath) +
            " bs=4096 skip=$skip count=$count 2>/dev/null"
        return ProcessBuilder(suArgs(cmd, false))
            .redirectErrorStream(false)
            .start()
    }

    /** Opens a root process that writes stdin into a block device via dd. */
    fun openBinaryWrite(blockPath: String): Process {
        val cmd = PATH_PREFIX + "dd of=" + shellQuote(blockPath) + " bs=4096 conv=notrunc"
        return ProcessBuilder(suArgs(cmd, false))
            .redirectErrorStream(true)
            .start()
    }

    private val ANSI_RE = Regex("\\u001B\\[[0-9;?]*[ -/]*[@-~]")

    fun sanitize(text: String): String {
        return text.replace(ANSI_RE, "")
            .replace("\u0000", "")
    }
}
