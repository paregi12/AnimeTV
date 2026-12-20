package com.paregi.animetv.desktop

import com.paregi.animetv.domain.AppUpdateCheckResult
import com.paregi.animetv.domain.AppUpdateDownloadProgress
import com.paregi.animetv.domain.AppUpdateDownloadResult
import com.paregi.animetv.domain.AppUpdateInfo
import com.paregi.animetv.domain.AppUpdateRepository
import com.paregi.animetv.jvm.JvmNetworkStack
import com.paregi.animetv.jvm.readBoundedBytes
import java.awt.Desktop
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import javax.swing.SwingUtilities
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal class DesktopAppUpdateRepository(
    private val networkStack: JvmNetworkStack? = null,
    private val store: DesktopPreferencesStore? = null,
    private val logger: DesktopJvmLogger? = null,
    private val versionName: String = resolveVersionName(),
    private val versionCode: Int = resolveVersionCode(versionName)
) : AppUpdateRepository {
    private val downloading = AtomicBoolean(false)

    override fun currentVersionName(): String = versionName

    override fun currentVersionCode(): Int = versionCode

    override fun setAutoUpdateDisabled(disabled: Boolean) {
        store?.edit { putBoolean(PREF_UPDATE_DISABLE, disabled) }
    }

    override suspend fun checkForUpdate(cleanDownloadedApk: Boolean): AppUpdateCheckResult {
        val stack = networkStack ?: return AppUpdateCheckResult.UpToDate
        return withContext(Dispatchers.IO) {
            runCatching {
                stack.execute(
                    url = RELEASES_API_URL,
                    headers = mapOf(
                        "Accept" to "application/vnd.github+json",
                        "Cache-Control" to "no-cache",
                        "User-Agent" to "AnimeTV-Desktop/$versionName"
                    ),
                    bypassDiskCache = true
                ).use { response ->
                    val status = response.responseCode
                    if (status !in 200..299) {
                        return@use AppUpdateCheckResult.Error("Update check failed (HTTP $status)")
                    }
                    val body = response.inputStream?.use {
                        it.readBoundedBytes(MAX_METADATA_BYTES).toString(StandardCharsets.UTF_8)
                    }.orEmpty()
                    if (body.isBlank()) {
                        return@use AppUpdateCheckResult.Error("Update metadata response was empty")
                    }
                    parseDesktopUpdateResponse(
                        body = body,
                        installedVersionCode = currentVersionCode(),
                        autoRemindDisabled = store?.getBoolean(PREF_UPDATE_DISABLE, false) ?: false
                    )
                }
            }.getOrElse { error ->
                if (error is CancellationException) throw error
                logger?.warn(TAG, "Desktop update check failed", error)
                AppUpdateCheckResult.Error("Could not check for updates")
            }
        }
    }

    override suspend fun downloadAndInstall(
        update: AppUpdateInfo,
        onProgress: (AppUpdateDownloadProgress) -> Unit
    ): AppUpdateDownloadResult {
        val stack = networkStack ?: return AppUpdateDownloadResult.Error("Update downloads are unavailable")
        if (!isAllowedDesktopDownloadUrl(update.apkUrl)) {
            return AppUpdateDownloadResult.Error("Unsupported desktop update URL")
        }
        if (!downloading.compareAndSet(false, true)) {
            return AppUpdateDownloadResult.AlreadyInProgress
        }
        val downloadsDir = resolveDownloadsDir()
        val fileName = sanitizeFileName(update.apkUrl, update.versionName)
        val partFile = File(downloadsDir, "$fileName.part")
        val targetFile = File(downloadsDir, fileName)
        return try {
            val sizeLabel = withContext(Dispatchers.IO) {
                currentCoroutineContext().ensureActive()
                downloadsDir.mkdirs()
                partFile.delete()
                val writtenBytes = runInterruptible {
                    stack.execute(
                        url = update.apkUrl,
                        connectTimeoutMs = 20_000,
                        readTimeoutMs = 60_000,
                        bypassDiskCache = true
                    )
                }.use { response ->
                    currentCoroutineContext().ensureActive()
                    val finalUrl = response.finalUrl
                    if (finalUrl == null || !isAllowedDesktopDownloadUrl(finalUrl)) {
                        error("Redirected to unsupported update host")
                    }
                    coroutineScope {
                        val closingNormally = AtomicBoolean(false)
                        val closeWatcher = launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
                            try {
                                awaitCancellation()
                            } finally {
                                if (!closingNormally.get()) {
                                    runCatching { response.close() }
                                }
                            }
                        }
                        try {
                            val status = response.responseCode
                            check(status in 200..299) { "HTTP $status" }
                            val totalBytes = response.getHeaderFieldLong("Content-Length", -1L)
                                .takeIf { it > 0L } ?: -1L
                            check(totalBytes <= MAX_DOWNLOAD_BYTES) { "Update file exceeds size limit" }
                            val stream = checkNotNull(response.inputStream) { "Empty download stream" }
                            stream.use { input ->
                                emitProgress(onProgress, 0L, totalBytes)
                                var lastEmitNs = System.nanoTime()
                                FileOutputStream(partFile).use { output ->
                                    val buffer = ByteArray(DOWNLOAD_BUFFER_SIZE)
                                    var written = 0L
                                    while (true) {
                                        currentCoroutineContext().ensureActive()
                                        val read = runInterruptible { input.read(buffer) }
                                        if (read < 0) break
                                        if (read == 0) continue
                                        written += read
                                        check(written <= MAX_DOWNLOAD_BYTES) { "Update file exceeds size limit" }
                                        output.write(buffer, 0, read)
                                        val now = System.nanoTime()
                                        if (now - lastEmitNs >= PROGRESS_EMIT_INTERVAL_NS) {
                                            emitProgress(onProgress, written, totalBytes)
                                            lastEmitNs = now
                                        }
                                    }
                                    output.fd.sync()
                                    check(written > 0L) { "Downloaded update is empty" }
                                    emitProgress(onProgress, written, if (totalBytes > 0L) maxOf(written, totalBytes) else written)
                                    written
                                }
                            }
                        } finally {
                            closingNormally.set(true)
                            closeWatcher.cancel()
                        }
                    }
                }
                currentCoroutineContext().ensureActive()
                try {
                    Files.move(
                        partFile.toPath(),
                        targetFile.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE
                    )
                } catch (_: Exception) {
                    Files.move(partFile.toPath(), targetFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
                formatDownloadSize(writtenBytes)
            }
            openDownloadsFolder(downloadsDir)
            AppUpdateDownloadResult.Downloaded(sizeLabel)
        } catch (cancelled: CancellationException) {
            runCatching { partFile.delete() }
            throw cancelled
        } catch (error: Exception) {
            runCatching { partFile.delete() }
            currentCoroutineContext().ensureActive()
            logger?.warn(TAG, "Failed to download desktop update", error)
            AppUpdateDownloadResult.Error(error.message ?: "Download failed")
        } finally {
            downloading.set(false)
        }
    }

    private fun emitProgress(
        onProgress: (AppUpdateDownloadProgress) -> Unit,
        downloadedBytes: Long,
        totalBytes: Long
    ) {
        val progress = AppUpdateDownloadProgress(downloadedBytes, totalBytes)
        if (SwingUtilities.isEventDispatchThread()) {
            onProgress(progress)
        } else {
            SwingUtilities.invokeLater { onProgress(progress) }
        }
    }

    private fun openDownloadsFolder(dir: File) {
        Thread({
            runCatching {
                if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                    Desktop.getDesktop().open(dir)
                }
            }
        }, "DesktopUpdateOpenDir").apply {
            isDaemon = true
            start()
        }
    }

    private fun resolveDownloadsDir(): File {
        val home = System.getProperty("user.home").orEmpty()
        val downloads = File(home, "Downloads")
        return if (downloads.isDirectory || downloads.mkdirs()) downloads else DesktopAppPaths.cacheDir
    }

    companion object {
        const val RELEASES_API_URL =
            "https://api.github.com/repos/paregi12/AnimeTV/releases?per_page=50"
        private const val DESKTOP_TAG_PREFIX = "desktop-v"
        private const val TAG = "AnimeTVDesktopUpdate"
        private const val PREF_UPDATE_DISABLE = "update-disable"
        private const val VERSION_PROPERTY = "animetv.version"
        private const val DEFAULT_VERSION_NAME = "1.0.7"
        private const val DEFAULT_VERSION_CODE = 10007
        private const val MAX_METADATA_BYTES = 2 * 1024 * 1024
        private const val MAX_DOWNLOAD_BYTES = 512L * 1024L * 1024L
        private const val DOWNLOAD_BUFFER_SIZE = 64 * 1024
        private const val PROGRESS_EMIT_INTERVAL_NS = 120_000_000L

        private val ALLOWED_HOSTS = setOf(
            "github.com",
            "objects.githubusercontent.com",
            "release-assets.githubusercontent.com",
            "raw.githubusercontent.com"
        )
        private val UNSAFE_FILE_CHARS = Regex("[^A-Za-z0-9._-]")
        private val OS_RELEASE_ID_REGEX = Regex("(?m)^(?:ID|ID_LIKE)=(.*)$")

        internal fun parseDesktopUpdateResponse(
            body: String,
            installedVersionCode: Int,
            autoRemindDisabled: Boolean,
            osName: String = System.getProperty("os.name").orEmpty(),
            osArch: String = System.getProperty("os.arch").orEmpty(),
            linuxOsRelease: String = readLinuxOsRelease(osName)
        ): AppUpdateCheckResult {
            val releases = runCatching { JSONArray(body) }.getOrNull()
                ?: return AppUpdateCheckResult.Error("Invalid update metadata")
            var bestCode = installedVersionCode
            var bestUpdate: AppUpdateInfo? = null
            for (i in 0 until releases.length()) {
                val release = releases.optJSONObject(i) ?: continue
                if (release.optBoolean("draft", false)) continue
                val tag = release.optSafeString("tag_name").trim()
                if (!tag.startsWith(DESKTOP_TAG_PREFIX, ignoreCase = true)) continue
                val versionName = tag.substring(DESKTOP_TAG_PREFIX.length).trim()
                val remoteCode = parseVersionCode(versionName) ?: continue
                if (remoteCode <= bestCode) continue
                val assets = release.optJSONArray("assets") ?: continue
                val asset = selectDesktopAsset(assets, osName, osArch, linuxOsRelease) ?: continue
                val updateUrl = asset.optSafeString("browser_download_url").trim()
                val assetSize = asset.optLong("size", 0L)
                val sizeLabel = if (assetSize > 0L) formatDownloadSize(assetSize) else "Unknown"
                val changelog = release.optSafeString("body").trim()
                    .ifBlank { "- Bug fixes and improvements" }
                bestCode = remoteCode
                bestUpdate = AppUpdateInfo(
                    versionCode = remoteCode,
                    versionName = versionName,
                    sizeLabel = sizeLabel,
                    apkUrl = updateUrl,
                    changelog = changelog
                )
            }
            return bestUpdate?.let {
                AppUpdateCheckResult.Available(update = it, autoRemindDisabled = autoRemindDisabled)
            } ?: AppUpdateCheckResult.UpToDate
        }

        internal fun selectDesktopAsset(
            assets: JSONArray,
            osName: String,
            osArch: String,
            linuxOsRelease: String
        ): JSONObject? {
            val suffixes = preferredAssetSuffixes(osName, osArch, linuxOsRelease)
            if (suffixes.isEmpty()) return null
            for (suffix in suffixes) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optSafeString("name").trim().lowercase(Locale.ROOT)
                    val url = asset.optSafeString("browser_download_url").trim()
                    if (name.endsWith(suffix) && isAllowedDesktopDownloadUrl(url)) {
                        return asset
                    }
                }
            }
            return null
        }

        private fun preferredAssetSuffixes(
            osName: String,
            osArch: String,
            linuxOsRelease: String
        ): List<String> {
            val os = osName.lowercase(Locale.ROOT)
            val arch = normalizeArch(osArch)
            return when {
                os.contains("win") -> listOf(
                    "windows-$arch.exe",
                    "windows-$arch.msi",
                    "windows-$arch-portable.7z"
                )
                os.contains("mac") -> listOf("macos-$arch.dmg")
                os.contains("linux") -> {
                    val tokens = OS_RELEASE_ID_REGEX.findAll(linuxOsRelease)
                        .map { it.groupValues[1].lowercase(Locale.ROOT) }
                        .joinToString(" ")
                    when {
                        tokens.contains("debian") || tokens.contains("ubuntu") -> listOf(
                            "linux-$arch.deb",
                            "linux-$arch-portable.tar.xz",
                            "linux-$arch.rpm"
                        )
                        tokens.contains("fedora") || tokens.contains("rhel") ||
                            tokens.contains("centos") || tokens.contains("suse") ||
                            tokens.contains("rocky") || tokens.contains("almalinux") -> listOf(
                            "linux-$arch.rpm",
                            "linux-$arch-portable.tar.xz",
                            "linux-$arch.deb"
                        )
                        else -> listOf(
                            "linux-$arch-portable.tar.xz",
                            "linux-$arch.deb",
                            "linux-$arch.rpm"
                        )
                    }
                }
                else -> emptyList()
            }
        }

        private fun normalizeArch(rawArch: String): String = when (rawArch.trim().lowercase(Locale.ROOT)) {
            "aarch64", "arm64" -> "arm64"
            "amd64", "x86_64", "x64" -> "x64"
            else -> rawArch.trim().lowercase(Locale.ROOT)
        }

        private fun readLinuxOsRelease(osName: String): String {
            if (!osName.lowercase(Locale.ROOT).contains("linux")) return ""
            return runCatching { File("/etc/os-release").readText(StandardCharsets.UTF_8) }.getOrDefault("")
        }

        internal fun isAllowedDesktopDownloadUrl(rawUrl: String): Boolean {
            val uri = runCatching { URI(rawUrl) }.getOrNull() ?: return false
            if (!"https".equals(uri.scheme, ignoreCase = true)) return false
            val host = uri.host?.lowercase(Locale.ROOT) ?: return false
            if (host !in ALLOWED_HOSTS) return false
            val path = uri.path.orEmpty().lowercase(Locale.ROOT)
            if (path.isEmpty() || path.endsWith("/") || path.endsWith(".apk")) return false
            return true
        }

        private fun sanitizeFileName(rawUrl: String, versionName: String): String {
            val base = runCatching { URI(rawUrl).path.substringAfterLast('/') }.getOrDefault("")
            val cleanBase = base.replace(UNSAFE_FILE_CHARS, "_").trim('.').takeIf { it.isNotBlank() }
                ?: "animetv-desktop"
            val cleanVer = versionName.replace(UNSAFE_FILE_CHARS, "_").trim('.').ifBlank { "update" }
            return if (cleanBase.contains(cleanVer)) cleanBase else "AnimeTV-$cleanVer-$cleanBase"
        }

        private fun JSONObject.optSafeString(key: String): String =
            if (isNull(key)) "" else optString(key, "")

        private fun formatDownloadSize(bytes: Long): String {
            val megabytes = bytes / (1024.0 * 1024.0)
            return if (megabytes >= 1.0) {
                String.format(Locale.US, "%.1f MB", megabytes)
            } else {
                "${maxOf(1L, bytes / 1024L)} KB"
            }
        }

        private fun resolveVersionName(): String =
            System.getProperty(VERSION_PROPERTY)?.trim()?.takeIf { it.isNotEmpty() }
                ?: System.getenv("APP_VERSION_NAME")?.trim()?.takeIf { it.isNotEmpty() }
                ?: DEFAULT_VERSION_NAME

        private fun resolveVersionCode(versionName: String): Int =
            parseVersionCode(versionName)
                ?: System.getenv("APP_VERSION_CODE")?.trim()?.toIntOrNull()
                ?: DEFAULT_VERSION_CODE

        private fun parseVersionCode(version: String): Int? {
            val cleaned = version.trim().replace(Regex("^(?i)(?:kmp-)?v?"), "")
            val parts = cleaned.split('.')
            if (parts.size != 3) return null
            if (parts.any { it.isEmpty() || !it.all { ch -> ch in '0'..'9' } }) return null
            val major = parts[0].toIntOrNull() ?: return null
            val minor = parts[1].toIntOrNull()?.takeIf { it in 0..99 } ?: return null
            val patch = parts[2].toIntOrNull()?.takeIf { it in 0..99 } ?: return null
            val code = major.toLong() * 10_000L + minor.toLong() * 100L + patch.toLong()
            return code.takeIf { it in 0L..Int.MAX_VALUE.toLong() }?.toInt()
        }
    }
}
