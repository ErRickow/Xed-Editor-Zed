package com.rk.ai.chat

import ai.koog.prompt.streaming.StreamFrame
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rk.activities.main.MainActivity
import com.rk.ai.acp.AcpClient
import com.rk.ai.acp.AcpClientHandler
import com.rk.ai.acp.AcpDiffItem
import com.rk.ai.acp.AcpException
import com.rk.ai.acp.AcpModeOption
import com.rk.ai.acp.AcpModelOption
import com.rk.ai.acp.AcpPermissionRequest
import com.rk.ai.acp.AcpProtocol
import com.rk.ai.acp.AcpRegistry
import com.rk.ai.acp.AcpSessionUpdate
import com.rk.ai.acp.AcpSlashCommand
import com.rk.ai.acp.AcpTerminalCreateRequest
import com.rk.ai.acp.AcpTerminalManager
import com.rk.ai.acp.AcpTerminalOutputResult
import com.rk.ai.acp.AcpTerminalWaitResult
import com.rk.ai.model.AiChatMessage
import com.rk.ai.model.AiChatRole
import com.rk.ai.model.AiTodo
import com.rk.ai.model.AiToolCall
import com.rk.ai.model.AiTurn
import com.rk.ai.model.EditReviewStatus
import com.rk.ai.model.PendingApproval
import com.rk.ai.model.PendingQuestion
import com.rk.ai.model.TodoStatus
import com.rk.ai.model.ToolCallStatus
import com.rk.ai.provider.AiProviderRuntime
import com.rk.ai.settings.AiScratchpad
import com.rk.ai.settings.AiSettings
import com.rk.ai.settings.PermissionMode
import com.rk.ai.tools.AiTool
import com.rk.ai.tools.AiToolRegistry
import com.rk.ai.tools.AiToolSession
import com.rk.ai.tools.AiWorkspace
import com.rk.ai.tools.toDescriptor
import com.rk.file.SshFileObject
import com.rk.remote.SshRegistry
import com.rk.remote.SshSessionManager
import com.rk.remote.SshShellUtils
import com.rk.resources.getFilledString
import com.rk.resources.getString
import com.rk.resources.strings
import com.rk.utils.toast
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** Owns one chat tab's transcript, agent loop and persisted state. */
class AiChatController {
    private data class AcpEditSnapshot(
        val path: String,
        val remoteHostId: String?,
        val previousContent: String?,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val history = mutableListOf<AiTurn>()

    private var nextId = 0L
    private var runJob: Job? = null
    private var approvalDeferred: CompletableDeferred<Boolean>? = null
    private var questionDeferred: CompletableDeferred<String>? = null

    private var acpClient: AcpClient? = null
    private var acpTerminalManager: AcpTerminalManager? = null
    private var acpSessionId: String? = null
    private var acpConnectedAgentId: String? = null
    private var acpConnectedHostId: String? = null
    private var acpConnectedCwd: String? = null
    private var lastAcpSessionKey: Triple<String, String?, String>? = null
    private var lastAcpSessionId: String? = null
    private val acpToolMessages = mutableMapOf<String, Long>()
    private val acpEditSnapshots = mutableMapOf<Long, AcpEditSnapshot>()

    private val approvedPaths = mutableSetOf<String>()

    val messages = mutableStateListOf<AiChatMessage>()

    /** Bumped by [markChanged]; invalidates [cachedPayload]. */
    private var revision = 0L
    private var cachedRevision = -1L
    private var cachedPayload: ByteArray? = null

    var isRunning by mutableStateOf(false)
        private set

    var agentBackend by mutableStateOf(AiSettings.agentBackend)
        private set

    var activeAcpAgentId by mutableStateOf(AiSettings.activeAcpAgentId)
        private set

    var acpStatus by mutableStateOf("Idle")
        private set

    var acpAvailableModes by mutableStateOf<List<AcpModeOption>>(emptyList())
        private set

    var acpCurrentModeId by mutableStateOf<String?>(null)
        private set

    var acpAvailableModels by mutableStateOf<List<AcpModelOption>>(emptyList())
        private set

    var acpCurrentModelId by mutableStateOf<String?>(null)
        private set

    var acpAvailableCommands by mutableStateOf<List<AcpSlashCommand>>(emptyList())
        private set

    var acpRemoteHostLabel by mutableStateOf<String?>(null)
        private set

    var pendingApproval by mutableStateOf<PendingApproval?>(null)
        private set

    var pendingQuestion by mutableStateOf<PendingQuestion?>(null)
        private set

    var goal by mutableStateOf<String?>(null)
        private set

    var todos by mutableStateOf<List<AiTodo>>(emptyList())
        private set

    // Backing fields: `var ... private set` would clash with the JVM accessor of the same name.
    private var draftState by mutableStateOf("")
    private var reasoningState by mutableStateOf(false)

    /** Composer text that has not been sent; persists with the chat. */
    val draft: String
        get() = draftState

    /** Whether the model's reasoning is folded out; persisted. */
    val showReasoning: Boolean
        get() = reasoningState

    init {
        // `all()` installs the built-ins, in case no extension registered them first.
        AiToolRegistry.all()
    }

    fun useBuiltinBackend() {
        if (isRunning) stop()
        disconnectAcp()
        agentBackend = AiSettings.BACKEND_BUILTIN
        AiSettings.agentBackend = AiSettings.BACKEND_BUILTIN
    }

    fun useAcpAgent(agentId: String) {
        if (isRunning) stop()
        if (acpConnectedAgentId != agentId) {
            disconnectAcp()
        }
        activeAcpAgentId = agentId
        agentBackend = AiSettings.BACKEND_ACP
        AiSettings.activeAcpAgentId = agentId
        AiSettings.agentBackend = AiSettings.BACKEND_ACP
    }

    fun disconnectAcp(clearResumeSession: Boolean = true) {
        runCatching { acpTerminalManager?.close() }
        acpTerminalManager = null
        runCatching { acpClient?.close() }
        acpClient = null
        acpSessionId = null
        acpConnectedAgentId = null
        acpConnectedHostId = null
        acpConnectedCwd = null
        if (clearResumeSession) {
            lastAcpSessionKey = null
            lastAcpSessionId = null
        }
        acpToolMessages.clear()
        acpAvailableModes = emptyList()
        acpCurrentModeId = null
        acpAvailableModels = emptyList()
        acpCurrentModelId = null
        acpAvailableCommands = emptyList()
        acpRemoteHostLabel = null
        acpStatus = "Idle"
    }

    fun send(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty() || isRunning) return

        if (agentBackend == AiSettings.BACKEND_ACP) {
            sendAcp(text)
            return
        }

        if (!AiProviderRuntime.hasApiKey()) {
            val message = strings.ai_no_api_key.getFilledString(AiProviderRuntime.activeProvider().displayName)
            Log.w(TAG, message)
            reportError(message)
            return
        }

        if (AiProviderRuntime.modelId().isBlank()) {
            // A provider the user added themselves may not list any model yet.
            val message = strings.ai_no_model.getFilledString(AiProviderRuntime.activeProvider().displayName)
            Log.w(TAG, message)
            reportError(message)
            return
        }

        messages.add(AiChatMessage(id = nextId++, role = AiChatRole.User, text = text))
        if (draftState.isNotEmpty()) draftState = ""
        markChanged()

        isRunning = true
        runJob = scope.launch {
            try {
                history.add(AiTurn.User(text))
                runLoop(
                    history = history,
                    transcript = MainTranscript(),
                    depth = 0,
                    basePrompt = AiSettings.systemPrompt,
                )
            } catch (e: ToolDeniedException) {
                // A denial already stopped the run cleanly; no error banner.
                Log.i(TAG, "Run stopped: ${e.message}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = e.displayMessage()
                Log.e(TAG, "Agent run failed: $message", e)
                // A streamed reply failure is already on its bubble; anything else raised by the
                // run (tool setup, request rejection) still needs its own error in the chat.
                if (messages.lastOrNull()?.error != message) {
                    reportError(message)
                }
            } finally {
                isRunning = false
                runJob = null
                pendingApproval = null
                approvalDeferred = null
                pendingQuestion = null
                questionDeferred = null
            }
        }
    }

    fun approve(allow: Boolean) {
        approvalDeferred?.complete(allow)
    }

    fun answerQuestion(answer: String) {
        questionDeferred?.complete(answer.trim())
    }

    fun setDraft(text: String) {
        if (draftState == text) return
        draftState = text
        markChanged()
    }

    fun setShowReasoning(show: Boolean) {
        if (reasoningState == show) return
        reasoningState = show
        markChanged()
    }

    /** The agent is told about the cleared goal on its next turn. */
    fun clearGoal() {
        goal = null
        markChanged()
    }

    fun clearTodos() {
        todos = emptyList()
        markChanged()
    }

    fun stop() {
        val currentSession = acpSessionId
        val currentClient = acpClient
        if (agentBackend == AiSettings.BACKEND_ACP && currentSession != null && currentClient != null) {
            scope.launch(Dispatchers.IO) { currentClient.cancel(currentSession) }
        }
        runJob?.cancel()
        runJob = null
        isRunning = false
        pendingApproval = null
        approvalDeferred?.cancel()
        approvalDeferred = null
        pendingQuestion = null
        questionDeferred?.cancel()
        questionDeferred = null
        // A canceled stream never emits `finish`, so settle the spinners it left behind.
        for (index in messages.indices) {
            messages[index] = messages[index].stopped()
        }
        // Persist the settled cards, or a restart shows spinners for tools that already stopped.
        markChanged()
    }

    fun clear() {
        stop()
        disconnectAcp()
        history.clear()
        messages.clear()
        approvedPaths.clear()
        goal = null
        todos = emptyList()
        markChanged()
    }

    fun dispose() {
        disconnectAcp()
        scope.cancel()
        AiScratchpad.clear()
    }

    private fun markChanged() {
        revision++
    }

    /** Everything the chat tab persists, in one piece. */
    fun snapshot(): AiChatSnapshot =
        AiChatSnapshot(
            messages = messages.toList(),
            history = history.toList(),
            goal = goal,
            todos = todos,
            draft = draft,
            nextId = nextId,
            showReasoning = showReasoning,
        )

    private fun snapshotPayload(): ByteArray {
        cachedPayload?.let { if (cachedRevision == revision) return it }

        val payload = AiChatPayload.encode(snapshot())
        cachedPayload = payload
        cachedRevision = revision
        return payload
    }

    /** Replaces the chat with a restored snapshot, settling work that did not survive the restart. */
    fun applySnapshot(snapshot: AiChatSnapshot) {
        val settled = snapshot.settled()
        messages.clear()
        messages.addAll(settled.messages)
        history.clear()
        history.addAll(settled.history)
        goal = settled.goal
        todos = settled.todos
        draftState = settled.draft
        reasoningState = settled.showReasoning
        nextId = maxOf(settled.nextId, (settled.messages.maxOfOrNull { it.id } ?: -1L) + 1)
        // Invalidates the cache so the restored chat is re-encoded on the next save.
        markChanged()
    }

    /** The bytes the session stores for this chat. */
    fun persist(): ByteArray = snapshotPayload()

    /** Runs one agent to completion; shared by the main agent and sub-agents. */
    private suspend fun runLoop(
        history: MutableList<AiTurn>,
        transcript: Transcript,
        depth: Int,
        basePrompt: String,
    ): String {
        // No step cap: the agent keeps going until it produces a final answer or the run is cancelled.
        while (true) {
            // Rebuilt every step so a goal, task list or memory changed by the agent is picked up.
            val assistant = streamAssistant(history, transcript, buildSystemPrompt(basePrompt, goal, todos), depth)
            history.add(assistant)
            markChanged()
            if (assistant.toolCalls.isEmpty()) return assistant.text

            assistant.toolCalls.forEachIndexed { index, call ->
                val outcome =
                    try {
                        executeTool(call, transcript, depth)
                    } catch (t: Throwable) {
                        // The API requires a result for every `tool_call_id` in the assistant message,
                        // or the next request is rejected; cover denial, cancellation and failure.
                        answerRemainingToolCalls(history, assistant.toolCalls, fromIndex = index, cause = t)
                        throw t
                    }
                history.add(AiTurn.ToolOutput(outcome.id, call.name, outcome.output, outcome.isError))
                markChanged()
            }
        }
    }

    private suspend fun streamAssistant(
        history: List<AiTurn>,
        transcript: Transcript,
        systemPrompt: String,
        depth: Int,
    ): AiTurn.Assistant {
        val conversation = buildConversationPrompt(systemPrompt = systemPrompt, history = history)
        val messageId = nextId++
        transcript.add(AiChatMessage(id = messageId, role = AiChatRole.Assistant, isStreaming = true))

        // A sub-agent is withheld the tools that talk to the user or own session state.
        val offered = offeredTools(depth)

        val toolCalls = LinkedHashMap<String, AiToolCall>()
        var failure: Exception? = null
        try {
            AiProviderRuntime.executor()
                .executeStreaming(conversation, AiProviderRuntime.model(), offered.map { it.toDescriptor() })
                .collect { frame ->
                    when (frame) {
                        is StreamFrame.TextDelta -> appendText(transcript, messageId, frame.text)
                        is StreamFrame.ReasoningDelta -> {
                            // Chat-completions providers stream reasoning text; the Responses API may not.
                            val chunk = frame.text ?: frame.summary
                            chunk?.let { appendReasoning(transcript, messageId, it) }
                        }
                        is StreamFrame.ReasoningComplete ->
                            if (frame.content.isNotEmpty()) {
                                setReasoning(transcript, messageId, frame.content.joinToString(""))
                            }
                        is StreamFrame.ToolCallComplete -> {
                            val key = frame.id ?: "index-${frame.index ?: toolCalls.size}"
                            val callId = frame.id ?: toolCalls[key]?.id ?: UUID.randomUUID().toString()
                            toolCalls[key] = AiToolCall(callId, frame.name, frame.content)
                        }
                        else -> Unit
                    }
                }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failure = e
            throw e
        } finally {
            // Settle the bubble even when the stream threw, or it would spin forever. A sub-agent's
            // failure is already reported by the launching tool card, so only the main run shows it.
            finish(transcript, messageId, if (depth == 0) failure?.displayMessage() else null)
        }

        if (toolCalls.isNotEmpty()) {
            Log.i(
                TAG,
                "Model requested ${toolCalls.size} tool call(s): " + toolCalls.values.joinToString { it.name },
            )
        }

        return AiTurn.Assistant(
            text = transcript.get(messageId)?.text.orEmpty(),
            toolCalls = toolCalls.values.toList(),
        )
    }

    private fun offeredTools(depth: Int): List<AiTool> {
        val disabled = AiSettings.disabledTools
        val all = AiToolRegistry.all().filterNot { it.name in disabled }
        return if (depth == 0) all else all.filterNot { it.mainAgentOnly }
    }

    private suspend fun executeTool(call: AiToolCall, transcript: Transcript, depth: Int): ToolOutcome {
        val tool =
            AiToolRegistry.find(call.name)
                ?: run {
                    Log.e(TAG, "Model requested unknown tool '${call.name}'")
                    return ToolOutcome(call.id, "Unknown tool '${call.name}'.", true)
                }

        if (!AiSettings.isToolEnabled(tool.name)) {
            Log.i(TAG, "Model requested disabled tool '${tool.name}'")
            return ToolOutcome(call.id, "Tool '${tool.name}' is disabled in settings.", true)
        }

        val mode = AiSettings.currentPermissionMode()
        val args = parseArgs(call.args)
        val target = targetKey(tool, args)
        val alreadyApproved = target != null && target in approvedPaths
        val diff = computeDiff(tool, args)

        when (gateFor(tool, mode, alreadyApproved = alreadyApproved)) {
            ToolGate.RunNow -> {
                if (!tool.isDestructive) {
                    Log.i(TAG, "Auto-running non-destructive tool '${tool.name}'")
                } else if (alreadyApproved) {
                    Log.i(TAG, "Auto-running '${tool.name}': '$target' was already allowed in this chat")
                }
                val status =
                    if (alreadyApproved) {
                        strings.ai_running_allowed.getString()
                    } else {
                        strings.running.getString()
                    }
                val id = addToolMessage(transcript, tool.name, call.args, ToolCallStatus.Running, status, diff)
                return runTool(transcript, tool, call, args, id, depth)
            }

            ToolGate.Blocked -> {
                Log.i(TAG, "Blocked tool '${tool.name}' (plan mode)")
                val id =
                    addToolMessage(
                        transcript,
                        tool.name,
                        call.args,
                        ToolCallStatus.Denied,
                        strings.ai_plan_mode_blocked.getString(),
                        diff,
                    )
                return ToolOutcome(call.id, transcript.get(id)?.text.orEmpty(), true)
            }

            ToolGate.AskUser -> Unit
        }

        val id =
            addToolMessage(
                transcript,
                tool.name,
                call.args,
                ToolCallStatus.AwaitingApproval,
                strings.ai_waiting_approval.getString(),
                diff,
            )
        Log.i(TAG, "Tool '${tool.name}' awaiting approval (mode=$mode, args=${call.args.snippet()})")
        val deferred = CompletableDeferred<Boolean>()
        approvalDeferred = deferred
        pendingApproval = PendingApproval(toolName = tool.name)
        val allowed =
            try {
                deferred.await()
            } finally {
                pendingApproval = null
                approvalDeferred = null
            }

        if (!allowed) {
            Log.i(TAG, "Tool '${tool.name}' denied by user; stopping the run")
            transcript.update(id) {
                it.copy(toolStatus = ToolCallStatus.Denied, text = strings.ai_denied_by_user.getString())
            }
            // End the turn instead of reporting the denial: the model would just ask again, leaving
            // the approval prompt reappearing after every "deny".
            throw ToolDeniedException(tool.name)
        }

        if (target != null) {
            approvedPaths.add(target)
            Log.i(TAG, "File '$target' allowed for the rest of this chat")
        }

        transcript.update(id) { it.copy(toolStatus = ToolCallStatus.Running, text = strings.running.getString()) }
        return runTool(transcript, tool, call, args, id, depth)
    }

    /** Session tools run on the agent dispatcher because they touch the controller's Compose state. */
    private suspend fun runTool(
        transcript: Transcript,
        tool: AiTool,
        call: AiToolCall,
        args: JsonObject,
        messageId: Long,
        depth: Int,
    ): ToolOutcome {
        Log.i(TAG, "Running tool '${tool.name}' with args=${call.args.snippet()}")
        return try {
            val handler = tool.handler
            val output =
                if (handler != null) {
                    handler.invoke(args, Session(transcript, messageId, depth))
                } else {
                    withContext(Dispatchers.IO) { tool.execute?.invoke(args).orEmpty() }
                }
            transcript.update(messageId) { it.copy(toolStatus = ToolCallStatus.Success, text = output) }
            Log.i(TAG, "Tool '${tool.name}' succeeded (${output.length} chars)")
            ToolOutcome(call.id, output, false)
        } catch (e: ToolDeniedException) {
            // A denial raised deeper down stops the whole run; settle this card on the way out.
            transcript.update(messageId) {
                it.copy(toolStatus = ToolCallStatus.Denied, text = strings.ai_stopped_denied.getString())
            }
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val message = e.message ?: e::class.simpleName ?: "Tool failed"
            Log.e(TAG, "Tool '${tool.name}' failed: $message", e)
            transcript.update(messageId) { it.copy(toolStatus = ToolCallStatus.Failed, text = message) }
            ToolOutcome(call.id, message, true)
        }
    }

    private fun targetKey(tool: AiTool, args: JsonObject): String? {
        val path = tool.targetPath?.invoke(args)?.takeIf { it.isNotBlank() } ?: return null
        return runCatching { AiWorkspace.normalizePath(path) }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    private suspend fun computeDiff(tool: AiTool, args: JsonObject): String? {
        val preview = tool.preview ?: return null
        return runCatching { withContext(Dispatchers.IO) { preview(args) } }
            .onFailure { Log.w(TAG, "Diff preview failed for tool '${tool.name}'", it) }
            .getOrNull()
    }

    private fun addToolMessage(
        transcript: Transcript,
        toolName: String,
        args: String,
        status: ToolCallStatus,
        text: String,
        diff: String? = null,
    ): Long {
        val id = nextId++
        transcript.add(
            AiChatMessage(
                id = id,
                role = AiChatRole.Tool,
                text = text,
                toolName = toolName,
                toolArgs = args,
                toolStatus = status,
                diff = diff,
            )
        )
        return id
    }

    private fun parseArgs(args: String): JsonObject {
        if (args.isBlank()) return JsonObject(emptyMap())
        return runCatching { Json.parseToJsonElement(args).jsonObject }
            .onFailure { Log.w(TAG, "Malformed tool arguments, using empty object: ${args.snippet()}", it) }
            .getOrElse { JsonObject(emptyMap()) }
    }

    private fun String.snippet(): String =
        if (length <= SNIPPET_CHARS) this else take(SNIPPET_CHARS) + "…($length chars)"

    private fun appendText(transcript: Transcript, id: Long, chunk: String) {
        if (chunk.isEmpty()) return
        transcript.update(id) { it.copy(text = it.text + chunk) }
    }

    private fun appendReasoning(transcript: Transcript, id: Long, chunk: String) {
        if (chunk.isEmpty()) return
        transcript.update(id) { it.copy(reasoning = it.reasoning + chunk) }
    }

    private fun setReasoning(transcript: Transcript, id: Long, reasoning: String) {
        transcript.update(id) { it.copy(reasoning = reasoning) }
    }

    /** Ends the streamed message; [error] is shown when the reply stopped early. */
    private fun finish(transcript: Transcript, id: Long, error: String? = null) {
        transcript.update(id) { it.copy(isStreaming = false, error = it.error ?: error) }
    }

    /** Reports a failure that no reply bubble carries; the chat is the only error surface. */
    private fun reportError(message: String) {
        messages.add(AiChatMessage(id = nextId++, role = AiChatRole.Assistant, error = message))
        markChanged()
    }

    private fun Throwable.displayMessage(): String =
        message ?: this::class.simpleName ?: strings.ai_request_failed.getString()

    /** The session a tool handler runs inside, bound to the running card and the run's [depth]. */
    private inner class Session(
        private val transcript: Transcript,
        private val messageId: Long,
        override val depth: Int,
    ) : AiToolSession {
        override fun updateCall(status: ToolCallStatus, text: String) {
            transcript.update(messageId) { it.copy(toolStatus = status, text = text) }
        }

        override suspend fun askUser(question: String, options: List<String>): String {
            val deferred = CompletableDeferred<String>()
            questionDeferred = deferred
            pendingQuestion = PendingQuestion(question = question, options = options)
            Log.i(TAG, "Waiting for the user to answer: ${question.snippet()}")
            return try {
                deferred.await()
            } finally {
                pendingQuestion = null
                questionDeferred = null
            }
        }

        override fun setGoal(goal: String?) {
            this@AiChatController.goal = goal
            markChanged()
        }

        override fun setTodos(todos: List<AiTodo>) {
            this@AiChatController.todos = todos
            markChanged()
        }

        override suspend fun runSubAgent(prompt: String): String {
            if (depth >= MAX_AGENT_DEPTH) {
                throw IllegalArgumentException("Sub-agents cannot be nested more than $MAX_AGENT_DEPTH levels deep.")
            }
            // A sub-agent shares tools, workspace and approvals, but starts with a fresh history.
            val childHistory = mutableListOf<AiTurn>(AiTurn.User(prompt))
            val childTranscript = ChildTranscript(messageId)
            Log.i(TAG, "Spawning sub-agent (depth=${depth + 1}): ${prompt.snippet()}")
            return runLoop(childHistory, childTranscript, depth + 1, SUB_AGENT_SYSTEM_PROMPT).ifBlank {
                "The sub-agent finished without producing an answer."
            }
        }
    }

    private data class ToolOutcome(val id: String, val output: String, val isError: Boolean)

    /** Where one agent run reports its turns: the main transcript or a tool card's children. */
    private interface Transcript {
        fun add(message: AiChatMessage)

        fun get(id: Long): AiChatMessage?

        fun update(id: Long, transform: (AiChatMessage) -> AiChatMessage)
    }

    private inner class MainTranscript : Transcript {
        override fun add(message: AiChatMessage) {
            messages.add(message)
            markChanged()
        }

        override fun get(id: Long): AiChatMessage? = messages.firstOrNull { it.id == id }

        override fun update(id: Long, transform: (AiChatMessage) -> AiChatMessage) {
            val index = messages.indexOfFirst { it.id == id }
            if (index >= 0) {
                messages[index] = transform(messages[index])
                markChanged()
            }
        }
    }

    private inner class ChildTranscript(private val parentId: Long) : Transcript {
        override fun add(message: AiChatMessage) {
            mutateChildren { it + message }
        }

        override fun get(id: Long): AiChatMessage? = children().firstOrNull { it.id == id }

        override fun update(id: Long, transform: (AiChatMessage) -> AiChatMessage) {
            mutateChildren { children -> children.map { if (it.id == id) transform(it) else it } }
        }

        private fun children(): List<AiChatMessage> = messages.firstOrNull { it.id == parentId }?.children.orEmpty()

        private fun mutateChildren(block: (List<AiChatMessage>) -> List<AiChatMessage>) {
            val index = messages.indexOfFirst { it.id == parentId }
            if (index >= 0) {
                messages[index] = messages[index].copy(children = block(messages[index].children))
                markChanged()
            }
        }
    }

    fun selectAcpMode(modeId: String) {
        val client = acpClient ?: return
        val sessionId = acpSessionId ?: return
        scope.launch {
            runCatching { client.setMode(sessionId, modeId) }
                .onSuccess { acpCurrentModeId = modeId }
                .onFailure { toast(it.message) }
        }
    }

    fun selectAcpModel(modelId: String) {
        val client = acpClient ?: return
        val sessionId = acpSessionId ?: return
        scope.launch {
            runCatching { client.setModel(sessionId, modelId) }
                .onSuccess { acpCurrentModelId = modelId }
                .onFailure { toast(it.message) }
        }
    }

    fun acceptAcpEdit(messageId: Long) {
        acpEditSnapshots.remove(messageId)
        val index = messages.indexOfFirst { it.id == messageId }
        if (index >= 0) {
            messages[index] = messages[index].copy(editReviewStatus = EditReviewStatus.Accepted)
            markChanged()
        }
    }

    fun revertAcpEdit(messageId: Long) {
        val snapshot = acpEditSnapshots.remove(messageId) ?: return
        scope.launch(Dispatchers.IO) {
            runCatching {
                val hostId = snapshot.remoteHostId
                if (hostId != null) {
                    val remoteFile = SshFileObject(hostId, snapshot.path, isDir = false)
                    if (snapshot.previousContent != null) {
                        remoteFile.writeText(snapshot.previousContent)
                    } else {
                        remoteFile.delete()
                    }
                } else {
                    val localFile = File(snapshot.path)
                    if (snapshot.previousContent != null) {
                        localFile.parentFile?.mkdirs()
                        localFile.writeText(snapshot.previousContent)
                    } else {
                        localFile.delete()
                    }
                }
            }
                .onSuccess {
                    withContext(Dispatchers.Main.immediate) {
                        val index = messages.indexOfFirst { it.id == messageId }
                        if (index >= 0) {
                            messages[index] = messages[index].copy(editReviewStatus = EditReviewStatus.Reverted)
                            markChanged()
                        }
                        refreshOpenEditorTab(snapshot.remoteHostId, snapshot.path)
                    }
                }
                .onFailure { toast(it.message) }
        }
    }

    private fun sendAcp(text: String) {
        messages.add(AiChatMessage(id = nextId++, role = AiChatRole.User, text = text))
        if (draftState.isNotEmpty()) draftState = ""
        markChanged()

        isRunning = true
        runJob = scope.launch {
            var currentAssistantId: Long? = null

            fun ensureAssistantBubble(): Long {
                val existingId = currentAssistantId
                if (existingId != null && messages.lastOrNull()?.id == existingId) {
                    return existingId
                }
                val newId = nextId++
                messages.add(AiChatMessage(id = newId, role = AiChatRole.Assistant, isStreaming = true))
                currentAssistantId = newId
                markChanged()
                return newId
            }

            fun settleAssistantBubble() {
                currentAssistantId?.let { id ->
                    finish(MainTranscript(), id)
                    currentAssistantId = null
                }
            }

            try {
                val config =
                    AcpRegistry.find(activeAcpAgentId)
                        ?: AcpRegistry.allAgents().firstOrNull()
                        ?: throw AcpException("No ACP agent configured.")

                val effectiveHostId =
                    when (config.remoteHostId) {
                        "local" -> null
                        null,
                        "" -> AiWorkspace.sshRoot()?.hostId
                        else -> config.remoteHostId
                    }

                val cwd =
                    if (effectiveHostId != null) {
                        val rawCwd =
                            AiWorkspace.sshRoot()?.takeIf { it.hostId == effectiveHostId }?.remotePath
                                ?: SshRegistry.find(effectiveHostId)?.defaultPath?.ifBlank { "~" }
                                ?: "~"
                        SshSessionManager.resolveRemotePath(effectiveHostId, rawCwd)
                    } else {
                        AiWorkspace.nativeRootPath() ?: if (config.runInUbuntu) "/home" else "/"
                    }

                val sessionKey = Triple(config.id, effectiveHostId, cwd)

                val client =
                    if (
                        acpClient?.isConnected == true &&
                            acpConnectedAgentId == config.id &&
                            acpConnectedHostId == effectiveHostId &&
                            acpConnectedCwd == cwd &&
                            acpSessionId != null
                    ) {
                        acpStatus = "Connected"
                        acpClient!!
                    } else {
                        val resumableId = if (lastAcpSessionKey == sessionKey) lastAcpSessionId else null
                        disconnectAcp(clearResumeSession = false)
                        acpStatus = "Connecting..."
                        val terminalManager =
                            AcpTerminalManager(
                                defaultCwd = cwd,
                                runInUbuntu = config.runInUbuntu,
                                remoteHostId = effectiveHostId,
                            )
                        acpTerminalManager = terminalManager

                        val transport = AcpRegistry.launchTransport(config, cwd, remoteHostId = effectiveHostId)
                        val handler =
                            object : AcpClientHandler {
                                override suspend fun onSessionUpdate(update: AcpSessionUpdate) {
                                    withContext(Dispatchers.Main.immediate) {
                                        handleAcpUpdate(
                                            update = update,
                                            ensureAssistant = ::ensureAssistantBubble,
                                            settleAssistant = ::settleAssistantBubble,
                                        )
                                    }
                                }

                                override suspend fun onRequestPermission(request: AcpPermissionRequest): String? {
                                    return handleAcpPermission(request)
                                }

                                override suspend fun onReadTextFile(path: String, line: Int?, limit: Int?): String {
                                    return readAcpTextFile(path, line, limit)
                                }

                                override suspend fun onWriteTextFile(path: String, content: String) {
                                    writeAcpTextFile(path, content)
                                }

                                override suspend fun onTerminalCreate(request: AcpTerminalCreateRequest): String {
                                    return terminalManager.create(request)
                                }

                                override suspend fun onTerminalOutput(terminalId: String): AcpTerminalOutputResult {
                                    return terminalManager.output(terminalId)
                                }

                                override suspend fun onTerminalWaitForExit(terminalId: String): AcpTerminalWaitResult {
                                    return terminalManager.waitForExit(terminalId)
                                }

                                override suspend fun onTerminalKill(terminalId: String) {
                                    terminalManager.kill(terminalId)
                                }

                                override suspend fun onTerminalRelease(terminalId: String) {
                                    terminalManager.release(terminalId)
                                }
                            }
                        val newClient = AcpClient(transport, handler, scope)
                        acpClient = newClient
                        acpConnectedAgentId = config.id
                        acpConnectedHostId = effectiveHostId
                        acpConnectedCwd = cwd
                        acpRemoteHostLabel = effectiveHostId?.let { SshRegistry.find(it)?.displayLabel() ?: it }
                        newClient.initialize()

                        val sessionInfo =
                            (if (resumableId != null) {
                                runCatching { newClient.loadSession(resumableId, cwd) }.getOrNull()
                            } else {
                                null
                            }) ?: newClient.newSessionInfo(cwd)

                        acpSessionId = sessionInfo.sessionId
                        lastAcpSessionKey = sessionKey
                        lastAcpSessionId = sessionInfo.sessionId
                        acpAvailableModes = sessionInfo.modes
                        acpCurrentModeId = sessionInfo.currentModeId
                        acpAvailableModels = sessionInfo.models
                        acpCurrentModelId = sessionInfo.currentModelId
                        acpStatus = "Connected"
                        newClient
                    }

                val sessionId = acpSessionId ?: throw AcpException("ACP session failed to initialize.")
                ensureAssistantBubble()
                client.prompt(sessionId, text)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = e.displayMessage()
                Log.e(TAG, "ACP turn failed: $message", e)
                val openId = currentAssistantId
                if (openId != null) {
                    finish(MainTranscript(), openId, message)
                    currentAssistantId = null
                } else {
                    reportError(message)
                }
                if (acpClient?.isConnected != true) {
                    disconnectAcp(clearResumeSession = false)
                }
            } finally {
                settleAssistantBubble()
                isRunning = false
                runJob = null
                pendingApproval = null
                approvalDeferred = null
                pendingQuestion = null
                questionDeferred = null
                markChanged()
            }
        }
    }

    private fun handleAcpUpdate(
        update: AcpSessionUpdate,
        ensureAssistant: () -> Long,
        settleAssistant: () -> Unit,
    ) {
        val transcript = MainTranscript()
        when (update) {
            is AcpSessionUpdate.AgentMessageChunk -> {
                val assistantId = ensureAssistant()
                appendText(transcript, assistantId, update.text)
            }

            is AcpSessionUpdate.AgentThoughtChunk -> {
                val assistantId = ensureAssistant()
                appendReasoning(transcript, assistantId, update.text)
            }

            is AcpSessionUpdate.ToolCall -> {
                settleAssistant()
                val formattedArgs = formatAcpToolArgs(update.rawInput)
                val msgId =
                    addToolMessage(
                        transcript = transcript,
                        toolName = update.title,
                        args = formattedArgs,
                        status = mapAcpToolStatus(update.status),
                        text = "",
                        diff = update.diff,
                    )
                acpToolMessages[update.toolCallId] = msgId
            }

            is AcpSessionUpdate.ToolCallUpdate -> {
                val msgId = acpToolMessages[update.toolCallId]
                if (msgId != null) {
                    transcript.update(msgId) { current ->
                        current.copy(
                            toolName = update.title ?: current.toolName,
                            toolStatus = update.status?.let(::mapAcpToolStatus) ?: current.toolStatus,
                            text = update.rawOutput ?: current.text,
                            diff = update.diff ?: current.diff,
                        )
                    }
                } else {
                    settleAssistant()
                    val newId =
                        addToolMessage(
                            transcript = transcript,
                            toolName = update.title ?: "tool",
                            args = "{}",
                            status = mapAcpToolStatus(update.status),
                            text = update.rawOutput.orEmpty(),
                            diff = update.diff,
                        )
                    acpToolMessages[update.toolCallId] = newId
                }
            }

            is AcpSessionUpdate.PlanUpdate -> {
                todos = update.entries.map { AiTodo(it.content, TodoStatus.from(it.status)) }
                markChanged()
            }

            is AcpSessionUpdate.AvailableCommandsUpdate -> {
                acpAvailableCommands = update.commands
            }

            is AcpSessionUpdate.CurrentModeUpdate -> {
                acpCurrentModeId = update.currentModeId
            }
        }
    }

    private suspend fun handleAcpPermission(request: AcpPermissionRequest): String? {
        val allowOption = request.options.firstOrNull { it.kind.startsWith("allow") } ?: request.options.firstOrNull()
        val rejectOption = request.options.firstOrNull { it.kind.startsWith("reject") }

        val mode = AiSettings.currentPermissionMode()
        when (mode) {
            PermissionMode.YOLO -> return allowOption?.optionId
            PermissionMode.PLAN -> return rejectOption?.optionId
            PermissionMode.ACCEPT_EDITS -> {
                val normalizedKind = request.kind?.lowercase().orEmpty()
                if (normalizedKind in setOf("read", "search", "edit", "write")) {
                    return allowOption?.optionId
                }
            }
            PermissionMode.ASK -> Unit
        }

        val allowed =
            withContext(Dispatchers.Main.immediate) {
                val deferred = CompletableDeferred<Boolean>()
                approvalDeferred = deferred
                pendingApproval = PendingApproval(toolName = request.title)
                try {
                    deferred.await()
                } finally {
                    pendingApproval = null
                    approvalDeferred = null
                }
            }
        return if (allowed) allowOption?.optionId else rejectOption?.optionId
    }

    private fun resolveRemoteAcpPath(rawPath: String): String {
        val cleaned = rawPath.trim().replace('\\', '/')
        if (cleaned.startsWith("/")) {
            return SshShellUtils.normalizeRemotePath(cleaned)
        }
        val base = acpConnectedCwd?.trimEnd('/') ?: "/"
        val combined = "$base/${cleaned.trimStart('/')}"
        val parts = mutableListOf<String>()
        combined.split('/').forEach { segment ->
            when {
                segment.isEmpty() || segment == "." -> Unit
                segment == ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
                else -> parts.add(segment)
            }
        }
        return "/" + parts.joinToString("/")
    }

    private suspend fun readAcpTextFile(path: String, line: Int?, limit: Int?): String =
        withContext(Dispatchers.IO) {
            val hostId = acpConnectedHostId
            val raw =
                if (hostId != null) {
                    val remotePath = resolveRemoteAcpPath(path)
                    SshFileObject(hostId, remotePath, isDir = false).readText()
                } else {
                    val localFile = File(path)
                    if (localFile.isAbsolute && localFile.isFile) {
                        localFile.readText()
                    } else {
                        AiWorkspace.resolve(path).readText()
                    }
                }
            AcpProtocol.sliceLines(raw, line, limit)
        }

    private suspend fun writeAcpTextFile(path: String, content: String) {
        if (AiSettings.currentPermissionMode() == PermissionMode.PLAN) {
            throw AcpException("File writes are disabled in Plan mode.")
        }
        val hostId = acpConnectedHostId
        var resolvedTargetPath = path
        var previousContent: String? = null

        withContext(Dispatchers.IO) {
            if (hostId != null) {
                val remotePath = resolveRemoteAcpPath(path)
                resolvedTargetPath = remotePath
                val remoteFile = SshFileObject(hostId, remotePath, isDir = false)
                previousContent = if (remoteFile.exists()) runCatching { remoteFile.readText() }.getOrNull() else null
                remoteFile.getParentFile()?.takeIf { it.getAbsolutePath() != "ssh://$hostId/" }?.mkdirs()
                remoteFile.writeText(content)
            } else {
                val localFile = File(path)
                if (localFile.isAbsolute) {
                    resolvedTargetPath = localFile.absolutePath
                    previousContent = if (localFile.isFile) runCatching { localFile.readText() }.getOrNull() else null
                    localFile.parentFile?.mkdirs()
                    localFile.writeText(content)
                } else {
                    val targetObj =
                        runCatching { AiWorkspace.resolve(path) }.getOrNull() ?: AiWorkspace.resolveForWrite(path)
                    resolvedTargetPath = targetObj.getAbsolutePath()
                    previousContent =
                        if (runCatching { targetObj.exists() }.getOrDefault(false)) {
                            runCatching { targetObj.readText() }.getOrNull()
                        } else {
                            null
                        }
                    targetObj.writeText(content)
                }
            }
        }

        val displayName = resolvedTargetPath.substringAfterLast('/')
        val diffText =
            AcpProtocol.formatSimpleDiff(
                AcpDiffItem(
                    path = resolvedTargetPath,
                    oldText = previousContent,
                    newText = content,
                )
            )
        withContext(Dispatchers.Main.immediate) {
            val msgId = nextId++
            acpEditSnapshots[msgId] = AcpEditSnapshot(resolvedTargetPath, hostId, previousContent)
            messages.add(
                AiChatMessage(
                    id = msgId,
                    role = AiChatRole.Tool,
                    toolName = "Edit $displayName",
                    toolArgs = "{\"path\":\"${resolvedTargetPath.replace("\"", "\\\"")}\"}",
                    toolStatus = ToolCallStatus.Success,
                    diff = diffText,
                    editPath = resolvedTargetPath,
                    editReviewStatus = EditReviewStatus.Pending,
                )
            )
            markChanged()
            refreshOpenEditorTab(hostId, resolvedTargetPath)
        }
    }

