package com.rk.ai.acp

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

@Serializable
data class AcpAgentConfig(
    val id: String,
    val name: String,
    val command: String,
    val args: List<String> = emptyList(),
    val env: Map<String, String> = emptyMap(),
    val runInUbuntu: Boolean = true,
    val isBuiltinPreset: Boolean = false,
    val remoteHostId: String? = null,
)

data class AcpInitializeResult(
    val protocolVersion: Int,
    val agentName: String? = null,
    val agentVersion: String? = null,
)

data class AcpModeOption(
    val id: String,
    val name: String,
    val description: String? = null,
)

data class AcpModelOption(
    val modelId: String,
    val name: String,
    val description: String? = null,
)

data class AcpSlashCommand(
    val name: String,
    val description: String? = null,
)

data class AcpSessionInfo(
    val sessionId: String,
    val modes: List<AcpModeOption> = emptyList(),
    val currentModeId: String? = null,
    val models: List<AcpModelOption> = emptyList(),
    val currentModelId: String? = null,
)

data class AcpTerminalCreateRequest(
    val sessionId: String,
    val command: String,
    val args: List<String> = emptyList(),
    val env: Map<String, String> = emptyMap(),
    val cwd: String? = null,
    val outputByteLimit: Int? = null,
)

data class AcpTerminalOutputResult(
    val output: String,
    val truncated: Boolean,
    val exitCode: Int? = null,
    val signal: String? = null,
)

data class AcpTerminalWaitResult(
    val exitCode: Int? = null,
    val signal: String? = null,
)

data class AcpPermissionOption(
    val optionId: String,
    val name: String,
    val kind: String,
)

data class AcpPermissionRequest(
    val sessionId: String,
    val toolCallId: String?,
    val title: String,
    val kind: String?,
    val options: List<AcpPermissionOption>,
)

data class AcpPlanEntry(val content: String, val status: String)

data class AcpPromptResult(val stopReason: String)

sealed interface AcpSessionUpdate {
    data class AgentMessageChunk(val text: String) : AcpSessionUpdate

    data class AgentThoughtChunk(val text: String) : AcpSessionUpdate

    data class ToolCall(
        val toolCallId: String,
        val title: String,
        val kind: String? = null,
        val status: String? = null,
        val rawInput: String? = null,
        val diff: String? = null,
    ) : AcpSessionUpdate

    data class ToolCallUpdate(
        val toolCallId: String,
        val title: String? = null,
        val status: String? = null,
        val rawOutput: String? = null,
        val diff: String? = null,
    ) : AcpSessionUpdate

    data class PlanUpdate(val entries: List<AcpPlanEntry>) : AcpSessionUpdate

    data class AvailableCommandsUpdate(val commands: List<AcpSlashCommand>) : AcpSessionUpdate

    data class CurrentModeUpdate(val currentModeId: String) : AcpSessionUpdate
}

data class AcpDiffItem(val path: String, val oldText: String?, val newText: String)

object AcpProtocol {
    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun buildRequest(id: Long, method: String, params: JsonObject): String = buildJsonObject {
        put("jsonrpc", "2.0")
        put("id", id)
        put("method", method)
        put("params", params)
    }
        .toString()

    fun buildNotification(method: String, params: JsonObject): String = buildJsonObject {
        put("jsonrpc", "2.0")
        put("method", method)
        put("params", params)
    }
        .toString()

    fun buildResultResponse(id: JsonElement, result: JsonElement): String = buildJsonObject {
        put("jsonrpc", "2.0")
        put("id", id)
        put("result", result)
    }
        .toString()

    fun buildErrorResponse(id: JsonElement, code: Int, message: String): String = buildJsonObject {
        put("jsonrpc", "2.0")
        put("id", id)
        putJsonObject("error") {
            put("code", code)
            put("message", message)
        }
    }
        .toString()

    fun initializeParams(): JsonObject = buildJsonObject {
        put("protocolVersion", 1)
        putJsonObject("clientInfo") {
            put("name", "xed-zed")
            put("title", "Xed-Zed")
            put("version", "3.5.2")
        }
        putJsonObject("clientCapabilities") {
            putJsonObject("fs") {
                put("readTextFile", true)
                put("writeTextFile", true)
            }
            put("terminal", true)
        }
    }

