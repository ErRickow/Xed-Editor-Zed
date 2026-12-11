package com.rk.commands.global

import android.view.KeyEvent
import com.rk.DefaultScope
import com.rk.commands.ActionContext
import com.rk.commands.GlobalCommand
import com.rk.commands.KeyCombination
import com.rk.icons.Icon
import com.rk.resources.drawables
import com.rk.resources.getString
import com.rk.resources.strings
import com.rk.tabs.editor.EditorTab
import com.rk.utils.dialogRes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class CloseActiveTabCommand : GlobalCommand() {
    override val id: String = "global.close_tab"

    override fun getLabel(): String = strings.close_this.getString()

    override fun execute(context: ActionContext) {
        val mainViewModel = commandContext.mainViewModel
        val tabState = mainViewModel.currentVisibleTab ?: return
        val tabIndex = mainViewModel.tabs.indexOf(tabState)
        if (tabIndex == -1) return

        if (tabState is EditorTab && tabState.editorState.isDirty) {
            dialogRes(
                title = strings.file_unsaved.getString(),
                msg = strings.ask_unsaved.getString(),
                onOk = { mainViewModel.tabManager.removeTab(tabIndex) },
                onCancel = {},
                okRes = strings.discard,
            )
        } else {
            mainViewModel.tabManager.removeTab(tabIndex)
        }
    }

    override fun isEnabled(): Boolean {
        return commandContext.mainViewModel.currentVisibleTab != null
    }

    override fun getIcon(): Icon = Icon.ResourceIcon(drawables.close)

    override val defaultKeybinds: KeyCombination = KeyCombination(keyCode = KeyEvent.KEYCODE_W, ctrl = true)
}

class ReopenClosedTabCommand : GlobalCommand() {
    override val id: String = "global.reopen_closed_tab"

    override fun getLabel(): String = "Reopen Closed Tab"

    override fun execute(context: ActionContext) {
        val mainViewModel = commandContext.mainViewModel
        val record = mainViewModel.tabManager.popLastClosedTab() ?: return
        DefaultScope.launch(Dispatchers.Main) {
            mainViewModel.editorManager.openFile(
                fileObject = record.file,
                projectRoot = record.projectRoot,
                scopeRoot = record.scopeRoot,
                switchToTab = true,
                checkDuplicate = true,
            )
        }
    }

    override fun isEnabled(): Boolean {
        return commandContext.mainViewModel.tabManager.hasClosedTabs()
    }

    override fun getIcon(): Icon = Icon.ResourceIcon(drawables.close)

    override val defaultKeybinds: KeyCombination =
        KeyCombination(keyCode = KeyEvent.KEYCODE_T, ctrl = true, shift = true)
}

class CloseOtherTabsCommand : GlobalCommand() {
    override val id: String = "global.close_other_tabs"

    override fun getLabel(): String = strings.close_others.getString()

    override fun execute(context: ActionContext) {
        val mainViewModel = commandContext.mainViewModel
        val current = mainViewModel.currentVisibleTab ?: return
        mainViewModel.tabManager.removeOtherTabs(current, mainViewModel.visibleTabs)
    }

    override fun isEnabled(): Boolean {
        return commandContext.mainViewModel.visibleTabs.size > 1 &&
            commandContext.mainViewModel.currentVisibleTab != null
    }

    override fun getIcon(): Icon = Icon.ResourceIcon(drawables.close)
}

class CloseAllTabsCommand : GlobalCommand() {
    override val id: String = "global.close_all_tabs"

    override fun getLabel(): String = strings.close_all.getString()

    override fun execute(context: ActionContext) {
        val mainViewModel = commandContext.mainViewModel
        mainViewModel.tabManager.removeAllTabs(mainViewModel.visibleTabs)
    }

    override fun isEnabled(): Boolean {
        return commandContext.mainViewModel.visibleTabs.isNotEmpty()
    }

    override fun getIcon(): Icon = Icon.ResourceIcon(drawables.close)
}
