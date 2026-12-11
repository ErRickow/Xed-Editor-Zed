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
                t.pushServerLine(
                    AcpProtocol.buildRequest(99, "terminal/create", buildJsonObject { put("command", "ls") })
                )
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
            val errObj = errorResponse.await()["error"]!!.jsonObject
            assertEquals(-32601, errObj.int("code"))
            assertNull(errObj["data"])
        }
    }
}