    fun newSessionParams(cwd: String): JsonObject = buildJsonObject {
        put("cwd", cwd)
        put("mcpServers", buildJsonArray {})
    }

    fun loadSessionParams(sessionId: String, cwd: String): JsonObject = buildJsonObject {
        put("sessionId", sessionId)
        put("cwd", cwd)
        put("mcpServers", buildJsonArray {})
    }

    fun setSessionModeParams(sessionId: String, modeId: String): JsonObject = buildJsonObject {
        put("sessionId", sessionId)
        put("modeId", modeId)
    }

    fun setSessionModelParams(sessionId: String, modelId: String): JsonObject = buildJsonObject {
        put("sessionId", sessionId)
        put("modelId", modelId)
    }

    fun promptParams(sessionId: String, text: String): JsonObject = buildJsonObject {
        put("sessionId", sessionId)
        put(
            "prompt",
            buildJsonArray {
                add(
                    buildJsonObject {
                        put("type", "text")
                        put("text", text)
                    }
                )
            },
        )
    }

    fun cancelParams(sessionId: String): JsonObject = buildJsonObject { put("sessionId", sessionId) }

    fun parseInitializeResult(result: JsonElement): AcpInitializeResult {
        val obj = result as? JsonObject ?: return AcpInitializeResult(protocolVersion = 1)
        val version = obj.int("protocolVersion") ?: 1
        val agentInfo = obj["agentInfo"] as? JsonObject
        val agentName = agentInfo?.str("title") ?: agentInfo?.str("name")
        val agentVersion = agentInfo?.str("version")
        return AcpInitializeResult(protocolVersion = version, agentName = agentName, agentVersion = agentVersion)
    }

    fun parseNewSessionResult(result: JsonElement): String? {
        val obj = result as? JsonObject ?: return null
        return obj.str("sessionId")
    }

    fun parseSessionInfo(result: JsonElement, fallbackSessionId: String? = null): AcpSessionInfo? {
        val obj = result as? JsonObject
        val sessionId = obj?.str("sessionId") ?: fallbackSessionId ?: return null

        val modesObj = obj?.get("modes") as? JsonObject
        val currentModeId = modesObj?.str("currentModeId")
        val modes =
            (modesObj?.get("availableModes") as? JsonArray)
                ?.mapNotNull { item ->
                    val mode = item as? JsonObject ?: return@mapNotNull null
                    val id = mode.str("id") ?: return@mapNotNull null
                    val name = mode.str("name") ?: id
                    AcpModeOption(id = id, name = name, description = mode.str("description"))
                }
                .orEmpty()

        val modelsObj = obj?.get("models") as? JsonObject
        val currentModelId = modelsObj?.str("currentModelId")
        val models =
            (modelsObj?.get("availableModels") as? JsonArray)
                ?.mapNotNull { item ->
                    val model = item as? JsonObject ?: return@mapNotNull null
                    val modelId = model.str("modelId") ?: model.str("id") ?: return@mapNotNull null
                    val name = model.str("name") ?: modelId
                    AcpModelOption(modelId = modelId, name = name, description = model.str("description"))
                }
                .orEmpty()

        return AcpSessionInfo(
            sessionId = sessionId,
            modes = modes,
            currentModeId = currentModeId,
            models = models,
            currentModelId = currentModelId,
        )
    }

