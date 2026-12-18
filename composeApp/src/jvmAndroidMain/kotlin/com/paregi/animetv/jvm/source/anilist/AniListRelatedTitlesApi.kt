package com.paregi.animetv.jvm.source.anilist

import com.paregi.animetv.domain.Anime
import com.paregi.animetv.jvm.JvmUrlUtils
import com.paregi.animetv.jvm.source.CatalogSource
import org.json.JSONArray
import org.json.JSONObject

data class AniListRelatedTitles(
    val related: List<Anime> = emptyList(),
    val recommendations: List<Anime> = emptyList()
)

/** Loads AniList relations and recommendations with the same query used by the original player. */
class AniListRelatedTitlesApi(private val client: AniListGraphQlClient) {
    suspend fun load(aniListId: String, source: CatalogSource): AniListRelatedTitles {
        val id = aniListId.toIntOrNull() ?: return AniListRelatedTitles()
        val query = """
            query(${'$'}id:Int) {
              Media(isAdult:false, type:ANIME, id:${'$'}id) {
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
        val response = client.requestJson(
            "https://graphql.anilist.co",
            body = JSONObject()
                .put("query", query)
                .put("variables", JSONObject().put("id", id))
                .toString(),
            referer = "https://anilist.co/graphiql",
            origin = "https://anilist.co"
        )
        val media = response.optJSONObject("data")?.optJSONObject("Media")
            ?: return AniListRelatedTitles()
        val related = media.optJSONObject("relations")?.optJSONArray("nodes")
            .toAnimeList(source) { it }
        val recommendations = media.optJSONObject("recommendations")?.optJSONArray("nodes")
            .toAnimeList(source) { it.optJSONObject("mediaRecommendation") }
        return AniListRelatedTitles(related = related, recommendations = recommendations)
    }

    private fun JSONArray?.toAnimeList(
        source: CatalogSource,
        unwrap: (JSONObject) -> JSONObject?
    ): List<Anime> {
        val nodes = this ?: return emptyList()
        return (0 until nodes.length()).mapNotNull { index ->
            val item = nodes.optJSONObject(index)?.let(unwrap) ?: return@mapNotNull null
            if (item.optNonBlank("type") != "ANIME") return@mapNotNull null
            item.toAnime(source)
        }
    }

    private fun JSONObject.toAnime(source: CatalogSource): Anime? {
        val id = optInt("id").takeIf { it > 0 }?.toString() ?: return null
        val titleData = optJSONObject("title")
        val title = titleData?.optNonBlank("english")
            ?: titleData?.optNonBlank("romaji")
            ?: id
        val cover = optJSONObject("coverImage")
        return Anime(
            id = "anilist:$id|${JvmUrlUtils.encodeComponent(title)}",
            title = title,
            originalTitle = titleData?.optNonBlank("romaji"),
            posterUrl = cover?.optNonBlank("large") ?: cover?.optNonBlank("medium"),
            score = optInt("averageScore").takeIf { it > 0 }?.div(10f),
            status = optNonBlank("status"),
            duration = optInt("duration").takeIf { it > 0 }?.let { "$it min" },
            episodeCount = optInt("episodes").takeIf { it > 0 },
            format = optNonBlank("format"),
            adult = optBoolean("isAdult"),
            malId = optInt("idMal").takeIf { it > 0 }?.toString(),
            aniListId = id,
            sourceIndex = source.index
        )
    }

    private fun JSONObject.optNonBlank(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
}
