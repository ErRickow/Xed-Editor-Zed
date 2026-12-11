package com.rk.git

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteSshGitParserTest {
    @Test
    fun `parsePorcelainStatus decodes status codes, renames, untracked, and ssh URIs`() {
        val statusOutput =
            """
             M src/Main.kt
            A  src/NewFile.kt
            ?? temp/untracked.txt
            R  old.txt -> new.txt
            UU conflict.kt
             D deleted.kt
            """
                .trimIndent()

        val parsed = RemoteSshGitClient.parsePorcelainStatus(statusOutput, "host1", "/srv/repo")
        assertEquals(6, parsed.size)

        assertEquals("src/Main.kt", parsed[0].path)
        assertEquals(ChangeType.MODIFIED, parsed[0].type)
        assertEquals("ssh://host1/srv/repo/src/Main.kt", parsed[0].absolutePath)

        assertEquals(ChangeType.ADDED, parsed[1].type)
        assertEquals(ChangeType.UNTRACKED, parsed[2].type)
        assertEquals("new.txt", parsed[3].path)
        assertEquals(ChangeType.RENAMED, parsed[3].type)
        assertEquals(ChangeType.CONFLICTING, parsed[4].type)
        assertEquals(ChangeType.DELETED, parsed[5].type)
    }

    @Test
    fun `parseAheadBehind parses left and right counts safely`() {
        assertEquals(3 to 2, RemoteSshGitClient.parseAheadBehind("3\t2\n"))
        assertEquals(0 to 0, RemoteSshGitClient.parseAheadBehind(""))
    }

    @Test
    fun `parseCommitLog decodes delimited records`() {
        val recordSep = "\u001E"
        val fieldSep = "\u001F"
        val raw =
            "abc123${fieldSep}Erick${fieldSep}1700000000${fieldSep}Initial commit${fieldSep}p1 p2${recordSep}" +
                "def456${fieldSep}Zed${fieldSep}1700000100${fieldSep}Fix SSH${fieldSep}${recordSep}"

        val commits = RemoteSshGitClient.parseCommitLog(raw)
        assertEquals(2, commits.size)
        assertEquals("abc123", commits[0].hash)
        assertEquals("Erick", commits[0].author)
        assertEquals(1700000000_000L, commits[0].date)
        assertEquals("Initial commit", commits[0].message)
        assertEquals(listOf("p1", "p2"), commits[0].parentHashes)
        assertTrue(commits[1].parentHashes.isEmpty())
    }

    @Test
    fun `splitUnifiedDiffHunks isolates separate patches per hunk`() {
        val diff =
            """
            diff --git a/app.kt b/app.kt
            index 111..222 100644
            --- a/app.kt
            +++ b/app.kt
            @@ -1,3 +1,4 @@
             val a = 1
            +val b = 2
             val c = 3
            @@ -10,2 +11,2 @@
            -val old = true
            +val old = false
            """
                .trimIndent()

        val hunks = RemoteSshGitClient.splitUnifiedDiffHunks(diff)
        assertEquals(2, hunks.size)
        assertEquals("@@ -1,3 +1,4 @@", hunks[0].header)
        assertTrue(hunks[0].patch.contains("+++ b/app.kt"))
        assertTrue(hunks[0].patch.contains("+val b = 2"))
        assertTrue(!hunks[0].patch.contains("-val old = true"))
        assertEquals("@@ -10,2 +11,2 @@", hunks[1].header)
        assertTrue(hunks[1].patch.contains("diff --git a/app.kt b/app.kt"))
        assertTrue(hunks[1].patch.contains("+val old = false"))
    }
}
