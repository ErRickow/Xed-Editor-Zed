package com.rk.ai.acp

import com.rk.ai.acp.AcpProtocol.int
import com.rk.ai.acp.AcpProtocol.str
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.Closeable
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class AcpException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

interface AcpTransport : Closeable {
    suspend fun sendLine(line: String)

    suspend fun readLine(): String?

    fun stderrSummary(): String = ""
}

class ProcessAcpTransport(private val process: Process) : AcpTransport {
    private val writerLock = Any()
    private val writer = BufferedWriter(OutputStreamWriter(process.outputStream, Charsets.UTF_8))
    private val reader = BufferedReader(InputStreamReader(process.inputStream, Charsets.UTF_8))
    private val stderrLines = ArrayDeque<String>(MAX_STDERR_LINES)
    private val stderrThread = Thread {
        runCatching {
            BufferedReader(InputStreamReader(process.errorStream, Charsets.UTF_8)).use { err ->
                while (true) {
                    val line = err.readLine() ?: break
                    synchronized(stderrLines) {
                        if (stderrLines.size >= MAX_STDERR_LINES) {
                            stderrLines.removeFirst()
                        }
                        stderrLines.addLast(line)
                    }
                }
            }
        }
    }
        .apply {
            isDaemon = true
            name = "acp-stderr"
            start()
        }

    override suspend fun sendLine(line: String) {
        withContext(Dispatchers.IO) {
            synchronized(writerLock) {
                writer.write(line)
                writer.newLine()
                writer.flush()
            }
        }
    }

    override suspend fun readLine(): String? =
        withContext(Dispatchers.IO) { runCatching { reader.readLine() }.getOrNull() }

    override fun stderrSummary(): String = synchronized(stderrLines) { stderrLines.joinToString("\n").trim() }

    override fun close() {
        runCatching { writer.close() }
        runCatching { reader.close() }
        runCatching { process.destroyForcibly() }
        runCatching { stderrThread.interrupt() }
    }

    private companion object {
        const val MAX_STDERR_LINES = 30
    }
}

interface AcpClientHandler {
    suspend fun onSessionUpdate(update: AcpSessionUpdate)

    suspend fun onRequestPermission(request: AcpPermissionRequest): String?

    suspend fun onReadTextFile(path: String, line: Int?, limit: Int?): String

    suspend fun onWriteTextFile(path: String, content: String)

    suspend fun onTerminalCreate(request: AcpTerminalCreateRequest): String {
        throw AcpException("Terminal capability not available")
    }

    suspend fun onTerminalOutput(terminalId: String): AcpTerminalOutputResult {
        throw AcpException("Terminal capability not available")
    }

    suspend fun onTerminalWaitForExit(terminalId: String): AcpTerminalWaitResult {
        throw AcpException("Terminal capability not available")
    }

    suspend fun onTerminalKill(terminalId: String) {
        throw AcpException("Terminal capability not available")
    }

    suspend fun onTerminalRelease(terminalId: String) {
        throw AcpException("Terminal capability not available")
    }
}

