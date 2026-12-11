package com.rk.commands.global

import android.view.KeyEvent
import com.rk.commands.ActionContext
import com.rk.commands.GlobalCommand
import com.rk.commands.KeyCombination
import com.rk.components.GlobalDialogs
import com.rk.icons.Icon
import com.rk.resources.drawables

class RemoteSshCommand : GlobalCommand() {
    override val id: String = "global.remote_ssh"

    override fun getLabel(): String = "Remote: Connect via SSH"

    override fun execute(context: ActionContext) {
        GlobalDialogs.sshRemoteDialog.value = true
    }

    override fun getIcon(): Icon = Icon.ResourceIcon(drawables.server)

    override val defaultKeybinds: KeyCombination = KeyCombination(keyCode = KeyEvent.KEYCODE_S, ctrl = true, alt = true)
}
