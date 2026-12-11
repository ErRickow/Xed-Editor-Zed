package com.rk.remote

import android.app.Activity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rk.components.XedDialog
import com.rk.drawer.DrawerViewModel
import com.rk.file.SshFileObject
import com.rk.resources.drawables
import com.rk.resources.strings
import com.rk.theme.greenStatus
import kotlinx.coroutines.launch

@Composable
fun SshRemoteDialog(drawerViewModel: DrawerViewModel, onDismiss: () -> Unit) {
    val hosts by SshRegistry.hosts.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val activity = LocalActivity.current

    var editingHost by remember { mutableStateOf<SshHostConfig?>(null) }
    var connectingHostId by remember { mutableStateOf<String?>(null) }
    var statusError by remember { mutableStateOf<String?>(null) }

    XedDialog(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        painter = painterResource(drawables.server),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "SSH Remote Servers",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { editingHost = SshRegistry.newConfig() }) {
                        Icon(imageVector = Icons.Outlined.Add, contentDescription = "Add SSH Server")
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(strings.close),
                        )
                    }
                }
            }

            if (statusError != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = statusError!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(10.dp))

            if (hosts.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "No SSH servers configured yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "Edit files, run LSP, Git, Terminal & ACP agents remotely without local Ubuntu.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    Button(onClick = { editingHost = SshRegistry.newConfig() }) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Add SSH Server")
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(hosts, key = { it.id }) { host ->
                        val isConnecting = connectingHostId == host.id
                        SshHostRow(
                            host = host,
                            isConnecting = isConnecting,
                            enabled = connectingHostId == null,
                            onConnectWorkspace = {
                                statusError = null
                                connectingHostId = host.id
                                scope.launch {
                                    runCatching {
                                        val resolvedPath =
                                            SshSessionManager.resolveRemotePath(host.id, host.defaultPath)
                                        val remoteRoot =
                                            SshFileObject(
                                                hostId = host.id,
                                                remotePath = resolvedPath,
                                                isDir = true,
                                                hostLabel = host.displayLabel(),
                                            )
                                        drawerViewModel.addFileTreeTab(remoteRoot, true)
                                        onDismiss()
                                    }
                                        .onFailure { err ->
                                            statusError = err.message ?: "Failed to connect to ${host.displayLabel()}"
                                        }
                                    connectingHostId = null
                                }
                            },
                            onOpenTerminal = { act ->
                                statusError = null
                                if (!SshTerminalLauncher.open(act, host.id, host.defaultPath)) {
                                    statusError = "Terminal feature is disabled in App settings."
                                } else {
                                    onDismiss()
                                }
                            },
                            activity = activity,
                            onEdit = { editingHost = host },
                            onDelete = {
                                SshSessionManager.disconnect(host.id)
                                SshRegistry.delete(host.id)
                            },
                        )
                    }
                }
            }
        }
    }

    editingHost?.let { initial ->
        SshHostEditorDialog(
            initial = initial,
            onDismiss = { editingHost = null },
            onSave = { saved ->
                SshSessionManager.disconnect(saved.id)
                SshRegistry.save(saved)
                editingHost = null
            },
        )
    }
}

@Composable
private fun SshHostRow(
    host: SshHostConfig,
    isConnecting: Boolean,
    enabled: Boolean,
    activity: Activity?,
    onConnectWorkspace: () -> Unit,
    onOpenTerminal: (Activity) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val cardShape = RoundedCornerShape(8.dp)
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .clip(cardShape)
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, cardShape)
                .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = host.displayLabel(),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${host.username}@${host.host}:${host.port}  ${host.defaultPath}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onEdit, enabled = enabled, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = "Edit",
                        modifier = Modifier.size(16.dp),
                    )
                }
                IconButton(onClick = onDelete, enabled = enabled, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.Delete,
                        contentDescription = stringResource(strings.delete),
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = onConnectWorkspace,
                enabled = enabled,
                modifier = Modifier.weight(1f),
            ) {
                if (isConnecting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Connecting...")
                } else {
                    Text("Open Folder")
                }
            }

            if (activity != null) {
                OutlinedButton(onClick = { onOpenTerminal(activity) }, enabled = enabled) {
                    Icon(
                        painter = painterResource(drawables.terminal),
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("SSH Shell")
                }
            }
        }
    }
}

