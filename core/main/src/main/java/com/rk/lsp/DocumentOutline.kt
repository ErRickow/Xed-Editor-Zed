package com.rk.lsp

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rk.activities.main.MainViewModel
import com.rk.commands.EditorActionContext
import com.rk.commands.EditorCommand
import com.rk.commands.KeyCombination
import com.rk.components.GlobalDialogs
import com.rk.components.XedDialog
import com.rk.icons.Icon
import com.rk.resources.drawables
import com.rk.search.FuzzyMatcher
import com.rk.tabs.editor.EditorTab
import io.github.rosemoe.sora.event.SelectionChangeEvent
import java.util.Locale
import org.eclipse.lsp4j.DocumentSymbol
import org.eclipse.lsp4j.SymbolKind

data class OutlineSymbol(
    val name: String,
    val kind: String,
    val detail: String? = null,
    val line: Int,
    val column: Int = 0,
    val depth: Int = 0,
)

private fun SymbolKind?.shortLabel(): String =
    when (this) {
        SymbolKind.File -> "file"
        SymbolKind.Module,
        SymbolKind.Namespace,
        SymbolKind.Package -> "mod"
        SymbolKind.Class -> "class"
        SymbolKind.Method -> "method"
        SymbolKind.Property -> "prop"
        SymbolKind.Field -> "field"
        SymbolKind.Constructor -> "ctor"
        SymbolKind.Enum -> "enum"
        SymbolKind.Interface -> "iface"
        SymbolKind.Function -> "fn"
        SymbolKind.Variable -> "var"
        SymbolKind.Constant -> "const"
        SymbolKind.Struct -> "struct"
        SymbolKind.Object -> "obj"
        SymbolKind.TypeParameter -> "type"
        else -> "sym"
    }

private fun flattenDocumentSymbols(
    symbol: DocumentSymbol,
    depth: Int,
    output: MutableList<OutlineSymbol>,
) {
    val pos = symbol.selectionRange?.start ?: symbol.range?.start
    output.add(
        OutlineSymbol(
            name = symbol.name,
            kind = symbol.kind.shortLabel(),
            detail = symbol.detail?.takeIf { it.isNotBlank() },
            line = pos?.line ?: 0,
            column = pos?.character ?: 0,
            depth = depth,
        )
    )
    symbol.children?.forEach { child -> flattenDocumentSymbols(child, depth + 1, output) }
}

suspend fun loadDocumentOutline(tab: EditorTab): List<OutlineSymbol> {
    val lspSymbols =
        tab.lspConnector?.let { connector -> runCatching { connector.requestDocumentSymbols() }.getOrNull() }.orEmpty()
    if (lspSymbols.isNotEmpty()) {
        val result = mutableListOf<OutlineSymbol>()
        lspSymbols.forEach { either ->
            if (either.isRight && either.right != null) {
                flattenDocumentSymbols(either.right, 0, result)
            } else if (either.isLeft && either.left != null) {
                val info = either.left
                val start = info.location?.range?.start
                result.add(
                    OutlineSymbol(
                        name = info.name,
                        kind = info.kind.shortLabel(),
                        detail = info.containerName?.takeIf { it.isNotBlank() },
                        line = start?.line ?: 0,
                        column = start?.character ?: 0,
                        depth = 0,
                    )
                )
            }
        }
        if (result.isNotEmpty()) return result
    }

    val text = tab.editorState.editor.get()?.text?.toString() ?: tab.editorState.content?.toString().orEmpty()
    val ext = tab.file?.getExtension()?.lowercase(Locale.ROOT) ?: tab.fallbackExtension.lowercase(Locale.ROOT)
    return extractFallbackOutline(text, ext)
}

