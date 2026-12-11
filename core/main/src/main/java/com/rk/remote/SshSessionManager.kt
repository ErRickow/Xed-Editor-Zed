package com.rk.remote

import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.ChannelShell
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import com.jcraft.jsch.SftpException
import com.rk.utils.application
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Properties
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class SshPtyHandle(
    private val channel: ChannelShell,
    val inputStream: InputStream,
    val outputStream: OutputStream,
) {
    fun resize(columns: Int, rows: Int, widthPx: Int, heightPx: Int) {
        if (channel.isConnected) {
            runCatching { channel.setPtySize(columns, rows, widthPx, heightPx) }
        }
    }

    fun waitFor(): Int {
        while (!channel.isClosed) {
            try {
                Thread.sleep(50)
            } catch (_: InterruptedException) {
                break
            }
        }
        return channel.exitStatus
    }

    fun close() {
        runCatching { outputStream.close() }
        runCatching { inputStream.close() }
        runCatching { channel.disconnect() }
    }
}

private class SshExecProcess(
    private val channel: ChannelExec,
    private val stdout: InputStream,
    private val stdin: OutputStream,
    private val stderr: InputStream,
) : Process() {
    override fun getOutputStream(): OutputStream = stdin

    override fun getInputStream(): InputStream = stdout

    override fun getErrorStream(): InputStream = stderr

    override fun waitFor(): Int {
        while (!channel.isClosed) {
            Thread.sleep(25)
        }
        return channel.exitStatus
    }

    override fun waitFor(timeout: Long, unit: TimeUnit): Boolean {
        val deadline = System.nanoTime() + unit.toNanos(timeout)
        while (!channel.isClosed) {
            if (System.nanoTime() >= deadline) return false
            Thread.sleep(25)
        }
        return true
    }

    override fun exitValue(): Int {
        if (!channel.isClosed) {
            throw IllegalThreadStateException("Remote SSH process is still running")
        }
        return channel.exitStatus
    }

    override fun isAlive(): Boolean = !channel.isClosed && channel.isConnected

    override fun destroy() {
        runCatching { channel.sendSignal("TERM") }
        runCatching { channel.disconnect() }
    }

    override fun destroyForcibly(): Process {
        runCatching { channel.sendSignal("KILL") }
        runCatching { channel.disconnect() }
        return this
    }
}

object SshSessionManager {
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val ALIVE_INTERVAL_MS = 30_000

    private val sessionMutexes = ConcurrentHashMap<String, Mutex>()
    private val sftpMutexes = ConcurrentHashMap<String, Mutex>()
    private val sessions = ConcurrentHashMap<String, Session>()
    private val sftpChannels = ConcurrentHashMap<String, ChannelSftp>()
    private val homeDirCache = ConcurrentHashMap<String, String>()

    private fun sessionMutexFor(hostId: String): Mutex = sessionMutexes.computeIfAbsent(hostId) { Mutex() }

    private fun sftpMutexFor(hostId: String): Mutex = sftpMutexes.computeIfAbsent(hostId) { Mutex() }

    private fun createConfiguredSession(config: SshHostConfig): Session {
        val jsch = JSch()
        val filesDir = application?.filesDir
        if (filesDir != null) {
            val knownHosts = File(filesDir, "ssh_known_hosts")
            runCatching {
                if (!knownHosts.exists()) knownHosts.createNewFile()
                jsch.setKnownHosts(knownHosts.absolutePath)
            }
        }

        if (config.authType == SshAuthType.PRIVATE_KEY) {
            val passphraseBytes =
                if (config.passphrase.isEmpty()) null else config.passphrase.toByteArray(Charsets.UTF_8)
            when {
                config.privateKeyPem.isNotBlank() -> {
                    jsch.addIdentity(
                        "key-${config.id}",
                        config.privateKeyPem.toByteArray(Charsets.UTF_8),
                        null,
                        passphraseBytes,
                    )
                }
                config.privateKeyPath.isNotBlank() -> {
                    if (config.passphrase.isEmpty()) {
                        jsch.addIdentity(config.privateKeyPath)
                    } else {
                        jsch.addIdentity(config.privateKeyPath, config.passphrase)
                    }
                }
                else -> throw IOException("Private key path or PEM content is required for SSH key authentication.")
            }
        }

        return jsch.getSession(config.username, config.host, config.port).apply {
            if (config.authType == SshAuthType.PASSWORD) {
                setPassword(config.password)
            }
            val props = Properties()
            props["StrictHostKeyChecking"] = if (config.strictHostKeyChecking) "yes" else "no"
            props["PreferredAuthentications"] =
                if (config.authType == SshAuthType.PRIVATE_KEY) {
                    "publickey,keyboard-interactive,password"
                } else {
                    "password,keyboard-interactive,publickey"
                }
            setConfig(props)
            serverAliveInterval = ALIVE_INTERVAL_MS
            serverAliveCountMax = 3
            connect(CONNECT_TIMEOUT_MS)
        }
    }

