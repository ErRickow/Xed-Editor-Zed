package com.rk.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
fun XedDialog(
    modifier: Modifier = Modifier,
    onDismissRequest: () -> Unit,
    dialogProperties: DialogProperties =
        DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    content: @Composable () -> Unit,
) {
    val config = LocalConfiguration.current
    val shape = RoundedCornerShape(8.dp)
    val dialogWidth = (config.screenWidthDp * 0.88f).coerceAtMost(600f).dp

    Dialog(onDismissRequest = onDismissRequest, properties = dialogProperties) {
        Box(
            modifier =
                modifier
                    .padding(horizontal = 16.dp, vertical = 24.dp)
                    .width(dialogWidth)
                    .clip(shape = shape)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .border(width = 1.dp, color = MaterialTheme.colorScheme.outline, shape = shape),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}
