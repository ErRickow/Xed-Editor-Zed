package com.rk.search

import com.rk.search.utils.GitIgnoreHierarchy
import com.rk.search.utils.GitIgnoreMatcher
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GitIgnoreMatcherTest {
    @Test
    fun `matches globs, directory rules, comments, anchored paths, and negation`() {
        val matcher =
            GitIgnoreMatcher(
                baseRelativeDir = "",
                patternsText =
                    """
                    # comment line
                    *.log
                    !important.log
                    build/
                    /dist
                    **/generated/**
                    """
                        .trimIndent(),
            )

        assertTrue(matcher.evaluate("debug.log", isDirectory = false) == true)
        assertTrue(matcher.evaluate("sub/app.log", isDirectory = false) == true)
        assertTrue(matcher.evaluate("important.log", isDirectory = false) == false)

        // build/ applies to directories only
        assertTrue(matcher.evaluate("build", isDirectory = true) == true)
        assertFalse(matcher.evaluate("build", isDirectory = false) == true)

        // /dist is anchored at base directory
        assertTrue(matcher.evaluate("dist", isDirectory = true) == true)
        assertFalse(matcher.evaluate("packages/dist", isDirectory = true) == true)

        // **/generated/** matches nested paths
        assertTrue(matcher.evaluate("src/generated/Models.kt", isDirectory = false) == true)
    }

    @Test
    fun `hierarchy combines root gitignore and subdirectory gitignore plus dot-git`() {
        val hierarchy =
            GitIgnoreHierarchy()
                .withAdditionalMatcher("", "*.tmp\nnode_modules/")
                .withAdditionalMatcher("app", "local.properties\n!keep.tmp")

        assertTrue(hierarchy.isIgnored(".git/HEAD", isDirectory = false))
        assertTrue(hierarchy.isIgnored("src/.git", isDirectory = true))
        assertTrue(hierarchy.isIgnored("node_modules", isDirectory = true))
        assertTrue(hierarchy.isIgnored("scratch.tmp", isDirectory = false))
        assertTrue(hierarchy.isIgnored("app/local.properties", isDirectory = false))
        assertFalse(hierarchy.isIgnored("app/keep.tmp", isDirectory = false))
        assertFalse(hierarchy.isIgnored("local.properties", isDirectory = false))
    }
}