@Composable
private fun SshHostEditorDialog(
    initial: SshHostConfig,
    onDismiss: () -> Unit,
    onSave: (SshHostConfig) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var name by remember(initial.id) { mutableStateOf(initial.name) }
    var host by remember(initial.id) { mutableStateOf(initial.host) }
    var portText by remember(initial.id) { mutableStateOf(initial.port.toString()) }
    var username by remember(initial.id) { mutableStateOf(initial.username) }
    var authType by remember(initial.id) { mutableStateOf(initial.authType) }
    var password by remember(initial.id) { mutableStateOf(initial.password) }
    var privateKeyPath by remember(initial.id) { mutableStateOf(initial.privateKeyPath) }
    var privateKeyPem by remember(initial.id) { mutableStateOf(initial.privateKeyPem) }
    var passphrase by remember(initial.id) { mutableStateOf(initial.passphrase) }
    var defaultPath by remember(initial.id) { mutableStateOf(initial.defaultPath) }
    var strictHostKey by remember(initial.id) { mutableStateOf(initial.strictHostKeyChecking) }

    var showValidationError by remember { mutableStateOf(false) }
    var isTesting by remember { mutableStateOf(false) }
    var testResultMessage by remember { mutableStateOf<String?>(null) }
    var testSuccess by remember { mutableStateOf(false) }

    fun buildCandidate(): SshHostConfig {
        val port = portText.trim().toIntOrNull()?.coerceIn(1, 65535) ?: 22
        return initial.copy(
            name = name.trim(),
            host = host.trim(),
            port = port,
            username = username.trim(),
            authType = authType,
            password = password,
            privateKeyPath = privateKeyPath.trim(),
            privateKeyPem = privateKeyPem.trim(),
            passphrase = passphrase,
            defaultPath = defaultPath.trim().ifEmpty { "~" },
            strictHostKeyChecking = strictHostKey,
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.host.isBlank()) "Add SSH Server" else "Edit SSH Server") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Nickname (optional)") },
                    placeholder = { Text("dev-server") },
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        modifier = Modifier.weight(2f),
                        singleLine = true,
                        isError = showValidationError && host.isBlank(),
                        label = { Text("Host / IP") },
                        placeholder = { Text("192.168.1.10") },
                    )
                    OutlinedTextField(
                        value = portText,
                        onValueChange = { portText = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        label = { Text("Port") },
                    )
                }

                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    isError = showValidationError && username.isBlank(),
                    label = { Text("Username") },
                    placeholder = { Text("ubuntu") },
                )

                OutlinedTextField(
                    value = defaultPath,
                    onValueChange = { defaultPath = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Remote workspace directory") },
                    placeholder = { Text("~/projects/myapp") },
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = authType == SshAuthType.PASSWORD,
                        onClick = { authType = SshAuthType.PASSWORD },
                        label = { Text("Password") },
                    )
                    FilterChip(
                        selected = authType == SshAuthType.PRIVATE_KEY,
                        onClick = { authType = SshAuthType.PRIVATE_KEY },
                        label = { Text("Private Key") },
                    )
                }

                if (authType == SshAuthType.PASSWORD) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        label = { Text("Password") },
                    )
                } else {
                    OutlinedTextField(
                        value = privateKeyPath,
                        onValueChange = { privateKeyPath = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Key file path (optional if PEM pasted)") },
                        placeholder = { Text("/storage/emulated/0/.ssh/id_ed25519") },
                    )
                    OutlinedTextField(
                        value = privateKeyPem,
                        onValueChange = { privateKeyPem = it },
                        modifier = Modifier.fillMaxWidth().heightIn(max = 120.dp),
                        label = { Text("Or paste OpenSSH/PEM private key") },
                        placeholder = { Text("-----BEGIN OPENSSH PRIVATE KEY-----") },
                    )
                    OutlinedTextField(
                        value = passphrase,
                        onValueChange = { passphrase = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        label = { Text("Key passphrase (optional)") },
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Strict host key checking",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(checked = strictHostKey, onCheckedChange = { strictHostKey = it })
                }

                OutlinedButton(
                    onClick = {
                        val candidate = buildCandidate()
                        if (candidate.host.isBlank() || candidate.username.isBlank()) {
                            showValidationError = true
                            return@OutlinedButton
                        }
                        isTesting = true
                        testResultMessage = null
                        scope.launch {
                            val res = SshSessionManager.testConnection(candidate)
                            testSuccess = res.isSuccess
                            testResultMessage =
                                res.fold(
                                    onSuccess = { "OK: $it" },
                                    onFailure = { "Error: ${it.message ?: "Connection failed"}" },
                                )
                            isTesting = false
                        }
                    },
                    enabled = !isTesting,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Testing SSH...")
                    } else {
                        Text("Test Connection")
                    }
                }

                if (testResultMessage != null) {
                    Text(
                        text = testResultMessage!!,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color =
                            if (testSuccess) MaterialTheme.colorScheme.greenStatus else MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val candidate = buildCandidate()
                    if (candidate.host.isBlank() || candidate.username.isBlank()) {
                        showValidationError = true
                        return@TextButton
                    }
                    onSave(candidate)
                }
            ) {
                Text(stringResource(strings.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(strings.cancel)) } },
    )
}
