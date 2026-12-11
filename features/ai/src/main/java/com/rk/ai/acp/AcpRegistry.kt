package com.rk.ai.acp

import com.rk.exec.ubuntuProcess
import com.rk.settings.Preference
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer

object AcpRegistry {
    const val DEFAULT_AGENT_ID = "claude-code-acp"
    private const val PREF_AGENTS_KEY = "ai_acp_agents_json"

    private val builtinPresets =
        listOf(
            AcpAgentConfig(
                id = "claude-code-acp",
                name = "Claude Code (ACP)",
                command = "claude-code-acp",
                args = emptyList(),
                runInUbuntu = true,
                isBuiltinPreset = true,
            ),
            AcpAgentConfig(
                id = "gemini-acp",
                name = "Gemini CLI (ACP)",
                command = "gemini",
                args = listOf("--experimental-acp"),
                runInUbuntu = true,
                isBuiltinPreset = true,
            ),
            AcpAgentConfig(
                id = "codex-acp",
                name = "Codex (ACP)",
                command = "codex-acp",
                args = emptyList(),
                runInUbuntu = true,
                isBuiltinPreset = true,
            ),
            AcpAgentConfig(
                id = "opencode-acp",
                name = "OpenCode (ACP)",
                command = "opencode",
                args = listOf("acp"),
                runInUbuntu = true,
                isBuiltinPreset = true,
            ),
        )

    fun allAgents(): List<AcpAgentConfig> {
        val stored = loadStored()
        val storedById = stored.associateBy { it.id }
        val mergedBuiltins = builtinPresets.map { preset -> storedById[preset.id] ?: preset }
        val custom = stored.filter { item -> builtinPresets.none { it.id == item.id } }
        return mergedBuiltins + custom
    }

    fun find(id: String): AcpAgentConfig? = allAgents().firstOrNull { it.id == id }

    fun save(config: AcpAgentConfig) {
        val sanitized =
            config.copy(
                name = config.name.trim().ifEmpty { config.command.trim() },
                command = config.command.trim(),
                args = config.args.map { it.trim() }.filter { it.isNotEmpty() },
                isBuiltinPreset = builtinPresets.any { it.id == config.id },
            )
        val updated = loadStored().filterNot { it.id == sanitized.id }.toMutableList().apply { add(sanitized) }
        saveStored(updated)
    }

    fun delete(id: String) {
        val updated = loadStored().filterNot { it.id == id }
        saveStored(updated)
    }

    fun newCustomSpec(): AcpAgentConfig =
        AcpAgentConfig(
            id = "acp-${UUID.randomUUID().toString().take(8)}",
            name = "",
            command = "",
            args = emptyList(),
            env = emptyMap(),
            runInUbuntu = true,
            isBuiltinPreset = false,
        )

    suspend fun launchTransport(
        config: AcpAgentConfig,
        workingDir: String,
        remoteHostId: String? = null,
    ): ProcessAcpTransport {
        val cmd = config.command.trim()
        require(cmd.isNotEmpty()) { "ACP agent command cannot be empty." }

        val process =
            when {
                remoteHostId != null -> {
                    com.rk.remote.SshSessionManager.openExecProcess(
                        hostId = remoteHostId,
                        command = listOf(cmd) + config.args,
                        cwd = workingDir,
                        env = config.env,
                    )
                }
                config.runInUbuntu -> {
                    ubuntuProcess(
                        workingDir = workingDir,
                        command = listOf(cmd) + config.args,
                        extraEnv = config.env,
                    )
                }
                else -> {
                    withContext(Dispatchers.IO) {
                        val builder = ProcessBuilder(listOf(cmd) + config.args)
                        val workDirFile = File(workingDir)
                        if (workDirFile.isDirectory) {
                            builder.directory(workDirFile)
                        }
                        builder.environment().putAll(config.env)
                        builder.start()
                    }
                }
            }
        return ProcessAcpTransport(process)
    }

    private fun loadStored(): List<AcpAgentConfig> {
        val raw = runCatching { Preference.getString(PREF_AGENTS_KEY, "") }.getOrDefault("")
        if (raw.isBlank()) return emptyList()
        return runCatching { AcpProtocol.json.decodeFromString(ListSerializer(AcpAgentConfig.serializer()), raw) }
            .getOrDefault(emptyList())
    }

    private fun saveStored(configs: List<AcpAgentConfig>) {
        val encoded = AcpProtocol.json.encodeToString(ListSerializer(AcpAgentConfig.serializer()), configs)
        Preference.setString(PREF_AGENTS_KEY, encoded)
    }
}
