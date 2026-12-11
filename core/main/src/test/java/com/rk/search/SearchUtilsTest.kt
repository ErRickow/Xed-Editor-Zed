package com.rk.search

import com.rk.search.utils.SearchUtils
import java.util.regex.PatternSyntaxException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SearchUtilsTest {
    @Test
    fun `plain and case-sensitive matching finds accurate offsets`() {
        val text = "Foo foo FOOBAR foo"
        val caseInsensitive = SearchUtils.findAllMatches(text, "foo", ignoreCase = true)
        assertEquals(listOf(0 to 3, 4 to 7, 8 to 11, 15 to 18), caseInsensitive.map { it.start to it.end })

        val caseSensitive = SearchUtils.findAllMatches(text, "foo", ignoreCase = false)
        assertEquals(listOf(4 to 7, 15 to 18), caseSensitive.map { it.start to it.end })
    }

    @Test
    fun `whole word matching ignores partial identifiers`() {
        val text = "userId user_name user Users user()"
        val matches = SearchUtils.findAllMatches(text, "user", ignoreCase = true, wholeWord = true)
        assertEquals(listOf(17 to 21, 28 to 32), matches.map { it.start to it.end })
    }

    @Test
    fun `regex search and invalid regex error handling`() {
        val text = "fn foo_12() {} fn bar99() {}"
        val matches = SearchUtils.findAllMatches(text, "fn\\s+([a-z0-9_]+)", ignoreCase = false, regex = true)
        assertEquals(listOf(0 to 9, 15 to 23), matches.map { it.start to it.end })

        assertThrows(PatternSyntaxException::class.java) {
            SearchUtils.compileSearchRegex("[unclosed", ignoreCase = true, regex = true, wholeWord = false)
        }
    }
}
