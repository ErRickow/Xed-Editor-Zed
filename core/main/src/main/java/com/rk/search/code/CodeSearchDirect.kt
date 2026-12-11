package com.rk.search.code

import android.content.Context
import com.rk.activities.main.MainViewModel
import com.rk.file.FileObject
import com.rk.search.CodeItem
import com.rk.search.utils.GitIgnoreHierarchy
import com.rk.search.utils.GlobExcluder
import com.rk.search.utils.SearchUtils
import com.rk.settings.Settings
import com.rk.utils.logError
import java.nio.charset.Charset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.withContext

/** Code search using filesystem traversal with optional Regex, Whole Word, and .gitignore filtering. */
class CodeSearchDirect(
    private val context: Context,
    private val projectRoot: FileObject,
    private val mainViewModel: MainViewModel,
    private val fileMaskFilter: (String) -> Boolean,
    private val excluder: GlobExcluder,
    private val ignoreCase: Boolean,
    private val regex: Boolean = false,
    private val wholeWord: Boolean = false,
    private val respectGitIgnore: Boolean = true,
    private val openPaths: Set<String>,
) : CodeSearchStrategy {

    companion object {
        private const val MAX_CHUNK_SIZE = 1_000_000 // 1 MB limit per column
    }

    override fun search(query: String): Flow<CodeItem> = channelFlow {
        withContext(Dispatchers.IO) {
            try {
                searchRecursively(
                    parent = projectRoot,
                    parentRelPath = "",
                    ignoreHierarchy = GitIgnoreHierarchy(),
                    isResultHidden = false,
                    query = query,
                    sendFn = { send(it) },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logError(e, "Error during direct code search")
            }
        }
    }

    private suspend fun searchRecursively(
        parent: FileObject,
        parentRelPath: String,
        ignoreHierarchy: GitIgnoreHierarchy,
        isResultHidden: Boolean,
        query: String,
        sendFn: suspend (CodeItem) -> Unit,
    ) {
        try {
            val childFiles = parent.listFiles()
            val nextHierarchy =
                if (respectGitIgnore) {
                    val gitIgnoreFile = childFiles.firstOrNull { it.isFile() && it.getName() == ".gitignore" }
                    if (gitIgnoreFile != null) {
                        val content = runCatching { gitIgnoreFile.readText() }.getOrNull()
                        if (!content.isNullOrBlank()) {
                            ignoreHierarchy.withAdditionalMatcher(parentRelPath, content)
                        } else {
                            ignoreHierarchy
                        }
                    } else {
                        ignoreHierarchy
                    }
                } else {
                    ignoreHierarchy
                }

            for (file in childFiles) {
                currentCoroutineContext().ensureActive()

                val path = file.getAbsolutePath()
                if (path in openPaths) continue

                val fileName = file.getName()
                val relPath = if (parentRelPath.isEmpty()) fileName else "$parentRelPath/$fileName"

                if (respectGitIgnore && nextHierarchy.isIgnored(relPath, file.isDirectory())) continue

                val fileExt = file.getExtension()
                if (file.isFile() && !fileMaskFilter(fileExt)) continue

                if (excluder.isExcluded(path)) continue

                val isHidden = fileName.startsWith(".") || isResultHidden
                if (isHidden && !Settings.show_hidden_files_search) continue

                if (file.isDirectory()) {
                    searchRecursively(file, relPath, nextHierarchy, isHidden, query, sendFn)
                    continue
                }

                if (!SearchUtils.isFileSearchable(file)) continue
                val charset = Charset.forName(Settings.encoding)

                file.useInputStream { inputStream ->
                    inputStream.bufferedReader(charset).useLines { lineSequence ->
                        lineSequence.forEachIndexed { lineIndex, line ->
                            val chunks = line.chunked(MAX_CHUNK_SIZE)
                            chunks.forEachIndexed { chunkIndex, chunk ->
                                val matches =
                                    SearchUtils.findAllMatches(
                                        text = chunk,
                                        query = query,
                                        ignoreCase = ignoreCase,
                                        regex = regex,
                                        wholeWord = wholeWord,
                                    )
                                for (match in matches) {
                                    currentCoroutineContext().ensureActive()
                                    val absoluteCharIndex = (chunkIndex * MAX_CHUNK_SIZE) + match.start
                                    currentCoroutineContext().ensureActive()
                                    sendFn(
                                        SearchUtils.createCodeItem(
                                            context = context,
                                            mainViewModel = mainViewModel,
                                            text = chunk,
                                            charIndex = absoluteCharIndex,
                                            query = query,
                                            file = file,
                                            projectRoot = projectRoot,
                                            lineIndex = lineIndex,
                                            matchLength = match.length,
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logError(e, "Error during recursive file search")
        }
    }
}