    fun parseTerminalCreateRequest(params: JsonObject): AcpTerminalCreateRequest {
        val command = params.str("command") ?: throw AcpException("Missing command in terminal/create")
        val args = (params["args"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
        val env = buildMap {
            when (val envElement = params["env"]) {
                is JsonArray -> {
                    envElement.forEach { item ->
                        val row = item as? JsonObject ?: return@forEach
                        val name = row.str("name") ?: return@forEach
                        val value = row.str("value") ?: ""
                        put(name, value)
                    }
                }
                is JsonObject -> {
                    envElement.forEach { (key, value) ->
                        (value as? JsonPrimitive)?.contentOrNull?.let { put(key, it) }
                    }
                }
                else -> Unit
            }
        }
        return AcpTerminalCreateRequest(
            sessionId = params.str("sessionId").orEmpty(),
            command = command,
            args = args,
            env = env,
            cwd = params.str("cwd")?.takeIf { it.isNotBlank() },
            outputByteLimit = params.int("outputByteLimit"),
        )
    }

    fun buildTerminalOutputResult(result: AcpTerminalOutputResult): JsonObject = buildJsonObject {
        put("output", result.output)
        put("truncated", result.truncated)
        if (result.exitCode != null || result.signal != null) {
            putJsonObject("exitStatus") {
                result.exitCode?.let { put("exitCode", it) }
                result.signal?.let { put("signal", it) }
            }
        }
    }

    fun buildTerminalWaitResult(result: AcpTerminalWaitResult): JsonObject = buildJsonObject {
        result.exitCode?.let { put("exitCode", it) }
        result.signal?.let { put("signal", it) }
    }

    fun parsePromptResult(result: JsonElement): AcpPromptResult {
        val obj = result as? JsonObject
        val stopReason = obj?.str("stopReason") ?: "end_turn"
        return AcpPromptResult(stopReason = stopReason)
    }

    fun parseSessionUpdate(params: JsonObject): AcpSessionUpdate? {
        val update = (params["update"] as? JsonObject) ?: params
        val kind = update.str("sessionUpdate") ?: update.str("type") ?: return null
        return when (kind) {
            "agent_message_chunk" -> {
                val text = extractTextFromContent(update["content"]) ?: update.str("text") ?: return null
                AcpSessionUpdate.AgentMessageChunk(text)
            }

            "agent_thought_chunk" -> {
                val text = extractTextFromContent(update["content"]) ?: update.str("text") ?: return null
                AcpSessionUpdate.AgentThoughtChunk(text)
            }

            "tool_call" -> {
                val toolCallId = update.str("toolCallId") ?: return null
                val title = update.str("title") ?: update.str("kind") ?: "tool"
                val contentText = extractContentText(update["content"])
                val rawInput = formatJsonSnippet(update["rawInput"]) ?: contentText
                val diffItem = extractFirstDiff(update["content"])
                AcpSessionUpdate.ToolCall(
                    toolCallId = toolCallId,
                    title = title,
                    kind = update.str("kind"),
                    status = update.str("status"),
                    rawInput = rawInput,
                    diff = diffItem?.let { formatSimpleDiff(it) },
                )
            }

            "tool_call_update" -> {
                val toolCallId = update.str("toolCallId") ?: return null
                val contentText = extractContentText(update["content"])
                val rawOutput = formatJsonSnippet(update["rawOutput"]) ?: contentText
                val diffItem = extractFirstDiff(update["content"])
                AcpSessionUpdate.ToolCallUpdate(
                    toolCallId = toolCallId,
                    title = update.str("title"),
                    status = update.str("status"),
                    rawOutput = rawOutput,
                    diff = diffItem?.let { formatSimpleDiff(it) },
                )
            }

            "plan" -> {
                val entries =
                    (update["entries"] as? JsonArray)
                        ?.mapNotNull { item ->
                            val row = item as? JsonObject ?: return@mapNotNull null
                            val content = row.str("content")?.trim().orEmpty()
                            if (content.isEmpty()) null
                            else AcpPlanEntry(content = content, status = row.str("status") ?: "pending")
                        }
                        .orEmpty()
                AcpSessionUpdate.PlanUpdate(entries)
            }

            "available_commands_update" -> {
                val commands =
                    (update["availableCommands"] as? JsonArray)
                        ?.mapNotNull { item ->
                            val row = item as? JsonObject ?: return@mapNotNull null
                            val name = row.str("name")?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                            AcpSlashCommand(name = name, description = row.str("description"))
                        }
                        .orEmpty()
                AcpSessionUpdate.AvailableCommandsUpdate(commands)
            }

            "current_mode_update" -> {
                val modeId = update.str("currentModeId") ?: return null
                AcpSessionUpdate.CurrentModeUpdate(modeId)
            }

            else -> null
        }
    }

    fun parsePermissionRequest(params: JsonObject): AcpPermissionRequest {
        val sessionId = params.str("sessionId").orEmpty()
        val toolCall = params["toolCall"] as? JsonObject
        val toolCallId = toolCall?.str("toolCallId")
        val title = toolCall?.str("title") ?: params.str("title") ?: "Permission requested"
        val kind = toolCall?.str("kind")
        val options =
            (params["options"] as? JsonArray)
                ?.mapNotNull { item ->
                    val optionObj = item as? JsonObject ?: return@mapNotNull null
                    val optionId = optionObj.str("optionId") ?: return@mapNotNull null
                    val name = optionObj.str("name") ?: optionId
                    val optionKind = optionObj.str("kind") ?: "allow_once"
                    AcpPermissionOption(optionId = optionId, name = name, kind = optionKind)
                }
                .orEmpty()
        return AcpPermissionRequest(
            sessionId = sessionId,
            toolCallId = toolCallId,
            title = title,
            kind = kind,
            options = options,
        )
    }

    fun buildPermissionOutcome(selectedOptionId: String?): JsonObject = buildJsonObject {
        putJsonObject("outcome") {
            if (selectedOptionId != null) {
                put("outcome", "selected")
                put("optionId", selectedOptionId)
            } else {
                put("outcome", "cancelled")
            }
        }
    }

    fun extractFirstDiff(element: JsonElement?): AcpDiffItem? {
        val items = element as? JsonArray ?: return null
        for (item in items) {
            val obj = item as? JsonObject ?: continue
            if (obj.str("type") == "diff") {
                val path = obj.str("path") ?: "file"
                val newText = obj.str("newText") ?: continue
                val oldText = obj.str("oldText")
                return AcpDiffItem(path = path, oldText = oldText, newText = newText)
            }
        }
        return null
    }

    fun sliceLines(content: String, startLineOneBased: Int?, limit: Int?): String {
        val hasStart = startLineOneBased != null && startLineOneBased > 1
        val hasLimit = limit != null && limit >= 0
        if (!hasStart && !hasLimit) return content

        val lines = content.split('\n')
        val startIndex = ((startLineOneBased ?: 1) - 1).coerceAtLeast(0)
        if (startIndex >= lines.size) return ""
        val endExclusive =
            if (limit != null && limit >= 0) {
                (startIndex + limit).coerceAtMost(lines.size)
            } else {
                lines.size
            }
        return lines.subList(startIndex, endExclusive).joinToString("\n")
    }

    private fun extractTextFromContent(element: JsonElement?): String? =
        when (element) {
            null,
            is JsonNull -> null
            is JsonPrimitive -> element.contentOrNull
            is JsonObject -> {
                if (element.str("type") == "content") {
                    extractTextFromContent(element["content"])
                } else {
                    element.str("text") ?: extractTextFromContent(element["content"])
                }
            }
            is JsonArray ->
                element.mapNotNull { extractTextFromContent(it) }.joinToString("").takeIf { it.isNotEmpty() }
        }

    private fun extractContentText(element: JsonElement?): String? {
        val array = element as? JsonArray ?: return extractTextFromContent(element)
        val texts = array.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull extractTextFromContent(item)
            when (obj.str("type")) {
                "diff" -> null
                "terminal" -> obj.str("terminalId")?.let { "terminal: $it" }
                else -> extractTextFromContent(obj)
            }
        }
        return texts.joinToString("\n").takeIf { it.isNotBlank() }
    }

    private fun formatJsonSnippet(element: JsonElement?): String? =
        when (element) {
            null,
            is JsonNull -> null
            is JsonPrimitive -> element.contentOrNull?.takeIf { it.isNotBlank() }
            is JsonObject,
            is JsonArray -> element.toString().takeIf { it != "{}" && it != "[]" }
        }

    fun formatSimpleDiff(diff: AcpDiffItem): String = buildString {
        appendLine("--- a/${diff.path}")
        appendLine("+++ b/${diff.path}")
        val oldLines = diff.oldText?.lines().orEmpty()
        val newLines = diff.newText.lines()
        appendLine("@@ -1,${oldLines.size} +1,${newLines.size} @@")
        oldLines.take(200).forEach { appendLine("-$it") }
        newLines.take(200).forEach { appendLine("+$it") }
    }
        .trimEnd()

    internal fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    internal fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

    internal fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
}
