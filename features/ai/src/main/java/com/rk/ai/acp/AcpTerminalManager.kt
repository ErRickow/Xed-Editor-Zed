package com.rk.ai.acp

import com.rk.exec.ubuntuProcess
import com.rk.remote.SshSessionManager
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.InputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AcpTerminalManager(
    private val defaultCwd: String,
    private val runInUbuntu: Boolean,
    private val remoteHostId: String?,
) : Closeable {

    private class ManagedTerminal(
        val id: String,
        val process: Process,
        val outputLimitBytes: Int,
    ) {
        private val bufferLock = Any()
        private val buffer = ByteArrayOutputStream()
        var truncated: Boolean = false
            private set

        @Volatile
        var exitCode: Int? = null
            private set

        val exited = CompletableDeferred<Int>()

        private val threads = mutableListOf<Thread>()

        fun startCapture() {
            threads += startReader("acp-term-out-$id", process.inputStream)
            threads += startReader("acp-term-err-$id", process.errorStream)
            threads +=
                Thread {
                    val code = runCatching { process.waitFor() }.getOrDefault(-1)
                    exitCode = code
                    exited.complete(code)
                }
                    .apply {
                        isDaemon = true
                        name = "acp-term-wait-$id"
                        start()
                    }
        }

        private fun startReader(threadName: String, stream: InputStream): Thread {
            return Thread {
                val chunk = ByteArray(4096)
                runCatching {
                    stream.use { input ->
                        while (true) {
                            val read = input.read(chunk)
                            if (read <= 0) break
                            synchronized(bufferLock) {
                                val remaining = outputLimitBytes - buffer.size()
                                if (remaining > 0) {
                                    val toWrite = minOf(remaining, read)
                                    buffer.write(chunk, 0, toWrite)
                                    if (toWrite < read) {
                                        truncated = true
                                    }
                                } else {
                                    truncated = true
                                }
                            }
                        }
                    }
                }
            }
                .apply {
                    isDaemon = true
                    name = threadName
                    start()
                }
        }

        fun snapshot(): AcpTerminalOutputResult {
            val text: String
            val wasTruncated: Boolean
            synchronized(bufferLock) {
                text = String(buffer.toByteArray(), Charsets.UTF_8)
                wasTruncated = truncated
            }
            return AcpTerminalOutputResult(
                output = text,
                truncated = wasTruncated,
                exitCode = exitCode,
            )
        }

        fun kill() {
            runCatching { process.destroy() }
            if (runCatching { process.isAlive }.getOrDefault(false)) {
                runCatching { process.destroyForcibly() }
            }
        }

        fun close() {
            kill()
            threads.forEach { runCatching { it.interrupt() } }
        }
    }

    private val terminals = ConcurrentHashMap<String, ManagedTerminal>()

    suspend fun create(request: AcpTerminalCreateRequest): String {
        val cmd = request.command.trim()
        require(cmd.isNotEmpty()) { "Terminal command cannot be empty" }
        val fullCommand = listOf(cmd) + request.args
        val cwd = request.cwd?.takeIf { it.isNotBlank() } ?: defaultCwd
        val byteLimit = (request.outputByteLimit ?: DEFAULT_OUTPUT_BYTE_LIMIT).coerceAtLeast(1024)

        val process =
            when {
                remoteHostId != null -> {
                    SshSessionManager.openExecProcess(
                        hostId = remoteHostId,
                        command = fullCommand,
                        cwd = cwd,
                        env = request.env,
                    )
                }
                runInUbuntu -> {
                    ubuntuProcess(
                        workingDir = cwd,
                        command = fullCommand,
                        extraEnv = request.env,
                    )
                }
                else -> {
                    withContext(Dispatchers.IO) {
                        val builder = ProcessBuilder(fullCommand)
                        val workDir = File(cwd)
                        if (workDir.isDirectory) {
                            builder.directory(workDir)
                        }
                        builder.environment().putAll(request.env)
                        builder.redirectErrorStream(true)
                        builder.start()
                    }
                }
            }

        val id = "term-${UUID.randomUUID().toString().take(8)}"
        val managed = ManagedTerminal(id = id, process = process, outputLimitBytes = byteLimit)
        terminals[id] = managed
        managed.startCapture()
        return id
    }

    fun output(terminalId: String): AcpTerminalOutputResult {
        val managed = terminals[terminalId] ?: throw AcpException("Unknown terminalId: $terminalId")
        return managed.snapshot()
    }

    suspend fun waitForExit(terminalId: String): AcpTerminalWaitResult {
        val managed = terminals[terminalId] ?: throw AcpException("Unknown terminalId: $terminalId")
        val code = managed.exited.await()
        return AcpTerminalWaitResult(exitCode = code)
    }

    fun kill(terminalId: String) {
        val managed = terminals[terminalId] ?: throw AcpException("Unknown terminalId: $terminalId")
        managed.kill()
    }

    fun release(terminalId: String) {
        terminals.remove(terminalId)?.close()
    }

    override fun close() {
        val snapshot = terminals.values.toList()
        terminals.clear()
        snapshot.forEach { runCatching { it.close() } }
    }

    private companion object {
        const val DEFAULT_OUTPUT_BYTE_LIMIT = 256 * 1024
    }
}
