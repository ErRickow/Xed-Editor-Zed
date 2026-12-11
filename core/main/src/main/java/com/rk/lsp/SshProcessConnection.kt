package com.rk.lsp

import android.util.Log
import com.rk.remote.SshSessionManager
import com.rk.settings.Settings
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class SshProcessConnection(
    private val hostId: String,
    private val cmd: Array<String>,
    private val remoteCwd: String,
    instance: LspServerInstance,
) : BaseLspConnectionProvider(instance) {

    private var process: Process? = null
    private var loggingInput: InputStream? = null
    private var loggingOutput: OutputStream? = null
    private var scope: CoroutineScope? = null

    override val inputStream: InputStream
        get() = loggingInput ?: throw IllegalStateException("SSH LSP process not running")

    override val outputStream: OutputStream
        get() = loggingOutput ?: throw IllegalStateException("SSH LSP process not running")

    override val isClosed: Boolean
        get() = process == null || process?.isAlive == false

    override fun start() {
        if (process != null) return
        scope = CoroutineScope(Dispatchers.IO)
        runBlocking {
            process =
                SshSessionManager.openExecProcess(
                    hostId = hostId,
                    command = cmd.toList(),
                    cwd = remoteCwd,
                )
        }

        loggingInput =
            LoggingInputStream(process!!.inputStream) { json ->
                Log.d("SshProcessConnection", "[stdout] $json")
                if (Settings.record_rpc) {
                    instance.addLog(LspLogEntry(MessageSource.RPC, null, "-> $json"))
                }
            }
        loggingOutput =
            LoggingOutputStream(process!!.outputStream) { json ->
                Log.d("SshProcessConnection", "[stdin] $json")
                if (Settings.record_rpc) {
                    instance.addLog(LspLogEntry(MessageSource.RPC, null, "<- $json"))
                }
            }

        scope!!.launch {
            runCatching {
                process!!.errorStream.bufferedReader().forEachLine { line ->
                    Log.e("SshProcessConnection", "[stderr] $line")
                    instance.addLog(LspLogEntry(MessageSource.Runtime, null, line))
                }
            }
        }
    }

    override fun close() {
        scope?.cancel()
        scope = null
        process?.destroy()
        process = null
        loggingInput = null
        loggingOutput = null
    }
}
