package com.otaripper.android

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipFile

/** A downloadable AnyKernel3 candidate from a GitHub Release or Actions CI artifact. */
data class Ak3SyncAsset(
    val id: String,
    val repo: String,
    val kind: String, // "release" or "ci"
    val title: String,
    val subtitle: String,
    val name: String,
    val sizeBytes: Long,
    val digest: String?,
    val downloadUrl: String,
)

data class Ak3SyncSnapshot(
    val repo: String,
    val assets: List<Ak3SyncAsset>,
    val fetchedAt: Long,
    val error: String? = null,
)

/** A validated AnyKernel3 zip ready to hand to the existing AK3 flash flow. */
data class Ak3PreparedZip(
    val file: File,
    val verified: Boolean,
    val sha256: String?,
    val note: String? = null,
)

data class PendingAk3SyncFlash(
    val asset: Ak3SyncAsset,
    val file: File,
    val verified: Boolean,
    val sha256: String?,
)

/**
 * Native, clean-room AK3 Sync support: follows GitHub repositories, reads
 * Releases and Actions CI artifacts, verifies available SHA-256 digests, and
 * prepares flashable AnyKernel3 zips for the existing FlasherManager flow.
 *
 * Feature inspiration: fatalcoder524/AK3-Sync (GPL-3.0). No source code was
 * copied; this Kotlin implementation is independent.
 */
object Ak3SyncManager {
    private const val API = "https://api.github.com"
    private const val UA = "Ripp-N-Flash"
    private const val MAX_DOWNLOAD_BYTES = 256L * 1024L * 1024L
    private const val MAX_RELEASES = 12
    private const val MAX_RELEASE_ASSETS = 200
    private const val MAX_CI_ARTIFACTS = 40

    private fun cacheDir(context: Context): File =
        File(context.filesDir, "ak3sync_cache").apply { mkdirs() }

    private fun downloadDir(context: Context): File =
        File(context.cacheDir, "ak3sync").apply { mkdirs() }

    private fun cacheFile(context: Context, repo: String): File =
        File(cacheDir(context), safeFileName(repo.replace('/', '_')) + ".json")

    /** Normalizes `owner/repo`, `github.com/owner/repo`, or a pasted GitHub URL. */
    fun normalizeRepo(raw: String): String? {
        var value = raw.trim()
        if (value.isEmpty()) return null
        if (value.startsWith("http://", ignoreCase = true) || value.startsWith("https://", ignoreCase = true)) {
            val uri = try { URI(value) } catch (_: Throwable) { return null }
            val host = uri.host?.lowercase(Locale.US) ?: return null
            if (host != "github.com" && host != "www.github.com") return null
            value = uri.path.orEmpty().trim('/')
        } else {
            value = value.removePrefix("github.com/").removePrefix("www.github.com/").trim('/')
        }
        value = value.removeSuffix(".git").trim('/')
        val parts = value.split('/').filter { it.isNotBlank() }
        if (parts.size < 2) return null
        val owner = parts[0]
        val repo = parts[1]
        val valid = Regex("^[A-Za-z0-9_.-]+$")
        if (!valid.matches(owner) || !valid.matches(repo)) return null
        if (owner == "." || owner == ".." || repo == "." || repo == "..") return null
        return "$owner/$repo"
    }

    fun safeFileName(name: String): String {
        val cleaned = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
            .replace(Regex("\\.{2,}"), "_")
            .trim('.', '_')
        return cleaned.ifBlank { "file" }.take(140)
    }

    /** Returns the lowercase hex SHA-256 from a GitHub `sha256:<hex>` digest, if present. */
    fun parseDigest(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val value = raw.trim()
        val hex = if (value.startsWith("sha256:", ignoreCase = true)) value.substring(7) else value
        if (!Regex("^[0-9a-fA-F]{64}$").matches(hex)) return null
        return hex.lowercase(Locale.US)
    }