class AcpClient(
    private val transport: AcpTransport,
    private val handler: AcpClientHandler,
    parentScope: CoroutineScope,
) : Closeable {
    private val scope = CoroutineScope(SupervisorJob(parentScope.coroutineContext[Job]) + Dispatchers.IO)
    private val nextId = AtomicLong(1L)
    private val pendingResponses = ConcurrentHashMap<String, CompletableDeferred<JsonElement>>()

    @Volatile
    var isConnected: Boolean = true
        private set

    private val readerJob: Job = scope.launch {
        var closeCause: Throwable? = null
        try {
            while (true) {
                val line = transport.readLine() ?: break
                val trimmed = line.trim()
                if (!trimmed.startsWith("{")) continue

                val obj =
                    runCatching { AcpProtocol.json.parseToJsonElement(trimmed) as? JsonObject }.getOrNull() ?: continue

                val method = obj.str("method")
                val idElement = obj["id"]?.takeUnless { it is JsonNull }

                when {
                    method != null && idElement != null -> handleIncomingRequest(idElement, method, obj)
                    method != null -> handleIncomingNotification(method, obj)
                    idElement != null -> handleIncomingResponse(idElement, obj)
                }
            }
        } catch (e: CancellationException) {
            closeCause = e
            throw e
        } catch (e: Exception) {
            closeCause = e
        } finally {
            isConnected = false
            val stderr = transport.stderrSummary()
            val detail =
                when {
                    closeCause?.message != null -> closeCause.message!!
                    stderr.isNotBlank() -> stderr
                    else -> "ACP agent disconnected"
                }
            val failure = AcpException(detail, closeCause)
            pendingResponses.entries.toList().forEach { (key, deferred) ->
                if (pendingResponses.remove(key, deferred)) {
                    deferred.completeExceptionally(failure)
                }
            }
        }
    }

    suspend fun initialize(): AcpInitializeResult {
        val result = sendRequest("initialize", AcpProtocol.initializeParams())
        return AcpProtocol.parseInitializeResult(result)
    }

    suspend fun newSessionInfo(cwd: String): AcpSessionInfo {
        val result = sendRequest("session/new", AcpProtocol.newSessionParams(cwd))
        return AcpProtocol.parseSessionInfo(result)
            ?: throw AcpException("ACP initialize/session response missing sessionId")
    }

    suspend fun newSession(cwd: String): String = newSessionInfo(cwd).sessionId

    suspend fun loadSession(sessionId: String, cwd: String): AcpSessionInfo {
        val result = sendRequest("session/load", AcpProtocol.loadSessionParams(sessionId, cwd))
        return AcpProtocol.parseSessionInfo(result, fallbackSessionId = sessionId)
            ?: AcpSessionInfo(sessionId = sessionId)
    }

    suspend fun setMode(sessionId: String, modeId: String) {
        sendRequest("session/set_mode", AcpProtocol.setSessionModeParams(sessionId, modeId))
    }

    suspend fun setModel(sessionId: String, modelId: String) {
        sendRequest("session/set_model", AcpProtocol.setSessionModelParams(sessionId, modelId))
    }

    suspend fun prompt(sessionId: String, text: String): AcpPromptResult {
        val result = sendRequest("session/prompt", AcpProtocol.promptParams(sessionId, text))
        return AcpProtocol.parsePromptResult(result)
    }

    suspend fun cancel(sessionId: String) {
        if (!isConnected) return
        val payload = AcpProtocol.buildNotification("session/cancel", AcpProtocol.cancelParams(sessionId))
        runCatching { transport.sendLine(payload) }
    }

    private suspend fun sendRequest(method: String, params: JsonObject): JsonElement {
        if (!isConnected) {
            throw AcpException(transport.stderrSummary().ifBlank { "ACP connection is closed" })
        }
        val id = nextId.getAndIncrement()
        val key = id.toString()
        val deferred = CompletableDeferred<JsonElement>()
        pendingResponses[key] = deferred

        try {
            transport.sendLine(AcpProtocol.buildRequest(id, method, params))
            return deferred.await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw (e as? AcpException ?: AcpException("ACP '$method' failed: ${e.message}", e))
        } finally {
            pendingResponses.remove(key, deferred)
        }
    }

    private fun handleIncomingNotification(method: String, message: JsonObject) {
        if (method != "session/update") return
        val params = message["params"] as? JsonObject ?: return
        val update = AcpProtocol.parseSessionUpdate(params) ?: return
        scope.launch { runCatching { handler.onSessionUpdate(update) } }
    }

    private fun handleIncomingRequest(id: JsonElement, method: String, message: JsonObject) {
        val params = (message["params"] as? JsonObject) ?: JsonObject(emptyMap())
        scope.launch {
            val payload =
                try {
                    when (method) {
                        "session/request_permission" -> {
                            val request = AcpProtocol.parsePermissionRequest(params)
                            val optionId = handler.onRequestPermission(request)
                            AcpProtocol.buildResultResponse(id, AcpProtocol.buildPermissionOutcome(optionId))
                        }

                        "fs/read_text_file" -> {
                            val path = params.str("path") ?: throw AcpException("Missing path in fs/read_text_file")
                            val content = handler.onReadTextFile(path, params.int("line"), params.int("limit"))
                            AcpProtocol.buildResultResponse(
                                id,
                                buildJsonObject { put("content", content) },
                            )
                        }

                        "fs/write_text_file" -> {
                            val path = params.str("path") ?: throw AcpException("Missing path in fs/write_text_file")
                            val content = params.str("content") ?: ""
                            handler.onWriteTextFile(path, content)
                            AcpProtocol.buildResultResponse(id, JsonObject(emptyMap()))
                        }

                        "terminal/create" -> {
                            val req = AcpProtocol.parseTerminalCreateRequest(params)
                            val terminalId = handler.onTerminalCreate(req)
                            AcpProtocol.buildResultResponse(
                                id,
                                buildJsonObject { put("terminalId", terminalId) },
                            )
                        }

                        "terminal/output" -> {
                            val terminalId =
                                params.str("terminalId") ?: throw AcpException("Missing terminalId in terminal/output")
                            val result = handler.onTerminalOutput(terminalId)
                            AcpProtocol.buildResultResponse(id, AcpProtocol.buildTerminalOutputResult(result))
                        }

                        "terminal/wait_for_exit" -> {
                            val terminalId =
                                params.str("terminalId")
                                    ?: throw AcpException("Missing terminalId in terminal/wait_for_exit")
                            val result = handler.onTerminalWaitForExit(terminalId)
                            AcpProtocol.buildResultResponse(id, AcpProtocol.buildTerminalWaitResult(result))
                        }

                        "terminal/kill" -> {
                            val terminalId =
                                params.str("terminalId") ?: throw AcpException("Missing terminalId in terminal/kill")
                            handler.onTerminalKill(terminalId)
                            AcpProtocol.buildResultResponse(id, JsonObject(emptyMap()))
                        }

                        "terminal/release" -> {
                            val terminalId =
                                params.str("terminalId") ?: throw AcpException("Missing terminalId in terminal/release")
                            handler.onTerminalRelease(terminalId)
                            AcpProtocol.buildResultResponse(id, JsonObject(emptyMap()))
                        }

                        else -> AcpProtocol.buildErrorResponse(id, -32601, "Method not found: $method")
                    }
                } catch (e: CancellationException) {
                    AcpProtocol.buildErrorResponse(id, -32000, "Request cancelled")
                } catch (e: Exception) {
                    AcpProtocol.buildErrorResponse(id, -32000, e.message ?: "Request failed")
                }

            runCatching { transport.sendLine(payload) }
        }
    }

    private fun handleIncomingResponse(id: JsonElement, message: JsonObject) {
        val key = (id as? JsonPrimitive)?.content ?: id.toString()
        val deferred = pendingResponses.remove(key) ?: return
        val error = message["error"] as? JsonObject
        if (error != null) {
            val code = error.int("code")
            val msg = error.str("message") ?: "ACP request failed"
            val fullMsg = if (code != null) "ACP error ($code): $msg" else msg
            deferred.completeExceptionally(AcpException(fullMsg))
        } else {
            deferred.complete(message["result"] ?: JsonObject(emptyMap()))
        }
    }

    override fun close() {
        isConnected = false
        readerJob.cancel()
        runCatching { transport.close() }
        scope.cancel()
    }
}
