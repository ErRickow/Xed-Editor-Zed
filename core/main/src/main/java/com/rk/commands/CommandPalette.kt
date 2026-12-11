package com.rk.commands

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rk.activities.main.ui.ZedShortcutBadge
import com.rk.animations.NavigationAnimationTransitions
import com.rk.components.XedDialog
import com.rk.components.compose.utils.addIf
import com.rk.icons.XedIcon
import com.rk.resources.strings
import com.rk.search.FuzzyMatcher
import com.rk.settings.Settings
import kotlinx.coroutines.DelicateCoroutinesApi

private data class CommandMatchResult(val command: Command, val score: Int, val matchedIndices: List<Int>)

@OptIn(DelicateCoroutinesApi::class)
@Composable
fun CommandPalette(
    progress: Float,
    commands: List<Command>,
    lastUsedCommand: Command?,
    initialChildCommands: List<Command>? = null,
    initialPlaceholder: String? = null,
    onDismissRequest: () -> Unit,
) {
    var searchQuery by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val activity = LocalActivity.current

    var childCommands by remember { mutableStateOf(initialChildCommands) }
    var placeholderOverride by remember { mutableStateOf(initialPlaceholder) }

    val sortedCommands by
        remember(commands, lastUsedCommand) {
            derivedStateOf {
                buildList {
                    lastUsedCommand?.let { add(it) }
                    addAll(
                        commands
                            .filter { it != lastUsedCommand }
                            .sortedWith(
                                compareBy(
                                    { it.prefix != null },
                                    { it.prefix },
                                    { it.getLabel() },
                                )
                            )
                    )
                }
            }
        }

    val visibleCommands = childCommands ?: sortedCommands

    val matchedCommands by
        remember(visibleCommands, searchQuery) {
            derivedStateOf {
                val trimmed = searchQuery.trim()
                val supported = visibleCommands.filter { it.isSupported() }
                if (trimmed.isEmpty()) {
                    supported.map { CommandMatchResult(it, 0, emptyList()) }
                } else {
                    supported
                        .mapNotNull { command ->
                            val label = command.getLabel()
                            val labelMatch = FuzzyMatcher.match(trimmed, label)
                            val prefix = command.prefix
                            if (labelMatch != null) {
                                val bonus = if (command.isEnabled()) 30 else 0
                                CommandMatchResult(command, labelMatch.score + bonus, labelMatch.matchedIndices)
                            } else if (prefix != null) {
                                val prefixedText = "$prefix: $label"
                                val fullMatch = FuzzyMatcher.match(trimmed, prefixedText)
                                fullMatch?.let {
                                    val labelOffset = prefix.length + 2
                                    val labelIndices =
                                        it.matchedIndices
                                            .filter { idx -> idx >= labelOffset }
                                            .map { idx -> idx - labelOffset }
                                    val bonus = if (command.isEnabled()) 10 else 0
                                    CommandMatchResult(command, it.score + bonus, labelIndices)
                                }
                            } else {
                                null
                            }
                        }
                        .sortedByDescending { it.score }
                }
            }
        }

    val isSearching = searchQuery.isNotBlank()
    val groupedCommands =
        remember(matchedCommands, isSearching) {
            if (isSearching) emptyMap() else matchedCommands.map { it.command }.groupBy { it.sectionId }
        }

    val offsetY = with(LocalDensity.current) { (1f - progress) * 100.dp.toPx() }

    XedDialog(
        onDismissRequest = onDismissRequest,
        modifier =
            Modifier.graphicsLayer {
                    this.alpha = progress
                    this.translationY = -offsetY
                }
                .imePadding(),
    ) {
        BackHandler(enabled = childCommands != null && initialChildCommands == null) {
            childCommands = null
            placeholderOverride = null
            searchQuery = ""
        }

        Column(modifier = Modifier.animateContentSize()) {
            TextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                maxLines = 1,
                singleLine = true,
                keyboardOptions = KeyboardOptions.Default.copy(imeAction = ImeAction.Search),
                keyboardActions =
                    KeyboardActions(
                        onSearch = {
                            val topMatch = matchedCommands.firstOrNull { it.command.isEnabled() }?.command
                            if (topMatch != null && activity != null) {
                                Settings.last_used_command = topMatch.id
                                if (topMatch.childCommands.isNotEmpty()) {
                                    childCommands = topMatch.childCommands
                                    placeholderOverride = topMatch.getChildSearchPlaceholder()
                                    searchQuery = ""
                                } else {
                                    onDismissRequest()
                                    topMatch.execute(ActionContext(activity))
                                }
                            }
                        }
                    ),
                leadingIcon = {
                    Text(
                        text = ">",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                },
                colors =
                    TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                placeholder = {
                    Text(
                        if (childCommands != null && placeholderOverride != null) {
                            placeholderOverride!!
                        } else {
                            stringResource(strings.type_command)
                        }
                    )
                },
            )

            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)

            if (
                Settings.command_palette_open_count >= 3 &&
                    !Settings.command_palette_swipe_used &&
                    !Settings.command_palette_note_dismissed
            ) {
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .background(MaterialTheme.colorScheme.secondaryContainer)
                            .padding(vertical = 8.dp, horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(strings.command_palette_swipe_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f),
                    )

                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(strings.close),
                        modifier = Modifier.size(16.dp).clickable { Settings.command_palette_note_dismissed = true },
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }

            LaunchedEffect(progress) { if (progress == 1f) focusRequester.requestFocus() }

            AnimatedContent(
                targetState = childCommands != null,
                transitionSpec = {
                    if (targetState) {
                        NavigationAnimationTransitions.enterTransition togetherWith
                            NavigationAnimationTransitions.exitTransition
                    } else {
                        NavigationAnimationTransitions.popEnterTransition togetherWith
                            NavigationAnimationTransitions.popExitTransition
                    }
                },
            ) { isSubpage ->
                LazyColumn(modifier = Modifier.padding(vertical = 4.dp)) {
                    if (isSearching) {
                        itemsIndexed(items = matchedCommands, key = { _, item -> item.command.id }) { index, match ->
                            Box(modifier = Modifier.animateItem()) {
                                val isRecentlyUsed = match.command == lastUsedCommand
                                CommandItem(
                                    command = match.command,
                                    recentlyUsed = isRecentlyUsed,
                                    matchedIndices = match.matchedIndices,
                                    isTopResult = index == 0,
                                    onDismissRequest = onDismissRequest,
                                    onNavigateToChildren = { placeholder, childList ->
                                        childCommands = childList
                                        placeholderOverride = placeholder
                                        searchQuery = ""
                                    },
                                    isSubpage = isSubpage,
                                )
                            }
                        }
                    } else {
                        groupedCommands.forEach { (index, sectionCommands) ->
                            items(items = sectionCommands, key = { it.id }) { command ->
                                Box(modifier = Modifier.animateItem()) {
                                    val isRecentlyUsed = command == lastUsedCommand
                                    CommandItem(
                                        command = command,
                                        recentlyUsed = isRecentlyUsed,
                                        matchedIndices = emptyList(),
                                        isTopResult = false,
                                        onDismissRequest = onDismissRequest,
                                        onNavigateToChildren = { placeholder, childList ->
                                            childCommands = childList
                                            placeholderOverride = placeholder
                                            searchQuery = ""
                                        },
                                        isSubpage = isSubpage,
                                    )
                                }
                            }

                            if (index != groupedCommands.keys.last()) {
                                item { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CommandItem(
    command: Command,
    recentlyUsed: Boolean,
    matchedIndices: List<Int>,
    isTopResult: Boolean,
    onDismissRequest: () -> Unit,
    onNavigateToChildren: (String?, List<Command>) -> Unit,
    isSubpage: Boolean,
) {
    val activity = LocalActivity.current
    val enabled by remember { derivedStateOf { command.isEnabled() } }
    val childCommands = command.childCommands
    val keyCombination = KeybindingsManager.getKeyCombinationForCommand(command)

    val label = command.getLabel()
    val highlightColor = MaterialTheme.colorScheme.primary
    val highlightedString =
        remember(label, matchedIndices, highlightColor) {
            buildAnnotatedString {
                append(label)
                matchedIndices.forEach { idx ->
                    if (idx in label.indices) {
                        addStyle(
                            style = SpanStyle(color = highlightColor, fontWeight = FontWeight.Bold),
                            start = idx,
                            end = idx + 1,
                        )
                    }
                }
            }
        }

    val topHighlightColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier =
            Modifier.fillMaxWidth()
                .addIf(isTopResult && enabled) { background(topHighlightColor) }
                .clickable(
                    enabled = enabled,
                    onClick = {
                        Settings.last_used_command = command.id
                        if (childCommands.isNotEmpty()) {
                            onNavigateToChildren(command.getChildSearchPlaceholder(), childCommands)
                        } else {
                            onDismissRequest()
                            command.execute(ActionContext(activity!!))
                        }
                    },
                )
                .addIf(!enabled) { alpha(0.38f) }
                .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        XedIcon(
            icon = command.getIcon(),
            modifier = Modifier.size(16.dp),
            contentDescription = command.getLabel(),
            tint =
                if (command is ToggleableCommand && command.isOn()) {
                    MaterialTheme.colorScheme.primary
                } else LocalContentColor.current,
        )

        Column(modifier = Modifier.fillMaxWidth().weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                command.prefix?.let { Text(text = "$it: ", color = MaterialTheme.colorScheme.primary) }
                Text(
                    text = highlightedString,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color =
                        if (command is ToggleableCommand && command.isOn()) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            Color.Unspecified
                        },
                )
                if (recentlyUsed) {
                    Text(
                        text = stringResource(strings.recently_used),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }

            if (!isSubpage) {
                CommandProvider.getParentCommand(command)?.getLabel()?.let {
                    Text(
                        text = it,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            keyCombination?.let { ZedShortcutBadge(shortcut = keyCombination.getDisplayName()) }
            if (childCommands.isNotEmpty()) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    modifier = Modifier.height(16.dp),
                )
            }
        }
    }
}
