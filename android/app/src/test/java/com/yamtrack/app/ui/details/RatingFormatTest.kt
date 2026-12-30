package com.yamtrack.app.ui.details

import com.yamtrack.app.data.model.MediaRating
import com.yamtrack.app.data.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rating values from a real MDBList response, as the server passes them on. */
class RatingFormatTest {

    private fun rating(source: String, value: Double?, score: Double?) =
        MediaRating(source = source, value = value, score = score)

    @Test fun eachSiteReadsOnItsOwnScale() {
        assertEquals("8.7/10", RatingFormat.value(rating("imdb", 8.7, 87.0)))
        assertEquals("83%", RatingFormat.value(rating("tomatoes", 83.0, 83.0)))
        assertEquals("85%", RatingFormat.value(rating("popcorn", 85.0, 85.0)))
        assertEquals("87%", RatingFormat.value(rating("trakt", 87.0, 87.0)))
        assertEquals("82%", RatingFormat.value(rating("tmdb", 82.0, 82.0)))
        assertEquals("73", RatingFormat.value(rating("metacritic", 73.0, 73.0)))
        assertEquals("4.2/5", RatingFormat.value(rating("letterboxd", 4.2, 84.0)))
        assertEquals("3/4", RatingFormat.value(rating("rogerebert", 3.0, null)))
        assertEquals("8.6/10", RatingFormat.value(rating("myanimelist", 8.6, 86.0)))
    }

    @Test fun unknownSitesUseTheScoreOutOf100() {
        assertEquals("80/100", RatingFormat.value(rating("newsite", 4.0, 80.0)))
        assertEquals("4", RatingFormat.value(rating("newsite", 4.0, null)))
    }

    @Test fun noValueMeansNoRating() {
        assertNull(RatingFormat.value(rating("imdb", null, null)))
        assertNull(RatingFormat.value(rating("letterboxd", null, 84.0)))
    }

    @Test fun rottenTomatoesScoresUseTheirOwnNames() {
        assertEquals("Tomatometer", RatingFormat.name(MediaRating(source = "tomatoes", name = "Rotten Tomatoes")))
        assertEquals("Popcornmeter",
            RatingFormat.name(MediaRating(source = "popcorn", name = "Rotten Tomatoes Audience")))
        assertEquals("New Site", RatingFormat.name(MediaRating(source = "newsite", name = "New Site")))
        assertEquals("newsite", RatingFormat.name(MediaRating(source = "newsite")))
    }

    @Test fun onlyTmdbMoviesAndSeriesAndMalAnimeHaveRatings() {
        assertTrue(RatingFormat.supported(MediaType.MOVIE, "tmdb"))
        assertTrue(RatingFormat.supported(MediaType.TV, "tmdb"))
        assertTrue(RatingFormat.supported(MediaType.ANIME, "mal"))
        assertFalse(RatingFormat.supported(MediaType.ANIME, "anilist"))
        assertFalse(RatingFormat.supported(MediaType.BOOK, "openlibrary"))
    }
}
