package com.rk.lsp

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rk.activities.main.MainViewModel
import com.rk.commands.ActionContext
import com.rk.commands.GlobalCommand
import com.rk.commands.KeyCombination
import com.rk.components.GlobalDialogs
import com.rk.components.XedDialog
import com.rk.icons.Icon
import com.rk.resources.drawables
import com.rk.tabs.editor.EditorDiagnosticItem
import com.rk.tabs.editor.EditorTab
import com.rk.theme.yellowStatus
import io.github.rosemoe.sora.event.SelectionChangeEvent
import io.github.rosemoe.sora.lang.diagnostic.DiagnosticRegion

private data class WorkspaceDiagnosticEntry(
    val tab: EditorTab,
    val item: EditorDiagnosticItem,
)

@Composable
fun DiagnosticsDialog(viewModel: MainViewModel, onDismiss: () -> Unit) {
    var activeFileOnly by remember { mutableStateOf(true) }
    val currentTab = viewModel.currentVisibleTab as? EditorTab
    val allTabs = viewModel.editorTabs

    val entries =
        remember(activeFileOnly, currentTab, allTabs) {
            val targetTabs =
                if (activeFileOnly) {
                    listOfNotNull(currentTab)
                } else {
                    allTabs
                }
            targetTabs
                .flatMap { tab -> tab.editorState.diagnosticsList.map { diag -> WorkspaceDiagnosticEntry(tab, diag) } }
                .sortedWith(compareByDescending<WorkspaceDiagnosticEntry> { it.item.severity }.thenBy { it.item.line })
        }

    val errorCount = entries.count { it.item.severity == DiagnosticRegion.SEVERITY_ERROR }
    val warningCount = entries.count { it.item.severity == DiagnosticRegion.SEVERITY_WARNING }

    XedDialog(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = "Diagnostics",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "$errorCount errors, $warningCount warnings",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = activeFileOnly,
                        onClick = { activeFileOnly = true },
                        label = { Text("Active File", fontSize = 11.sp) },
                    )
                    FilterChip(
                        selected = !activeFileOnly,
                        onClick = { activeFileOnly = false },
                        label = { Text("All Open", fontSize = 11.sp) },
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            if (entries.isEmpty()) {
                Text(
                    text = "No diagnostics reported.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                    items(entries) { entry ->
                        val isError = entry.item.severity == DiagnosticRegion.SEVERITY_ERROR
                        val isWarning = entry.item.severity == DiagnosticRegion.SEVERITY_WARNING
                        val tintColor =
                            when {
                                isError -> MaterialTheme.colorScheme.error
                                isWarning -> MaterialTheme.colorScheme.yellowStatus
                                else -> MaterialTheme.colorScheme.primary
                            }
                        Row(
                            modifier =
                                Modifier.fillMaxWidth()
                                    .clickable {
                                        val tabIndex = viewModel.tabs.indexOf(entry.tab)
                                        if (tabIndex >= 0) {
                                            viewModel.tabManager.setCurrentTab(tabIndex)
                                        }
                                        val editor = entry.tab.editorState.editor.get()
                                        if (editor != null) {
                                            val maxLine = (editor.text.lineCount - 1).coerceAtLeast(0)
                                            val validLine = entry.item.line.coerceIn(0, maxLine)
                                            val maxCol = editor.text.getColumnCount(validLine)
                                            val validCol = entry.item.column.coerceIn(0, maxCol)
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
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(
                                painter = painterResource(if (isError) drawables.error else drawables.info),
                                contentDescription = null,
                                tint = tintColor,
                                modifier = Modifier.padding(top = 2.dp).size(15.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.item.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(top = 3.dp),
                                ) {
                                    Text(
                                        text = entry.tab.title,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Box(
                                        modifier =
                                            Modifier.clip(RoundedCornerShape(4.dp))
                                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                                .padding(horizontal = 4.dp, vertical = 1.dp)
                                    ) {
                                        Text(
                                            text = "${entry.item.line + 1}:${entry.item.column + 1}",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        }
    }
}

class ShowDiagnosticsCommand : GlobalCommand() {
    override val id: String = "global.show_diagnostics"

    override fun getLabel(): String = "Show Diagnostics"

    override fun execute(context: ActionContext) {
        GlobalDialogs.diagnosticsDialog.value = true
    }

    override fun getIcon(): Icon = Icon.ResourceIcon(drawables.error)

    override val defaultKeybinds: KeyCombination =
        KeyCombination(keyCode = KeyEvent.KEYCODE_M, ctrl = true, shift = true)
}
