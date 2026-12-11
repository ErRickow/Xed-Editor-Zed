package com.rk.search.file

import android.content.Context
import com.rk.file.FileObject
import com.rk.search.FuzzyMatcher
import com.rk.search.index.FileMeta
import com.rk.search.index.IndexDatabase
import com.rk.utils.logError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** File search using indexed database. Fast, but requires index to be built. */
class FileSearchIndexed(private val context: Context) : FileSearchStrategy {
    override suspend fun search(query: String, projectRoot: FileObject): List<FileMeta> =
        withContext(Dispatchers.IO) {
            try {
                val rootPrefix = projectRoot.getAbsolutePath().trimEnd('/') + "/"
                val allFiles = IndexDatabase.getDatabase(context, projectRoot).fileMetaDao().getAll()
                if (query.isBlank()) {
                    allFiles.sortedBy { it.fileName.lowercase() }.take(200)
                } else {
                    allFiles
                        .mapNotNull { fileMeta ->
                            val relativePath = fileMeta.path.removePrefix(rootPrefix)
                            FuzzyMatcher.matchPath(query, relativePath)?.let { match -> fileMeta to match.score }
                        }
                        .sortedByDescending { it.second }
                        .take(200)
                        .map { it.first }
                }
            } catch (e: Exception) {
                logError(e, "Error searching file index")
                emptyList()
            }
        }
}
