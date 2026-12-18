package com.paregi.animetv.desktop

import com.paregi.animetv.domain.AppUpdateCheckResult
import com.paregi.animetv.domain.AppUpdateRepository

internal class DesktopAppUpdateRepository(
    private val versionName: String = System.getenv("APP_VERSION_NAME")?.takeIf { it.isNotBlank() } ?: "1.0.7",
    private val versionCode: Int = System.getenv("APP_VERSION_CODE")?.toIntOrNull() ?: 10007
) : AppUpdateRepository {
    override fun currentVersionName(): String = versionName

    override fun currentVersionCode(): Int = versionCode

    override suspend fun checkForUpdate(cleanDownloadedApk: Boolean): AppUpdateCheckResult =
        AppUpdateCheckResult.UpToDate
}