fun extractFallbackOutline(content: String, extension: String): List<OutlineSymbol> {
    if (content.isBlank()) return emptyList()
    val ext = extension.lowercase(Locale.ROOT)
    val symbols = mutableListOf<OutlineSymbol>()

    val mdHeading = Regex("^(#{1,4})\\s+(.+?)\\s*#*$")
    val kotlinClass =
        Regex(
            "^\\s*(?:(?:public|private|protected|internal|abstract|open|sealed|data|value|annotation|enum|final|static|inner)\\s+)*(class|interface|object|enum\\s+class|record)\\s+([A-Za-z_][A-Za-z0-9_]*)"
        )
    val kotlinFun =
        Regex(
            "^\\s*(?:(?:public|private|protected|internal|override|open|final|abstract|suspend|inline|operator|infix|tailrec|external|actual|expect)\\s+)*fun\\s+(?:<[^>]+>\\s*)?(?:[A-Za-z0-9_?.<>]+\\.)?([A-Za-z_][A-Za-z0-9_]*)\\s*\\("
        )
    val javaMethod =
        Regex(
            "^\\s*(?:(?:public|private|protected|static|final|abstract|synchronized|default)\\s+)+(?:<[^>]+>\\s*)?[A-Za-z0-9_<>\\[\\],.?]+\\s+([A-Za-z_][A-Za-z0-9_]*)\\s*\\([^;]*\\)\\s*(?:throws\\s+[^{]+)?\\{?\\s*$"
        )
    val rustDecl =
        Regex(
            "^\\s*(?:pub(?:\\s*\\([^)]*\\))?\\s+)?(?:async\\s+|unsafe\\s+|const\\s+|extern\\s+(?:\"[^\"]+\"\\s+)?)*(fn|struct|enum|trait|impl|mod|type)\\s+(?:<[^>]+>\\s*)?([A-Za-z_][A-Za-z0-9_]*)"
        )
    val jsTypeOrFunc =
        Regex(
            "^\\s*(?:export\\s+(?:default\\s+)?)?(?:async\\s+)?(function\\*?|class|interface|type|enum)\\s+([A-Za-z_\$][A-Za-z0-9_\$]*)"
        )
    val jsArrowConst =
        Regex(
            "^\\s*(?:export\\s+)?(?:const|let|var)\\s+([A-Za-z_\$][A-Za-z0-9_\$]*)\\s*=\\s*(?:async\\s+)?(?:\\([^)]*\\)|[A-Za-z_\$][A-Za-z0-9_\$]*)\\s*=>"
        )
    val pythonDecl = Regex("^(\\s*)(?:async\\s+)?(def|class)\\s+([A-Za-z_][A-Za-z0-9_]*)")
    val goFunc = Regex("^func\\s+(?:\\([^)]+\\)\\s*)?([A-Za-z_][A-Za-z0-9_]*)\\s*(?:\\[[^\\]]+\\])?\\s*\\(")
    val goType = Regex("^type\\s+([A-Za-z_][A-Za-z0-9_]*)\\s+(struct|interface)")
    val cType = Regex("^\\s*(?:typedef\\s+)?(class|struct|enum|namespace)\\s+([A-Za-z_][A-Za-z0-9_]*)")
    val cFunc = Regex("^(?:[A-Za-z_][A-Za-z0-9_*:<>&\\s]+)\\s+([A-Za-z_][A-Za-z0-9_:]*)\\s*\\([^;]*\\)\\s*\\{?\\s*$")

    val ignoredJavaKeywords = setOf("if", "for", "while", "switch", "catch", "synchronized", "return")

    content.lineSequence().forEachIndexed { lineIdx, rawLine ->
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("//") || trimmed.startsWith("/*") || trimmed.startsWith("*")) {
            return@forEachIndexed
        }
        val indentDepth = (rawLine.takeWhile { it == ' ' || it == '\t' }.length / 4).coerceIn(0, 3)

        when (ext) {
            "md",
            "markdown",
            "mdx" -> {
                mdHeading.matchEntire(trimmed)?.let { m ->
                    val level = m.groupValues[1].length
                    val title = m.groupValues[2].trim()
                    symbols.add(OutlineSymbol(name = title, kind = "H$level", line = lineIdx, depth = level - 1))
                }
            }

            "kt",
            "kts",
            "java" -> {
                val typeMatch = kotlinClass.find(rawLine)
                if (typeMatch != null) {
                    val kw = typeMatch.groupValues[1].replace(Regex("\\s+"), " ")
                    val kind = if (kw == "interface") "iface" else if (kw.startsWith("enum")) "enum" else kw
                    symbols.add(
                        OutlineSymbol(
                            name = typeMatch.groupValues[2],
                            kind = kind,
                            line = lineIdx,
                            column = rawLine.indexOf(typeMatch.groupValues[2]).coerceAtLeast(0),
                            depth = indentDepth,
                        )
                    )
                    return@forEachIndexed
                }
                val funMatch = kotlinFun.find(rawLine)
                if (funMatch != null) {
                    symbols.add(
                        OutlineSymbol(
                            name = funMatch.groupValues[1],
                            kind = "fn",
                            line = lineIdx,
                            column = rawLine.indexOf(funMatch.groupValues[1]).coerceAtLeast(0),
                            depth = indentDepth,
                        )
                    )
                    return@forEachIndexed
                }
                if (ext == "java") {
                    javaMethod.matchEntire(rawLine)?.let { m ->
                        val methodName = m.groupValues[1]
                        if (methodName !in ignoredJavaKeywords) {
                            symbols.add(
                                OutlineSymbol(
                                    name = methodName,
                                    kind = "method",
                                    line = lineIdx,
                                    column = rawLine.indexOf(methodName).coerceAtLeast(0),
                                    depth = indentDepth,
                                )
                            )
                        }
                    }
                }
            }

            "rs" -> {
                rustDecl.find(rawLine)?.let { m ->
                    val kind =
                        when (m.groupValues[1]) {
                            "trait" -> "trait"
                            "struct" -> "struct"
                            "enum" -> "enum"
                            "impl" -> "impl"
                            "mod" -> "mod"
                            "type" -> "type"
                            else -> "fn"
                        }
                    symbols.add(
                        OutlineSymbol(
                            name = m.groupValues[2],
                            kind = kind,
                            line = lineIdx,
                            column = rawLine.indexOf(m.groupValues[2]).coerceAtLeast(0),
                            depth = indentDepth,
                        )
                    )
                }
            }

            "js",
            "jsx",
            "ts",
            "tsx",
            "mjs",
            "cjs" -> {
                val decl = jsTypeOrFunc.find(rawLine)
                if (decl != null) {
                    val kw = decl.groupValues[1]
                    val kind =
                        when {
                            kw.startsWith("function") -> "fn"
                            kw == "interface" -> "iface"
                            else -> kw
                        }
                    symbols.add(
                        OutlineSymbol(
                            name = decl.groupValues[2],
                            kind = kind,
                            line = lineIdx,
                            column = rawLine.indexOf(decl.groupValues[2]).coerceAtLeast(0),
                            depth = indentDepth,
                        )
                    )
                    return@forEachIndexed
                }
                jsArrowConst.find(rawLine)?.let { arrow ->
                    symbols.add(
                        OutlineSymbol(
                            name = arrow.groupValues[1],
                            kind = "fn",
                            line = lineIdx,
                            column = rawLine.indexOf(arrow.groupValues[1]).coerceAtLeast(0),
                            depth = indentDepth,
                        )
                    )
                }
            }

            "py",
            "pyw" -> {
                pythonDecl.find(rawLine)?.let { m ->
                    val depth = (m.groupValues[1].length / 4).coerceIn(0, 3)
                    val kind = if (m.groupValues[2] == "def") "fn" else "class"
                    symbols.add(
                        OutlineSymbol(
                            name = m.groupValues[3],
                            kind = kind,
                            line = lineIdx,
                            column = rawLine.indexOf(m.groupValues[3]).coerceAtLeast(0),
                            depth = depth,
                        )
                    )
                }
            }

            "go" -> {
                goType.find(rawLine)?.let { m ->
                    symbols.add(
                        OutlineSymbol(
                            name = m.groupValues[1],
                            kind = m.groupValues[2],
                            line = lineIdx,
                            column = rawLine.indexOf(m.groupValues[1]).coerceAtLeast(0),
                        )
                    )
                    return@forEachIndexed
                }
                goFunc.find(rawLine)?.let { m ->
                    symbols.add(
                        OutlineSymbol(
                            name = m.groupValues[1],
                            kind = "fn",
                            line = lineIdx,
                            column = rawLine.indexOf(m.groupValues[1]).coerceAtLeast(0),
                        )
                    )
                }
            }

            "c",
            "h",
            "cpp",
            "hpp",
            "cc",
            "hh" -> {
                cType.find(rawLine)?.let { m ->
                    symbols.add(
                        OutlineSymbol(
                            name = m.groupValues[2],
                            kind = m.groupValues[1],
                            line = lineIdx,
                            column = rawLine.indexOf(m.groupValues[2]).coerceAtLeast(0),
                            depth = indentDepth,
                        )
                    )
                    return@forEachIndexed
                }
                if (!trimmed.startsWith("#") && indentDepth == 0) {
                    cFunc.matchEntire(rawLine)?.let { m ->
                        val fnName = m.groupValues[1]
                        if (fnName !in ignoredJavaKeywords) {
                            symbols.add(
                                OutlineSymbol(
                                    name = fnName,
                                    kind = "fn",
                                    line = lineIdx,
                                    column = rawLine.indexOf(fnName).coerceAtLeast(0),
                                )
                            )
                        }
                    }
                }
            }

            else -> {
                val fallback =
                    kotlinClass.find(rawLine)
                        ?: kotlinFun.find(rawLine)
                        ?: rustDecl.find(rawLine)
                        ?: jsTypeOrFunc.find(rawLine)
                if (fallback != null && fallback.groupValues.size >= 3) {
                    val symName = fallback.groupValues[2]
                    symbols.add(
                        OutlineSymbol(
                            name = symName,
                            kind = fallback.groupValues[1].take(6),
                            line = lineIdx,
                            column = rawLine.indexOf(symName).coerceAtLeast(0),
                            depth = indentDepth,
                        )
                    )
                }
            }
        }
    }
    return symbols
}

