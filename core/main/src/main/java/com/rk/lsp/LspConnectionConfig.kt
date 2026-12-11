package com.rk.lsp

import io.github.rosemoe.sora.lsp.client.connection.StreamConnectionProvider

fun interface ConnectionProviderFactory {
    fun create(instance: LspServerInstance): BaseLspConnectionProvider
}

abstract class BaseLspConnectionProvider(protected val instance: LspServerInstance) : StreamConnectionProvider

sealed interface LspConnectionConfig {
    fun providerFactory(): ConnectionProviderFactory

    data class Socket(val host: String = "localhost", val port: Int) : LspConnectionConfig {
        override fun providerFactory() = ConnectionProviderFactory { SocketConnection(port, host, it) }
    }

    data class Process(val command: Array<String>) : LspConnectionConfig {
        override fun providerFactory() = ConnectionProviderFactory { ProcessConnection(command, it) }

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (javaClass != other?.javaClass) return false

            other as Process

            return command.contentEquals(other.command)
        }

        override fun hashCode(): Int {
            return command.contentHashCode()
        }
    }

    data class AndroidProcess(val command: Array<String>) : LspConnectionConfig {
        override fun providerFactory() = ConnectionProviderFactory { AndroidProcessConnection(command, it) }

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (javaClass != other?.javaClass) return false

            other as AndroidProcess

            return command.contentEquals(other.command)
        }

        override fun hashCode(): Int {
            return command.contentHashCode()
        }
    }

    data class SshProcess(val hostId: String, val command: Array<String>, val remoteCwd: String) : LspConnectionConfig {
        override fun providerFactory() = ConnectionProviderFactory {
            SshProcessConnection(hostId, command, remoteCwd, it)
        }

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (javaClass != other?.javaClass) return false
            other as SshProcess
            return hostId == other.hostId && remoteCwd == other.remoteCwd && command.contentEquals(other.command)
        }

        override fun hashCode(): Int {
            var result = hostId.hashCode()
            result = 31 * result + command.contentHashCode()
            result = 31 * result + remoteCwd.hashCode()
            return result
        }
    }

    data class Custom(val provider: ConnectionProviderFactory) : LspConnectionConfig {
        override fun providerFactory() = provider
    }
}
