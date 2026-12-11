package com.rk.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SshRemoteUtilsTest {
    @Test
    fun `shellQuote safely escapes spaces, quotes, and special characters`() {
        assertEquals("''", SshShellUtils.shellQuote(""))
        assertEquals("'simple'", SshShellUtils.shellQuote("simple"))
        assertEquals("'hello world'", SshShellUtils.shellQuote("hello world"))
        assertEquals("'it'\\''s fine'", SshShellUtils.shellQuote("it's fine"))
        assertEquals("'a; rm -rf / && $(whoami)'", SshShellUtils.shellQuote("a; rm -rf / && $(whoami)"))
    }

    @Test
    fun `buildCommand quotes arguments, exports valid env, and sets cwd`() {
        val cmd =
            SshShellUtils.buildCommand(
                command = listOf("claude-code-acp", "--flag", "hello world"),
                cwd = "/home/user/my repo",
                env = mapOf("ANTHROPIC_API_KEY" to "sk-test'123", "BAD-KEY" to "ignored"),
                useExec = true,
            )
        assertEquals(
            "export ANTHROPIC_API_KEY='sk-test'\\''123' && cd '/home/user/my repo' && exec 'claude-code-acp' '--flag' 'hello world'",
            cmd,
        )
    }

    @Test
    fun `normalizeRemotePath cleans slashes and preserves root`() {
        assertEquals("/", SshShellUtils.normalizeRemotePath(""))
        assertEquals("/", SshShellUtils.normalizeRemotePath("///"))
        assertEquals("/var/log", SshShellUtils.normalizeRemotePath("var//log/"))
        assertEquals("/home/dev/project", SshShellUtils.normalizeRemotePath("/home/dev/project///"))
    }

    @Test
    fun `parseSshUri extracts hostId and remotePath`() {
        assertEquals("ssh-1234" to "/home/dev/app", SshShellUtils.parseSshUri("ssh://ssh-1234/home/dev/app"))
        assertEquals("prod" to "/", SshShellUtils.parseSshUri("ssh://prod"))
        assertEquals("prod" to "/", SshShellUtils.parseSshUri("ssh://prod/"))
        assertNull(SshShellUtils.parseSshUri("/local/path"))
        assertNull(SshShellUtils.parseSshUri("ssh://"))
    }
}
