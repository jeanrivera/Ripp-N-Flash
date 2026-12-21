package com.otaripper.android

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object UpdateManager {
    private const val KF_REPO = "fatalcoder524/KernelFlasher"
    private const val KF_BRANCH = "allow-errors"
    private const val USER_AGENT = "OtaRipper-Updater"

    private data class HelperFile(val remotePath: String, val name: String, val isBinary: Boolean)

    private val helperFiles = listOf(
        HelperFile("app/src/main/jniLibs/arm64-v8a/libmagiskboot.so", "magiskboot", true),
        HelperFile("app/src/main/jniLibs/arm64-v8a/libbootctl.so", "bootctl", true),
        HelperFile("app/src/main/jniLibs/arm64-v8a/libbusybox.so", "busybox", true),
        HelperFile("app/src/main/jniLibs/arm64-v8a/libhttools_static.so", "httools_static", true),
        HelperFile("app/src/main/jniLibs/arm64-v8a/liblptools_static.so", "lptools_static", true),
        HelperFile("app/src/main/assets/mkbootfs", "mkbootfs", true),
        HelperFile("app/src/main/assets/ksuinit", "ksuinit", true),
        HelperFile("app/src/main/assets/flash_ak3.sh", "flash_ak3.sh", false),
        HelperFile("app/src/main/assets/flash_ak3_mkbootfs.sh", "flash_ak3_mkbootfs.sh", false),
    )

    fun updatedHelpersDir(context: Context): File = File(context.filesDir, "updated_helpers")

    fun helperStatus(context: Context): String {
        val meta = File(updatedHelpersDir(context), "update.json")
        if (!meta.exists()) return context.getString(R.string.helpers_bundled)
        return try {
            val j = JSONObject(meta.readText())
            context.getString(
                R.string.helpers_updated,
                j.optString("time", "?"),
                j.optString("repo", KF_REPO),
                j.optString("commit", "?").take(8)
            )
        } catch (_: Throwable) {
            context.getString(R.string.helpers_updated_short)
        }
    }

    fun restoreBundledHelpers(context: Context) {
        val dir = updatedHelpersDir(context)
        if (dir.exists() && !dir.deleteRecursively()) {
            throw IOException("Failed to delete updated helpers")
        }
    }

    private fun sha256Hex(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(256 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun httpGetString(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 20000
        conn.readTimeout = 30000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", USER_AGENT)
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("HTTP $code for $url")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun downloadFile(
        url: String,
        dest: File,
        log: (String) -> Unit,
        onProgress: ((Long, Long) -> Unit)? = null,
    ) {
        dest.parentFile?.mkdirs()
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 20000
        conn.readTimeout = 60000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", USER_AGENT)
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("HTTP $code for ${url.substringBefore('?')}")
            val total = conn.contentLengthLong
            var done = 0L
            conn.inputStream.use { input ->
                dest.outputStream().use { out ->
                    val buf = ByteArray(256 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        done += n
                        onProgress?.invoke(done, total)
                    }
                    out.flush()
                }
            }
            if (total > 0 && done != total) {
                throw IOException("Truncated download from $url: received $done of $total bytes")
            }
            if (dest.length() == 0L) throw IOException("Downloaded empty file from $url")
        } finally {
            conn.disconnect()
        }
    }

    fun updateHelpers(
        context: Context,
        log: (String) -> Unit,
        onProgress: ((Long, Long) -> Unit)? = null,
    ): String {
        var commit = "unknown"
        try {
            val json = httpGetString("https://api.github.com/repos/$KF_REPO/commits/$KF_BRANCH")
            commit = JSONObject(json).optString("sha", "unknown")
            log("KernelFlasher $KF_BRANCH commit: ${commit.take(12)}")
        } catch (e: Throwable) {
            log("Could not query commit info (${e.message}); downloading branch head anyway.")
        }
        val tmp = File(context.filesDir, "updated_helpers_tmp")
        if (tmp.exists()) tmp.deleteRecursively()
        if (!tmp.mkdirs()) throw IOException("Unable to create temporary update directory")
        val hashes = LinkedHashMap<String, String>()
        try {
            for (hf in helperFiles) {
                val url = "https://raw.githubusercontent.com/$KF_REPO/$KF_BRANCH/${hf.remotePath}"
                val dest = File(tmp, hf.name)
                log("Downloading ${hf.name}…")
                downloadFile(url, dest, log, onProgress)
                if (hf.isBinary) {
                    val head = ByteArray(4)
                    val n = dest.inputStream().use { it.read(head) }
                    if (n < 4 || head[0] != 0x7f.toByte() || head[1] != 'E'.code.toByte() ||
                        head[2] != 'L'.code.toByte() || head[3] != 'F'.code.toByte()
                    ) {
                        throw IOException("${hf.name} is not a valid ELF binary")
                    }
                    if (dest.length() < 1024) throw IOException("${hf.name} is suspiciously small")
                } else {
                    val text = dest.readText()
                    if (text.isBlank() || !text.contains("update-binary")) {
                        throw IOException("${hf.name} is not a valid flash script")
                    }
                }
                dest.setReadable(true, false)
                dest.setExecutable(true, false)
                dest.setWritable(false, false)
                hashes[hf.name] = sha256Hex(dest)
                log("  ${hf.name}: ${dest.length()} bytes, sha256 ${hashes[hf.name]!!.take(16)}…")
            }
            val json = JSONObject()
            json.put("time", SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date()))
            json.put("repo", KF_REPO)
            json.put("branch", KF_BRANCH)
            json.put("commit", commit)
            val h = JSONObject()
            for ((k, v) in hashes) h.put(k, v)
            json.put("hashes", h)
            File(tmp, "update.json").writeText(json.toString(2))

            val target = updatedHelpersDir(context)
            val old = File(context.filesDir, "updated_helpers_old")
            if (old.exists()) old.deleteRecursively()
            if (target.exists() && !target.renameTo(old)) {
                throw IOException("Could not stage existing updated helpers")
            }
            if (!tmp.renameTo(target)) {
                if (old.exists()) old.renameTo(target)
                throw IOException("Could not install updated helpers")
            }
            if (old.exists()) old.deleteRecursively()
            return context.getString(R.string.helper_update_result, commit.take(8))
        } catch (e: Throwable) {
            try { tmp.deleteRecursively() } catch (_: Throwable) {}
            throw e
        }
    }

    fun downloadApkUpdate(
        context: Context,
        source: String,
        log: (String) -> Unit,
        onProgress: ((Long, Long) -> Unit)? = null,
    ): Pair<File, String> {
        val raw = source.trim()
        if (raw.isEmpty()) throw IllegalStateException("Enter a GitHub repo (owner/repo) or direct APK URL.")
        var downloadUrl: String
        var label = ""
        if (raw.startsWith("http://")) {
            throw IllegalArgumentException("Direct APK URLs must use https://, not http://")
        }
        if (raw.startsWith("https://")) {
            downloadUrl = raw
            label = raw.substringAfterLast('/').substringBefore('?').ifBlank { "APK" }
        } else {
            val repo = raw.removePrefix("github.com/").removeSuffix("/").trim('/')
            val json = httpGetString("https://api.github.com/repos/$repo/releases/latest")
            val obj = JSONObject(json)
            val tag = obj.optString("tag_name", "latest")
            label = tag
            val assets = obj.optJSONArray("assets")
            var found: String? = null
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name")
                    if (name.endsWith(".apk", ignoreCase = true)) {
                        found = asset.optString("browser_download_url")
                        if (name.isNotBlank()) log("Found APK asset: $name")
                        break
                    }
                }
            }
            if (found.isNullOrBlank()) throw IllegalStateException("No .apk asset found in latest release of $repo")
            log("Latest release: $tag")
            downloadUrl = found
        }
        val dir = File(context.cacheDir, "updates")
        if (!dir.exists() && !dir.mkdirs()) throw IOException("Unable to create updates directory")
        val tmp = File(dir, "ripp-n-flash-update.apk.part")
        val dest = File(dir, "ripp-n-flash-update.apk")
        if (tmp.exists()) tmp.delete()
        log("Downloading $label…")
        try {
            downloadFile(downloadUrl, tmp, log, onProgress)
            val head = ByteArray(4)
            val n = tmp.inputStream().use { it.read(head) }
            if (n < 4 || head[0] != 'P'.code.toByte() || head[1] != 'K'.code.toByte()) {
                throw IOException("Downloaded file is not an APK/ZIP")
            }
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) throw IOException("Could not finalize APK download")
            return dest to label
        } catch (e: Throwable) {
            try { tmp.delete() } catch (_: Throwable) {}
            throw e
        }
    }

    fun installApk(context: Context, file: File): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            try {
                val i = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(i)
            } catch (_: Throwable) {
            }
            return false
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return true
    }
}