    suspend fun getOrCreateSession(hostId: String): Session {
        val config = SshRegistry.find(hostId) ?: throw IOException("SSH host configuration '$hostId' not found.")
        return sessionMutexFor(hostId).withLock {
            val existing = sessions[hostId]
            if (existing != null && existing.isConnected) {
                return@withLock existing
            }
            sftpChannels.remove(hostId)?.let { runCatching { it.disconnect() } }
            existing?.let { runCatching { it.disconnect() } }

            withContext(Dispatchers.IO) {
                val connected = createConfiguredSession(config)
                sessions[hostId] = connected
                connected
            }
        }
    }

    suspend fun testConnection(config: SshHostConfig): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                var session: Session? = null
                try {
                    session = createConfiguredSession(config)
                    val channel = session.openChannel("exec") as ChannelExec
                    channel.setCommand("uname -sm && pwd")
                    channel.setInputStream(null)
                    val stdout = channel.inputStream
                    val stderr = channel.errStream
                    channel.connect(CONNECT_TIMEOUT_MS)

                    val outText = stdout.bufferedReader().readText().trim()
                    val errText = stderr.bufferedReader().readText().trim()
                    while (!channel.isClosed) {
                        Thread.sleep(20)
                    }
                    val exitCode = channel.exitStatus
                    channel.disconnect()
                    if (exitCode != 0) {
                        throw IOException(errText.ifBlank { "SSH test exited with code $exitCode" })
                    }
                    val lines = outText.lines().filter { it.isNotBlank() }
                    val sys = lines.getOrNull(0) ?: "Connected"
                    val pwd = lines.getOrNull(1) ?: ""
                    if (pwd.isNotEmpty()) "$sys — $pwd" else sys
                } finally {
                    runCatching { session?.disconnect() }
                }
            }
        }

    suspend fun <T> withSftp(hostId: String, block: (ChannelSftp) -> T): T {
        return sftpMutexFor(hostId).withLock {
            withContext(Dispatchers.IO) {
                var attempt = 0
                var lastError: Throwable? = null
                while (attempt < 2) {
                    attempt++
                    val session = getOrCreateSession(hostId)
                    val channel =
                        sftpChannels[hostId]?.takeIf { it.isConnected && !it.isClosed }
                            ?: (session.openChannel("sftp") as ChannelSftp).apply {
                                connect(CONNECT_TIMEOUT_MS)
                                sftpChannels[hostId] = this
                            }
                    try {
                        return@withContext block(channel)
                    } catch (e: SftpException) {
                        if (channel.isClosed || !channel.isConnected) {
                            sftpChannels.remove(hostId)
                            lastError = e
                        } else {
                            throw e
                        }
                    } catch (e: Exception) {
                        if (attempt == 1 && (!channel.isConnected || channel.isClosed || !session.isConnected)) {
                            sftpChannels.remove(hostId)
                            disconnect(hostId)
                            lastError = e
                        } else {
                            throw e
                        }
                    }
                }
                throw lastError ?: IOException("SFTP channel unavailable for $hostId")
            }
        }
    }

    suspend fun resolveHomeDir(hostId: String): String {
        homeDirCache[hostId]?.let {
            return it
        }
        val home = runCatching {
            withSftp(hostId) { sftp -> SshShellUtils.normalizeRemotePath(sftp.home) }
        }
            .getOrElse {
                val res = exec(hostId, "printf '%s' \"\$HOME\"")
                SshShellUtils.normalizeRemotePath(res.stdout.ifBlank { "/" })
            }
        homeDirCache[hostId] = home
        return home
    }

    suspend fun resolveRemotePath(hostId: String, rawPath: String): String {
        val trimmed = rawPath.trim()
        if (trimmed.isEmpty() || trimmed == "~") {
            return resolveHomeDir(hostId)
        }
        if (trimmed.startsWith("~/")) {
            val home = resolveHomeDir(hostId).trimEnd('/')
            return SshShellUtils.normalizeRemotePath("$home/${trimmed.removePrefix("~/")}")
        }
        return SshShellUtils.normalizeRemotePath(trimmed)
    }

    suspend fun exec(
        hostId: String,
        rawShellCommand: String,
        cwd: String? = null,
        env: Map<String, String> = emptyMap(),
        stdinText: String? = null,
    ): SshExecResult =
        withContext(Dispatchers.IO) {
            val config = SshRegistry.find(hostId)
            val mergedEnv = (config?.extraEnv ?: emptyMap()) + env
            val session = getOrCreateSession(hostId)
            val channel = session.openChannel("exec") as ChannelExec
            val wrappedCmd = SshShellUtils.buildWrappedShellCommand(rawShellCommand, cwd, mergedEnv)
            channel.setCommand(wrappedCmd)

            val stdoutStream = channel.inputStream
            val stderrStream = channel.errStream
            val stdinStream =
                if (stdinText != null) {
                    channel.outputStream
                } else {
                    channel.setInputStream(null)
                    null
                }

            channel.connect(CONNECT_TIMEOUT_MS)

            if (stdinStream != null && stdinText != null) {
                stdinStream.write(stdinText.toByteArray(Charsets.UTF_8))
                stdinStream.flush()
                stdinStream.close()
            }

            val stdoutBuffer = ByteArrayOutputStream()
            val stderrBuffer = ByteArrayOutputStream()

            val stderrThread = Thread {
                runCatching { stderrStream.copyTo(stderrBuffer) }
            }
                .apply {
                    isDaemon = true
                    start()
                }

            runCatching { stdoutStream.copyTo(stdoutBuffer) }
            stderrThread.join(5_000)

            while (!channel.isClosed) {
                Thread.sleep(10)
            }
            val exitCode = channel.exitStatus
            runCatching { channel.disconnect() }

            SshExecResult(
                stdout = stdoutBuffer.toString(Charsets.UTF_8.name()),
                stderr = stderrBuffer.toString(Charsets.UTF_8.name()),
                exitCode = exitCode,
            )
        }

    suspend fun openExecProcess(
        hostId: String,
        command: List<String>,
        cwd: String? = null,
        env: Map<String, String> = emptyMap(),
    ): Process =
        withContext(Dispatchers.IO) {
            val config = SshRegistry.find(hostId)
            val mergedEnv = (config?.extraEnv ?: emptyMap()) + env
            val session = getOrCreateSession(hostId)
            val channel = session.openChannel("exec") as ChannelExec
            channel.setCommand(SshShellUtils.buildCommand(command, cwd = cwd, env = mergedEnv, useExec = true))

            val stdout = channel.inputStream
            val stdin = channel.outputStream
            val stderr = channel.errStream
            channel.connect(CONNECT_TIMEOUT_MS)

            SshExecProcess(channel = channel, stdout = stdout, stdin = stdin, stderr = stderr)
        }

    suspend fun openPtyChannel(
        hostId: String,
        cwd: String?,
        columns: Int,
        rows: Int,
        widthPx: Int,
        heightPx: Int,
    ): SshPtyHandle =
        withContext(Dispatchers.IO) {
            val session = getOrCreateSession(hostId)
            val channel = session.openChannel("shell") as ChannelShell
            channel.setPty(true)
            channel.setPtyType("xterm-256color")
            channel.setPtySize(columns, rows, widthPx, heightPx)

            val inputStream = channel.inputStream
            val outputStream = channel.outputStream
            channel.connect(CONNECT_TIMEOUT_MS)

            val trimmedCwd = cwd?.trim().orEmpty()
            if (trimmedCwd.isNotEmpty() && trimmedCwd != "~") {
                val cdCmd = "cd ${SshShellUtils.shellQuote(trimmedCwd)} && clear\n"
                outputStream.write(cdCmd.toByteArray(Charsets.UTF_8))
                outputStream.flush()
            }

            SshPtyHandle(channel = channel, inputStream = inputStream, outputStream = outputStream)
        }

    fun disconnect(hostId: String) {
        homeDirCache.remove(hostId)
        sftpChannels.remove(hostId)?.let { runCatching { it.disconnect() } }
        sessions.remove(hostId)?.let { runCatching { it.disconnect() } }
    }

    fun disconnectAll() {
        homeDirCache.clear()
        sftpChannels.values.toList().forEach { runCatching { it.disconnect() } }
        sftpChannels.clear()
        sessions.values.toList().forEach { runCatching { it.disconnect() } }
        sessions.clear()
    }
}
