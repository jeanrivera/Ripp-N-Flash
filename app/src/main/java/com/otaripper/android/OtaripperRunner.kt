package com.otaripper.android

import android.content.Context
import java.io.File

object OtaripperRunner {
    fun binaryPath(context: Context): String {
        return File(context.applicationInfo.nativeLibraryDir, "libotaripper.so").absolutePath
    }

    fun run(
        context: Context,
        args: List<String>,
        workingDir: File,
        feedStdin: String? = null,
        onLine: (String) -> Unit,
        registerProcess: ((Process) -> Unit)? = null,
    ): Int {
        val pb = ProcessBuilder(listOf(binaryPath(context)) + args)
        pb.directory(workingDir)
        pb.redirectErrorStream(true)
        val env = pb.environment()
        env["NO_COLOR"] = "1"
        val process = pb.start()
        registerProcess?.invoke(process)
        if (feedStdin != null) {
            try {
                process.outputStream.use { it.write(feedStdin.toByteArray()); it.flush() }
            } catch (_: Throwable) {
            }
        } else {
            try { process.outputStream.close() } catch (_: Throwable) {}
        }
        val emit = { raw: String ->
            val clean = RootShell.sanitize(raw).trimEnd()
            if (clean.isNotBlank() && !clean.all { it == ' ' || it == '\t' || it == '-' || it == '=' || it == '█' || it == '░' }) {
                onLine(clean)
            }
        }
        try {
            val reader = process.inputStream.bufferedReader(Charsets.UTF_8)
            val buf = StringBuilder()
            var lastWasCR = false
            val cb = CharArray(2048)
            while (true) {
                val n = reader.read(cb)
                if (n < 0) break
                for (i in 0 until n) {
                    val c = cb[i]
                    if (c == '\n' || c == '\r') {
                        if (buf.isNotEmpty()) {
                            emit(buf.toString())
                            buf.setLength(0)
                        }
                        lastWasCR = c == '\r'
                    } else {
                        buf.append(c)
                    }
                }
            }
            if (buf.isNotEmpty()) emit(buf.toString())
        } catch (e: Throwable) {
            onLine("[stream error] ${e.message}")
        }
        val code = try { process.waitFor() } catch (_: Throwable) { -1 }
        return code
    }
}