@Composable
fun SymbolOutlineDialog(viewModel: MainViewModel, onDismiss: () -> Unit) {
    val activeTab = viewModel.currentVisibleTab as? EditorTab
    if (activeTab == null) {
        onDismiss()
        return
    }

    var query by remember { mutableStateOf("") }
    var symbols by remember(activeTab) { mutableStateOf<List<OutlineSymbol>?>(null) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(activeTab) { symbols = loadDocumentOutline(activeTab) }
    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }

    val filteredSymbols by
        remember(symbols, query) {
            derivedStateOf {
                val all = symbols.orEmpty()
                val trimmed = query.trim()
                if (trimmed.isEmpty()) {
                    all
                } else {
                    all.mapNotNull { sym -> FuzzyMatcher.match(trimmed, sym.name)?.let { sym to it.score } }
                        .sortedByDescending { it.second }
                        .map { it.first }
                }
            }
        }

    XedDialog(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth()) {
            TextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Go to symbol in ${activeTab.title}...") },
                singleLine = true,
                colors =
                    TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            when {
                symbols == null -> {
                    Text(
                        text = "Loading symbols...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }

                filteredSymbols.isEmpty() -> {
                    Text(
                        text = if (query.isBlank()) "No symbols found in file." else "No matching symbols.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }

                else -> {
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                        items(filteredSymbols) { sym ->
                            Row(
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .clickable {
                                            val editor = activeTab.editorState.editor.get()
                                            if (editor != null) {
                                                val maxLine = (editor.text.lineCount - 1).coerceAtLeast(0)
                                                val validLine = sym.line.coerceIn(0, maxLine)
                                                val maxCol = editor.text.getColumnCount(validLine)
                                                val validCol = sym.column.coerceIn(0, maxCol)
                                                editor.setSelectionRegion(
                                                    validLine,
                                                    validCol,
                                                    validLine,
                                                    validCol,
                                                    SelectionChangeEvent.CAUSE_SEARCH,
                                                )
                                                editor.ensureSelectionVisible()
                                            }
                                            onDismiss()
                                        }
                                        .padding(
                                            start = (14 + sym.depth * 12).dp,
                                            end = 14.dp,
                                            top = 9.dp,
                                            bottom = 9.dp,
                                        ),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier =
                                        Modifier.clip(RoundedCornerShape(4.dp))
                                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                            .padding(horizontal = 5.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = sym.kind,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Text(
                                    text = sym.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = "L${sym.line + 1}",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

class GoToSymbolCommand : EditorCommand() {
    override val id: String = "editor.go_to_symbol"

    override fun getLabel(): String = "Go to Symbol in Editor"

    override fun execute(context: EditorActionContext) {
        GlobalDialogs.symbolOutlineDialog.value = true
    }

    override fun getIcon(): Icon = Icon.ResourceIcon(drawables.jump_to_element)

    override val defaultKeybinds: KeyCombination =
        KeyCombination(keyCode = KeyEvent.KEYCODE_O, ctrl = true, shift = true)
}
