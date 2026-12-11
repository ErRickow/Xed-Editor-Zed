package com.rk.search.file

import com.rk.file.FileObject
import com.rk.file.SshFileObject
import com.rk.remote.SshSessionManager
import com.rk.search.FuzzyMatcher
import com.rk.search.index.FileMeta
import com.rk.search.utils.GlobExcluder
import com.rk.settings.Settings
import com.rk.utils.logError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

class FileSearchRemote(
    private val excluder: GlobExcluder,
    private val respectGitIgnore: Boolean,
) : FileSearchStrategy {

    override suspend fun search(query: String, projectRoot: FileObject): List<FileMeta> =
        withContext(Dispatchers.IO) {
            val sshRoot = projectRoot as? SshFileObject ?: return@withContext emptyList()
            val results = mutableListOf<FileMeta>()

            try {
                val rgFlags = mutableListOf("--files", "-g", "!.git")
                if (!respectGitIgnore) rgFlags.add("--no-ignore")
                if (Settings.show_hidden_files_search) rgFlags.add("--hidden")

                val findCmd =
                    if (Settings.show_hidden_files_search) {
                        "find . -maxdepth 8 -not -path '*/.git*' -type f"
                    } else {
                        "find . -maxdepth 8 -not -path '*/.*' -type f"
                    }

                val cmd = "if command -v rg >/dev/null 2>&1; then rg ${rgFlags.joinToString(" ")}; else $findCmd; fi"
                val execResult = SshSessionManager.exec(sshRoot.hostId, cmd, cwd = sshRoot.remotePath)
                val rootBase = sshRoot.remotePath.trimEnd('/')

                for (rawLine in execResult.stdout.lineSequence()) {
                    currentCoroutineContext().ensureActive()
                    val relPath = rawLine.trim().removePrefix("./")
                    if (relPath.isEmpty()) continue
                    if (!Settings.show_hidden_files_search && relPath.split('/').any { it.startsWith(".") }) continue

                    val fullRemotePath =
                        if (rootBase.isEmpty() || rootBase == "/") "/$relPath" else "$rootBase/$relPath"
                    if (excluder.isExcluded(fullRemotePath)) continue

                    if (query.isBlank() || FuzzyMatcher.matchPath(query, relPath) != null) {
                        val fileName = relPath.substringAfterLast('/')
                        results.add(
                            FileMeta(
                                path = "ssh://${sshRoot.hostId}$fullRemotePath",
                                fileName = fileName,
                                lastModified = 0L,
                                size = 0L,
                            )
                        )
                    }
                    if (results.size >= 2000) break
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logError(e, "Error during remote SSH file search")
            }

            results
        }
}
