package com.paregi.animetv

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.paregi.animetv.domain.AppUpdateCheckResult
import com.paregi.animetv.domain.AppUpdateDownloadProgress
import com.paregi.animetv.domain.AppUpdateDownloadResult
import com.paregi.animetv.domain.AppUpdateInfo
import com.paregi.animetv.domain.AppUpdateRepository
import com.paregi.animetv.jvm.JvmNetworkStack
import com.paregi.animetv.jvm.readBoundedBytes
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
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.lang.ref.WeakReference
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/** Checks kmp server.json, downloads release APKs into filesDir, and triggers FileProvider installs. */
class AndroidAppUpdateRepository(
    context: Context,
    private val networkStack: JvmNetworkStack,
    activity: Activity? = null
) : AppUpdateRepository {
    private val appContext = context.applicationContext
    private val activityRef = WeakReference(activity)
    private val preferences = appContext.getSharedPreferences("SERVER", Context.MODE_PRIVATE)
    private val downloading = AtomicBoolean(false)
    private val cachedPackageInfo: PackageInfo? by lazy { loadPackageInfo() }

    override fun currentVersionName(): String = readPackageInfo()?.versionName.orEmpty()

    override fun currentVersionCode(): Int =
        readPackageInfo()?.let { PackageInfoCompat.getLongVersionCode(it).toInt() } ?: 0

    override fun setAutoUpdateDisabled(disabled: Boolean) {
        preferences.edit().putBoolean(PREF_UPDATE_DISABLE, disabled).apply()
    }

    override suspend fun checkForUpdate(cleanDownloadedApk: Boolean): AppUpdateCheckResult =
        withContext(Dispatchers.IO) {
            if (cleanDownloadedApk && !downloading.get()) {
                cleanupUpdateFiles()
            }
            val url = "$SERVER_JSON_URL?${System.currentTimeMillis()}"
            runCatching {
                networkStack.execute(
                    url = url,
                    headers = mapOf(
                        "Accept" to "application/json",
                        "Cache-Control" to "no-cache"
                    )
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
                    parseUpdateResponse(
                        body = body,
                        installedVersionCode = currentVersionCode(),
                        autoRemindDisabled = preferences.getBoolean(PREF_UPDATE_DISABLE, false)
                    )
                }
            }.getOrElse { error ->
                if (error is CancellationException) throw error
                Log.w(TAG, "Update check failed", error)
                AppUpdateCheckResult.Error("Could not check for updates")
            }
        }

    override suspend fun downloadAndInstall(
        update: AppUpdateInfo,
        onProgress: (AppUpdateDownloadProgress) -> Unit
    ): AppUpdateDownloadResult {
        if (!downloading.compareAndSet(false, true)) {
            return AppUpdateDownloadResult.AlreadyInProgress
        }
        val partFile = File(appContext.filesDir, UPDATE_PART_NAME)
        val apkFile = File(appContext.filesDir, UPDATE_APK_NAME)
        return try {
            if (!ensurePackageInstallAllowed()) {
                return AppUpdateDownloadResult.Error("Allow 'Install unknown apps' for AnimeTV and retry")
            }
            val sizeLabel = withContext(Dispatchers.IO) {
                currentCoroutineContext().ensureActive()
                partFile.parentFile?.mkdirs()
                partFile.delete()
                apkFile.delete()
                val (writtenBytes, knownTotalBytes) = runInterruptible {
                    networkStack.execute(
                        url = update.apkUrl,
                        connectTimeoutMs = 20_000,
                        readTimeoutMs = 60_000
                    )
                }.use { response ->
                    currentCoroutineContext().ensureActive()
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
                            val stream = checkNotNull(response.inputStream) { "Empty download stream" }
                            stream.use { input ->
                                emitProgress(onProgress, 0L, totalBytes)
                                var lastEmitMs = SystemClock.elapsedRealtime()
                                FileOutputStream(partFile).use { output ->
                                    val buffer = ByteArray(DOWNLOAD_BUFFER_SIZE)
                                    val header = ByteArray(2)
                                    var headerLen = 0
                                    var written = 0L
                                    var checkedMagic = false
                                    while (true) {
                                        currentCoroutineContext().ensureActive()
                                        val read = runInterruptible { input.read(buffer) }
                                        if (read < 0) break
                                        if (read == 0) continue
                                        if (!checkedMagic) {
                                            val toCopy = minOf(read, 2 - headerLen)
                                            System.arraycopy(buffer, 0, header, headerLen, toCopy)
                                            headerLen += toCopy
                                            if (headerLen == 2) {
                                                check(header[0] == ZIP_MAGIC_P && header[1] == ZIP_MAGIC_K) {
                                                    "Downloaded file is not a valid APK"
                                                }
                                                checkedMagic = true
                                            }
                                        }
                                        output.write(buffer, 0, read)
                                        written += read
                                        val now = SystemClock.elapsedRealtime()
                                        if (now - lastEmitMs >= PROGRESS_EMIT_INTERVAL_MS) {
                                            emitProgress(onProgress, written, totalBytes)
                                            lastEmitMs = SystemClock.elapsedRealtime()
                                        }
                                    }
                                    output.fd.sync()
                                    check(written > 0L) { "Downloaded APK is empty" }
                                    check(checkedMagic) { "Downloaded file is not a valid APK" }
                                    written to totalBytes
                                }
                            }
                        } finally {
                            closingNormally.set(true)
                            closeWatcher.cancel()
                        }
                    }
                }
                currentCoroutineContext().ensureActive()
                if (!partFile.renameTo(apkFile)) {
                    partFile.copyTo(apkFile, overwrite = true)
                    partFile.delete()
                }
                val finalTotal = if (knownTotalBytes > 0L) {
                    maxOf(writtenBytes, knownTotalBytes)
                } else {
                    writtenBytes
                }
                emitProgress(onProgress, writtenBytes, finalTotal)
                formatDownloadSize(writtenBytes)
            }
            val installed = if (ensurePackageInstallAllowed()) {
                withContext(Dispatchers.Main) { launchApkInstaller(apkFile) }
                true
            } else {
                false
            }
            if (!installed) {
                AppUpdateDownloadResult.Error("Allow 'Install unknown apps' for AnimeTV and retry")
            } else {
                AppUpdateDownloadResult.Downloaded(sizeLabel)
            }
        } catch (error: CancellationException) {
            runCatching { partFile.delete() }
            runCatching { apkFile.delete() }
            throw error
        } catch (error: Exception) {
            runCatching { partFile.delete() }
            runCatching { apkFile.delete() }
            // Unblocking input.read via response.close() surfaces as an IO exception on cancel.
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Failed to download or launch update APK", error)
            AppUpdateDownloadResult.Error(error.message ?: "Download failed")
        } finally {
            downloading.set(false)
        }
    }

    private suspend fun emitProgress(
        onProgress: (AppUpdateDownloadProgress) -> Unit,
        downloadedBytes: Long,
        totalBytes: Long
    ) {
        withContext(Dispatchers.Main.immediate) {
            onProgress(AppUpdateDownloadProgress(downloadedBytes, totalBytes))
        }
    }

    private fun readPackageInfo(): PackageInfo? = cachedPackageInfo

    private fun loadPackageInfo(): PackageInfo? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            appContext.packageManager.getPackageInfo(
                appContext.packageName,
                PackageManager.PackageInfoFlags.of(0L)
            )
        } else {
            @Suppress("DEPRECATION")
            appContext.packageManager.getPackageInfo(appContext.packageName, 0)
        }
    }.getOrNull()

    private fun cleanupUpdateFiles() {
        runCatching { File(appContext.filesDir, UPDATE_APK_NAME).delete() }
        runCatching { File(appContext.filesDir, UPDATE_PART_NAME).delete() }
    }

    private suspend fun ensurePackageInstallAllowed(): Boolean = withContext(Dispatchers.Main) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !appContext.packageManager.canRequestPackageInstalls()
        ) {
            launchUnknownSourcesSettings()
            false
        } else {
            true
        }
    }

    private fun launchUnknownSourcesSettings() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val settingsIntent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${appContext.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val host = activityRef.get()?.takeIf { !it.isFinishing && !it.isDestroyed }
        runCatching {
            if (host != null) host.startActivity(settingsIntent) else appContext.startActivity(settingsIntent)
        }
    }

    private fun launchApkInstaller(apkFile: File) {
        val authority = "${appContext.packageName}.provider"
        val uri = FileProvider.getUriForFile(appContext, authority, apkFile)
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, APK_MIME_TYPE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        grantInstallerUriPermissions(viewIntent, uri)
        val host = activityRef.get()?.takeIf { !it.isFinishing && !it.isDestroyed }
        try {
            if (host != null) host.startActivity(viewIntent) else appContext.startActivity(viewIntent)
        } catch (_: ActivityNotFoundException) {
            @Suppress("DEPRECATION")
            val legacyIntent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
                data = uri
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            grantInstallerUriPermissions(legacyIntent, uri)
            if (host != null) host.startActivity(legacyIntent) else appContext.startActivity(legacyIntent)
        }
    }

    private fun grantInstallerUriPermissions(intent: Intent, uri: Uri) {
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            appContext.packageManager.queryIntentActivities(
                intent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            appContext.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
        }
        resolved.forEach { info ->
            runCatching {
                appContext.grantUriPermission(
                    info.activityInfo.packageName,
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
    }

    companion object {
        const val SERVER_JSON_URL =
            "https://raw.githubusercontent.com/paregi12/AnimeTV/kmp/server.json"
        private const val PREF_UPDATE_DISABLE = "update-disable"
        private const val MAX_METADATA_BYTES = 2 * 1024 * 1024
        private const val UPDATE_APK_NAME = "update.apk"
        private const val UPDATE_PART_NAME = "update.apk.part"
        private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
        private const val DOWNLOAD_BUFFER_SIZE = 64 * 1024
        private const val PROGRESS_EMIT_INTERVAL_MS = 120L
        private const val ZIP_MAGIC_P = 0x50.toByte()
        private const val ZIP_MAGIC_K = 0x4B.toByte()
        private const val TAG = "AnimeTVUpdate"

        internal fun parseUpdateResponse(
            body: String,
            installedVersionCode: Int,
            autoRemindDisabled: Boolean
        ): AppUpdateCheckResult {
            val json = runCatching { JSONObject(body) }.getOrNull()
                ?: return AppUpdateCheckResult.Error("Invalid update metadata")
            val remoteCode = json.optInt("appnum", 0)
            val versionName = json.optString("appver", "").trim()
            val apkUrl = json.optString("appurl", "").trim()
            val sizeLabel = json.optString("appsize", "").trim().ifBlank { "Unknown" }
            val changelog = json.optString("appnote", "").trim()
                .ifBlank { "- Bug fixes and improvements" }

            val validUrl = apkUrl.startsWith("https://", ignoreCase = true)
            if (remoteCode > installedVersionCode && validUrl && versionName.isNotBlank()) {
                return AppUpdateCheckResult.Available(
                    update = AppUpdateInfo(
                        versionCode = remoteCode,
                        versionName = versionName,
                        sizeLabel = sizeLabel,
                        apkUrl = apkUrl,
                        changelog = changelog
                    ),
                    autoRemindDisabled = autoRemindDisabled
                )
            }
            return AppUpdateCheckResult.UpToDate
        }

        internal fun formatDownloadSize(bytes: Long): String {
            val megabytes = bytes / (1024.0 * 1024.0)
            return if (megabytes >= 1.0) {
                String.format(Locale.US, "%.1f MB", megabytes)
            } else {
                "${maxOf(1L, bytes / 1024L)} KB"
            }
        }
    }
}
