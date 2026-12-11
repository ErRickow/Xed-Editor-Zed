package com.rk.ai.acp

import com.rk.ai.acp.AcpProtocol.int
import com.rk.ai.acp.AcpProtocol.str
import java.util.concurrent.LinkedBlockingQueue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AcpClientTest {
    private class FakeAcpTransport(private val onClientMessage: suspend (FakeAcpTransport, JsonObject) -> Unit) :
        AcpTransport {
        private val incoming = LinkedBlockingQueue<String>()
        val sentMessages = mutableListOf<JsonObject>()
        private val eofSentinel = "__EOF__"

        fun pushServerLine(line: String) {
            incoming.put(line)
        }

        override suspend fun sendLine(line: String) {
            val parsed = AcpProtocol.json.parseToJsonElement(line).jsonObject
            sentMessages.add(parsed)
            onClientMessage(this, parsed)
        }

        override suspend fun readLine(): String? {
            val next = incoming.take()
            return if (next == eofSentinel) null else next
        }

        override fun close() {
            incoming.offer(eofSentinel)
        }
    }

    @Test
    fun `initialize, newSession, streaming updates, fs requests, and permission handshake follow ACP v1`() =
        runBlocking {
            val updates = mutableListOf<AcpSessionUpdate>()
            var lastWrittenPath: String? = null
            var lastWrittenContent: String? = null
            var permissionTitle: String? = null

            lateinit var transport: FakeAcpTransport
            transport = FakeAcpTransport { t, msg ->
                val id = msg["id"]
                when (msg.str("method")) {
                    "initialize" -> {
                        t.pushServerLine(
                            AcpProtocol.buildResultResponse(
                                id!!,
                                buildJsonObject {
                                    put("protocolVersion", 1)
                                    putJsonObject("agentInfo") {
                                        put("name", "mock-acp")
                                        put("title", "Mock ACP Agent")
                                        put("version", "1.0.0")
                                    }
                                },
                            )
                        )
                    }

                    "session/new" -> {
                        t.pushServerLine(
                            AcpProtocol.buildResultResponse(
                                id!!,
                                buildJsonObject { put("sessionId", "sess-123") },
                            )
                        )
                    }

                    "session/prompt" -> {
                        t.pushServerLine(
                            AcpProtocol.buildNotification(
                                "session/update",
                                buildJsonObject {
                                    put("sessionId", "sess-123")
                                    putJsonObject("update") {
                                        put("sessionUpdate", "agent_thought_chunk")
                                        putJsonObject("content") {
                                            put("type", "text")
                                            put("text", "Checking workspace...")
                                        }
                                    }
                                },
                            )
                        )
                        t.pushServerLine(
                            AcpProtocol.buildRequest(
                                101,
                                "fs/read_text_file",
                                buildJsonObject {
                                    put("sessionId", "sess-123")
                                    put("path", "hello.txt")
                                    put("line", 2)
                                    put("limit", 1)
                                },
                            )
                        )
                    }

                    else -> {
                        if (msg["result"] != null && (msg["id"] as? JsonPrimitive)?.content == "101") {
                            val readContent = (msg["result"] as JsonObject).str("content")
                            assertEquals("line-two", readContent)
                            t.pushServerLine(
                                AcpProtocol.buildRequest(
                                    102,
                                    "session/request_permission",
                                    buildJsonObject {
                                        put("sessionId", "sess-123")
                                        putJsonObject("toolCall") {
                                            put("toolCallId", "tc-1")
                                            put("title", "Write hello.txt")
                                            put("kind", "edit")
                                        }
                                        put(
                                            "options",
                                            buildJsonArray {
                                                add(
                                                    buildJsonObject {
                                                        put("optionId", "allow-once")
                                                        put("name", "Allow")
                                                        put("kind", "allow_once")
                                                    }
                                                )
                                                add(
                                                    buildJsonObject {
                                                        put("optionId", "reject-once")
                                                        put("name", "Deny")
                                                        put("kind", "reject_once")
                                                    }
                                                )
                                            },
                                        )
                                    },
                                )
                            )
                        } else if (msg["result"] != null && (msg["id"] as? JsonPrimitive)?.content == "102") {
                            t.pushServerLine(
                                AcpProtocol.buildRequest(
                                    103,
                                    "fs/write_text_file",
                                    buildJsonObject {
                                        put("sessionId", "sess-123")
                                        put("path", "hello.txt")
                                        put("content", "updated!")
                                    },
                                )
                            )
                        } else if (msg["result"] != null && (msg["id"] as? JsonPrimitive)?.content == "103") {
                            t.pushServerLine(
                                AcpProtocol.buildNotification(
                                    "session/update",
                                    buildJsonObject {
                                        put("sessionId", "sess-123")
                                        putJsonObject("update") {
                                            put("sessionUpdate", "tool_call")
                                            put("toolCallId", "tc-1")
                                            put("title", "Write hello.txt")
                                            put("status", "completed")
                                            put(
                                                "content",
                                                JsonArray(
                                                    listOf(
                                                        buildJsonObject {
                                                            put("type", "diff")
                                                            put("path", "hello.txt")
                                                            put("oldText", "old")
                                                            put("newText", "updated!")
                                                        }
                                                    )
                                                ),
                                            )
                                        }
                                    },
                                )
                            )
                            t.pushServerLine(
                                AcpProtocol.buildNotification(
                                    "session/update",
                                    buildJsonObject {
                                        put("sessionId", "sess-123")
                                        putJsonObject("update") {
                                            put("sessionUpdate", "plan")
                                            put(
                                                "entries",
                                                buildJsonArray {
                                                    add(
                                                        buildJsonObject {
                                                            put("content", "Update hello.txt")
                                                            put("status", "completed")
                                                        }
                                                    )
                                                },
                                            )
                                        }
                                    },
                                )
                            )
                            t.pushServerLine(
                                AcpProtocol.buildNotification(
                                    "session/update",
                                    buildJsonObject {
                                        put("sessionId", "sess-123")
                                        putJsonObject("update") {
                                            put("sessionUpdate", "agent_message_chunk")
                                            putJsonObject("content") {
                                                put("type", "text")
                                                put("text", "Done!")
                                            }
                                        }
                                    },
                                )
                            )
                            val promptId = t.sentMessages.first { it.str("method") == "session/prompt" }["id"]!!
                            t.pushServerLine(
                                AcpProtocol.buildResultResponse(
                                    promptId,
                                    buildJsonObject { put("stopReason", "end_turn") },
                                )
                            )
                        }
                    }
                }
            }

            val updatesDone = CompletableDeferred<Unit>()
            val handler =
                object : AcpClientHandler {
                    override suspend fun onSessionUpdate(update: AcpSessionUpdate) {
                        synchronized(updates) {
                            updates.add(update)
                            if (update is AcpSessionUpdate.AgentMessageChunk) {
                                updatesDone.complete(Unit)
                            }
                        }
                    }

                    override suspend fun onRequestPermission(request: AcpPermissionRequest): String {
                        permissionTitle = request.title
                        return request.options.first { it.kind == "allow_once" }.optionId
                    }

                    override suspend fun onReadTextFile(path: String, line: Int?, limit: Int?): String {
                        assertEquals("hello.txt", path)
                        return AcpProtocol.sliceLines("line-one\nline-two\nline-three", line, limit)
                    }

                    override suspend fun onWriteTextFile(path: String, content: String) {
                        lastWrittenPath = path
                        lastWrittenContent = content
                    }
                }

            AcpClient(transport, handler, this).use { client ->
                val init = client.initialize()
                assertEquals(1, init.protocolVersion)
                assertEquals("Mock ACP Agent", init.agentName)

                val sessionId = client.newSession("/workspace")
                assertEquals("sess-123", sessionId)

                val promptResult = client.prompt(sessionId, "Update hello.txt")
                assertEquals("end_turn", promptResult.stopReason)
                updatesDone.await()
            }

            assertEquals("Write hello.txt", permissionTitle)
            assertEquals("hello.txt", lastWrittenPath)
            assertEquals("updated!", lastWrittenContent)
            assertTrue(updates.any { it is AcpSessionUpdate.AgentThoughtChunk && it.text == "Checking workspace..." })
            assertTrue(updates.any { it is AcpSessionUpdate.ToolCall && it.diff?.contains("+++ b/hello.txt") == true })
            assertTrue(
                updates.any { it is AcpSessionUpdate.PlanUpdate && it.entries.single().content == "Update hello.txt" }
            )
            assertTrue(updates.any { it is AcpSessionUpdate.AgentMessageChunk && it.text == "Done!" })
        }

    @Test
    fun `unknown JSON-RPC request returns -32601 error`() = runBlocking {
        val errorResponse = CompletableDeferred<JsonObject>()
        lateinit var transport: FakeAcpTransport
        transport = FakeAcpTransport { t, msg ->
            if (msg["error"] != null) {
                errorResponse.complete(msg)
            } else if (msg.str("method") == "initialize") {
                t.pushServerLine(AcpProtocol.buildRequest(99, "unknown/method", buildJsonObject { put("foo", "bar") }))
                t.pushServerLine(
                    AcpProtocol.buildResultResponse(msg["id"]!!, buildJsonObject { put("protocolVersion", 1) })
                )
            }
        }

        val handler =
            object : AcpClientHandler {
                override suspend fun onSessionUpdate(update: AcpSessionUpdate) = Unit

                override suspend fun onRequestPermission(request: AcpPermissionRequest): String? = null

                override suspend fun onReadTextFile(path: String, line: Int?, limit: Int?): String = ""

                override suspend fun onWriteTextFile(path: String, content: String) = Unit
            }

        AcpClient(transport, handler, this).use { client ->
            val init = client.initialize()
            assertEquals(1, init.protocolVersion)
            val initMsg = transport.sentMessages.first { it.str("method") == "initialize" }
            val caps = initMsg["params"]!!.jsonObject["clientCapabilities"]!!.jsonObject
            assertEquals(true, (caps["terminal"] as JsonPrimitive).content.toBoolean())
            val errObj = errorResponse.await()["error"]!!.jsonObject
            assertEquals(-32601, errObj.int("code"))
            assertNull(errObj["data"])
        }
    }

    @Test
    fun `handles terminal lifecycle requests, session modes and models, session load, and slash commands`() =
        runBlocking {
            val updates = mutableListOf<AcpSessionUpdate>()
            var lastCreatedCmd: String? = null
            var killedId: String? = null
            var releasedId: String? = null
            var lastModeSet: String? = null
            var lastModelSet: String? = null
            val terminalFlowDone = CompletableDeferred<Unit>()

            lateinit var transport: FakeAcpTransport
            transport = FakeAcpTransport { t, msg ->
                val id = msg["id"]
                val method = msg.str("method")
                when (method) {
                    "initialize" -> {
                        t.pushServerLine(
                            AcpProtocol.buildResultResponse(
                                id!!,
                                buildJsonObject { put("protocolVersion", 1) },
                            )
                        )
                    }

                    "session/load" -> {
                        t.pushServerLine(
                            AcpProtocol.buildResultResponse(
                                id!!,
                                buildJsonObject {
                                    put("sessionId", "sess-loaded")
                                    putJsonObject("modes") {
                                        put("currentModeId", "ask")
                                        put(
                                            "availableModes",
                                            buildJsonArray {
                                                add(
                                                    buildJsonObject {
                                                        put("id", "ask")
                                                        put("name", "Ask")
                                                    }
                                                )
                                                add(
                                                    buildJsonObject {
                                                        put("id", "code")
                                                        put("name", "Code")
                                                    }
                                                )
                                            },
                                        )
                                    }
                                    putJsonObject("models") {
                                        put("currentModelId", "sonnet")
                                        put(
                                            "availableModels",
                                            buildJsonArray {
                                                add(
                                                    buildJsonObject {
                                                        put("modelId", "sonnet")
                                                        put("name", "Claude Sonnet")
                                                    }
                                                )
                                            },
                                        )
                                    }
                                },
                            )
                        )
                    }

                    "session/set_mode" -> {
                        lastModeSet = msg["params"]!!.jsonObject.str("modeId")
                        t.pushServerLine(AcpProtocol.buildResultResponse(id!!, JsonObject(emptyMap())))
                    }

                    "session/set_model" -> {
                        lastModelSet = msg["params"]!!.jsonObject.str("modelId")
                        t.pushServerLine(AcpProtocol.buildResultResponse(id!!, JsonObject(emptyMap())))
                    }

                    "session/prompt" -> {
                        t.pushServerLine(
                            AcpProtocol.buildNotification(
                                "session/update",
                                buildJsonObject {
                                    put("sessionId", "sess-loaded")
                                    putJsonObject("update") {
                                        put("sessionUpdate", "available_commands_update")
                                        put(
                                            "availableCommands",
                                            buildJsonArray {
                                                add(
                                                    buildJsonObject {
                                                        put("name", "review")
                                                        put("description", "Review changes")
                                                    }
                                                )
                                            },
                                        )
                                    }
                                },
                            )
                        )
                        t.pushServerLine(
                            AcpProtocol.buildNotification(
                                "session/update",
                                buildJsonObject {
                                    put("sessionId", "sess-loaded")
                                    putJsonObject("update") {
                                        put("sessionUpdate", "current_mode_update")
                                        put("currentModeId", "code")
                                    }
                                },
                            )
                        )
                        t.pushServerLine(
                            AcpProtocol.buildRequest(
                                201,
                                "terminal/create",
                                buildJsonObject {
                                    put("sessionId", "sess-loaded")
                                    put("command", "pytest")
                                    put("args", buildJsonArray { add(JsonPrimitive("-q")) })
                                },
                            )
                        )
                    }

                    else -> {
                        val replyId = (msg["id"] as? JsonPrimitive)?.content
                        when (replyId) {
                            "201" -> {
                                val termId = msg["result"]!!.jsonObject.str("terminalId")!!
                                assertEquals("term-1", termId)
                                t.pushServerLine(
                                    AcpProtocol.buildRequest(
                                        202,
                                        "terminal/output",
                                        buildJsonObject { put("terminalId", termId) },
                                    )
                                )
                            }
                            "202" -> {
                                assertEquals("all passed", msg["result"]!!.jsonObject.str("output"))
                                t.pushServerLine(
                                    AcpProtocol.buildRequest(
                                        203,
                                        "terminal/wait_for_exit",
                                        buildJsonObject { put("terminalId", "term-1") },
                                    )
                                )
                            }
                            "203" -> {
                                assertEquals(0, msg["result"]!!.jsonObject.int("exitCode"))
                                t.pushServerLine(
                                    AcpProtocol.buildRequest(
                                        204,
                                        "terminal/kill",
                                        buildJsonObject { put("terminalId", "term-1") },
                                    )
                                )
                            }
                            "204" -> {
                                t.pushServerLine(
                                    AcpProtocol.buildRequest(
                                        205,
                                        "terminal/release",
                                        buildJsonObject { put("terminalId", "term-1") },
                                    )
                                )
                            }
                            "205" -> {
                                terminalFlowDone.complete(Unit)
                                val promptId = t.sentMessages.first { it.str("method") == "session/prompt" }["id"]!!
                                t.pushServerLine(
                                    AcpProtocol.buildResultResponse(
                                        promptId,
                                        buildJsonObject { put("stopReason", "end_turn") },
                                    )
                                )
                            }
                        }
                    }
                }
            }

            val handler =
                object : AcpClientHandler {
                    override suspend fun onSessionUpdate(update: AcpSessionUpdate) {
                        synchronized(updates) { updates.add(update) }
                    }

                    override suspend fun onRequestPermission(request: AcpPermissionRequest): String? = null

                    override suspend fun onReadTextFile(path: String, line: Int?, limit: Int?): String = ""

                    override suspend fun onWriteTextFile(path: String, content: String) = Unit

                    override suspend fun onTerminalCreate(request: AcpTerminalCreateRequest): String {
                        lastCreatedCmd = "${request.command} ${request.args.joinToString(" ")}"
                        return "term-1"
                    }

                    override suspend fun onTerminalOutput(terminalId: String): AcpTerminalOutputResult =
                        AcpTerminalOutputResult(output = "all passed", truncated = false, exitCode = 0)

                    override suspend fun onTerminalWaitForExit(terminalId: String): AcpTerminalWaitResult =
                        AcpTerminalWaitResult(exitCode = 0)

                    override suspend fun onTerminalKill(terminalId: String) {
                        killedId = terminalId
                    }

                    override suspend fun onTerminalRelease(terminalId: String) {
                        releasedId = terminalId
                    }
                }

            AcpClient(transport, handler, this).use { client ->
                client.initialize()
                val info = client.loadSession("sess-loaded", "/srv/project")
                assertEquals("sess-loaded", info.sessionId)
                assertEquals(2, info.modes.size)
                assertEquals("ask", info.currentModeId)
                assertEquals("sonnet", info.currentModelId)

                client.setMode("sess-loaded", "code")
                client.setModel("sess-loaded", "sonnet")
                val result = client.prompt("sess-loaded", "run tests")
                terminalFlowDone.await()
                assertEquals("end_turn", result.stopReason)
            }

            assertEquals("pytest -q", lastCreatedCmd)
            assertEquals("term-1", killedId)
            assertEquals("term-1", releasedId)
            assertEquals("code", lastModeSet)
            assertEquals("sonnet", lastModelSet)
            assertTrue(
                updates.any {
                    it is AcpSessionUpdate.AvailableCommandsUpdate && it.commands.firstOrNull()?.name == "review"
                }
            )
            assertTrue(updates.any { it is AcpSessionUpdate.CurrentModeUpdate && it.currentModeId == "code" })
        }
}
