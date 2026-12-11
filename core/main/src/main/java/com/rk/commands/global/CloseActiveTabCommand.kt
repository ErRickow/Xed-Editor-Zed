package com.rk.commands.global

import android.view.KeyEvent
import com.rk.commands.ActionContext
import com.rk.commands.GlobalCommand
import com.rk.commands.KeyCombination
import com.rk.icons.Icon
import com.rk.resources.drawables
import com.rk.resources.getString
import com.rk.resources.strings
import com.rk.tabs.editor.EditorTab
import com.rk.utils.dialogRes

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
