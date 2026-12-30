package com.yamtrack.app.ui.details

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RatingChoiceTest {

    @Test fun theAccountsChoiceWinsWhenTheServerHasIt() {
        val choice = RatingChoice(listOf("tomatoes", "imdb"), hiddenLocally = setOf("imdb"))
        assertTrue(choice.fromServer)
        assertTrue(choice.shows("imdb"))
        assertTrue(choice.shows("tomatoes"))
        assertFalse(choice.shows("letterboxd"))
        assertEquals(listOf("imdb", "tomatoes"), choice.shownKnown().map { it.first })
    }

    @Test fun olderServersUseThePhonesSetting() {
        val choice = RatingChoice(null, hiddenLocally = setOf("imdb"))
        assertFalse(choice.fromServer)
        assertFalse(choice.shows("imdb"))
        assertTrue(choice.shows("letterboxd"))
        assertTrue(choice.shows("a-new-site"))
    }

    @Test fun oneSiteShownGoesInTheHeader() {
        assertEquals("popcorn", RatingChoice(listOf("popcorn"), emptySet()).single())
        assertNull(RatingChoice(listOf("popcorn", "imdb"), emptySet()).single())
        assertNull(RatingChoice(emptyList(), emptySet()).single())
        val allButImdb = RatingFormat.knownSources.map { it.first }.filter { it != "imdb" }.toSet()
        assertEquals("imdb", RatingChoice(null, allButImdb).single())
        assertNull(RatingChoice(null, emptySet()).single())
    }

    @Test fun savingKeepsSitesThisAppDoesntKnow() {
        val choice = RatingChoice(listOf("imdb", "newsite"), emptySet())
        assertEquals(listOf("newsite", "tomatoes", "metacritic"),
            choice.withKnownTicked(setOf("metacritic", "tomatoes")))
    }
}
