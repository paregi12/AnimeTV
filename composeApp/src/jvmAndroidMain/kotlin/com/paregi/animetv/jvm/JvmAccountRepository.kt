package com.paregi.animetv.jvm

import com.paregi.animetv.domain.AccountProvider
import com.paregi.animetv.domain.AccountRepository
import com.paregi.animetv.domain.AccountState
import com.paregi.animetv.domain.Anime
import com.paregi.animetv.domain.AnimeTrackingState
import com.paregi.animetv.domain.ConnectedAccount
import com.paregi.animetv.domain.LoginPollResult
import com.paregi.animetv.domain.LoginSession
import com.paregi.animetv.domain.ProviderTrackingState
import com.paregi.animetv.domain.SourceCatalog
import com.paregi.animetv.domain.TrackedAnimeEntry
import com.paregi.animetv.domain.TrackedAnimePage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** Account tokens and the existing QR authorization relay for AniList and MAL. */
class JvmAccountRepository(
    private val store: KeyValueStore,
    private val networkStack: JvmNetworkStack,
    private val profilePrefixProvider: () -> String,
    private val userAgent: String
) : AccountRepository {
    private val http = JvmAccountHttpClient(networkStack, userAgent)
    private val progressAttempts = JvmLruCache<String, Long>(256)
    private val malRefreshMutex = Mutex()

    override suspend fun readAccounts(): AccountState {
        val prefix = profilePrefixProvider()
        return withContext(Dispatchers.IO) {
            AccountState(
                aniListUsername = readAccount(prefix, AccountProvider.ANILIST)?.username,
                malUsername = readAccount(prefix, AccountProvider.MAL)?.username
            )
        }
    }

    override suspend fun loadProfileAvatars(): Map<String, String> {
        val prefix = profilePrefixProvider()
        return withContext(Dispatchers.IO) {
            coroutineScope {
                val aniListToken = accessToken(prefix, AccountProvider.ANILIST)
                val malToken = accessToken(prefix, AccountProvider.MAL)
                val aniListAvatar = aniListToken?.let { token ->
                    async {
                        runCatching {
                            val response = postJson(
                                "https://graphql.anilist.co",
                                JSONObject().put("query", "query { Viewer { avatar { large } } }").toString(),
                                mapOf("Authorization" to "Bearer $token", "Origin" to "https://anilist.co")
                            )
                            response.optJSONObject("data")?.optJSONObject("Viewer")
                                ?.optJSONObject("avatar")?.optNonNullString("large")
                                ?.takeIf { it.startsWith("http") }
                        }.getOrNull()
                    }
                }
                val malAvatar = malToken?.let { token ->
                    async {
                        runCatching {
                            JSONObject(
                                getText(
                                    "https://api.myanimelist.net/v2/users/@me?fields=picture",
                                    mapOf(
                                        "Authorization" to "Bearer $token",
                                        "X-MAL-CLIENT-ID" to MAL_CLIENT_ID,
                                        "Accept" to "application/json"
                                    )
                                )
                            ).optNonNullString("picture").takeIf { it.startsWith("http") }
                        }.getOrNull()
                    }
                }
                buildMap {
                    aniListAvatar?.await()?.let { put("-anilist", it) }
                    malAvatar?.await()?.let { put("-mal", it) }
                }
            }
        }
    }

    override suspend fun startLogin(provider: AccountProvider): LoginSession = withContext(Dispatchers.IO) {
        val loginId = when (provider) {
            AccountProvider.ANILIST -> "AL" + System.currentTimeMillis() + "Y"
            AccountProvider.MAL -> "MAL" + System.currentTimeMillis() + "L"
        }
        val root = relayRoot(provider)
        repeat(30) {
            val check = relayJson("$root/check?lid=$loginId&t=${System.currentTimeMillis()}")
            if (check.optInt("st", -1) == 0) {
                return@withContext LoginSession(
                    provider = provider,
                    id = loginId,
                    loginUrl = "$root/login?lid=$loginId"
                )
            }
            delay(2_000)
        }
        error("The login relay did not become ready")
    }

    override suspend fun loginMalWithPassword(
        username: String,
        password: String
    ): ConnectedAccount {
        val prefix = profilePrefixProvider()
        return withContext(Dispatchers.IO) {
            val cleanUsername = username.trim()
            require(cleanUsername.isNotBlank() && password.isNotBlank()) {
                "Username and password are required"
            }
            val body = buildString {
                append("client_id=").append(formEncode(MAL_CLIENT_ID))
                append("&grant_type=password")
                append("&password=").append(formEncode(password))
                append("&username=").append(formEncode(cleanUsername))
            }
            val response = networkStack.execute(
                url = "https://api.myanimelist.net/v2/auth/token",
                method = "POST",
                headers = mapOf(
                    "X-MAL-Client-ID" to MAL_CLIENT_ID,
                    "Content-Type" to "application/x-www-form-urlencoded",
                    "Accept" to "application/json",
                    "User-Agent" to userAgent
                ),
                body = body.toByteArray(Charsets.UTF_8)
            )
            val responseText = try {
                val status = response.responseCode
                val stream = if (status in 200..299) response.inputStream else response.errorStream
                val text = stream?.use { it.readBoundedBytes(1024 * 1024).toString(Charsets.UTF_8) }.orEmpty()
                if (status !in 200..299) {
                    val message = runCatching {
                        JSONObject(text).let { json ->
                            json.optNonNullString("message").ifBlank { json.optNonNullString("error") }
                        }
                    }.getOrNull()?.takeIf { it.isNotBlank() }
                    error(message ?: "MyAnimeList login failed (HTTP $status)")
                }
                text
            } finally {
                response.close()
            }
            val json = JSONObject(responseText)
            val token = json.optNonNullString("access_token")
            if (token.isBlank()) {
                val message = json.optNonNullString("message").ifBlank { json.optNonNullString("error") }
                error(message.ifBlank { "MyAnimeList returned no access token" })
            }
            val expiresIn = json.optLong("expires_in").takeIf { it > 0 } ?: 2_592_000L
            val saved = JSONObject()
                .put("access_token", token)
                .put("expires_at", System.currentTimeMillis() / 1000 + expiresIn)
                .put("username", cleanUsername)
                .put("refresh_token", json.optNonNullString("refresh_token").takeIf { it.isNotBlank() })
            writeAccount(prefix, AccountProvider.MAL, saved)
            ConnectedAccount(AccountProvider.MAL, cleanUsername)
        }
    }

    override suspend fun pollLogin(session: LoginSession): LoginPollResult {
        val prefix = profilePrefixProvider()
        return withContext(Dispatchers.IO) {
            val response = runCatching {
                relayJson("${relayRoot(session.provider)}/check?lid=${session.id}&t=${System.currentTimeMillis()}")
            }.getOrElse { error ->
                if (error is CancellationException) throw error
                return@withContext LoginPollResult.Waiting
            }
            when (response.optInt("st", -1)) {
                0 -> LoginPollResult.Waiting
                1 -> LoginPollResult.Authorizing
                2 -> completeLogin(prefix, session.provider, response)
                else -> LoginPollResult.Waiting
            }
        }
    }

    override suspend fun cancelLogin(session: LoginSession) {
        withContext(Dispatchers.IO) {
            runCatching {
                relayJson(
                    "${relayRoot(session.provider)}/check?lid=${session.id}&del=${System.currentTimeMillis()}"
                )
            }
        }
    }

    override suspend fun disconnect(provider: AccountProvider) {
        val prefix = profilePrefixProvider()
        withContext(Dispatchers.IO) {
            writeAccount(prefix, provider, null)
        }
    }

    override suspend fun loadTracking(anime: Anime): AnimeTrackingState {
        val prefix = profilePrefixProvider()
        return withContext(Dispatchers.IO) {
            val aniListToken = accessToken(prefix, AccountProvider.ANILIST)
            val malToken = accessToken(prefix, AccountProvider.MAL)
            val aniListId = anime.aniListId?.toIntOrNull()
            val malId = anime.malId?.toLongOrNull()
            val media = resolveAniListMedia(anime, aniListToken)
            val resolvedAniListId = media?.optInt("id")?.takeIf { it > 0 } ?: aniListId
            val resolvedMalId = media?.optInt("idMal")?.takeIf { it > 0 }?.toLong() ?: malId
            val aniListEntry = media?.optJSONObject("mediaListEntry")
            val malStatus = if (malToken != null && resolvedMalId != null) {
                runCatching {
                    JSONObject(
                        getText(
                            "https://api.myanimelist.net/v2/anime/$resolvedMalId?fields=my_list_status",
                            mapOf(
                                "Authorization" to "Bearer $malToken",
                                "X-MAL-CLIENT-ID" to MAL_CLIENT_ID,
                                "Accept" to "application/json"
                            )
                        )
                    ).optJSONObject("my_list_status")
                }.getOrNull()
            } else null

            AnimeTrackingState(
                aniList = ProviderTrackingState(
                    connected = aniListToken != null,
                    mediaId = resolvedAniListId?.toString(),
                    entryId = aniListEntry?.optInt("id")?.takeIf { it > 0 }?.toString(),
                    progress = aniListEntry?.optInt("progress"),
                    status = aniListEntry?.optNonNullString("status")?.takeIf { it.isNotBlank() }
                ),
                mal = ProviderTrackingState(
                    connected = malToken != null,
                    mediaId = resolvedMalId?.toString(),
                    entryId = malStatus?.let { resolvedMalId?.toString() },
                    progress = malStatus?.optInt("num_episodes_watched"),
                    status = malStatus?.optNonNullString("status")?.takeIf { it.isNotBlank() }
                )
            )
        }
    }

    override suspend fun setTracking(anime: Anime, provider: AccountProvider, tracked: Boolean) {
        val status = when (provider) {
            AccountProvider.ANILIST -> if (tracked) "CURRENT" else null
            AccountProvider.MAL -> if (tracked) "watching" else null
        }
        setTrackingStatus(anime, provider, status)
    }

    override suspend fun setTrackingStatus(anime: Anime, provider: AccountProvider, status: String?) {
        val prefix = profilePrefixProvider()
        withContext(Dispatchers.IO) {
            val token = accessToken(prefix, provider) ?: error(
                "Connect ${if (provider == AccountProvider.ANILIST) "AniList" else "MyAnimeList"} in Settings first"
            )
            val aniListId = anime.aniListId?.toIntOrNull()
            val malId = anime.malId?.toLongOrNull()
            val aniListToken = if (provider == AccountProvider.ANILIST) token
            else accessToken(prefix, AccountProvider.ANILIST)
            val media = resolveAniListMedia(anime, aniListToken)
            when (provider) {
                AccountProvider.ANILIST -> {
                    val mediaId = media?.optInt("id")?.takeIf { it > 0 } ?: aniListId
                        ?: error("Could not match this title to AniList")
                    if (status != null) {
                        val validStatus = status.uppercase()
                        check(validStatus in setOf("CURRENT", "PLANNING", "COMPLETED", "DROPPED", "PAUSED", "REPEATING")) {
                            "Unsupported AniList status"
                        }
                        val result = aniListRequest(
                            JSONObject().put(
                                "query",
                                "mutation(\$mediaId:Int,\$status:MediaListStatus!){SaveMediaListEntry(mediaId:\$mediaId,status:\$status){id mediaId status}}"
                            ).put("variables", JSONObject().put("mediaId", mediaId).put("status", validStatus)).toString(),
                            token
                        )
                        check(result.optJSONObject("data")?.optJSONObject("SaveMediaListEntry") != null) {
                            "AniList did not save this title"
                        }
                    } else {
                        val entryId = media?.optJSONObject("mediaListEntry")?.optInt("id")
                            ?.takeIf { it > 0 } ?: error("This title is not on AniList")
                        val result = aniListRequest(
                            JSONObject().put(
                                "query",
                                "mutation(\$id:Int){DeleteMediaListEntry(id:\$id){deleted}}"
                            ).put("variables", JSONObject().put("id", entryId)).toString(),
                            token
                        )
                        check(result.optJSONObject("data")?.optJSONObject("DeleteMediaListEntry") != null) {
                            "AniList did not remove this title"
                        }
                    }
                }
                AccountProvider.MAL -> {
                    val resolvedMalId = media?.optInt("idMal")?.takeIf { it > 0 }?.toLong() ?: malId
                        ?: error("Could not match this title to MyAnimeList")
                    val url = "https://api.myanimelist.net/v2/anime/$resolvedMalId/my_list_status"
                    val headers = mapOf(
                        "Authorization" to "Bearer $token",
                        "X-MAL-CLIENT-ID" to MAL_CLIENT_ID
                    )
                    if (status != null) {
                        val validStatus = status.lowercase()
                        check(validStatus in setOf("watching", "completed", "on_hold", "dropped", "plan_to_watch")) {
                            "Unsupported MyAnimeList status"
                        }
                        putForm(url, "status=${formEncode(validStatus)}", headers)
                    } else {
                        deleteRequest(url, headers)
                    }
                }
            }
            clearAttempts(prefix, provider, anime.id)
        }
    }

    override suspend fun loadAccountList(
        provider: AccountProvider,
        status: String,
        page: Int
    ): TrackedAnimePage {
        val prefix = profilePrefixProvider()
        return withContext(Dispatchers.IO) {
            val token = accessToken(prefix, provider) ?: error("Connect the account in Settings first")
            when (provider) {
                AccountProvider.ANILIST -> {
                    val username = readAccount(prefix, provider)?.username ?: error("AniList account is unavailable")
                    val body = JSONObject().put(
                        "query",
                        "query(\$userName:String!,\$page:Int!,\$perPage:Int!,\$status:MediaListStatus!){Page(page:\$page,perPage:\$perPage){pageInfo{hasNextPage} mediaList(userName:\$userName,type:ANIME,status:\$status,sort:UPDATED_TIME_DESC){progress status media{id idMal title{english romaji native} coverImage{large medium} bannerImage description episodes nextAiringEpisode{episode} format seasonYear averageScore isAdult}}}}"
                    ).put(
                        "variables",
                        JSONObject()
                            .put("userName", username)
                            .put("page", page.coerceAtLeast(1))
                            .put("perPage", 25)
                            .put("status", status)
                    ).toString()
                    val root = aniListRequest(body, token)
                    val pageData = root.optJSONObject("data")?.optJSONObject("Page")
                        ?: error("AniList did not return a list page")
                    val pageInfo = pageData.optJSONObject("pageInfo")
                    val mediaList = pageData.optJSONArray("mediaList") ?: JSONArray()
                    TrackedAnimePage(
                        entries = (0 until mediaList.length()).mapNotNull { index ->
                            val entry = mediaList.optJSONObject(index) ?: return@mapNotNull null
                            val media = entry.optJSONObject("media") ?: return@mapNotNull null
                            if (media.optBoolean("isAdult")) return@mapNotNull null
                            val mediaId = media.optInt("id").takeIf { it > 0 } ?: return@mapNotNull null
                            val titles = media.optJSONObject("title")
                            val title = titles?.optNonNullString("english").orEmpty()
                                .ifBlank { titles?.optNonNullString("romaji").orEmpty() }
                                .ifBlank { titles?.optNonNullString("native").orEmpty() }
                                .ifBlank { mediaId.toString() }
                            val cover = media.optJSONObject("coverImage")
                            TrackedAnimeEntry(
                                anime = Anime(
                                    id = "anilist:$mediaId|${JvmUrlUtils.encodeComponent(title)}",
                                    title = title,
                                    originalTitle = titles?.optNonNullString("native")?.takeIf { it.isNotBlank() },
                                    posterUrl = cover?.optNonNullString("large")?.takeIf { it.isNotBlank() }
                                        ?: cover?.optNonNullString("medium")?.takeIf { it.isNotBlank() },
                                    bannerUrl = media.optNonNullString("bannerImage").takeIf { it.isNotBlank() },
                                    synopsis = media.optNonNullString("description").takeIf { it.isNotBlank() },
                                    year = media.optInt("seasonYear").takeIf { it > 0 },
                                    score = media.optInt("averageScore").takeIf { it > 0 }?.div(10f),
                                    episodeCount = media.optInt("episodes").takeIf { it > 0 },
                                    nextAiringEpisode = media.optJSONObject("nextAiringEpisode")
                                        ?.optInt("episode")?.takeIf { it > 0 },
                                    format = media.optNonNullString("format").takeIf { it.isNotBlank() },
                                    malId = media.optInt("idMal").takeIf { it > 0 }?.toString(),
                                    aniListId = mediaId.toString(),
                                    sourceIndex = SourceCatalog.GOTAKU_INDEX
                                ),
                                status = entry.optNonNullString("status"),
                                progress = entry.optInt("progress")
                            )
                        },
                        hasNextPage = pageInfo?.optBoolean("hasNextPage") == true
                    )
                }
                AccountProvider.MAL -> {
                    val url = "https://api.myanimelist.net/v2/users/@me/animelist".toHttpUrl().newBuilder()
                        .addQueryParameter(
                            "fields",
                            "list_status,start_season,num_episodes,media_type,mean,alternative_titles"
                        )
                        .addQueryParameter("status", status)
                        .addQueryParameter("sort", "list_updated_at")
                        .addQueryParameter("limit", "100")
                        .addQueryParameter("offset", ((page.coerceAtLeast(1) - 1) * 100).toString())
                        .build()
                        .toString()
                    val root = JSONObject(
                        getText(
                            url,
                            mapOf(
                                "Authorization" to "Bearer $token",
                                "X-MAL-CLIENT-ID" to MAL_CLIENT_ID,
                                "Accept" to "application/json"
                            )
                        )
                    )
                    val items = root.optJSONArray("data") ?: JSONArray()
                    TrackedAnimePage(
                        entries = (0 until items.length()).mapNotNull { index ->
                            val item = items.optJSONObject(index) ?: return@mapNotNull null
                            val node = item.optJSONObject("node") ?: return@mapNotNull null
                            val listStatus = item.optJSONObject("list_status") ?: return@mapNotNull null
                            val malId = node.optLong("id").takeIf { it > 0 } ?: return@mapNotNull null
                            val title = node.optJSONObject("alternative_titles")?.optNonNullString("en")
                                ?.takeIf { it.isNotBlank() }
                                ?: node.optNonNullString("title").ifBlank { malId.toString() }
                            val picture = node.optJSONObject("main_picture")
                            TrackedAnimeEntry(
                                anime = Anime(
                                    id = "mal:$malId|${JvmUrlUtils.encodeComponent(title)}",
                                    title = title,
                                    posterUrl = picture?.optNonNullString("large")?.takeIf { it.isNotBlank() }
                                        ?: picture?.optNonNullString("medium")?.takeIf { it.isNotBlank() },
                                    year = node.optJSONObject("start_season")?.optInt("year")?.takeIf { it > 0 },
                                    score = node.optDouble("mean").takeIf { it > 0 }?.toFloat(),
                                    episodeCount = node.optInt("num_episodes").takeIf { it > 0 },
                                    format = node.optNonNullString("media_type").takeIf { it.isNotBlank() },
                                    malId = malId.toString(),
                                    sourceIndex = SourceCatalog.GOTAKU_INDEX
                                ),
                                status = listStatus.optNonNullString("status"),
                                progress = listStatus.optInt("num_episodes_watched")
                            )
                        },
                        hasNextPage = root.optJSONObject("paging")?.optNonNullString("next")?.isNotBlank() == true
                    )
                }
            }
        }
    }

    override suspend fun updateTrackedProgress(anime: Anime, episodeNumber: Int) {
        if (episodeNumber < 1) return
        val prefix = profilePrefixProvider()
        withContext(Dispatchers.IO) {
            val aniListToken = accessToken(prefix, AccountProvider.ANILIST)
            val malToken = accessToken(prefix, AccountProvider.MAL)
            if (aniListToken == null && malToken == null) return@withContext

            val aniListAttemptKey = "$prefix|anilist|${anime.id}|$episodeNumber"
            val malAttemptKey = "$prefix|mal|${anime.id}|$episodeNumber"
            val needAniList = aniListToken != null && !isAttemptBlocked(aniListAttemptKey)
            val needMal = malToken != null && !isAttemptBlocked(malAttemptKey)
            if (!needAniList && !needMal) return@withContext

            val mediaId = anime.aniListId?.toIntOrNull()
            val malId = anime.malId?.toLongOrNull()
            val media = if (needAniList || (needMal && malId == null)) {
                resolveAniListMedia(anime, aniListToken)
            } else {
                null
            }
            val resolvedAniListId = media?.optInt("id")?.takeIf { it > 0 } ?: mediaId
            val resolvedMalId = media?.optInt("idMal")?.takeIf { it > 0 }?.toLong() ?: malId
            val initialAniListEntry = media?.optJSONObject("mediaListEntry")
            if (needAniList && resolvedAniListId != null && aniListToken != null) {
                syncAniListProgress(
                    attemptKey = aniListAttemptKey,
                    mediaId = resolvedAniListId,
                    token = aniListToken,
                    episode = episodeNumber,
                    initialEntry = initialAniListEntry
                )
            }
            if (needMal && resolvedMalId != null && malToken != null) {
                syncMalProgress(
                    attemptKey = malAttemptKey,
                    malId = resolvedMalId,
                    token = malToken,
                    episode = episodeNumber
                )
            }
        }
    }

    private fun syncAniListProgress(
        attemptKey: String,
        mediaId: Int,
        token: String,
        episode: Int,
        initialEntry: JSONObject? = null
    ) {
        if (!reserveAttempt(attemptKey)) return
        try {
            val entry = initialEntry ?: run {
                val lookup = postJson(
                    "https://graphql.anilist.co",
                    JSONObject().put(
                        "query",
                        "query(\$id:Int){Media(id:\$id,type:ANIME){mediaListEntry{id progress}}}"
                    ).put("variables", JSONObject().put("id", mediaId)).toString(),
                    mapOf("Authorization" to "Bearer $token", "Origin" to "https://anilist.co")
                )
                lookup.optJSONObject("data")?.optJSONObject("Media")?.optJSONObject("mediaListEntry")
            }
            if (entry == null) {
                markAttemptUntracked(attemptKey)
                return
            }
            val entryId = entry.optInt("id")
            if (entryId <= 0) {
                markAttemptUntracked(attemptKey)
                return
            }
            if (entry.optInt("progress") >= episode) return
            postJson(
                "https://graphql.anilist.co",
                JSONObject().put(
                    "query",
                    "mutation(\$id:Int,\$progress:Int){SaveMediaListEntry(id:\$id,progress:\$progress){id progress}}"
                ).put("variables", JSONObject().put("id", entryId).put("progress", episode)).toString(),
                mapOf("Authorization" to "Bearer $token", "Origin" to "https://anilist.co")
            )
        } catch (cancelled: CancellationException) {
            releaseAttempt(attemptKey)
            throw cancelled
        } catch (_: Exception) {
            releaseAttempt(attemptKey)
        }
    }

    private fun fetchAniListMedia(id: Int?, idMal: Long?, token: String?): JSONObject? {
        val validMalId = idMal?.takeIf { it in 1L..Int.MAX_VALUE }?.toInt()
        val decls = mutableListOf<String>()
        val args = mutableListOf("type:ANIME")
        val variables = JSONObject()
        if (id != null && id > 0) {
            decls += "${'$'}id:Int"
            args += "id:${'$'}id"
            variables.put("id", id)
        } else if (validMalId != null) {
            decls += "${'$'}idMal:Int"
            args += "idMal:${'$'}idMal"
            variables.put("idMal", validMalId)
        } else {
            return null
        }
        val body = JSONObject().put(
            "query",
            "query(${decls.joinToString(",")}){Media(${args.joinToString(",")}){id idMal mediaListEntry{id progress status}}}"
        ).put("variables", variables).toString()
        return aniListRequest(body, token)
            .optJSONObject("data")?.optJSONObject("Media")
    }

    private fun resolveAniListMedia(anime: Anime, token: String?): JSONObject? {
        val aniListId = anime.aniListId?.toIntOrNull()
        val byAniListId = aniListId?.let {
            runCatching { fetchAniListMedia(it, null, token) }.getOrNull()
        }
        if (byAniListId != null) return byAniListId
        val malId = anime.malId?.toLongOrNull()
        val byMalId = malId?.let {
            runCatching { fetchAniListMedia(null, it, token) }.getOrNull()
        }
        if (byMalId != null) return byMalId
        return runCatching { searchAniListMediaByTitle(anime.title, token) }.getOrNull()
    }

    /** Mirrors the original app's tracking lookup: exact title match on released media only. */
    private fun searchAniListMediaByTitle(title: String, token: String?): JSONObject? {
        if (title.isBlank()) return null
        val query = """
            query(${'$'}search:String!) {
              Page(page: 1, perPage: 10) {
                media(sort: SEARCH_MATCH, search: ${'$'}search, isAdult: false, type: ANIME) {
                  id idMal status title { english romaji } episodes
                  mediaListEntry { id progress status }
                }
              }
            }
        """.trimIndent()
        val root = aniListRequest(
            JSONObject().put("query", query)
                .put("variables", JSONObject().put("search", title)).toString(),
            token
        )
        val media = root.optJSONObject("data")?.optJSONObject("Page")?.optJSONArray("media")
            ?: return null
        if (media.length() == 0) return null
        val exactMatch = (0 until media.length()).mapNotNull(media::optJSONObject).firstOrNull { item ->
            val status = item.optNonNullString("status")
            val eligibleStatus = status == "FINISHED" || status == "RELEASING" || status == "HIATUS"
            val titles = item.optJSONObject("title")
            val titleMatches = listOf("english", "romaji").any { key ->
                val candidate = titles?.optNonNullString(key).orEmpty()
                candidate.isNotBlank() && aniListTitlesMatch(title, candidate)
            }
            eligibleStatus && titleMatches
        }
        return exactMatch
    }

    private fun aniListTitlesMatch(query: String, candidate: String): Boolean =
        legacyAsciiTitle(query) == legacyAsciiTitle(candidate) ||
            legacySlugTitle(query) == legacySlugTitle(candidate)

    private fun legacyAsciiTitle(value: String): String = buildString(value.length) {
        value.forEach { char ->
            append(
                when (char) {
                    '\u201C', '\u201D', '\u201E', '\u2033' -> '"'
                    '\u2013', '\u2014', '\u2015' -> '-'
                    '\u2017' -> '_'
                    '\u201A' -> ','
                    '\u2018', '\u2019', '\u201B', '\u2032' -> '\''
                    else -> char
                }
            )
        }
    }

    private fun legacySlugTitle(value: String): String = value.lowercase(Locale.ROOT)
        .replace(SLUG_NON_WORD_REGEX, " ")
        .trim()
        .replace(SLUG_MULTI_SPACE_REGEX, " ")

    private fun aniListRequest(body: String, token: String?): JSONObject {
        val headers = buildMap {
            put("Origin", "https://anilist.co")
            if (!token.isNullOrBlank()) put("Authorization", "Bearer $token")
        }
        val response = postJson("https://graphql.anilist.co", body, headers)
        val errors = response.optJSONArray("errors")
        if (errors != null && errors.length() > 0) {
            val message = errors.optJSONObject(0)?.optNonNullString("message")
                ?.takeIf { it.isNotBlank() } ?: "AniList request failed"
            error(message)
        }
        return response
    }

    private fun syncMalProgress(attemptKey: String, malId: Long, token: String, episode: Int) {
        if (!reserveAttempt(attemptKey)) return
        try {
            val status = JSONObject(
                getText(
                    "https://api.myanimelist.net/v2/anime/$malId?fields=my_list_status",
                    mapOf(
                        "Authorization" to "Bearer $token",
                        "X-MAL-CLIENT-ID" to MAL_CLIENT_ID,
                        "Accept" to "application/json"
                    )
                )
            ).optJSONObject("my_list_status")
            if (status == null) {
                markAttemptUntracked(attemptKey)
                return
            }
            if (status.optInt("num_episodes_watched") >= episode) return
            putForm(
                "https://api.myanimelist.net/v2/anime/$malId/my_list_status",
                "num_watched_episodes=${formEncode(episode.toString())}",
                mapOf(
                    "Authorization" to "Bearer $token",
                    "X-MAL-CLIENT-ID" to MAL_CLIENT_ID
                )
            )
        } catch (cancelled: CancellationException) {
            releaseAttempt(attemptKey)
            throw cancelled
        } catch (_: Exception) {
            releaseAttempt(attemptKey)
        }
    }

    private suspend fun completeLogin(
        prefix: String,
        provider: AccountProvider,
        response: JSONObject
    ): LoginPollResult {
        val token = response.optNonNullString("access_token").ifBlank { response.optNonNullString("tk") }
        if (token.isBlank()) return LoginPollResult.Failed("The relay returned no access token")
        val expiresIn = response.optLong("expires_in").takeIf { it > 0 }
            ?: response.optLong("ex").takeIf { it > 0 }
            ?: return LoginPollResult.Failed("The relay returned no token expiry")
        var username = response.optNonNullString("user").takeIf { it.isNotBlank() }.orEmpty()
        if (username.isBlank()) {
            username = when (provider) {
                AccountProvider.ANILIST -> runCatching { anilistUsername(token) }.getOrNull().orEmpty()
                AccountProvider.MAL -> runCatching { malUsername(token) }.getOrNull().orEmpty()
            }
        }
        if (username.isBlank()) return LoginPollResult.Failed("Could not read the account username")

        val account = ConnectedAccount(provider, username)
        val refreshToken = response.optNonNullString("refresh_token")
            .ifBlank { response.optNonNullString("rt") }
            .takeIf { it.isNotBlank() }
        val saved = JSONObject()
            .put("access_token", token)
            .put("expires_at", System.currentTimeMillis() / 1000 + expiresIn)
            .put("username", username)
            .put("user_id", response.optNonNullString("uid").takeIf { it.isNotBlank() })
            .put("refresh_token", refreshToken)
        writeAccount(prefix, provider, saved)
        return LoginPollResult.Complete(account)
    }

    private suspend fun readAccount(prefix: String, provider: AccountProvider): ConnectedAccount? {
        val saved = resolveValidAccountJson(prefix, provider) ?: return null
        val username = saved.optNonNullString("username").takeIf { it.isNotBlank() } ?: return null
        return ConnectedAccount(provider, username)
    }

    private fun anilistUsername(token: String): String? {
        val body = JSONObject().put("query", "query { Viewer { id name } }").toString()
        val response = postJson(
            "https://graphql.anilist.co",
            body,
            mapOf("Authorization" to "Bearer $token", "Origin" to "https://anilist.co")
        )
        return response.optJSONObject("data")?.optJSONObject("Viewer")
            ?.optNonNullString("name")?.takeIf { it.isNotBlank() }
    }

    private fun malUsername(token: String): String? {
        val response = getText(
            "https://api.myanimelist.net/v2/users/@me",
            mapOf(
                "Authorization" to "Bearer $token",
                "X-MAL-CLIENT-ID" to MAL_CLIENT_ID,
                "Accept" to "application/json"
            )
        )
        return JSONObject(response).optNonNullString("name").takeIf { it.isNotBlank() }
    }

    private fun relayJson(url: String): JSONObject = http.relayJson(url)

    private fun postJson(url: String, body: String, headers: Map<String, String>): JSONObject =
        http.postJson(url, body, headers)

    private fun getText(url: String, headers: Map<String, String> = emptyMap()): String =
        http.getText(url, headers)

    private fun putForm(url: String, body: String, headers: Map<String, String>) =
        http.putForm(url, body, headers)

    private fun deleteRequest(url: String, headers: Map<String, String>) =
        http.deleteRequest(url, headers)

    private suspend fun accessToken(prefix: String, provider: AccountProvider): String? {
        val saved = resolveValidAccountJson(prefix, provider) ?: return null
        return saved.optNonNullString("access_token").takeIf { it.isNotBlank() }
    }

    private suspend fun resolveValidAccountJson(prefix: String, provider: AccountProvider): JSONObject? {
        val key = preferenceKey(prefix, provider)
        val raw = store.getString(key, null) ?: return null
        val saved = runCatching { JSONObject(raw) }.getOrNull() ?: run {
            store.remove(key)
            return null
        }
        if (saved.optNonNullString("access_token").isBlank()) {
            store.remove(key)
            return null
        }
        val nowSeconds = System.currentTimeMillis() / 1000
        if (saved.optLong("expires_at") > nowSeconds) {
            return saved
        }
        if (provider == AccountProvider.MAL) {
            val refreshToken = saved.optNonNullString("refresh_token").takeIf { it.isNotBlank() }
            if (refreshToken != null) {
                return refreshMalToken(prefix, refreshToken)
            }
        }
        store.remove(key)
        return null
    }

    private suspend fun refreshMalToken(prefix: String, initialRefreshToken: String): JSONObject? =
        malRefreshMutex.withLock {
            val key = preferenceKey(prefix, AccountProvider.MAL)
            val latestRaw = store.getString(key, null) ?: return@withLock null
            val latest = runCatching { JSONObject(latestRaw) }.getOrNull() ?: return@withLock null
            val nowSeconds = System.currentTimeMillis() / 1000
            if (latest.optLong("expires_at") > nowSeconds && latest.optNonNullString("access_token").isNotBlank()) {
                return@withLock latest
            }
            val refreshToken = latest.optNonNullString("refresh_token").takeIf { it.isNotBlank() }
                ?: initialRefreshToken
            val body = buildString {
                append("client_id=").append(formEncode(MAL_CLIENT_ID))
                append("&grant_type=refresh_token")
                append("&refresh_token=").append(formEncode(refreshToken))
            }
            return@withLock try {
                val response = networkStack.execute(
                    url = "https://api.myanimelist.net/v2/auth/token",
                    method = "POST",
                    headers = mapOf(
                        "X-MAL-Client-ID" to MAL_CLIENT_ID,
                        "Content-Type" to "application/x-www-form-urlencoded",
                        "Accept" to "application/json",
                        "User-Agent" to userAgent
                    ),
                    body = body.toByteArray(Charsets.UTF_8)
                )
                response.use { res ->
                    val status = res.responseCode
                    if (status in 400..499 && status != 408 && status != 429) {
                        if (matchesStoredMalAccount(key, latestRaw, latest)) {
                            store.remove(key)
                        }
                        return@withLock null
                    }
                    if (status !in 200..299) {
                        return@withLock null
                    }
                    val text = res.inputStream?.use {
                        it.readBoundedBytes(1024 * 1024).toString(Charsets.UTF_8)
                    }.orEmpty()
                    val json = runCatching { JSONObject(text) }.getOrNull() ?: return@withLock null
                    val newToken = json.optNonNullString("access_token").takeIf { it.isNotBlank() }
                        ?: return@withLock null
                    val expiresIn = json.optLong("expires_in").takeIf { it > 0 } ?: 2_592_000L
                    val newRefresh = json.optNonNullString("refresh_token").takeIf { it.isNotBlank() }
                        ?: refreshToken
                    val username = latest.optNonNullString("username").takeIf { it.isNotBlank() }
                        ?: runCatching { malUsername(newToken) }.getOrNull().orEmpty()
                    val updated = JSONObject()
                        .put("access_token", newToken)
                        .put("expires_at", System.currentTimeMillis() / 1000 + expiresIn)
                        .put("username", username)
                        .put("user_id", latest.optNonNullString("user_id").takeIf { it.isNotBlank() })
                        .put("refresh_token", newRefresh)
                    if (!matchesStoredMalAccount(key, latestRaw, latest)) {
                        return@withLock null
                    }
                    store.putString(key, updated.toString())
                    updated
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }

    private fun isAttemptBlocked(key: String): Boolean = synchronized(progressAttempts) {
        val until = progressAttempts.get(key) ?: return@synchronized false
        if (until == Long.MAX_VALUE || System.nanoTime() < until) {
            true
        } else {
            progressAttempts.remove(key)
            false
        }
    }

    private fun reserveAttempt(key: String): Boolean = synchronized(progressAttempts) {
        val until = progressAttempts.get(key)
        if (until != null && (until == Long.MAX_VALUE || System.nanoTime() < until)) {
            false
        } else {
            progressAttempts.put(key, Long.MAX_VALUE)
            true
        }
    }

    private fun markAttemptUntracked(key: String) {
        synchronized(progressAttempts) {
            progressAttempts.put(key, System.nanoTime() + UNTRACKED_COOLDOWN_NS)
        }
    }

    private fun releaseAttempt(key: String) {
        synchronized(progressAttempts) {
            progressAttempts.remove(key)
        }
    }

    private fun clearAttempts(prefix: String, provider: AccountProvider? = null, animeId: String? = null) {
        val providerTag = provider?.let {
            if (it == AccountProvider.ANILIST) "anilist" else "mal"
        }
        val keyPrefix = buildString {
            append(prefix).append('|')
            if (providerTag != null) {
                append(providerTag).append('|')
                if (animeId != null) append(animeId).append('|')
            }
        }
        synchronized(progressAttempts) {
            progressAttempts.snapshot().keys
                .filter { it.startsWith(keyPrefix) }
                .forEach { progressAttempts.remove(it) }
        }
    }

    private fun formEncode(value: String): String = http.formEncode(value)

    private fun relayRoot(provider: AccountProvider): String =
        LEGACY_RELAY + if (provider == AccountProvider.ANILIST) "/anilist" else "/mal"

    private suspend fun writeAccount(prefix: String, provider: AccountProvider, saved: JSONObject?) {
        val key = preferenceKey(prefix, provider)
        val applyEdit = {
            if (saved != null) store.putString(key, saved.toString()) else store.remove(key)
            clearAttempts(prefix, provider)
        }
        if (provider == AccountProvider.MAL) {
            malRefreshMutex.withLock { applyEdit() }
        } else {
            applyEdit()
        }
    }

    private fun matchesStoredMalAccount(key: String, expectedRaw: String, expected: JSONObject): Boolean {
        val currentRaw = store.getString(key, null) ?: return false
        if (currentRaw == expectedRaw) return true
        val current = runCatching { JSONObject(currentRaw) }.getOrNull() ?: return false
        return current.optNonNullString("refresh_token") == expected.optNonNullString("refresh_token") &&
            current.optNonNullString("username") == expected.optNonNullString("username")
    }

    private fun preferenceKey(prefix: String, provider: AccountProvider): String = when (provider) {
        AccountProvider.ANILIST -> prefix + KEY_ANILIST
        AccountProvider.MAL -> prefix + KEY_MAL
    }

    // Android API 23 org.json returns literal "null" from optString for JSON null values.
    private fun JSONObject.optNonNullString(key: String): String =
        if (isNull(key)) "" else optString(key)

    private companion object {
        const val LEGACY_RELAY = "https://animetv.amarullz.com"
        const val MAL_CLIENT_ID = "0e9466e5ec09684cc69da53f20b07af6"
        const val KEY_ANILIST = "anilist_auth"
        const val KEY_MAL = "mal_auth"
        const val UNTRACKED_COOLDOWN_NS = 60_000_000_000L
        val SLUG_NON_WORD_REGEX = Regex("[^A-Za-z0-9_]+")
        val SLUG_MULTI_SPACE_REGEX = Regex(" +")
    }
}
