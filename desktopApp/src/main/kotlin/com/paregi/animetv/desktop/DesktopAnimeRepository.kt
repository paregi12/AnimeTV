package com.paregi.animetv.desktop

import com.paregi.animetv.domain.AiringEntry
import com.paregi.animetv.domain.AniListAnimeInfo
import com.paregi.animetv.domain.AniListReview
import com.paregi.animetv.domain.Anime
import com.paregi.animetv.domain.AnimeDetails
import com.paregi.animetv.domain.AnimeRepository
import com.paregi.animetv.domain.AnimeSection
import com.paregi.animetv.domain.DomainBenchmarkResult
import com.paregi.animetv.domain.Episode
import com.paregi.animetv.domain.HomeFeed
import com.paregi.animetv.domain.PlaybackChoice
import com.paregi.animetv.domain.PlaybackStreamType
import com.paregi.animetv.domain.SearchFilters
import com.paregi.animetv.domain.SearchPage
import com.paregi.animetv.domain.SourceCatalog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.text.Normalizer
import java.util.Calendar
import java.util.Locale

internal class DesktopAnimeRepository(
    private val client: DesktopAniListClient = DesktopAniListClient()
) : AnimeRepository {
    @Volatile
    private var selectedSourceIndex: Int = SourceCatalog.defaultSource.index

    override suspend fun selectSource(index: Int): Int {
        val normalized = SourceCatalog.normalize(index)
        selectedSourceIndex = normalized
        return normalized
    }

    override suspend fun selectSource(index: Int, domain: String?): Int = selectSource(index)

    override suspend fun benchmarkDomain(sourceIndex: Int, domain: String): DomainBenchmarkResult =
        DomainBenchmarkResult(
            domain = domain,
            latencyMs = -1L,
            success = false,
            errorMessage = "Source mirrors are not yet wired up on desktop (using AniList catalog)"
        )

    override suspend fun loadHome(
        useAniListTrending: Boolean,
        highResolutionImages: Boolean
    ): HomeFeed = withContext(Dispatchers.IO) {
        val sourceIndex = selectedSourceIndex
        val year = aniListHomeYear()
        // Bucket to whole minutes so repeated home loads hit the in-memory cache.
        val nowSeconds = (System.currentTimeMillis() / 60_000L) * 60L
        val startDate = currentFuzzyDateInt()

        val query = """
            fragment homeMedia on Media {
              id idMal
              title { romaji english native }
              coverImage { large extraLarge medium }
              startDate { year month day }
              status duration format seasonYear season isAdult averageScore episodes
              nextAiringEpisode { episode }
            }
            query(${'$'}tm: Int, ${'$'}year: Int, ${'$'}startDate: FuzzyDateInt) {
              trending: Page(page: 1, perPage: 20) {
                media(type: ANIME, sort: TRENDING_DESC, isAdult: false) {
                  ...homeMedia
                  bannerImage description genres
                  trailer { id site thumbnail }
                }
              }
              alrecent: Page(page: 1, perPage: 50) {
                airingSchedules(airingAt_greater: 0, airingAt_lesser: ${'$'}tm, sort: TIME_DESC, notYetAired: false) {
                  episode
                  media {
                    ...homeMedia
                    type countryOfOrigin
                  }
                }
              }
              altop: Page(page: 1, perPage: 20) {
                media(sort: SCORE_DESC, isAdult: false, type: ANIME, status_not_in: [HIATUS, CANCELLED, NOT_YET_RELEASED]) {
                  ...homeMedia
                }
              }
              alpopular: Page(page: 1, perPage: 20) {
                media(sort: POPULARITY_DESC, isAdult: false, type: ANIME, status_not_in: [HIATUS, CANCELLED, NOT_YET_RELEASED]) {
                  ...homeMedia
                }
              }
              alyear: Page(page: 1, perPage: 20) {
                media(sort: SCORE_DESC, seasonYear: ${'$'}year, isAdult: false, type: ANIME, status_not_in: [HIATUS, CANCELLED, NOT_YET_RELEASED]) {
                  ...homeMedia
                }
              }
              alupcoming: Page(page: 1, perPage: 20) {
                media(sort: START_DATE, isAdult: false, type: ANIME, status: NOT_YET_RELEASED, startDate_greater: ${'$'}startDate) {
                  ...homeMedia
                }
              }
            }
        """.trimIndent()
        val variables = mapOf(
            "tm" to nowSeconds,
            "year" to year,
            "startDate" to startDate
        )
        var batchError: Throwable? = null
        val data = try {
            client.postGraphQl(query, variables, cacheTtlMs = HOME_CACHE_TTL_MS).optObject("data")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            batchError = error
            null
        }
        if (data == null && batchError is IOException) {
            return@withContext HomeFeed()
        }

        val trendingMedia = data?.optObject("trending")?.optArray("media")
        val featured = trendingMedia?.let { parseFeaturedMedia(it, highResolutionImages, sourceIndex) }
            ?: safeShelfFetch { fetchTrendingSectionPage(1, highResolutionImages, sourceIndex, includeFeaturedFields = true).first }
            ?: emptyList()
        val trending = trendingMedia?.toHomeAnimeList(highResolutionImages, sourceIndex, includeDescription = true)
            ?: safeShelfFetch { fetchTrendingSectionPage(1, highResolutionImages, sourceIndex, includeFeaturedFields = false).second.results }
            ?: emptyList()
        val recent = data?.optObject("alrecent")?.optArray("airingSchedules")
            ?.let { parseRecentSchedules(it, highResolutionImages, sourceIndex) }
            ?: safeShelfFetch { fetchRecentReleasesPage(1, highResolutionImages, sourceIndex).results }
            ?: emptyList()
        val top = data?.optObject("altop")?.optArray("media")
            ?.toHomeAnimeList(highResolutionImages, sourceIndex)
            ?: safeShelfFetch {
                fetchHomeMediaSectionPage(
                    page = 1,
                    sort = "SCORE_DESC",
                    extraArgs = "status_not_in: [HIATUS, CANCELLED, NOT_YET_RELEASED]",
                    highResolutionImages = highResolutionImages,
                    sourceIndex = sourceIndex
                ).results
            }
            ?: emptyList()
        val popular = data?.optObject("alpopular")?.optArray("media")
            ?.toHomeAnimeList(highResolutionImages, sourceIndex)
            ?: safeShelfFetch {
                fetchHomeMediaSectionPage(
                    page = 1,
                    sort = "POPULARITY_DESC",
                    extraArgs = "status_not_in: [HIATUS, CANCELLED, NOT_YET_RELEASED]",
                    highResolutionImages = highResolutionImages,
                    sourceIndex = sourceIndex
                ).results
            }
            ?: emptyList()
        val yearList = data?.optObject("alyear")?.optArray("media")
            ?.toHomeAnimeList(highResolutionImages, sourceIndex)
            ?: safeShelfFetch {
                fetchHomeMediaSectionPage(
                    page = 1,
                    sort = "SCORE_DESC",
                    extraArgs = "seasonYear: $year, status_not_in: [HIATUS, CANCELLED, NOT_YET_RELEASED]",
                    highResolutionImages = highResolutionImages,
                    sourceIndex = sourceIndex
                ).results
            }
            ?: emptyList()
        val upcoming = data?.optObject("alupcoming")?.optArray("media")
            ?.toHomeAnimeList(highResolutionImages, sourceIndex)
            ?: safeShelfFetch {
                fetchHomeMediaSectionPage(
                    page = 1,
                    sort = "START_DATE",
                    extraArgs = "status: NOT_YET_RELEASED, startDate_greater: $startDate",
                    highResolutionImages = highResolutionImages,
                    sourceIndex = sourceIndex
                ).results
            }
            ?: emptyList()

        val resolvedFeatured = featured.ifEmpty { trending.take(6) }.ifEmpty { recent.take(6) }
        val sections = listOf(
            AnimeSection("recent", "Recently Released", recent),
            AnimeSection("trending", "Trending Today", trending),
            AnimeSection("popular", "All Time Popular", popular),
            AnimeSection("alrecent", "Recently Released - AniList", recent),
            AnimeSection("altop", "Top Anime - AniList", top),
            AnimeSection("alpopular", "All Time Popular - AniList", popular),
            AnimeSection("alyear", "Top $year - AniList", yearList),
            AnimeSection("alupcoming", "Upcoming - AniList", upcoming)
        )
        HomeFeed(
            featured = resolvedFeatured,
            sections = sections
        )
    }

    override suspend fun loadHomeSectionPage(
        sectionId: String,
        page: Int,
        highResolutionImages: Boolean
    ): SearchPage = withContext(Dispatchers.IO) {
        val safePage = page.coerceAtLeast(1)
        val sourceIndex = selectedSourceIndex
        when (sectionId) {
            "recent", "alrecent" -> fetchRecentReleasesPage(safePage, highResolutionImages, sourceIndex)
            "trending" -> fetchTrendingSectionPage(safePage, highResolutionImages, sourceIndex, includeFeaturedFields = false).second
            "popular", "alpopular" -> fetchHomeMediaSectionPage(
                page = safePage,
                sort = "POPULARITY_DESC",
                extraArgs = "status_not_in: [HIATUS, CANCELLED, NOT_YET_RELEASED]",
                highResolutionImages = highResolutionImages,
                sourceIndex = sourceIndex
            )
            "altop" -> fetchHomeMediaSectionPage(
                page = safePage,
                sort = "SCORE_DESC",
                extraArgs = "status_not_in: [HIATUS, CANCELLED, NOT_YET_RELEASED]",
                highResolutionImages = highResolutionImages,
                sourceIndex = sourceIndex
            )
            "alyear" -> fetchHomeMediaSectionPage(
                page = safePage,
                sort = "SCORE_DESC",
                extraArgs = "seasonYear: ${aniListHomeYear()}, status_not_in: [HIATUS, CANCELLED, NOT_YET_RELEASED]",
                highResolutionImages = highResolutionImages,
                sourceIndex = sourceIndex
            )
            "alupcoming" -> fetchHomeMediaSectionPage(
                page = safePage,
                sort = "START_DATE",
                extraArgs = "status: NOT_YET_RELEASED, startDate_greater: ${currentFuzzyDateInt()}",
                highResolutionImages = highResolutionImages,
                sourceIndex = sourceIndex
            )
            else -> SearchPage(results = emptyList(), page = safePage, hasNextPage = false)
        }
    }

    override suspend fun search(filters: SearchFilters, page: Int): SearchPage = withContext(Dispatchers.IO) {
        val safePage = page.coerceAtLeast(1)
        val sourceIndex = selectedSourceIndex
        val genres = filters.genres.mapNotNull(::aniListGenreName).distinct()
        val formats = filters.types.mapNotNull(::aniListFormatName).distinct()
        val rawSeason = filters.season?.trim()?.uppercase(Locale.ROOT)
        val isUpcomingSeason = rawSeason == "UPCOMING"
        val validSeason = rawSeason?.takeIf { it in VALID_SEASONS }
        val statuses = buildList {
            filters.status.mapNotNull(::aniListStatusName).forEach(::add)
            if (isUpcomingSeason) add("NOT_YET_RELEASED")
        }.distinct()
        val searchText = filters.query.trim().takeIf { it.isNotBlank() }
        val rawSort = aniListSortName(filters.sort, isUpcomingSeason)
        val sort = if (searchText == null && rawSort == "SEARCH_MATCH") "POPULARITY_DESC" else rawSort

        val varDecls = mutableListOf("${'$'}page: Int!", "${'$'}perPage: Int!")
        val args = mutableListOf("sort: $sort", "isAdult: false", "type: ANIME")
        val variables = LinkedHashMap<String, Any?>()
        variables["page"] = safePage
        variables["perPage"] = 12

        if (searchText != null) {
            varDecls += "${'$'}search: String"
            args += "search: ${'$'}search"
            variables["search"] = searchText
        }
        if (genres.isNotEmpty()) {
            varDecls += "${'$'}genres: [String]"
            args += "genre_in: ${'$'}genres"
            variables["genres"] = genres
        }
        if (formats.isNotEmpty()) {
            varDecls += "${'$'}formats: [MediaFormat]"
            args += "format_in: ${'$'}formats"
            variables["formats"] = formats
        }
        if (filters.year != null) {
            varDecls += "${'$'}year: Int"
            args += "seasonYear: ${'$'}year"
            variables["year"] = filters.year
        }
        if (validSeason != null) {
            varDecls += "${'$'}season: MediaSeason"
            args += "season: ${'$'}season"
            variables["season"] = validSeason
        }
        if (statuses.isNotEmpty()) {
            varDecls += "${'$'}statuses: [MediaStatus]"
            args += "status_in: ${'$'}statuses"
            variables["statuses"] = statuses
        }
        if (isUpcomingSeason) {
            varDecls += "${'$'}startDate: FuzzyDateInt"
            args += "startDate_greater: ${'$'}startDate"
            variables["startDate"] = currentFuzzyDateInt()
        }

        val query = """
            query(${varDecls.joinToString(", ")}) {
              Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                pageInfo { hasNextPage }
                media(${args.joinToString(", ")}) {
                  id idMal
                  title { english romaji native }
                  coverImage { large extraLarge medium }
                  startDate { year month day }
                  description genres status duration format season seasonYear
                  isAdult averageScore episodes
                  nextAiringEpisode { episode }
                }
              }
            }
        """.trimIndent()
        val response = client.postGraphQl(query, variables, cacheTtlMs = SEARCH_CACHE_TTL_MS)
        val pageData = response.optObject("data")?.optObject("Page")
            ?: error("AniList did not return a search page")
        val results = pageData.optArray("media")
            ?.toHomeAnimeList(highResolutionImages = false, sourceIndex = sourceIndex, includeDescription = true)
            ?: emptyList()
        SearchPage(
            results = results,
            page = safePage,
            hasNextPage = pageData.optObject("pageInfo")?.optBoolean("hasNextPage", false)
                ?: (results.size >= 12)
        )
    }

    override suspend fun loadDetails(animeId: String): AnimeDetails = withContext(Dispatchers.IO) {
        val sourceIndex = selectedSourceIndex
        val externalKey = animeId.substringBefore('|')
        val aniListId = externalKey.removePrefix("anilist:")
            .takeIf { externalKey.startsWith("anilist:") }?.toIntOrNull()
            ?: externalKey.toIntOrNull()
        val malId = externalKey.removePrefix("mal:")
            .takeIf { externalKey.startsWith("mal:") }?.toIntOrNull()
        val fallbackTitle = decodeIdTitle(animeId.substringAfter('|', "").substringBefore('|'))
            .ifBlank { if (aniListId == null && malId == null) decodeIdTitle(externalKey) else "" }

        val media = when {
            aniListId != null -> fetchDetailsMedia("${'$'}id: Int!", "type: ANIME, id: ${'$'}id", "id", aniListId)
            malId != null -> fetchDetailsMedia("${'$'}idMal: Int!", "type: ANIME, idMal: ${'$'}idMal", "idMal", malId)
            fallbackTitle.isNotBlank() -> fetchDetailsMedia(
                "${'$'}search: String!",
                "type: ANIME, search: ${'$'}search, sort: SEARCH_MATCH",
                "search",
                fallbackTitle
            )
            else -> null
        } ?: if (fallbackTitle.isNotBlank() && (aniListId != null || malId != null)) {
            fetchDetailsMedia(
                "${'$'}search: String!",
                "type: ANIME, search: ${'$'}search, sort: SEARCH_MATCH",
                "search",
                fallbackTitle
            )
        } else {
            null
        } ?: error("Unable to load AniList details for '$animeId'")

        val anime = media.toAniListHomeAnime(
            highResolutionImages = true,
            sourceIndex = sourceIndex,
            includeDescription = true,
            includeBannerAndTrailer = true
        ) ?: error("AniList details response had no title")

        val related = media.optObject("relations")?.optArray("nodes")
            .toRelatedAnimeList(sourceIndex) { it }
        val recommendations = media.optObject("recommendations")?.optArray("nodes")
            .toRelatedAnimeList(sourceIndex) { it.optObject("mediaRecommendation") }

        AnimeDetails(
            anime = anime,
            episodes = emptyList(),
            related = related,
            recommendations = recommendations,
            seasons = emptyList()
        )
    }

    override suspend fun loadAniListInfo(anime: Anime): AniListAnimeInfo? = withContext(Dispatchers.IO) {
        val externalKey = anime.id.substringBefore('|')
        val aniListId = anime.aniListId?.toIntOrNull()
            ?: externalKey.removePrefix("anilist:")
                .takeIf { externalKey.startsWith("anilist:") }?.toIntOrNull()
        val malId = anime.malId?.toIntOrNull()
            ?: externalKey.removePrefix("mal:")
                .takeIf { externalKey.startsWith("mal:") }?.toIntOrNull()
        val searchCandidates = (listOf(anime.title, anime.originalTitle) + anime.titleAliases)
            .mapNotNull { it?.trim()?.takeIf(String::isNotBlank) }
            .distinct()
            .take(3)
        if (aniListId == null && malId == null && searchCandidates.isEmpty()) return@withContext null

        val normalizedNames = (listOf(anime.title, anime.originalTitle) + anime.titleAliases)
            .filterNotNull()
            .map(::normalizeAnimeTitle)
            .filter { it.isNotEmpty() }
            .toSet()

        var lastError: Throwable? = null
        var mediaItems: List<JsonObject> = emptyList()

        if (aniListId != null) {
            mediaItems = queryInfoPageCatching(
                varDecl = "${'$'}id:Int!",
                mediaArgs = "type: ANIME, id: ${'$'}id",
                varName = "id",
                varValue = aniListId
            ).getOrElse { lastError = it; emptyList() }
        }
        if (mediaItems.isEmpty() && malId != null) {
            mediaItems = queryInfoPageCatching(
                varDecl = "${'$'}idMal:Int!",
                mediaArgs = "type: ANIME, idMal: ${'$'}idMal",
                varName = "idMal",
                varValue = malId
            ).getOrElse { lastError = it; emptyList() }
        }
        if (mediaItems.isEmpty()) {
            val adultFilter = if (anime.adult) "" else "isAdult: false, "
            for (term in searchCandidates) {
                mediaItems = queryInfoPageCatching(
                    varDecl = "${'$'}search:String!",
                    mediaArgs = "sort: SEARCH_MATCH, ${adultFilter}type: ANIME, search: ${'$'}search",
                    varName = "search",
                    varValue = term
                ).getOrElse { lastError = it; emptyList() }
                if (mediaItems.isNotEmpty()) break
            }
        }
        if (mediaItems.isEmpty()) {
            lastError?.let { throw it }
            return@withContext null
        }

        val match = mediaItems.firstOrNull { item ->
            (aniListId != null && item.optInt("id") == aniListId) ||
                (malId != null && item.optInt("idMal") == malId)
        } ?: mediaItems.firstOrNull { item ->
            val title = item.optObject("title")
            val itemNames = buildList {
                listOf("english", "romaji", "native").forEach { key ->
                    title?.optNonBlank(key)?.let(::add)
                }
                item.optArray("synonyms")?.toNonBlankStringList()?.forEach(::add)
            }
            itemNames.map(::normalizeAnimeTitle).any { it in normalizedNames }
        } ?: mediaItems.firstOrNull() ?: return@withContext null

        val title = match.optObject("title")
        val trailer = match.optObject("trailer")
            ?.takeIf { it.optNonBlank("site").equals("youtube", ignoreCase = true) }
        val studios = match.optObject("studios")?.optArray("edges")?.let { edges ->
            (0 until edges.size).mapNotNull { index ->
                edges.optObject(index)?.optObject("node")?.optNonBlank("name")
            }
        }.orEmpty()
        val reviews = match.optObject("reviews")?.optArray("edges")?.let { edges ->
            (0 until edges.size).mapNotNull { index ->
                val node = edges.optObject(index)?.optObject("node") ?: return@mapNotNull null
                val summary = node.optNonBlank("summary") ?: return@mapNotNull null
                AniListReview(
                    score = node.optInt("score")?.takeIf { it > 0 },
                    rating = node.optInt("rating")?.takeIf { it > 0 },
                    summary = summary
                )
            }
        }.orEmpty()
        AniListAnimeInfo(
            id = match.optInt("id")?.takeIf { it > 0 }?.toString() ?: return@withContext null,
            malId = match.optInt("idMal")?.takeIf { it > 0 }?.toString(),
            titleEnglish = title?.optNonBlank("english"),
            titleRomaji = title?.optNonBlank("romaji"),
            titleNative = title?.optNonBlank("native"),
            coverUrl = match.optObject("coverImage")?.optNonBlank("large")
                ?: match.optObject("coverImage")?.optNonBlank("medium"),
            bannerUrl = match.optNonBlank("bannerImage"),
            trailerId = trailer?.optNonBlank("id"),
            description = match.optNonBlank("description"),
            format = match.optNonBlank("format"),
            status = match.optNonBlank("status"),
            adult = match.optBoolean("isAdult"),
            genres = match.optArray("genres")?.toNonBlankStringList().orEmpty(),
            startDate = match.optObject("startDate").formatAniListDate(),
            endDate = match.optObject("endDate").formatAniListDate(),
            source = match.optNonBlank("source"),
            countryOfOrigin = match.optNonBlank("countryOfOrigin"),
            season = match.optNonBlank("season"),
            year = match.optInt("seasonYear")?.takeIf { it > 0 },
            episodeCount = match.optInt("episodes")?.takeIf { it > 0 },
            nextAiringEpisode = match.optObject("nextAiringEpisode")?.optInt("episode")?.takeIf { it > 0 },
            durationMinutes = match.optInt("duration")?.takeIf { it > 0 },
            score = match.optInt("averageScore")?.takeIf { it > 0 },
            popularity = match.optInt("popularity")?.takeIf { it > 0 },
            favourites = match.optInt("favourites")?.takeIf { it > 0 },
            trending = match.optInt("trending")?.takeIf { it > 0 },
            studios = studios,
            synonyms = match.optArray("synonyms")?.toNonBlankStringList().orEmpty(),
            reviews = reviews
        )
    }

    override suspend fun loadSchedule(day: Int?, includeNonJapan: Boolean): List<AiringEntry> =
        withContext(Dispatchers.IO) {
            val sourceIndex = selectedSourceIndex
            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val start = cal.timeInMillis / 1_000L
            val end = start + 604_800L

            val allEntries = ArrayList<AiringEntry>()
            var page = 1
            var hasNext = true
            while (hasNext && page < 10) {
                val query = """
                    query {
                      Page(page: $page, perPage: 50) {
                        pageInfo { hasNextPage }
                        airingSchedules(airingAt_greater: $start, airingAt_lesser: $end, sort: TIME) {
                          airingAt episode
                          media {
                            id idMal isAdult countryOfOrigin title { romaji english native }
                            coverImage { large } bannerImage description genres
                            seasonYear averageScore episodes format
                          }
                        }
                      }
                    }
                """.trimIndent()
                val pageObj = try {
                    client.postGraphQl(query, cacheTtlMs = SCHEDULE_CACHE_TTL_MS)
                        .optObject("data")?.optObject("Page")
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                } ?: break
                hasNext = pageObj.optObject("pageInfo")?.optBoolean("hasNextPage", false) ?: false
                val schedules = pageObj.optArray("airingSchedules")
                if (schedules != null) {
                    for (index in 0 until schedules.size) {
                        val entry = schedules.optObject(index) ?: continue
                        val media = entry.optObject("media") ?: continue
                        if (media.optBoolean("isAdult")) continue
                        if (!includeNonJapan && media.optNonBlank("countryOfOrigin") != "JP") continue
                        val airingAt = entry.optLong("airingAt") ?: continue
                        if (day != null && weekdayIndex(airingAt) != day) continue
                        val title = media.optObject("title")
                        val id = media.optInt("id")?.takeIf { it > 0 } ?: continue
                        val displayTitle = title?.optNonBlank("english")
                            ?: title?.optNonBlank("romaji")
                            ?: title?.optNonBlank("native")
                            ?: id.toString()
                        val anime = Anime(
                            id = "anilist:$id|${encodeIdTitle(displayTitle)}",
                            title = displayTitle,
                            originalTitle = title?.optNonBlank("romaji"),
                            posterUrl = media.optObject("coverImage")?.optNonBlank("large"),
                            bannerUrl = media.optNonBlank("bannerImage"),
                            synopsis = media.optNonBlank("description"),
                            genres = media.optArray("genres")?.toNonBlankStringList().orEmpty(),
                            year = media.optInt("seasonYear")?.takeIf { it > 0 },
                            score = media.optInt("averageScore")?.takeIf { it > 0 }?.div(10f),
                            episodeCount = media.optInt("episodes")?.takeIf { it > 0 },
                            format = media.optNonBlank("format"),
                            malId = media.optInt("idMal")?.takeIf { it > 0 }?.toString(),
                            aniListId = id.toString(),
                            sourceIndex = sourceIndex
                        )
                        allEntries += AiringEntry(
                            anime = anime,
                            episodeNumber = (entry.optInt("episode") ?: 0).toString(),
                            airingAtEpochSeconds = airingAt
                        )
                    }
                }
                page++
            }
            allEntries
        }

    override suspend fun loadEpisodes(animeId: String): List<Episode> = emptyList()

    override suspend fun resolvePlayback(
        episodeId: String,
        preferDub: Boolean,
        mirrorIndex: Int,
        subtitleLanguage: String,
        hasSub: Boolean,
        requestedStreamType: PlaybackStreamType?
    ): PlaybackChoice {
        throw IllegalStateException("Desktop streaming sources and video player are not yet wired up.")
    }

    private suspend fun fetchTrendingSectionPage(
        page: Int,
        highResolutionImages: Boolean,
        sourceIndex: Int,
        includeFeaturedFields: Boolean
    ): Pair<List<Anime>, SearchPage> {
        val safePage = page.coerceAtLeast(1)
        val extraFields = if (includeFeaturedFields) "bannerImage description genres trailer { id site thumbnail }" else ""
        val query = """
            query {
              Page(page: $safePage, perPage: 20) {
                pageInfo { hasNextPage }
                media(type: ANIME, sort: TRENDING_DESC, isAdult: false) {
                  id idMal
                  title { romaji english native }
                  coverImage { large extraLarge medium }
                  startDate { year month day }
                  status duration format seasonYear season isAdult averageScore episodes
                  nextAiringEpisode { episode }
                  $extraFields
                }
              }
            }
        """.trimIndent()
        val pageObj = client.postGraphQl(query, cacheTtlMs = SECTION_CACHE_TTL_MS)
            .optObject("data")?.optObject("Page")
        val hasNextPage = pageObj?.optObject("pageInfo")?.optBoolean("hasNextPage", false) == true
        val media = pageObj?.optArray("media")
            ?: return emptyList<Anime>() to SearchPage(results = emptyList(), page = safePage, hasNextPage = false)
        val featured = if (includeFeaturedFields) parseFeaturedMedia(media, highResolutionImages, sourceIndex) else emptyList()
        val results = media.toHomeAnimeList(highResolutionImages, sourceIndex, includeDescription = includeFeaturedFields)
        return featured to SearchPage(
            results = results,
            page = safePage,
            hasNextPage = hasNextPage && media.size > 0
        )
    }

    private suspend fun fetchRecentReleasesPage(
        page: Int,
        highResolutionImages: Boolean,
        sourceIndex: Int
    ): SearchPage {
        val safePage = page.coerceAtLeast(1)
        val query = """
            query(${'$'}tm: Int) {
              Page(page: $safePage, perPage: 50) {
                pageInfo { hasNextPage }
                airingSchedules(airingAt_greater: 0, airingAt_lesser: ${'$'}tm, sort: TIME_DESC, notYetAired: false) {
                  episode
                  media {
                    id idMal type countryOfOrigin
                    title { romaji english native }
                    coverImage { large extraLarge medium }
                    startDate { year month day }
                    status duration format seasonYear season isAdult averageScore episodes
                    nextAiringEpisode { episode }
                  }
                }
              }
            }
        """.trimIndent()
        val nowSeconds = (System.currentTimeMillis() / 60_000L) * 60L
        val pageObj = client.postGraphQl(
            query = query,
            variables = mapOf("tm" to nowSeconds),
            cacheTtlMs = SECTION_CACHE_TTL_MS
        ).optObject("data")?.optObject("Page")
        val hasNextPage = pageObj?.optObject("pageInfo")?.optBoolean("hasNextPage", false) == true
        val schedules = pageObj?.optArray("airingSchedules")
            ?: return SearchPage(results = emptyList(), page = safePage, hasNextPage = false)
        return SearchPage(
            results = parseRecentSchedules(schedules, highResolutionImages, sourceIndex),
            page = safePage,
            hasNextPage = hasNextPage && schedules.size > 0
        )
    }

    private suspend fun fetchHomeMediaSectionPage(
        page: Int,
        sort: String,
        extraArgs: String,
        highResolutionImages: Boolean,
        sourceIndex: Int
    ): SearchPage {
        val safePage = page.coerceAtLeast(1)
        val query = """
            query {
              Page(page: $safePage, perPage: 20) {
                pageInfo { hasNextPage }
                media(sort: $sort, isAdult: false, type: ANIME, $extraArgs) {
                  id idMal
                  title { romaji english native }
                  coverImage { large extraLarge medium }
                  startDate { year month day }
                  status duration format seasonYear season isAdult averageScore episodes
                  nextAiringEpisode { episode }
                }
              }
            }
        """.trimIndent()
        val pageObj = client.postGraphQl(query, cacheTtlMs = SECTION_CACHE_TTL_MS)
            .optObject("data")?.optObject("Page")
        val hasNextPage = pageObj?.optObject("pageInfo")?.optBoolean("hasNextPage", false) == true
        val media = pageObj?.optArray("media")
            ?: return SearchPage(results = emptyList(), page = safePage, hasNextPage = false)
        return SearchPage(
            results = media.toHomeAnimeList(highResolutionImages, sourceIndex),
            page = safePage,
            hasNextPage = hasNextPage && media.size > 0
        )
    }

    private suspend fun fetchDetailsMedia(
        varDecl: String,
        mediaArgs: String,
        varName: String,
        varValue: Any
    ): JsonObject? {
        val query = """
            query($varDecl) {
              Media($mediaArgs) {
                id idMal type isAdult
                title { romaji english native }
                coverImage { extraLarge large medium }
                bannerImage
                trailer { id site thumbnail }
                description genres
                startDate { year month day }
                status duration format seasonYear season averageScore episodes
                nextAiringEpisode { episode }
                relations {
                  nodes {
                    id idMal type isAdult
                    title { romaji english }
                    coverImage { large medium }
                    episodes status duration format averageScore
                  }
                }
                recommendations {
                  nodes {
                    mediaRecommendation {
                      id idMal type isAdult
                      title { romaji english }
                      coverImage { large medium }
                      episodes status duration format averageScore
                    }
                  }
                }
              }
            }
        """.trimIndent()
        return client.postGraphQl(
            query = query,
            variables = mapOf(varName to varValue),
            cacheTtlMs = DETAILS_CACHE_TTL_MS
        ).optObject("data")?.optObject("Media")
    }

    private suspend fun queryInfoPageCatching(
        varDecl: String,
        mediaArgs: String,
        varName: String,
        varValue: Any
    ): Result<List<JsonObject>> = try {
        val query = """
            query($varDecl) {
              Page(page: 1, perPage: 10) {
                media($mediaArgs) {
                  id idMal
                  title { romaji english native }
                  coverImage { large medium }
                  bannerImage trailer { id site thumbnail }
                  status duration format seasonYear season isAdult
                  nextAiringEpisode { episode }
                  episodes description averageScore favourites popularity trending
                  genres startDate { year month day } endDate { year month day }
                  studios { edges { isMain node { name } } }
                  synonyms source countryOfOrigin
                  reviews { edges { node { id summary rating score } } }
                }
              }
            }
        """.trimIndent()
        val response = client.postGraphQl(
            query = query,
            variables = mapOf(varName to varValue),
            cacheTtlMs = INFO_CACHE_TTL_MS
        )
        val media = response.optObject("data")?.optObject("Page")?.optArray("media")
        val items = if (media == null) {
            emptyList()
        } else {
            (0 until media.size).mapNotNull { media.optObject(it) }
        }
        Result.success(items)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Result.failure(error)
    }

    private suspend fun <T> safeShelfFetch(block: suspend () -> T): T? = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    private fun parseRecentSchedules(
        schedules: JsonArray,
        highResolutionImages: Boolean,
        sourceIndex: Int
    ): List<Anime> {
        val strict = ArrayList<Anime>()
        val relaxed = ArrayList<Anime>()
        for (index in 0 until schedules.size) {
            val entry = schedules.optObject(index) ?: continue
            val media = entry.optObject("media") ?: continue
            if (media.optBoolean("isAdult")) continue
            val type = media.optNonBlank("type")
            if (type != null && !type.equals("ANIME", ignoreCase = true)) continue
            val country = media.optNonBlank("countryOfOrigin")
            if (country != null && !country.equals("JP", ignoreCase = true)) continue
            val airedEp = entry.optInt("episode")?.takeIf { it > 0 }
            val anime = media.toAniListHomeAnime(
                highResolutionImages = highResolutionImages,
                sourceIndex = sourceIndex,
                fallbackAiredEpisode = airedEp
            ) ?: continue
            relaxed += anime
            val format = media.optNonBlank("format")
            val episodes = media.optInt("episodes") ?: 0
            if (!format.equals("TV_SHORT", ignoreCase = true) &&
                !format.equals("ONA", ignoreCase = true) &&
                episodes > 0
            ) {
                strict += anime
            }
        }
        val strictDistinct = strict.distinctBy { it.id }
        return if (strictDistinct.size >= 6) strictDistinct else relaxed.distinctBy { it.id }
    }

    private fun parseFeaturedMedia(
        media: JsonArray,
        highResolutionImages: Boolean,
        sourceIndex: Int
    ): List<Anime> = (0 until media.size).mapNotNull { index ->
        val item = media.optObject(index) ?: return@mapNotNull null
        val trailer = item.optObject("trailer")
            ?.takeIf { it.optNonBlank("site").equals("youtube", ignoreCase = true) }
        val banner = item.optNonBlank("bannerImage")
        if (banner == null && trailer == null) return@mapNotNull null
        item.toAniListHomeAnime(
            highResolutionImages = highResolutionImages,
            sourceIndex = sourceIndex,
            includeDescription = true,
            includeBannerAndTrailer = true,
            preferAiredCountAsEpisodeCount = true
        )
    }.distinctBy { it.id }.take(12)

    private fun JsonArray.toHomeAnimeList(
        highResolutionImages: Boolean,
        sourceIndex: Int,
        includeDescription: Boolean = false
    ): List<Anime> = (0 until size).mapNotNull { index ->
        optObject(index)?.toAniListHomeAnime(
            highResolutionImages = highResolutionImages,
            sourceIndex = sourceIndex,
            includeDescription = includeDescription
        )
    }.distinctBy { it.id }

    private fun JsonArray?.toRelatedAnimeList(
        sourceIndex: Int,
        unwrap: (JsonObject) -> JsonObject?
    ): List<Anime> {
        val nodes = this ?: return emptyList()
        return (0 until nodes.size).mapNotNull { index ->
            val item = nodes.optObject(index)?.let(unwrap) ?: return@mapNotNull null
            if (item.optNonBlank("type") != "ANIME") return@mapNotNull null
            val id = item.optInt("id")?.takeIf { it > 0 }?.toString() ?: return@mapNotNull null
            val titleData = item.optObject("title")
            val title = titleData?.optNonBlank("english")
                ?: titleData?.optNonBlank("romaji")
                ?: id
            val cover = item.optObject("coverImage")
            Anime(
                id = "anilist:$id|${encodeIdTitle(title)}",
                title = title,
                originalTitle = titleData?.optNonBlank("romaji"),
                posterUrl = cover?.optNonBlank("large") ?: cover?.optNonBlank("medium"),
                score = item.optInt("averageScore")?.takeIf { it > 0 }?.div(10f),
                status = item.optNonBlank("status"),
                duration = item.optInt("duration")?.takeIf { it > 0 }?.let { "${it}MIN" },
                episodeCount = item.optInt("episodes")?.takeIf { it > 0 },
                format = item.optNonBlank("format"),
                adult = item.optBoolean("isAdult"),
                malId = item.optInt("idMal")?.takeIf { it > 0 }?.toString(),
                aniListId = id,
                sourceIndex = sourceIndex
            )
        }.distinctBy { it.id }
    }

    private fun JsonObject.toAniListHomeAnime(
        highResolutionImages: Boolean,
        sourceIndex: Int,
        fallbackAiredEpisode: Int? = null,
        includeDescription: Boolean = false,
        includeBannerAndTrailer: Boolean = false,
        preferAiredCountAsEpisodeCount: Boolean = false
    ): Anime? {
        val id = optInt("id")?.takeIf { it > 0 }?.toString() ?: return null
        val titles = optObject("title")
        val english = titles?.optNonBlank("english")
        val romaji = titles?.optNonBlank("romaji")
        val native = titles?.optNonBlank("native")
        val title = english ?: romaji ?: native ?: return null
        val cover = optObject("coverImage")
        val poster = if (highResolutionImages) {
            cover?.optNonBlank("extraLarge") ?: cover?.optNonBlank("large") ?: cover?.optNonBlank("medium")
        } else {
            cover?.optNonBlank("large") ?: cover?.optNonBlank("extraLarge") ?: cover?.optNonBlank("medium")
        }
        val trailer = if (includeBannerAndTrailer) {
            optObject("trailer")?.takeIf { it.optNonBlank("site").equals("youtube", ignoreCase = true) }
        } else {
            null
        }
        val nextAiring = optObject("nextAiringEpisode")?.optInt("episode")?.takeIf { it > 0 }
        val nextAiringEpisode = nextAiring ?: fallbackAiredEpisode?.takeIf { it > 0 }?.plus(1)
        val status = optNonBlank("status")
        val startDateObj = optObject("startDate")
        val startYear = startDateObj?.optInt("year")?.takeIf { it > 0 }
        val startMonth = startDateObj?.optInt("month")?.takeIf { it in 1..12 }
        val seasonYear = optInt("seasonYear")?.takeIf { it > 0 }
        val isUpcoming = status.equals("NOT_YET_RELEASED", ignoreCase = true)
        val airedCount = nextAiring?.minus(1)?.takeIf { it > 0 }
        val episodes = if (preferAiredCountAsEpisodeCount) {
            airedCount ?: optInt("episodes")?.takeIf { it > 0 }
        } else {
            optInt("episodes")?.takeIf { it > 0 }
        }
        return Anime(
            id = "anilist:$id|${encodeIdTitle(title)}",
            title = title,
            originalTitle = romaji ?: native,
            titleAliases = listOfNotNull(english, romaji, native).distinct(),
            posterUrl = poster,
            bannerUrl = if (includeBannerAndTrailer) {
                optNonBlank("bannerImage") ?: trailer?.optNonBlank("thumbnail")
            } else {
                null
            },
            trailerId = trailer?.optNonBlank("id"),
            synopsis = if (includeDescription) optNonBlank("description") else null,
            genres = if (includeDescription) optArray("genres")?.toNonBlankStringList().orEmpty() else emptyList(),
            year = if (isUpcoming) (startYear ?: seasonYear) else (seasonYear ?: startYear),
            startMonth = startMonth,
            score = optInt("averageScore")?.takeIf { it > 0 }?.div(10f),
            status = status,
            duration = optInt("duration")?.takeIf { it > 0 }?.let { "${it}MIN" },
            episodeCount = episodes,
            format = optNonBlank("format"),
            adult = optBoolean("isAdult"),
            malId = optInt("idMal")?.takeIf { it > 0 }?.toString(),
            aniListId = id,
            sourceIndex = sourceIndex,
            nextAiringEpisode = nextAiringEpisode
        )
    }

    private fun JsonObject?.formatAniListDate(): String? {
        if (this == null) return null
        val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
        val parts = buildList {
            optInt("month")?.takeIf { it in 1..12 }?.let { add(months[it - 1]) }
            optInt("day")?.takeIf { it > 0 }?.let { add(it.toString()) }
            optInt("year")?.takeIf { it > 0 }?.let { add(it.toString()) }
        }
        return parts.joinToString(" ").takeIf { it.isNotBlank() }
    }

    private fun aniListHomeYear(): Int = Calendar.getInstance().apply {
        timeInMillis = System.currentTimeMillis() - 2_592_000_000L
    }.get(Calendar.YEAR)

    private fun currentFuzzyDateInt(): Int {
        val cal = Calendar.getInstance()
        return cal.get(Calendar.YEAR) * 10_000 +
            (cal.get(Calendar.MONTH) + 1) * 100 +
            cal.get(Calendar.DAY_OF_MONTH)
    }

    private fun weekdayIndex(epochSeconds: Long): Int {
        val cal = Calendar.getInstance().apply { timeInMillis = epochSeconds * 1_000L }
        return cal.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY
    }

    private fun normalizeAnimeTitle(value: String): String =
        Normalizer.normalize(Normalizer.normalize(value, Normalizer.Form.NFKC), Normalizer.Form.NFD)
            .replace(DIACRITICS_REGEX, "")
            .lowercase(Locale.ROOT)
            .replace(NON_ALNUM_REGEX, "")

    private fun encodeIdTitle(value: String): String {
        val bytes = value.toByteArray(StandardCharsets.UTF_8)
        val sb = StringBuilder(bytes.size)
        for (raw in bytes) {
            val b = raw.toInt() and 0xFF
            if (isUnreservedUriByte(b)) {
                sb.append(b.toChar())
            } else {
                sb.append('%')
                sb.append(HEX_UPPER[(b ushr 4) and 0xF])
                sb.append(HEX_UPPER[b and 0xF])
            }
        }
        return sb.toString()
    }

    private fun decodeIdTitle(encoded: String): String {
        if ('%' !in encoded) return encoded
        val out = ByteArrayOutputStream(encoded.length)
        var i = 0
        while (i < encoded.length) {
            val ch = encoded[i]
            if (ch == '%' && i + 2 < encoded.length) {
                val hi = hexDigit(encoded[i + 1])
                val lo = hexDigit(encoded[i + 2])
                if (hi >= 0 && lo >= 0) {
                    out.write((hi shl 4) or lo)
                    i += 3
                    continue
                }
            }
            if (Character.isHighSurrogate(ch) &&
                i + 1 < encoded.length &&
                Character.isLowSurrogate(encoded[i + 1])
            ) {
                val bytes = encoded.substring(i, i + 2).toByteArray(StandardCharsets.UTF_8)
                out.write(bytes, 0, bytes.size)
                i += 2
            } else {
                val bytes = ch.toString().toByteArray(StandardCharsets.UTF_8)
                out.write(bytes, 0, bytes.size)
                i++
            }
        }
        return out.toString(StandardCharsets.UTF_8)
    }

    private fun isUnreservedUriByte(b: Int): Boolean =
        b in 'A'.code..'Z'.code ||
            b in 'a'.code..'z'.code ||
            b in '0'.code..'9'.code ||
            b == '-'.code || b == '_'.code || b == '.'.code ||
            b == '!'.code || b == '~'.code || b == '*'.code ||
            b == '\''.code || b == '('.code || b == ')'.code

    private fun hexDigit(ch: Char): Int = when (ch) {
        in '0'..'9' -> ch - '0'
        in 'a'..'f' -> ch - 'a' + 10
        in 'A'..'F' -> ch - 'A' + 10
        else -> -1
    }

    private fun aniListSortName(sort: String, upcoming: Boolean): String = when (sort.lowercase(Locale.ROOT)) {
        "score", "score_desc", "top" -> "SCORE_DESC"
        "popularity", "popularity_desc", "popular" -> "POPULARITY_DESC"
        "trending", "trending_day", "trending_desc" -> "TRENDING_DESC"
        "upcoming", "start_date" -> "START_DATE"
        else -> if (upcoming) "START_DATE" else "SEARCH_MATCH"
    }

    private fun aniListStatusName(status: String): String? = when (status.trim().uppercase(Locale.ROOT)) {
        "FINISHED", "RELEASING", "NOT_YET_RELEASED", "CANCELLED", "HIATUS" -> status.trim().uppercase(Locale.ROOT)
        else -> null
    }

    private fun aniListGenreName(genre: String): String? = when (genre.lowercase(Locale.ROOT)) {
        "1", "action" -> "Action"
        "2", "adventure" -> "Adventure"
        "3", "avant_garde", "avant-garde" -> "Avant Garde"
        "4", "award_winning", "award-winning" -> "Award Winning"
        "5", "boys_love", "boys-love" -> "Boys Love"
        "6", "comedy" -> "Comedy"
        "7", "drama" -> "Drama"
        "8", "fantasy" -> "Fantasy"
        "9", "girls_love", "girls-love" -> "Girls Love"
        "10", "gourmet" -> "Gourmet"
        "11", "horror" -> "Horror"
        "12", "mystery" -> "Mystery"
        "13", "romance" -> "Romance"
        "14", "sci_fi", "sci-fi", "science_fiction" -> "Sci-Fi"
        "15", "slice_of_life", "slice-of-life" -> "Slice of Life"
        "16", "sports" -> "Sports"
        "17", "supernatural" -> "Supernatural"
        "18", "suspense", "thriller" -> "Thriller"
        "19", "ecchi" -> "Ecchi"
        "20", "erotica" -> "Erotica"
        "21", "hentai" -> "Hentai"
        "mahou_shoujo", "mahou-shoujo" -> "Mahou Shoujo"
        "mecha" -> "Mecha"
        "music" -> "Music"
        "psychological" -> "Psychological"
        else -> null
    }

    private fun aniListFormatName(format: String): String? = when (format.uppercase(Locale.ROOT)) {
        "TV", "TV_SHORT", "MOVIE", "SPECIAL", "OVA", "ONA", "MUSIC" -> format.uppercase(Locale.ROOT)
        else -> null
    }

    private companion object {
        const val HOME_CACHE_TTL_MS = 5 * 60_000L
        const val SECTION_CACHE_TTL_MS = 5 * 60_000L
        const val SEARCH_CACHE_TTL_MS = 2 * 60_000L
        const val DETAILS_CACHE_TTL_MS = 3 * 60_000L
        const val INFO_CACHE_TTL_MS = 5 * 60_000L
        const val SCHEDULE_CACHE_TTL_MS = 5 * 60_000L
        const val HEX_UPPER = "0123456789ABCDEF"
        val VALID_SEASONS = setOf("WINTER", "SPRING", "SUMMER", "FALL")
        val DIACRITICS_REGEX = Regex("\\p{Mn}+")
        val NON_ALNUM_REGEX = Regex("[^\\p{L}\\p{N}]")
    }
}
