package com.rk.search.utils

import android.content.Context
import androidx.lifecycle.viewModelScope
import com.rk.activities.main.MainViewModel
import com.rk.file.FileObject
import com.rk.search.CodeItem
import com.rk.settings.Settings
import com.rk.utils.hasBinaryChars
import com.rk.utils.isBinaryExtension
import com.rk.utils.logError
import java.io.InputStreamReader
import java.nio.charset.Charset
import java.util.regex.Pattern
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class TextMatch(val start: Int, val end: Int) {
    val length: Int
        get() = (end - start).coerceAtLeast(0)
}

object SearchUtils {
    private const val MAX_FILE_SIZE_SEARCH = 10_000_000 // 10 MB limit

    /** Checks whether a file is suitable for text search (under 10 MB and non-binary). */
    suspend fun isFileSearchable(file: FileObject): Boolean {
        if (file.length() > MAX_FILE_SIZE_SEARCH) return false

        val ext = file.getExtension()
        if (isBinaryExtension(ext)) return false

        val charset = Charset.forName(Settings.encoding)

        val isBinary =
            withContext(Dispatchers.IO) {
                try {
                    file.useInputStream { stream ->
                        val buffer = CharArray(1024)
                        val charsRead = InputStreamReader(stream, charset).read(buffer, 0, buffer.size)
                        if (charsRead <= 0) return@useInputStream false
                        val sample = String(buffer, 0, charsRead)
                        hasBinaryChars(sample)
                    }
                } catch (e: Exception) {
                    logError(e)
                    true
                }
            }
        return !isBinary
    }

    fun compileSearchRegex(
        query: String,
        ignoreCase: Boolean,
        regex: Boolean,
        wholeWord: Boolean,
    ): Regex {
        val corePattern = if (regex) query else Pattern.quote(query)
        val wrapped =
            if (wholeWord) {
                "\\b(?:$corePattern)\\b"
            } else {
                corePattern
            }
        val options = if (ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet()
        return Regex(wrapped, options)
    }

    fun findAllMatches(
        text: String,
        query: String,
        ignoreCase: Boolean,
        regex: Boolean = false,
        wholeWord: Boolean = false,
    ): List<TextMatch> {
        if (query.isEmpty()) return emptyList()
        if (!regex && !wholeWord) {
            return findAllIndices(text, query, ignoreCase).map { TextMatch(it, it + query.length) }
        }

        val compiled = compileSearchRegex(query, ignoreCase, regex, wholeWord)
        val matches = mutableListOf<TextMatch>()
        var searchFrom = 0
        while (searchFrom <= text.length) {
            val found = compiled.find(text, searchFrom) ?: break
            val start = found.range.first
            val endExclusive = found.range.last + 1
            matches.add(TextMatch(start, endExclusive))
            searchFrom = if (endExclusive > start) endExclusive else start + 1
        }
        return matches
    }

    fun findAllIndices(text: String, query: String, ignoreCase: Boolean): List<Int> {
        if (query.isEmpty()) return emptyList()
        val indices = mutableListOf<Int>()
        var currentIndex = 0

        while (currentIndex < text.length) {
            val index = text.indexOf(query, currentIndex, ignoreCase)
            if (index == -1) break

            indices.add(index)
            currentIndex = index + query.length
        }

        return indices
    }

    suspend fun createCodeItem(
        context: Context,
        mainViewModel: MainViewModel,
        text: String,
        charIndex: Int,
        query: String,
        file: FileObject,
        projectRoot: FileObject,
        lineIndex: Int,
        isOpen: Boolean = false,
        matchLength: Int = query.length,
    ): CodeItem {
        val safeEnd = (charIndex + matchLength).coerceAtMost(text.length).coerceAtLeast(charIndex)
        val snippetResult =
            SnippetBuilder(context)
                .generateSnippet(
                    text = text,
                    highlight = Highlight(charIndex, safeEnd),
                    fileExt = file.getExtension(),
                )

        return CodeItem(
            snippet = snippetResult,
            file = file,
            line = lineIndex,
            column = charIndex,
            isOpen = isOpen,
            onClick = {
                mainViewModel.viewModelScope.launch {
                    mainViewModel.editorManager.jumpToPosition(
                        file = file,
                        projectRoot = projectRoot,
                        lineStart = lineIndex,
                        charStart = charIndex,
                        lineEnd = lineIndex,
                        charEnd = safeEnd,
                    )
                }
            },
        )
    }
}