    private fun open(url: String, token: String, accept: String): HttpURLConnection {
        var current = URL(url)
        var redirects = 0
        while (true) {
            val conn = current.openConnection() as HttpURLConnection
            conn.connectTimeout = 20_000
            conn.readTimeout = 90_000
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("User-Agent", UA)
            conn.setRequestProperty("Accept", accept)
            if (token.isNotBlank() && current.host.equals("api.github.com", ignoreCase = true)) {
                conn.setRequestProperty("Authorization", "Bearer ${token.trim()}")
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank() || ++redirects > 8) throw IOException("Too many redirects for $url")
                current = URL(current, location)
                continue
            }
            if (code !in 200..299) {
                val err = try {
                    conn.errorStream?.bufferedReader()?.use { it.readText() }?.take(300).orEmpty()
                } catch (_: Throwable) { "" }
                conn.disconnect()
                throw IOException("HTTP $code for ${url.substringBefore('?')}" + if (err.isBlank()) "" else ": ${err.trim()}")
            }
            return conn
        }
    }

    private fun getJson(url: String, token: String): String {
        val conn = open(url, token, "application/vnd.github+json")
        try {
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun fetchReleases(repo: String, token: String, log: (String) -> Unit): List<Ak3SyncAsset> {
        val json = getJson("$API/repos/$repo/releases?per_page=$MAX_RELEASES", token)
        val arr = JSONArray(json)
        val out = ArrayList<Ak3SyncAsset>()
        for (i in 0 until arr.length()) {
            if (out.size >= MAX_RELEASE_ASSETS) break
            val release = arr.optJSONObject(i) ?: continue
            if (release.optBoolean("draft", false)) continue
            val tag = release.optString("tag_name").ifBlank { "?" }
            val date = release.optString("published_at").ifBlank { release.optString("created_at") }.take(10)
            val assets = release.optJSONArray("assets") ?: continue
            for (j in 0 until assets.length()) {
                if (out.size >= MAX_RELEASE_ASSETS) break
                val a = assets.optJSONObject(j) ?: continue
                val name = a.optString("name")
                if (!name.endsWith(".zip", ignoreCase = true)) continue
                val apiUrl = a.optString("url")
                val browserUrl = a.optString("browser_download_url")
                val url = apiUrl.ifBlank { browserUrl }
                if (url.isBlank()) continue
                val digest = if (a.isNull("digest")) null else a.optString("digest").takeIf { it.isNotBlank() }
                out.add(
                    Ak3SyncAsset(
                        id = "release:$repo:$tag:$name",
                        repo = repo,
                        kind = "release",
                        title = tag,
                        subtitle = date,
                        name = name,
                        sizeBytes = a.optLong("size"),
                        digest = digest,
                        downloadUrl = url,
                    )
                )
            }
        }
        log("AK3 Sync: $repo — ${out.size} release zip candidate(s)")
        return out
    }

    private fun fetchCiArtifacts(repo: String, token: String, log: (String) -> Unit): List<Ak3SyncAsset> {
        val json = getJson("$API/repos/$repo/actions/artifacts?per_page=100", token)
        val arr = JSONObject(json).optJSONArray("artifacts") ?: JSONArray()
        data class Entry(val created: String, val asset: Ak3SyncAsset)
        val entries = ArrayList<Entry>()
        for (i in 0 until arr.length()) {
            val a = arr.optJSONObject(i) ?: continue
            if (a.optBoolean("expired", false)) continue
            val id = a.optLong("id")
            if (id <= 0) continue
            val name = a.optString("name").ifBlank { "artifact-$id" }
            val wr = a.optJSONObject("workflow_run")
            val branch = wr?.optString("head_branch").orEmpty().ifBlank { "?" }
            val sha = wr?.optString("head_sha").orEmpty().take(7)
            val runNumber = wr?.optInt("run_number", 0) ?: 0
            val workflow = wr?.optString("name").orEmpty()
            val titleParts = ArrayList<String>()
            titleParts.add(branch)
            if (sha.isNotEmpty()) titleParts.add(sha)
            if (runNumber > 0) titleParts.add("#$runNumber")
            val digest = if (a.isNull("digest")) null else a.optString("digest").takeIf { it.isNotBlank() }
            entries.add(
                Entry(
                    created = a.optString("created_at"),
                    asset = Ak3SyncAsset(
                        id = "ci:$repo:$id",
                        repo = repo,
                        kind = "ci",
                        title = titleParts.joinToString(" • "),
                        subtitle = workflow,
                        name = name,
                        sizeBytes = a.optLong("size_in_bytes"),
                        digest = digest,
                        downloadUrl = "$API/repos/$repo/actions/artifacts/$id/zip",
                    )
                )
            )
        }
        entries.sortByDescending { it.created }
        val out = entries.take(MAX_CI_ARTIFACTS).map { it.asset }
        log("AK3 Sync: $repo — ${out.size} CI artifact(s)")
        return out
    }

    fun fetchRepo(
        context: Context,
        repo: String,
        token: String,
        log: (String) -> Unit,
    ): Ak3SyncSnapshot {
        val errors = ArrayList<String>()
        val assets = ArrayList<Ak3SyncAsset>()
        try {
            assets.addAll(fetchReleases(repo, token, log))
        } catch (e: Throwable) {
            errors.add("Releases: ${e.message}")
            log("AK3 Sync releases failed for $repo: ${e.message}")
        }
        try {
            assets.addAll(fetchCiArtifacts(repo, token, log))
        } catch (e: Throwable) {
            errors.add("CI: ${e.message}")
            log("AK3 Sync CI failed for $repo: ${e.message}")
        }
        if (assets.isEmpty() && errors.size == 2) throw IOException(errors.joinToString("; "))
        val snap = Ak3SyncSnapshot(
            repo = repo,
            assets = assets,
            fetchedAt = System.currentTimeMillis(),
            error = if (errors.isEmpty()) null else errors.joinToString("; "),
        )
        saveCache(context, snap)
        return snap
    }

    private fun assetToJson(a: Ak3SyncAsset): JSONObject = JSONObject()
        .put("id", a.id)
        .put("repo", a.repo)
        .put("kind", a.kind)
        .put("title", a.title)
        .put("subtitle", a.subtitle)
        .put("name", a.name)
        .put("sizeBytes", a.sizeBytes)
        .put("digest", a.digest ?: JSONObject.NULL)
        .put("downloadUrl", a.downloadUrl)

    private fun assetFromJson(o: JSONObject): Ak3SyncAsset? {
        val id = o.optString("id")
        val repo = o.optString("repo")
        val url = o.optString("downloadUrl")
        if (id.isBlank() || repo.isBlank() || url.isBlank()) return null
        return Ak3SyncAsset(
            id = id,
            repo = repo,
            kind = o.optString("kind", "release"),
            title = o.optString("title"),
            subtitle = o.optString("subtitle"),
            name = o.optString("name"),
            sizeBytes = o.optLong("sizeBytes"),
            digest = if (o.isNull("digest")) null else o.optString("digest").takeIf { it.isNotBlank() },
            downloadUrl = url,
        )
    }

    private fun saveCache(context: Context, snap: Ak3SyncSnapshot) {
        try {
            val assets = JSONArray()
            for (a in snap.assets) assets.put(assetToJson(a))
            val obj = JSONObject()
                .put("repo", snap.repo)
                .put("fetchedAt", snap.fetchedAt)
                .put("error", snap.error ?: JSONObject.NULL)
                .put("assets", assets)
            val tmp = File(cacheDir(context), safeFileName(snap.repo.replace('/', '_')) + ".json.tmp")
            tmp.writeText(obj.toString())
            val dest = cacheFile(context, snap.repo)
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
        } catch (_: Throwable) {
        }
    }

    fun loadCache(context: Context, repo: String): Ak3SyncSnapshot? {
        val f = cacheFile(context, repo)
        if (!f.isFile) return null
        return try {
            val obj = JSONObject(f.readText())
            if (obj.optString("repo") != repo) return null
            val arr = obj.optJSONArray("assets") ?: JSONArray()
            val assets = ArrayList<Ak3SyncAsset>()
            for (i in 0 until arr.length()) {
                val a = arr.optJSONObject(i) ?: continue
                assetFromJson(a)?.let { assets.add(it) }
            }
            Ak3SyncSnapshot(
                repo = repo,
                assets = assets,
                fetchedAt = obj.optLong("fetchedAt"),
                error = if (obj.isNull("error")) null else obj.optString("error").takeIf { it.isNotBlank() },
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun deleteCache(context: Context, repo: String) {
        try { cacheFile(context, repo).delete() } catch (_: Throwable) {}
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
        return bytesToHex(md.digest())
    }

    private fun hasAnyKernel(zip: File): Boolean = try {
        ZipFile(zip).use { zf -> zf.getEntry("anykernel.sh") != null }
    } catch (_: Throwable) {
        false
    }

    private fun extractNestedAk3(outer: File, destDir: File, baseName: String): File? {
        ZipFile(outer).use { zf ->
            val candidates = zf.entries().asSequence()
                .filter { !it.isDirectory && it.name.endsWith(".zip", ignoreCase = true) }
                .sortedByDescending { it.size }
                .take(6)
                .toList()
            for (entry in candidates) {
                if (entry.size > MAX_DOWNLOAD_BYTES) continue
                val nested = File(destDir, "${baseName}_${safeFileName(entry.name)}")
                try {
                    zf.getInputStream(entry).use { input ->
                        nested.outputStream().use { output ->
                            val buf = ByteArray(256 * 1024)
                            var total = 0L
                            while (true) {
                                val n = input.read(buf)
                                if (n <= 0) break
                                total += n
                                if (total > MAX_DOWNLOAD_BYTES) throw IOException("Nested artifact is too large")
                                output.write(buf, 0, n)
                            }
                            output.flush()
                        }
                    }
                    if (hasAnyKernel(nested)) return nested
                } catch (_: Throwable) {
                }
                try { nested.delete() } catch (_: Throwable) {}
            }
        }
        return null
    }

    private fun downloadToFile(
        url: String,
        token: String,
        accept: String,
        dest: File,
        log: (String) -> Unit,
        onProgress: ((Long, Long, Int) -> Unit)?,
    ) {
        val tmp = File(dest.parentFile, dest.name + ".part")
        if (tmp.exists()) tmp.delete()
        val conn = open(url, token, accept)
        try {
            val total = conn.contentLengthLong
            var done = 0L
            var lastPct = -1
            conn.inputStream.use { input ->
                tmp.outputStream().use { output ->
                    val buf = ByteArray(256 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        done += n
                        if (done > MAX_DOWNLOAD_BYTES) {
                            throw IOException("Downloaded file is larger than the ${MAX_DOWNLOAD_BYTES / (1024 * 1024)} MiB limit")
                        }
                        output.write(buf, 0, n)
                        val pct = if (total > 0) ((done * 100) / total).toInt().coerceIn(0, 100) else -1
                        if (pct != lastPct) {
                            lastPct = pct
                            onProgress?.invoke(done, total, pct)
                        }
                    }
                    output.flush()
                }
            }
            if (done == 0L) throw IOException("Downloaded an empty file")
            if (total > 0 && done != total) throw IOException("Truncated download: received $done of $total bytes")
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
            log("Downloaded ${dest.name} (${done} bytes)")
        } catch (e: Throwable) {
            try { tmp.delete() } catch (_: Throwable) {}
            throw e
        } finally {
            conn.disconnect()
        }
    }

    fun downloadPrepared(
        context: Context,
        asset: Ak3SyncAsset,
        token: String,
        log: (String) -> Unit,
        onProgress: ((Long, Long, Int) -> Unit)?,
    ): Ak3PreparedZip {
        val dir = downloadDir(context)
        val base = safeFileName(asset.repo.replace('/', '_') + "_" + asset.name)
        val dest = File(dir, if (base.endsWith(".zip", ignoreCase = true)) base else "$base.zip")
        val expected = parseDigest(asset.digest)
        if (expected != null && dest.isFile && dest.length() > 0 && hasAnyKernel(dest) &&
            sha256Hex(dest).equals(expected, ignoreCase = true)
        ) {
            log("Using cached ${asset.name} (SHA-256 verified)")
            return Ak3PreparedZip(dest, true, expected, null)
        }

        val raw = File(dir, "raw_$base.${System.currentTimeMillis()}.download")
        val accept = if (asset.kind == "ci") "application/vnd.github+json" else "application/octet-stream"
        downloadToFile(asset.downloadUrl, token, accept, raw, log, onProgress)
        val actual = sha256Hex(raw)
        if (expected != null && !actual.equals(expected, ignoreCase = true)) {
            raw.delete()
            throw IOException("SHA-256 mismatch for ${asset.name}: expected $expected, got $actual")
        }
        var resultFile: File? = null
        try {
            if (hasAnyKernel(raw)) {
                if (dest.exists()) dest.delete()
                if (!raw.renameTo(dest)) {
                    raw.copyTo(dest, overwrite = true)
                    raw.delete()
                }
                resultFile = dest
            } else {
                val nested = try {
                    extractNestedAk3(raw, dir, base.removeSuffix(".zip"))
                } catch (_: Throwable) {
                    null
                }
                if (nested == null) {
                    throw IOException("Downloaded file is not a flashable AnyKernel3 zip (anykernel.sh missing)")
                }
                resultFile = nested
            }
        } finally {
            if (raw.exists()) raw.delete()
        }
        val verified = expected != null
        val note = if (verified) null else "No SHA-256 reported by GitHub"
        return Ak3PreparedZip(resultFile, verified, actual, note)
    }
}
