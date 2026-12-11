package com.rk.lsp

import android.content.Context
import androidx.core.net.toUri
import com.rk.activities.main.MainViewModel
import com.rk.activities.main.session.EditorManager
import com.rk.editor.TextActionItem
import com.rk.file.FileObject
import com.rk.file.toFileObject
import com.rk.file.toFileWrapper
import com.rk.resources.drawables
import com.rk.resources.getDrawable
import com.rk.resources.getString
import com.rk.resources.strings
import com.rk.search.CodeItem
import com.rk.search.utils.SnippetBuilder
import com.rk.tabs.editor.EditorTab
import com.rk.utils.logError
import com.rk.utils.terminalToHostFile
import com.rk.utils.toast
import io.github.rosemoe.sora.lsp.editor.LspEventManager
import io.github.rosemoe.sora.lsp.editor.getOption
import io.github.rosemoe.sora.lsp.events.EventType
import io.github.rosemoe.sora.lsp.events.document.applyEdits
import io.github.rosemoe.sora.lsp.events.format.fullFormatting
import io.github.rosemoe.sora.lsp.events.format.rangeFormatting
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.eclipse.lsp4j.FormattingOptions
import org.eclipse.lsp4j.Range

suspend fun EditorManager.jumpToPosition(file: FileObject, projectRoot: FileObject?, range: Range) {
    jumpToPosition(
        file = file,
        projectRoot = projectRoot,
        lineStart = range.start.line,
        charStart = range.start.character,
        lineEnd = range.end.line,
        charEnd = range.end.character,
    )
}

private fun resolveLspTargetFile(sourceFile: FileObject?, rawUri: String): FileObject {
    if (sourceFile is com.rk.file.SshFileObject) {
        val parsedPath = runCatching { rawUri.toUri().path }.getOrNull() ?: rawUri.removePrefix("file://")
        return com.rk.file.SshFileObject(
            hostId = sourceFile.hostId,
            remotePath = parsedPath,
            isDir = false,
            hostLabel = sourceFile.hostLabel,
        )
    }
    val hostPath = terminalToHostFile(rawUri).path
    val uri = hostPath.toUri()
    return if (uri.scheme == null) File(hostPath).toFileWrapper() else uri.toFileObject(true)
}

fun goToDefinition(scope: CoroutineScope, context: Context, viewModel: MainViewModel, editorTab: EditorTab) {
    scope.launch(Dispatchers.Default) {
        runCatching {
            val baseLspConnector = editorTab.lspConnector!!
            val editorState = editorTab.editorState

            val eitherDefinitions = baseLspConnector.requestDefinition()
            val definitions = if (eitherDefinitions.isLeft) eitherDefinitions.left else eitherDefinitions.right

            if (definitions.isEmpty()) {
                toast(strings.no_definitions_found)
                return@launch
            }

            // If only one definition exists, immediately view definition
            if (definitions.size == 1) {
                val range =
                    if (eitherDefinitions.isLeft) eitherDefinitions.left[0].range
                    else eitherDefinitions.right[0].targetSelectionRange
                val uriString =
                    if (eitherDefinitions.isLeft) eitherDefinitions.left[0].uri
                    else eitherDefinitions.right[0].targetUri
                val targetFile = resolveLspTargetFile(editorTab.file, uriString)

                scope.launch { viewModel.editorManager.jumpToPosition(targetFile, editorTab.projectRoot, range) }
                return@launch
            }

            // If multiple definitions exist, ask user which one to view
            withContext(Dispatchers.Main) {
                val snippetBuilder = SnippetBuilder(context)
                editorState.findingsItems =
                    List(definitions.size) { index ->
                        val range =
                            if (eitherDefinitions.isLeft) eitherDefinitions.left[index].range
                            else eitherDefinitions.right[index].targetSelectionRange
                        val uriString =
                            if (eitherDefinitions.isLeft) eitherDefinitions.left[index].uri
                            else eitherDefinitions.right[index].targetUri
                        val targetFile = resolveLspTargetFile(editorTab.file, uriString)

                        val snippetResult = snippetBuilder.generateLspSnippet(viewModel, targetFile, range)
                        CodeItem(
                            snippet = snippetResult,
                            file = targetFile,
                            line = range.start.line,
                            column = range.start.character,
                            onClick = {
                                scope.launch {
                                    viewModel.editorManager.jumpToPosition(targetFile, editorTab.projectRoot, range)
                                }
                            },
                        )
                    }
            }
            editorState.findingsTitle = strings.go_to_definition.getString()
            editorState.findingsDescription = strings.go_to_definition_desc.getString()
            editorState.showFindingsDialog = true
        }
            .onFailure {
                logError(it)
                toast(strings.find_definitions_error)
            }
    }
}

