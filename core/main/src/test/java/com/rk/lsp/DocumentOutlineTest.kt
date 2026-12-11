package com.rk.lsp

import org.junit.Assert.assertEquals
import org.junit.Test

class DocumentOutlineTest {
    @Test
    fun `extracts Kotlin and Java declarations`() {
        val kotlinSource =
            """
            package example
            data class User(val id: Int)
            interface Repository {
                suspend fun load(id: Int): User
            }
            fun main() {}
            """
                .trimIndent()

        val symbols = extractFallbackOutline(kotlinSource, "kt")
        assertEquals(listOf("User", "Repository", "load", "main"), symbols.map { it.name })
        assertEquals(listOf("class", "iface", "fn", "fn"), symbols.map { it.kind })
    }

    @Test
    fun `extracts Rust, TypeScript, Python, and Markdown symbols`() {
        val rustSource =
            """
            pub struct ServerConfig { port: u16 }
            pub async fn start_server() {}
            """
                .trimIndent()
        assertEquals(listOf("ServerConfig", "start_server"), extractFallbackOutline(rustSource, "rs").map { it.name })

        val tsSource =
            """
            export interface AuthToken { token: string }
            export const refresh = async () => {}
            """
                .trimIndent()
        assertEquals(listOf("AuthToken", "refresh"), extractFallbackOutline(tsSource, "ts").map { it.name })

        val pySource =
            """
            class Worker:
                def run_task(self):
                    pass
            """
                .trimIndent()
        assertEquals(listOf("Worker", "run_task"), extractFallbackOutline(pySource, "py").map { it.name })

        val mdSource =
            """
            # Title
            ## Setup
            ### SSH Config
            """
                .trimIndent()
        val mdSymbols = extractFallbackOutline(mdSource, "md")
        assertEquals(listOf("Title", "Setup", "SSH Config"), mdSymbols.map { it.name })
        assertEquals(listOf(0, 1, 2), mdSymbols.map { it.depth })
    }
}
