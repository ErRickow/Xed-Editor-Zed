package com.rk.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FuzzyMatcherTest {
    @Test
    fun `empty query matches any candidate cleanly`() {
        val result = FuzzyMatcher.match("   ", "MainActivity.kt")
        assertNotNull(result)
        assertEquals(0, result!!.score)
        assertTrue(result.matchedIndices.isEmpty())
    }

    @Test
    fun `non subsequence query returns null`() {
        assertNull(FuzzyMatcher.match("xyz", "MainActivity.kt"))
        assertNull(FuzzyMatcher.match("tooLongQueryForShortName", "App.kt"))
    }

    @Test
    fun `prefix and boundary matches outrank scattered interior matches`() {
        val boundaryMatch = FuzzyMatcher.match("fm", "FuzzyMatcher.kt")
        val scatteredMatch = FuzzyMatcher.match("fm", "InfoSummary.kt")

        assertNotNull(boundaryMatch)
        assertNotNull(scatteredMatch)
        assertTrue(
            "Expected boundary match (${boundaryMatch!!.score}) > scattered match (${scatteredMatch!!.score})",
            boundaryMatch.score > scatteredMatch.score,
        )
        assertEquals(listOf(0, 5), boundaryMatch.matchedIndices)
    }

    @Test
    fun `consecutive character match beats gapped match`() {
        val consecutive = FuzzyMatcher.match("cmd", "cmdPalette.kt")
        val gapped = FuzzyMatcher.match("cmd", "create_main_dir.kt")

        assertNotNull(consecutive)
        assertNotNull(gapped)
        assertTrue(consecutive!!.score > gapped!!.score)
    }

    @Test
    fun `matchPath prioritizes filename match over deep directory match`() {
        val filenameMatch = FuzzyMatcher.matchPath("main", "core/ui/Main.kt")
        val directoryMatch = FuzzyMatcher.matchPath("main", "main/resources/styles.xml")

        assertNotNull(filenameMatch)
        assertNotNull(directoryMatch)
        assertTrue(filenameMatch!!.score > directoryMatch!!.score)
    }
}
