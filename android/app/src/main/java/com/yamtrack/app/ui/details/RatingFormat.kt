package com.yamtrack.app.ui.details

import com.yamtrack.app.data.model.MediaRating
import com.yamtrack.app.data.model.MediaType
import com.yamtrack.app.data.model.Sources
import java.util.Locale

/** How each site's rating reads: "8.7/10", "83%", "4.2/5", "73". */
object RatingFormat {

    /** The sites MDBList rates on, keyed as the server sends them, in settings order. */
    val knownSources: List<Pair<String, String>> = listOf(
        "imdb" to "IMDb",
        "tomatoes" to "Tomatometer",
        "popcorn" to "Popcornmeter",
        "metacritic" to "Metacritic",
        "metacriticuser" to "Metacritic User",
        "letterboxd" to "Letterboxd",
        "trakt" to "Trakt",
        "tmdb" to "TMDB",
        "rogerebert" to "Roger Ebert",
        "myanimelist" to "MyAnimeList",
    )

    /**
     * The name to show: the app's own for sites it knows (Rotten Tomatoes'
     * scores are the Tomatometer and the Popcornmeter), else the server's.
     */
    fun name(rating: MediaRating): String =
        knownSources.firstOrNull { it.first == rating.source }?.second
            ?: rating.name ?: rating.source.orEmpty()

    /** Whether the server has ratings for this kind of title. */
    fun supported(type: MediaType, source: String): Boolean = when (type) {
        MediaType.MOVIE, MediaType.TV -> source == Sources.TMDB
        MediaType.ANIME -> source == Sources.MAL
        else -> false
    }

    /** The rating as its site shows it, or null when there is none. */
    fun value(rating: MediaRating): String? {
        val value = rating.value
        val score = rating.score
        return when (rating.source) {
            "tomatoes", "popcorn", "trakt", "tmdb" -> (value ?: score)?.let { "${whole(it)}%" }
            "metacritic" -> (value ?: score)?.let { whole(it) }
            "imdb", "metacriticuser", "myanimelist" -> value?.let { "${decimal(it)}/10" }
            "letterboxd" -> value?.let { "${decimal(it)}/5" }
            "rogerebert" -> value?.let { "${decimal(it)}/4" }
            // A site the app doesn't know: its 0-100 score reads the same anywhere.
            else -> score?.let { "${whole(it)}/100" } ?: value?.let { decimal(it) }
        }
    }

    private fun whole(v: Double): String = Math.round(v).toString()

    /** One decimal, without a trailing ".0" ("8.7", "3"). */
    private fun decimal(v: Double): String {
        val text = String.format(Locale.US, "%.1f", v)
        return if (text.endsWith(".0")) text.dropLast(2) else text
    }
}
