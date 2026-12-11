package com.rk.search.code

import android.content.Context
import com.rk.activities.main.MainViewModel
import com.rk.file.SshFileObject
import com.rk.remote.SshSessionManager
import com.rk.remote.SshShellUtils
import com.rk.search.CodeItem
import com.rk.search.utils.GlobExcluder
import com.rk.search.utils.SearchUtils
import com.rk.settings.Settings
import com.rk.utils.logError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow

internal data class ParsedRemoteMatchLine(
    val relativePath: String,
    val lineOneBased: Int,
    val lineText: String,
)

internal fun parseRemoteSearchLine(line: String): ParsedRemoteMatchLine? {
    val firstColon = line.indexOf(':')
    if (firstColon <= 0) return null
    val secondColon = line.indexOf(':', firstColon + 1)
    if (secondColon <= firstColon + 1) return null

    val rawPath = line.substring(0, firstColon).removePrefix("./")
    val lineNum = line.substring(firstColon + 1, secondColon).toIntOrNull() ?: return null
    if (lineNum < 1) return null
    val content = line.substring(secondColon + 1)
    return ParsedRemoteMatchLine(relativePath = rawPath, lineOneBased = lineNum, lineText = content)
}

class CodeSearchRemote(
    private val context: Context,
    private val projectRoot: SshFileObject,
    private val mainViewModel: MainViewModel,
    private val fileMaskFilter: (String) -> Boolean,
    private val excluder: GlobExcluder,
    private val ignoreCase: Boolean,
    private val regex: Boolean,
    private val wholeWord: Boolean,
    private val respectGitIgnore: Boolean,
    private val openPaths: Set<String>,
) : CodeSearchStrategy {

    override fun search(query: String): Flow<CodeItem> = channelFlow {
        try {
            val rgFlags = mutableListOf("--line-number", "--no-heading", "--color=never")
            if (ignoreCase) rgFlags.add("-i")
            if (wholeWord) rgFlags.add("-w")
            if (!regex) rgFlags.add("-F")
            if (!respectGitIgnore) rgFlags.add("--no-ignore")
            if (Settings.show_hidden_files_search) rgFlags.add("--hidden")
            rgFlags.add("-g")
            rgFlags.add("!.git")

            val quotedQuery = SshShellUtils.shellQuote(query)
            val rgCmd = "rg ${rgFlags.joinToString(" ")} -- $quotedQuery ."

            val grepFlags = mutableListOf("-rn", "--binary-files=without-match", "--exclude-dir=.git")
            if (ignoreCase) grepFlags.add("-i")
            if (wholeWord) grepFlags.add("-w")
            grepFlags.add(if (regex) "-E" else "-F")
            val grepCmd = "grep ${grepFlags.joinToString(" ")} -e $quotedQuery ."

            val combinedCmd = "if command -v rg >/dev/null 2>&1; then $rgCmd; else $grepCmd; fi"
            val result = SshSessionManager.exec(projectRoot.hostId, combinedCmd, cwd = projectRoot.remotePath)

            val rootBase = projectRoot.remotePath.trimEnd('/')
            val fileCache = mutableMapOf<String, SshFileObject>()

            for (rawLine in result.stdout.lineSequence()) {
                currentCoroutineContext().ensureActive()
                val parsed = parseRemoteSearchLine(rawLine) ?: continue
                val remotePath =
                    if (rootBase.isEmpty() || rootBase == "/") "/${parsed.relativePath}"
                    else "$rootBase/${parsed.relativePath}"

                val sshFile =
                    fileCache.getOrPut(remotePath) {
                        SshFileObject(
                            hostId = projectRoot.hostId,
                            remotePath = remotePath,
                            isDir = false,
                            hostLabel = projectRoot.hostLabel,
                        )
                    }

                val absPath = sshFile.getAbsolutePath()
                if (absPath in openPaths) continue
                if (!fileMaskFilter(sshFile.getExtension())) continue
                if (excluder.isExcluded(remotePath)) continue

                val matches =
                    SearchUtils.findAllMatches(
                        text = parsed.lineText,
                        query = query,
                        ignoreCase = ignoreCase,
                        regex = regex,
                        wholeWord = wholeWord,
                    )

                for (match in matches) {
                    currentCoroutineContext().ensureActive()
                    send(
                        SearchUtils.createCodeItem(
                            context = context,
                            mainViewModel = mainViewModel,
                            text = parsed.lineText,
                            charIndex = match.start,
                            query = query,
                            file = sshFile,
                            projectRoot = projectRoot,
                            lineIndex = parsed.lineOneBased - 1,
                            matchLength = match.length,
                        )
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logError(e, "Error during remote SSH code search")
        }
    }
}