fun goToReferences(scope: CoroutineScope, context: Context, viewModel: MainViewModel, editorTab: EditorTab) {
    scope.launch(Dispatchers.Default) {
        runCatching {
            val baseLspConnector = editorTab.lspConnector!!
            val editorState = editorTab.editorState

            val references = baseLspConnector.requestReferences()

            if (references.isEmpty()) {
                toast(strings.no_references_found)
                return@launch
            }

            // If only one reference exists, immediately view reference
            if (references.size == 1) {
                val range = references[0]!!.range
                val targetFile = resolveLspTargetFile(editorTab.file, references[0]!!.uri)

                scope.launch { viewModel.editorManager.jumpToPosition(targetFile, editorTab.projectRoot, range) }
                return@launch
            }

            // If multiple references exist, ask user which one to view
            withContext(Dispatchers.Main) {
                val snippetBuilder = SnippetBuilder(context)
                editorState.findingsItems = references.mapNotNull { reference ->
                    val range = reference?.range ?: return@mapNotNull null
                    val targetFile = resolveLspTargetFile(editorTab.file, reference.uri)

                    val snippetResult = snippetBuilder.generateLspSnippet(viewModel, targetFile, range)
                    CodeItem(
                        snippet = snippetResult,
                        file = targetFile,
                        line = range.start.line,
                        column = range.start.character,
                        onClick = {
                            scope.launch {
                                viewModel.editorManager.jumpToPosition(targetFile, editorTab.projectRoot, range)
                            }
                        },
                    )
                }
            }
            editorState.findingsTitle = strings.go_to_references.getString()
            editorState.findingsDescription = strings.go_to_references_desc.getString()
            editorState.showFindingsDialog = true
        }
            .onFailure {
                logError(it)
                toast(strings.find_references_error)
            }
    }
}

fun renameSymbol(scope: CoroutineScope, editorTab: EditorTab) {
    scope.launch(Dispatchers.Default) {
        runCatching {
            var currentName = ""

            val file = editorTab.file!!
            val baseLspConnector = editorTab.lspConnector!!
            val editorState = editorTab.editorState
            val editor = editorState.editor.get()!!

            if (baseLspConnector.isPrepareRenameSymbolSupported()) {
                val prepareRename = baseLspConnector.requestPrepareRename()

                if (prepareRename == null) {
                    toast(strings.cannot_rename_symbol)
                    return@launch
                }

                if (prepareRename.isFirst && prepareRename.first!!.start.line == prepareRename.first!!.end.line) {
                    currentName =
                        editor.text
                            .getLineString(prepareRename.first!!.start.line)
                            .substring(prepareRename.first!!.start.character, prepareRename.first!!.end.character)
                }

                if (prepareRename.isSecond) {
                    currentName = prepareRename.second!!.placeholder
                }

                if (prepareRename.isThird && editor.cursor.range.start.line == editor.cursor.range.end.line) {
                    currentName =
                        editor.text
                            .getLineString(editor.cursor.range.start.line)
                            .substring(editor.cursor.range.start.column, editor.cursor.range.end.column)
                }
            }

            editorState.renameValue = currentName
            editorState.showRenameDialog = true
            editorState.renameConfirm = { newName ->
                scope.launch(Dispatchers.Default) {
                    runCatching {
                        val editor = editorState.editor.get()!!
                        val workspaceEdit = baseLspConnector.requestRename(newName)

                        // TODO: Handle documentChanges too
                        val changes = workspaceEdit.changes

                        // Edits only supported in currently opened file
                        // TODO: Support edits in other files
                        if (changes.size > 1) {
                            toast(strings.rename_symbol_multiple_files)
                            return@launch
                        }

                        val key =
                            if (file is com.rk.file.SshFileObject) File(file.remotePath).toURI().toString()
                            else file.toUri().toString()
                        val edits = (changes[key] ?: changes.values.firstOrNull())!!
                        baseLspConnector.getEventManager()!!.emitAsync(EventType.applyEdits) {
                            put("edits", edits)
                            put(editor.text)
                        }
                    }
                        .onFailure {
                            logError(it)
                            toast(strings.rename_symbol_error)
                        }
                }
            }
        }
            .onFailure {
                logError(it)
                toast(strings.rename_symbol_error)
            }
    }
}

