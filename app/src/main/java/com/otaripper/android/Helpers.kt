package com.otaripper.android

import android.content.Context
import java.io.File

object Helpers {
    private val binaryNames = listOf(
        "magiskboot",
        "bootctl",
        "busybox",
        "httools_static",
        "lptools_static",
        "mkbootfs",
        "ksuinit",
    )
    private val assetFiles = listOf("flash_ak3.sh", "flash_ak3_mkbootfs.sh")

    @Volatile
    private var prepared = false

    fun helper(context: Context, name: String): String {
        ensurePrepared(context)
        val updated = File(context.filesDir, "updated_helpers/$name")
        if (updated.exists()) return updated.absolutePath
        return File(context.filesDir, name).absolutePath
    }

    @Synchronized
    fun ensurePrepared(context: Context) {
        if (prepared) return
        val filesDir = context.filesDir
        val markerFile = File(filesDir, ".helpers_bundle_marker")
        val marker = try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            "${info.lastUpdateTime}:${info.longVersionCode}"
        } catch (_: Throwable) {
            "unknown"
        }
        val allPresent = binaryNames.all { File(filesDir, it).let { f -> f.exists() && f.length() > 0L } } &&
            assetFiles.all { File(filesDir, it).let { f -> f.exists() && f.length() > 0L } }
        if (allPresent && markerFile.exists() && markerFile.readText() == marker) {
            prepared = true
            return
        }
        // Bundled helpers live in assets (extracted here); only the root-free
        // otaripper executable lives in nativeLibraryDir.
        for (name in binaryNames) {
            val dst = File(filesDir, name)
            copyAsset(context, "bin/$name", dst)
            makeExecutable(dst)
        }
        for (name in assetFiles) {
            val dst = File(filesDir, name)
            copyAsset(context, name, dst)
            makeExecutable(dst)
        }
        try { markerFile.writeText(marker) } catch (_: Throwable) {}
        prepared = true
    }

    private fun copyAsset(context: Context, assetPath: String, dst: File) {
        val tmp = File(dst.parentFile, dst.name + ".tmp")
        context.assets.open(assetPath).use { input ->
            tmp.outputStream().use { output -> input.copyTo(output) }
        }
        if (dst.exists()) dst.delete()
        if (!tmp.renameTo(dst)) {
            tmp.copyTo(dst, overwrite = true)
            tmp.delete()
        }
    }

    private fun makeExecutable(file: File) {
        file.setReadable(true, false)
        file.setExecutable(true, false)
        file.setWritable(false, false)
    }
}
