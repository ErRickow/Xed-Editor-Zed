package com.rk.activities.main.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rk.activities.main.MainActivity
import com.rk.activities.main.MainViewModel
import com.rk.commands.ActionContext
import com.rk.commands.CommandProvider
import com.rk.components.GlobalDialogs
import com.rk.drawer.DrawerViewModel
import com.rk.file.FileObject
import com.rk.file.FileTypeManager
import com.rk.file.FileWrapper
import com.rk.file.SshFileObject
import com.rk.filetree.FileTreeTab
import com.rk.filetree.getAppropriateName
import com.rk.remote.SshSessionManager
import com.rk.remote.SshShellUtils
import com.rk.resources.drawables
import com.rk.resources.strings
import com.rk.tabs.base.Tab
import com.rk.tabs.editor.EditorTab
import com.rk.theme.yellowStatus
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun ZedShortcutBadge(shortcut: String, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier =
            modifier
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .border(width = 1.dp, color = MaterialTheme.colorScheme.outlineVariant, shape = shape)
                .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = shortcut,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
fun ZedTopBarTitle(viewModel: MainViewModel, modifier: Modifier = Modifier) {
    val activity = LocalActivity.current as? MainActivity
    val drawerViewModel = activity?.drawerViewModel
    val drawerTabsState = drawerViewModel?.drawerTabs?.collectAsStateWithLifecycle()
    val currentDrawerTabIndexState = drawerViewModel?.currentDrawerTabIndex?.collectAsStateWithLifecycle()

    val currentDrawerTab =
        if (drawerTabsState != null && currentDrawerTabIndexState != null) {
            drawerTabsState.value.getOrNull(currentDrawerTabIndexState.value)
        } else {
            null
        }
    val hasProjectTree = currentDrawerTab is FileTreeTab
    val activeProject = viewModel.currentProjectRoot ?: (currentDrawerTab as? FileTreeTab)?.root
    val isSsh = activeProject is SshFileObject
    val label = activeProject?.getAppropriateName() ?: stringResource(strings.app_name)
    val pillShape = RoundedCornerShape(6.dp)

    Row(
        modifier =
            modifier
                .widthIn(max = 220.dp)
                .clip(pillShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .border(width = 1.dp, color = MaterialTheme.colorScheme.outlineVariant, shape = pillShape)
                .clickable {
                    if (hasProjectTree) {
                        GlobalDialogs.fileSearchDialog.value = true
                    } else {
                        viewModel.showCommandPalette()
                    }
                }
                .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = Icons.Outlined.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(14.dp),
        )
        if (isSsh) {
            Box(
                modifier =
                    Modifier.clip(RoundedCornerShape(4.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Text(
                    text = "SSH",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun ZedTopBarQuickActions(viewModel: MainViewModel) {
    IconButton(onClick = { viewModel.showCommandPalette() }) {
        Icon(
            painter = painterResource(drawables.command_palette),
            contentDescription = stringResource(strings.command_palette),
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
fun ZedWorkspaceBreadcrumbBar(mainViewModel: MainViewModel, drawerViewModel: DrawerViewModel) {
    val drawerTabs by drawerViewModel.drawerTabs.collectAsStateWithLifecycle()
    val currentDrawerTabIndex by drawerViewModel.currentDrawerTabIndex.collectAsStateWithLifecycle()
    val currentDrawerTab = drawerTabs.getOrNull(currentDrawerTabIndex)
    val currentTab = mainViewModel.currentVisibleTab ?: return

    ZedBreadcrumbBar(
        tab = currentTab,
        projectRoot = mainViewModel.currentProjectRoot ?: (currentDrawerTab as? FileTreeTab)?.root,
        onClick = {
            if (currentDrawerTab is FileTreeTab) {
                GlobalDialogs.fileSearchDialog.value = true
            } else {
                mainViewModel.showCommandPalette()
            }
        },
    )
}

@Composable
fun ZedBreadcrumbBar(tab: Tab, projectRoot: FileObject?, onClick: () -> Unit) {
    val segments =
        remember(tab.file, tab.title, projectRoot) {
            val file = tab.file
            if (file == null) {
                listOf(tab.title)
            } else {
                val rootPath = projectRoot?.getAbsolutePath()?.trimEnd('/')
                val filePath = file.getAbsolutePath()
                val rawParts =
                    if (rootPath != null && filePath.startsWith("$rootPath/")) {
                        val rel = filePath.removePrefix("$rootPath/")
                        listOf(projectRoot.getAppropriateName()) + rel.split('/').filter { it.isNotEmpty() }
                    } else {
                        filePath.split('/').filter { it.isNotEmpty() }.takeLast(4)
                    }
                if (rawParts.isEmpty()) listOf(tab.title) else rawParts
            }
        }

    Column(modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .height(28.dp)
                    .clickable(onClick = onClick)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            segments.forEachIndexed { index, segment ->
                val isLast = index == segments.lastIndex
                Text(
                    text = segment,
                    fontSize = 12.sp,
                    fontWeight = if (isLast) FontWeight.Medium else FontWeight.Normal,
                    color =
                        if (isLast) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    maxLines = 1,
                )
                if (!isLast) {
                    Text(
                        text = " › ",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    )
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
fun ZedStatusBar(mainViewModel: MainViewModel, drawerViewModel: DrawerViewModel) {
    val activity = LocalActivity.current
    val drawerTabs by drawerViewModel.drawerTabs.collectAsStateWithLifecycle()
    val currentDrawerTabIndex by drawerViewModel.currentDrawerTabIndex.collectAsStateWithLifecycle()
    val currentDrawerTab = drawerTabs.getOrNull(currentDrawerTabIndex)
    val activeProject = mainViewModel.currentProjectRoot ?: (currentDrawerTab as? FileTreeTab)?.root
    val currentTab = mainViewModel.currentVisibleTab
    val editorTab = currentTab as? EditorTab

    val gitBranch by
        produceState<String?>(initialValue = null, key1 = activeProject, key2 = currentTab?.file) {
            value = withContext(Dispatchers.IO) { resolveGitBranch(activeProject, currentTab?.file) }
        }

    val languageTitle =
        remember(currentTab?.file, currentTab?.title) {
            val fileName = currentTab?.file?.getName() ?: currentTab?.title
            if (fileName != null) FileTypeManager.fromFileName(fileName).title else null
        }

    Column(modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer)) {
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            modifier = Modifier.fillMaxWidth().height(28.dp).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f, fill = false),
            ) {
                if (!gitBranch.isNullOrBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            painter = painterResource(drawables.branch),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(12.dp),
                        )
                        Text(
                            text = gitBranch!!,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 120.dp),
                        )
                    }
                }

                if (editorTab != null) {
                    val errors = editorTab.editorState.errorCount
                    val warnings = editorTab.editorState.warningCount
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier =
                            Modifier.clip(RoundedCornerShape(4.dp))
                                .clickable { GlobalDialogs.diagnosticsDialog.value = true }
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Icon(
                                painter = painterResource(drawables.error),
                                contentDescription = null,
                                tint =
                                    if (errors > 0) MaterialTheme.colorScheme.error
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = errors.toString(),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color =
                                    if (errors > 0) MaterialTheme.colorScheme.error
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Icon(
                                painter = painterResource(drawables.info),
                                contentDescription = null,
                                tint =
                                    if (warnings > 0) MaterialTheme.colorScheme.yellowStatus
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = warnings.toString(),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color =
                                    if (warnings > 0) MaterialTheme.colorScheme.yellowStatus
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (editorTab != null) {
                    val state = editorTab.editorState
                    val cursorLabel =
                        if (state.selectionLength > 0) {
                            "Ln ${state.cursorLine}:${state.cursorColumn} (${state.selectionLength})"
                        } else {
                            "Ln ${state.cursorLine}:${state.cursorColumn}"
                        }
                    Text(
                        text = cursorLabel,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier =
                            Modifier.clip(RoundedCornerShape(4.dp))
                                .clickable {
                                    activity?.let { act ->
                                        val jumpCommand = CommandProvider.JumpToLineCommand
                                        if (jumpCommand.isSupported() && jumpCommand.isEnabled()) {
                                            jumpCommand.execute(ActionContext(act))
                                        }
                                    }
                                }
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }

                if (editorTab != null && !languageTitle.isNullOrBlank()) {
                    Text(
                        text = languageTitle,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier =
                            Modifier.widthIn(max = 96.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .clickable {
                                    activity?.let { act ->
                                        val syntaxCommand = CommandProvider.SyntaxHighlightingCommand
                                        if (syntaxCommand.isSupported() && syntaxCommand.isEnabled()) {
                                            syntaxCommand.execute(ActionContext(act))
                                        }
                                    }
                                }
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }

                val terminalCommand = remember { CommandProvider.getForId("global.terminal") }
                if (terminalCommand != null && terminalCommand.isSupported()) {
                    Icon(
                        painter = painterResource(drawables.terminal),
                        contentDescription = terminalCommand.getLabel(),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier =
                            Modifier.size(14.dp).clickable {
                                activity?.let { terminalCommand.execute(ActionContext(it)) }
                            },
                    )
                }

                Icon(
                    painter = painterResource(drawables.command_palette),
                    contentDescription = stringResource(strings.command_palette),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp).clickable { mainViewModel.showCommandPalette() },
                )
            }
        }
    }
}

private suspend fun resolveGitBranch(projectRoot: FileObject?, activeFile: FileObject?): String? {
    val sshTarget = (activeFile as? SshFileObject) ?: (projectRoot as? SshFileObject)
    if (sshTarget != null) {
        val dirPath =
            if (sshTarget.isDirectory()) sshTarget.remotePath
            else sshTarget.remotePath.substringBeforeLast('/', "").ifEmpty { "/" }
        val result =
            runCatching {
                SshSessionManager.exec(
                    sshTarget.hostId,
                    "git -C ${SshShellUtils.shellQuote(dirPath)} rev-parse --abbrev-ref HEAD 2>/dev/null || " +
                        "git -C ${SshShellUtils.shellQuote(dirPath)} rev-parse --short HEAD 2>/dev/null",
                )
            }
                .getOrNull() ?: return null
        if (result.exitCode != 0) return null
        return result.stdout.trim().lineSequence().firstOrNull()?.takeIf { it.isNotEmpty() }
    }

    val candidatePath =
        (activeFile as? FileWrapper)?.file?.parentFile?.absolutePath
            ?: (projectRoot as? FileWrapper)?.file?.absolutePath
            ?: activeFile?.getAbsolutePath()
            ?: projectRoot?.getAbsolutePath()
            ?: return null

    var dir: File? = File(candidatePath)
    repeat(8) {
        if (dir == null) return null
        val gitEntry = File(dir, ".git")
        val headFile =
            when {
                gitEntry.isDirectory -> File(gitEntry, "HEAD")
                gitEntry.isFile -> {
                    val spec = runCatching { gitEntry.readText().trim() }.getOrNull()
                    if (spec != null && spec.startsWith("gitdir:")) {
                        val raw = spec.removePrefix("gitdir:").trim()
                        val target = if (File(raw).isAbsolute) File(raw) else File(dir, raw)
                        File(target, "HEAD")
                    } else {
                        null
                    }
                }
                else -> null
            }
        if (headFile != null && headFile.isFile) {
            val content = runCatching { headFile.readText().trim() }.getOrNull() ?: return null
            return when {
                content.startsWith("ref: refs/heads/") -> content.removePrefix("ref: refs/heads/")
                content.startsWith("ref: ") -> content.removePrefix("ref: ").substringAfterLast('/')
                content.length >= 7 -> content.take(7)
                else -> content.ifEmpty { null }
            }
        }
        dir = dir?.parentFile
    }
    return null
}
