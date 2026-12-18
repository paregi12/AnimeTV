package com.paregi.animetv.desktop

import com.paregi.animetv.domain.ProfileDirectory
import com.paregi.animetv.domain.ProfileRepository
import com.paregi.animetv.domain.UserProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class DesktopProfileRepository(
    private val store: DesktopPreferencesStore,
    private val namespace: DesktopProfileNamespace,
    private val onDeleteProfile: (String) -> Unit = {}
) : ProfileRepository {
    override suspend fun loadProfiles(): ProfileDirectory = withContext(Dispatchers.IO) {
        val count = store.getInt(KEY_COUNT, 0).coerceIn(0, MAX_PROFILES)
        val profiles = (0 until count).map { i ->
            val p = "profile.$i."
            UserProfile(
                prefix = store.getString("${p}prefix"),
                displayName = store.getString("${p}name").ifBlank { "Default User" },
                avatarId = store.getString("${p}avatarId").ifBlank { "0" },
                avatarUrl = store.getString("${p}avatarUrl").takeIf { it.isNotBlank() },
                avatarTitle = store.getString("${p}avatarTitle").ifBlank { "Anymoe" },
                pin = store.getString("${p}pin").takeIf { it.length == 4 && it.all(Char::isDigit) }.orEmpty(),
                parentalRating = store.getInt("${p}parentalRating", 6).coerceIn(0, 6)
            )
        }.ifEmpty { listOf(defaultProfile()) }
        val storedDefault = store.getString(KEY_DEFAULT_PREFIX)
        val defaultPrefix = storedDefault.takeIf { value -> profiles.any { it.prefix == value } }
        ProfileDirectory(profiles = profiles, defaultPrefix = defaultPrefix)
    }

    override suspend fun createProfile(displayName: String): UserProfile = withContext(Dispatchers.IO) {
        UserProfile(
            prefix = "u${System.currentTimeMillis()}_",
            displayName = displayName.trim().take(18).ifBlank { "New User" },
            avatarId = "0",
            parentalRating = 6
        )
    }

    override suspend fun saveProfiles(directory: ProfileDirectory) = withContext(Dispatchers.IO) {
        val profiles = directory.profiles.take(MAX_PROFILES).ifEmpty { listOf(defaultProfile()) }
        val defaultPrefix = directory.defaultPrefix
            ?.takeIf { value -> profiles.any { it.prefix == value } }
            ?: profiles.first().prefix
        store.edit {
            for (i in 0 until MAX_PROFILES) {
                val p = "profile.$i."
                remove("${p}prefix")
                remove("${p}name")
                remove("${p}avatarId")
                remove("${p}avatarUrl")
                remove("${p}avatarTitle")
                remove("${p}pin")
                remove("${p}parentalRating")
            }
            putInt(KEY_COUNT, profiles.size)
            putString(KEY_DEFAULT_PREFIX, defaultPrefix)
            profiles.forEachIndexed { i, profile ->
                val p = "profile.$i."
                putString("${p}prefix", profile.prefix)
                putString("${p}name", profile.displayName)
                putString("${p}avatarId", profile.avatarId)
                putString("${p}avatarUrl", profile.avatarUrl)
                putString("${p}avatarTitle", profile.avatarTitle)
                putString("${p}pin", profile.pin)
                putInt("${p}parentalRating", profile.parentalRating.coerceIn(0, 6))
            }
        }
    }

    override suspend fun deleteProfileData(prefix: String) = withContext(Dispatchers.IO) {
        if (prefix.isBlank()) return@withContext
        store.removePrefix(listOf(prefix))
        onDeleteProfile(prefix)
    }

    override fun activate(profile: UserProfile) {
        namespace.activate(profile.prefix)
    }

    private fun defaultProfile() = UserProfile(
        prefix = "",
        displayName = "Default User",
        avatarId = "0",
        parentalRating = 6
    )

    private companion object {
        const val KEY_COUNT = "profiles.count"
        const val KEY_DEFAULT_PREFIX = "profiles.defaultPrefix"
        const val MAX_PROFILES = 5
    }
}
