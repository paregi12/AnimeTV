package com.paregi.animetv.desktop

import com.paregi.animetv.domain.AppUpdateCheckResult
import com.paregi.animetv.domain.AppUpdateRepository

internal class DesktopAppUpdateRepository(
    private val versionName: String = resolveVersionName(),
    private val versionCode: Int = resolveVersionCode(versionName)
) : AppUpdateRepository {
    override fun currentVersionName(): String = versionName

    override fun currentVersionCode(): Int = versionCode

    override suspend fun checkForUpdate(cleanDownloadedApk: Boolean): AppUpdateCheckResult =
        AppUpdateCheckResult.UpToDate

    private companion object {
        const val VERSION_PROPERTY = "animetv.version"
        const val DEFAULT_VERSION_NAME = "1.0.7"
        const val DEFAULT_VERSION_CODE = 10007

        fun resolveVersionName(): String =
            System.getProperty(VERSION_PROPERTY)?.trim()?.takeIf { it.isNotEmpty() }
                ?: System.getenv("APP_VERSION_NAME")?.trim()?.takeIf { it.isNotEmpty() }
                ?: DEFAULT_VERSION_NAME

        fun resolveVersionCode(versionName: String): Int =
            parseVersionCode(versionName)
                ?: System.getenv("APP_VERSION_CODE")?.trim()?.toIntOrNull()
                ?: DEFAULT_VERSION_CODE

        fun parseVersionCode(version: String): Int? {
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
