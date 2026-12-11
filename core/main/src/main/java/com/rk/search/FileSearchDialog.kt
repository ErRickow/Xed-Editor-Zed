package com.rk.search

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rk.activities.main.MainViewModel
import com.rk.components.XedDialog
import com.rk.components.compose.utils.addIf
import com.rk.file.FileObject
import com.rk.file.toFileWrapper
import com.rk.filetree.FileIcon
import com.rk.filetree.getAppropriateName
import com.rk.resources.fillPlaceholders
import com.rk.resources.strings
import com.rk.tabs.editor.EditorTab
import com.rk.utils.getFileColor
import com.rk.utils.rememberNumberFormatter
import java.io.File

@Composable
fun FileSearchDialog(
    mainViewModel: MainViewModel,
    searchViewModel: SearchViewModel,
    projectFile: FileObject,
    onFinish: () -> Unit,
    onSelect: (FileObject, FileObject) -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    val context = LocalContext.current

    val fileSearchQuery by searchViewModel.fileSearchQuery.collectAsStateWithLifecycle()
    val isSearchingFiles by searchViewModel.isSearchingFiles.collectAsStateWithLifecycle()
    val fileSearchResults by searchViewModel.fileSearchResults.collectAsStateWithLifecycle()
    val isIndexingMap by searchViewModel.isIndexing.collectAsStateWithLifecycle()
    val isIndexingProject = isIndexingMap[projectFile] == true

    val editorTab = mainViewModel.currentVisibleTab as? EditorTab
    var queryText by remember {
        mutableStateOf(editorTab?.editorState?.editor?.get()?.getSelectedText() ?: fileSearchQuery)
    }

    LaunchedEffect(queryText) { searchViewModel.setFileSearchQuery(queryText) }

    LaunchedEffect(isIndexingProject, fileSearchQuery) { searchViewModel.launchFileSearch(context, projectFile) }

    val rankedResults by
        remember(fileSearchResults, fileSearchQuery, projectFile) {
            derivedStateOf {
                val rootPrefix = projectFile.getAbsolutePath().trimEnd('/') + "/"
                val trimmed = fileSearchQuery.trim()
                if (trimmed.isEmpty()) {
                    fileSearchResults.map { it to emptyList<Int>() }
                } else {
                    fileSearchResults
                        .mapNotNull { fileMeta ->
                            val relativePath = fileMeta.path.removePrefix(rootPrefix)
                            FuzzyMatcher.matchPath(trimmed, relativePath)?.let { match ->
                                Triple(fileMeta, match.score, match.matchedIndices)
                            }
                        }
                        .sortedByDescending { it.second }
                        .map { it.first to it.third }
                }
            }
        }

    val viewportHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    XedDialog(onDismissRequest = onFinish, modifier = Modifier.imePadding()) {
        Column(modifier = Modifier.animateContentSize().height(viewportHeight * 0.78f)) {
            TextField(
                value = queryText,
                onValueChange = { queryText = it },
                singleLine = true,
                keyboardOptions = KeyboardOptions.Default.copy(imeAction = ImeAction.Go),
                keyboardActions =
                    KeyboardActions(
                        onGo = {
                            rankedResults.firstOrNull()?.first?.let { topMatch ->
                                onFinish()
                                val target =
                                    com.rk.file.SshFileObject.fromAbsolutePath(topMatch.path, isDir = false)
                                        ?: File(topMatch.path).toFileWrapper()
                                onSelect(projectFile, target)
                            }
                        }
                    ),
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                },
                trailingIcon = {
                    if (queryText.isNotEmpty()) {
                        IconButton(onClick = { queryText = "" }, modifier = Modifier.size(28.dp)) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(strings.close),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                },
                colors =
                    TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                placeholder = { Text(text = stringResource(strings.enter_name)) },
            )

            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier =
                    Modifier.fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(vertical = 6.dp, horizontal = 14.dp),
            ) {
                if (isIndexingProject || isSearchingFiles) {
                    CircularProgressIndicator(modifier = Modifier.size(10.dp), strokeWidth = 2.dp)
                }
                val numberFormatter = rememberNumberFormatter()
                val resultCount by remember { derivedStateOf { numberFormatter.format(rankedResults.size) } }
                Text(
                    text =
                        stringResource(
                                when {
                                    isIndexingProject -> strings.indexing
                                    rankedResults.isNotEmpty() -> strings.results
                                    else -> strings.no_results
                                }
                            )
                            .fillPlaceholders(resultCount),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = projectFile.getAppropriateName(),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)

            LaunchedEffect(Unit) { focusRequester.requestFocus() }

            LazyColumn(modifier = Modifier.padding(vertical = 4.dp)) {
                itemsIndexed(items = rankedResults, key = { _, item -> item.first.path }) {
                    index,
                    (meta, matchedIndices) ->
                    Box(modifier = Modifier.animateItem()) {
                        val itemFile =
                            remember(meta.path) {
                                com.rk.file.SshFileObject.fromAbsolutePath(meta.path, isDir = false)
                                    ?: File(meta.path).toFileWrapper()
                            }
                        SearchItem(
                            fileObject = itemFile,
                            projectFile = projectFile,
                            matchedIndices = matchedIndices,
                            isHighlighted = index == 0 && fileSearchQuery.isNotBlank(),
                            onDismissRequest = onFinish,
                            onSelect = onSelect,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SearchItem(
    fileObject: FileObject,
    projectFile: FileObject,
    matchedIndices: List<Int> = emptyList(),
    isHighlighted: Boolean = false,
    onDismissRequest: () -> Unit,
    onSelect: (FileObject, FileObject) -> Unit,
) {
    val isHidden = fileObject.getName().startsWith(".") || fileObject.getAbsolutePath().contains("/.")
    val fileNameColor = getFileColor(fileObject) ?: Color.Unspecified
    val highlightColor = MaterialTheme.colorScheme.primary

    val rootPrefix = projectFile.getAbsolutePath().trimEnd('/') + "/"
    val relativePath = fileObject.getAbsolutePath().removePrefix(rootPrefix)
    val lastSlash = relativePath.lastIndexOf('/')
    val fileNameStart = if (lastSlash == -1) 0 else lastSlash + 1
    val fileName = fileObject.getAppropriateName()
    val relativeDir = if (lastSlash > 0) relativePath.substring(0, lastSlash) else ""

    val highlightedName =
        remember(fileName, matchedIndices, highlightColor) {
            val fileMatchedSet =
                matchedIndices.mapNotNull { index -> (index - fileNameStart).takeIf { it in fileName.indices } }.toSet()
            buildAnnotatedString {
                append(fileName)
                fileMatchedSet.forEach { idx ->
                    addStyle(
                        style = SpanStyle(color = highlightColor, fontWeight = FontWeight.SemiBold),
                        start = idx,
                        end = idx + 1,
                    )
                }
            }
        }

    val highlightedPath =
        remember(relativeDir, matchedIndices, highlightColor) {
            val dirMatchedSet = matchedIndices.filter { it in relativeDir.indices }.toSet()
            buildAnnotatedString {
                append(relativeDir)
                dirMatchedSet.forEach { idx ->
                    addStyle(
                        style = SpanStyle(color = highlightColor, fontWeight = FontWeight.SemiBold),
                        start = idx,
                        end = idx + 1,
                    )
                }
            }
        }

    val topHighlightColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier.fillMaxWidth()
                .addIf(isHighlighted) { background(topHighlightColor) }
                .clickable(
                    enabled = true,
                    onClick = {
                        onDismissRequest()
                        onSelect(projectFile, fileObject)
                    },
                )
                .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Box(modifier = Modifier.addIf(isHidden) { alpha(0.5f) }) { FileIcon(file = fileObject) }

        Column(modifier = Modifier.padding(start = 10.dp)) {
            Text(
                text = highlightedName,
                color = fileNameColor,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (relativeDir.isNotEmpty()) {
                Text(
                    text = highlightedPath,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
