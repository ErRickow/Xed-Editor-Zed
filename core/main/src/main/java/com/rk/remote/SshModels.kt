package com.rk.remote

import android.app.Activity
import com.rk.settings.Preference
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

@Serializable
enum class SshAuthType {
    PASSWORD,
    PRIVATE_KEY,
}

@Serializable
data class SshHostConfig(
    val id: String,
    val name: String,
    val host: String,
    val port: Int = 22,
    val username: String,
    val authType: SshAuthType = SshAuthType.PASSWORD,
    val password: String = "",
    val privateKeyPath: String = "",
    val privateKeyPem: String = "",
    val passphrase: String = "",
    val defaultPath: String = "~",
    val strictHostKeyChecking: Boolean = false,
    val extraEnv: Map<String, String> = emptyMap(),
) {
    fun displayLabel(): String = name.trim().ifEmpty { "$username@$host" }
}

data class SshExecResult(
    val stdout: String,
    val stderr: String,
    val exitCode: Int,
)

object SshShellUtils {
    private val envNameRegex = Regex("^[A-Za-z_][A-Za-z0-9_]*$")

    fun shellQuote(value: String): String {
        if (value.isEmpty()) return "''"
        return "'" + value.replace("'", "'\\''") + "'"
    }

    fun buildEnvAndCwdPrefix(cwd: String? = null, env: Map<String, String> = emptyMap()): String {
        val parts = mutableListOf<String>()
        env.forEach { (key, value) ->
            if (envNameRegex.matches(key)) {
                parts.add("export $key=${shellQuote(value)}")
            }
        }
        val trimmedCwd = cwd?.trim().orEmpty()
        if (trimmedCwd.isNotEmpty() && trimmedCwd != "~") {
            parts.add("cd ${shellQuote(trimmedCwd)}")
        }
        return if (parts.isEmpty()) "" else parts.joinToString(" && ") + " && "
    }

    fun buildCommand(
        command: List<String>,
        cwd: String? = null,
        env: Map<String, String> = emptyMap(),
        useExec: Boolean = false,
    ): String {
        require(command.isNotEmpty()) { "Command cannot be empty" }
        val prefix = buildEnvAndCwdPrefix(cwd, env)
        val cmdWords = command.joinToString(" ") { shellQuote(it) }
        val execPrefix = if (useExec) "exec " else ""
        return "$prefix$execPrefix$cmdWords"
    }

    fun buildWrappedShellCommand(
        rawShellCommand: String,
        cwd: String? = null,
        env: Map<String, String> = emptyMap(),
    ): String {
        val prefix = buildEnvAndCwdPrefix(cwd, env)
        return "$prefix$rawShellCommand"
    }

    fun normalizeRemotePath(raw: String): String {
        val normalizedSlashes = raw.trim().replace('\\', '/').replace(Regex("/+"), "/")
        if (normalizedSlashes.isEmpty() || normalizedSlashes == "/") return "/"
        val withLeading = if (normalizedSlashes.startsWith("/")) normalizedSlashes else "/$normalizedSlashes"
        return withLeading.trimEnd('/').ifEmpty { "/" }
    }

    fun parseSshUri(absolutePath: String): Pair<String, String>? {
        if (!absolutePath.startsWith("ssh://")) return null
        val rest = absolutePath.removePrefix("ssh://")
        if (rest.isEmpty()) return null
        val slashIndex = rest.indexOf('/')
        return if (slashIndex == -1) {
            rest.takeIf { it.isNotBlank() }?.let { it to "/" }
        } else {
            val hostId = rest.substring(0, slashIndex)
            if (hostId.isBlank()) return null
            hostId to normalizeRemotePath(rest.substring(slashIndex))
        }
    }
}

object SshRegistry {
    private const val PREF_HOSTS_KEY = "ssh_remote_hosts_json"
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _hosts = MutableStateFlow<List<SshHostConfig>>(loadStored())
    val hosts: StateFlow<List<SshHostConfig>> = _hosts.asStateFlow()

    fun allHosts(): List<SshHostConfig> {
        val current = loadStored()
        if (_hosts.value != current) {
            _hosts.value = current
        }
        return current
    }

    fun find(id: String): SshHostConfig? = allHosts().firstOrNull { it.id == id }

    fun save(config: SshHostConfig) {
        val sanitized =
            config.copy(
                name = config.name.trim(),
                host = config.host.trim(),
                port = config.port.coerceIn(1, 65535),
                username = config.username.trim(),
                privateKeyPath = config.privateKeyPath.trim(),
                defaultPath = config.defaultPath.trim().ifEmpty { "~" },
            )
        val updated = allHosts().filterNot { it.id == sanitized.id } + sanitized
        persist(updated)
    }

    fun delete(id: String) {
        val updated = allHosts().filterNot { it.id == id }
        persist(updated)
    }

    fun newConfig(): SshHostConfig =
        SshHostConfig(
            id = "ssh-${UUID.randomUUID().toString().take(8)}",
            name = "",
            host = "",
            port = 22,
            username = "",
        )

    private fun loadStored(): List<SshHostConfig> {
        val raw = runCatching { Preference.getString(PREF_HOSTS_KEY, "") }.getOrDefault("")
        if (raw.isBlank()) return emptyList()
        return runCatching { json.decodeFromString(ListSerializer(SshHostConfig.serializer()), raw) }
            .getOrDefault(emptyList())
    }

    private fun persist(list: List<SshHostConfig>) {
        val encoded = json.encodeToString(ListSerializer(SshHostConfig.serializer()), list)
        Preference.setString(PREF_HOSTS_KEY, encoded)
        _hosts.value = list
    }
}

object SshTerminalLauncher {
    var handler: ((activity: Activity, hostId: String, remotePath: String) -> Unit)? = null

    fun open(activity: Activity, hostId: String, remotePath: String = "~"): Boolean {
        val callback = handler ?: return false
        callback(activity, hostId, remotePath)
        return true
    }
}