    private fun refreshOpenEditorTab(hostId: String?, resolvedPath: String) {
        val tabs = MainActivity.instance?.viewModel?.editorTabs ?: return
        tabs.forEach { tab ->
            val tabFile = tab.file ?: return@forEach
            val matches =
                if (hostId != null) {
                    val sshFile = tabFile as? SshFileObject
                    sshFile?.hostId == hostId && sshFile.remotePath == resolvedPath
                } else {
                    tabFile.getAbsolutePath() == resolvedPath
                }
            if (matches) {
                tab.refresh()
            }
        }
    }

    private fun mapAcpToolStatus(status: String?): ToolCallStatus =
        when (status?.lowercase()) {
            "completed",
            "done",
            "success" -> ToolCallStatus.Success
            "failed",
            "error" -> ToolCallStatus.Failed
            "denied",
            "cancelled",
            "canceled" -> ToolCallStatus.Denied
            else -> ToolCallStatus.Running
        }

    private fun formatAcpToolArgs(rawInput: String?): String {
        val trimmed = rawInput?.trim().orEmpty()
        if (trimmed.isEmpty()) return "{}"
        if (trimmed.startsWith("{")) return trimmed
        val escaped = trimmed.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
        return "{\"input\":\"$escaped\"}"
    }

    private companion object {
        /** How deep sub-agents may nest: 1 is a direct child of the main agent. */
        const val MAX_AGENT_DEPTH = 2

        const val TAG = "XedAI"

        const val SNIPPET_CHARS = 500
    }
}

private const val SUB_AGENT_SYSTEM_PROMPT =
    "You are a sub-agent working on a single focused task for the main assistant. " +
        "You cannot ask the user questions: if something is ambiguous, pick the most reasonable " +
        "interpretation, carry on, and say what you assumed. Use the available tools to do the work, " +
        "then finish with a concise report - what you found or changed, the exact file paths " +
        "involved, and anything the main assistant needs in order to continue. Do not pad the report."