fun applyFormattingOptions(eventManager: LspEventManager, editorTab: EditorTab) {
    val editor = editorTab.editorState.editor.get() ?: return
    val formattingOptions = eventManager.getOption<FormattingOptions>()!!
    formattingOptions.tabSize = editor.tabWidth
    formattingOptions.isInsertSpaces = !editor.editorLanguage.useTab()
    formattingOptions.isInsertFinalNewline = editor.insertFinalNewline
    formattingOptions.isTrimTrailingWhitespace = editor.trimTrailingWhitespace
}

suspend fun formatDocumentSuspend(editorTab: EditorTab) {
    runCatching {
        val baseLspConnector = editorTab.lspConnector!!
        val editorState = editorTab.editorState
        val editor = editorState.editor.get()!!
        val eventManager = baseLspConnector.getEventManager()!!

        applyFormattingOptions(eventManager, editorTab)

        eventManager.emitAsync(EventType.fullFormatting, editor.text)
    }
        .onFailure {
            logError(it)
            toast(strings.format_document_error)
        }
}

fun formatDocumentRange(scope: CoroutineScope, editorTab: EditorTab) {
    scope.launch(Dispatchers.Default) {
        runCatching {
            val baseLspConnector = editorTab.lspConnector!!
            val editorState = editorTab.editorState
            val editor = editorState.editor.get()!!
            val eventManager = baseLspConnector.getEventManager()!!

            applyFormattingOptions(eventManager, editorTab)

            eventManager.emitAsync(EventType.rangeFormatting) {
                put("text", editor.text)
                put("range", editor.cursor.range)
            }
        }
            .onFailure {
                logError(it)
                toast(strings.format_selection_error)
            }
    }
}

/** Returns a list of registerable LSP text actions. */
fun createLspTextActions(
    scope: CoroutineScope,
    context: Context,
    viewModel: MainViewModel,
    editorTab: EditorTab,
): List<TextActionItem> {
    fun isUrlSelected(): Boolean {
        return editorTab.editorState.editor.get()?.isUrlSelected() == true
    }

    val goToDefinition =
        TextActionItem(
            title = strings.go_to_definition.getString(context),
            icon = drawables.jump_to_element.getDrawable(context)!!,
            shouldShow = { _ -> !isUrlSelected() && editorTab.lspConnector?.isGoToDefinitionSupported() == true },
        ) { _ ->
            goToDefinition(scope, context, viewModel, editorTab)
        }

    val goToReferences =
        TextActionItem(
            title = strings.go_to_references.getString(context),
            icon = drawables.manage_search.getDrawable(context)!!,
            shouldShow = { _ -> !isUrlSelected() && editorTab.lspConnector?.isGoToReferencesSupported() == true },
        ) { _ ->
            goToReferences(scope, context, viewModel, editorTab)
        }

    val renameSymbol =
        TextActionItem(
            title = strings.rename_symbol.getString(context),
            icon = drawables.edit_note.getDrawable(context)!!,
            shouldShow = { editor ->
                !isUrlSelected() && editor.isEditable && editorTab.lspConnector?.isRenameSymbolSupported() == true
            },
        ) { _ ->
            renameSymbol(scope, editorTab)
        }

    return listOf(goToDefinition, goToReferences, renameSymbol)
}
