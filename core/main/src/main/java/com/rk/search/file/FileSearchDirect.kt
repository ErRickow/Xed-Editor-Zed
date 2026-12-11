package com.rk.search.file

import com.rk.file.FileObject
import com.rk.search.FuzzyMatcher
import com.rk.search.index.FileMeta
import com.rk.search.utils.GitIgnoreHierarchy
import com.rk.search.utils.GlobExcluder
import com.rk.settings.Settings
import com.rk.utils.logError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** File search using filesystem traversal. Slower but doesn't require index. */
class FileSearchDirect(
    private val excluder: GlobExcluder,
    private val respectGitIgnore: Boolean = true,
) : FileSearchStrategy {
    override suspend fun search(query: String, projectRoot: FileObject): List<FileMeta> =
        withContext(Dispatchers.IO) {
            val results = mutableListOf<FileMeta>()

            suspend fun searchRecursively(
                parent: FileObject,
                parentRelPath: String,
                ignoreHierarchy: GitIgnoreHierarchy,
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
                        if (excluder.isExcluded(path)) continue

                        val fileName = file.getName()
                        val relPath = if (parentRelPath.isEmpty()) fileName else "$parentRelPath/$fileName"
                        if (respectGitIgnore && nextHierarchy.isIgnored(relPath, file.isDirectory())) continue

                        val isHidden = fileName.startsWith(".")
                        if (isHidden && !Settings.show_hidden_files_search) continue

                        if (query.isBlank() || FuzzyMatcher.matchPath(query, relPath) != null) {
                            results.add(
                                // Last modified and size do not matter here, as they're only used for indexing
                                FileMeta(
                                    path = path,
                                    fileName = fileName,
                                    lastModified = 0,
                                    size = 0,
                                )
                            )
                        }

                        if (file.isDirectory()) {
                            searchRecursively(file, relPath, nextHierarchy)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logError(e, "Error during file search")
                }
            }

            searchRecursively(projectRoot, "", GitIgnoreHierarchy())
            results
        }
}
