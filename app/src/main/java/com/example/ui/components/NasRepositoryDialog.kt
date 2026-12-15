package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.sharp.CheckCircle
import androidx.compose.material.icons.sharp.Dns
import androidx.compose.material.icons.sharp.ErrorOutline
import androidx.compose.material.icons.sharp.Folder
import androidx.compose.material.icons.sharp.Lock
import androidx.compose.material.icons.sharp.Visibility
import androidx.compose.material.icons.sharp.VisibilityOff
import androidx.compose.material.icons.sharp.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.NasConnectionTestResult
import com.example.data.NasMusicClient
import com.example.model.NasProtocol
import com.example.model.NasRepositoryConfig
import kotlinx.coroutines.launch

@Composable
fun NasRepositoryDialog(
    initialConfig: NasRepositoryConfig? = null,
    onDismiss: () -> Unit,
    onTestConnection: suspend (
        serverUrl: String,
        remotePath: String,
        username: String,
        password: String,
        protocol: NasProtocol,
        existingRepoId: String?
    ) -> NasConnectionTestResult,
    onSave: (
        existingRepoId: String?,
        name: String,
        serverUrl: String,
        remotePath: String,
        username: String,
        password: String,
        protocol: NasProtocol
    ) -> Unit
) {
    val isEditing = initialConfig != null
    var name by remember(initialConfig) { mutableStateOf(initialConfig?.name.orEmpty()) }
    var serverUrl by remember(initialConfig) { mutableStateOf(initialConfig?.serverUrl.orEmpty()) }
    var remotePath by remember(initialConfig) { mutableStateOf(initialConfig?.remotePath ?: "/music") }
    var username by remember(initialConfig) { mutableStateOf(initialConfig?.username.orEmpty()) }
    var password by remember(initialConfig) { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var protocol by remember(initialConfig) { mutableStateOf(initialConfig?.protocol ?: NasProtocol.AUTO) }

    var isTesting by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<NasConnectionTestResult?>(null) }
    var validationError by remember { mutableStateOf<String?>(null) }
    val coroutineScope = rememberCoroutineScope()

    val isUsingPlainHttp = serverUrl.trim().startsWith("http://", ignoreCase = true)

    AlertDialog(
        onDismissRequest = { if (!isTesting) onDismiss() },
        icon = {
            Icon(
                imageVector = Icons.Sharp.Dns,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = if (isEditing) "Edit Synology NAS" else "Connect Synology NAS",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Enter your Synology QuickConnect ID (e.g. mynas), DDNS URL, or LAN IP and credentials. Passwords are encrypted on-device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = {
                        serverUrl = it
                        validationError = null
                    },
                    label = { Text("QuickConnect ID, DDNS URL, or IP") },
                    placeholder = { Text("mynas or https://name.synology.me:5001") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Next
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("nas_url_input")
                )

                if (isUsingPlainHttp) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Sharp.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Unencrypted HTTP — use HTTPS (port 5001 or 5006) when connecting over the internet.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Protocol chips
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "PROTOCOL",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        NasProtocol.entries.forEach { option ->
                            val selected = protocol == option
                            Surface(
                                shape = RoundedCornerShape(2.dp),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.52f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                border = BorderStroke(
                                    width = if (selected) 0.9.dp else 0.75.dp,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                                    } else {
                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                                    }
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(2.dp))
                                    .clickable { protocol = option }
                                    .testTag("nas_protocol_${option.name.lowercase()}")
                            ) {
                                Text(
                                    text = option.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 9.dp)
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = remotePath,
                    onValueChange = {
                        remotePath = it
                        validationError = null
                    },
                    label = { Text("MP3 Folder Path") },
                    placeholder = { Text("/music") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Next
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("nas_path_input")
                )

                // Discovered folders from Test Connection for quick 1-tap selection
                val discoveredFolders = testResult?.discoveredFolders.orEmpty()
                if (discoveredFolders.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Tap a shared folder:",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            discoveredFolders.take(12).forEach { folder ->
                                val isCurrent = NasMusicClient.normalizeRemotePath(remotePath) == folder
                                Surface(
                                    shape = RoundedCornerShape(2.dp),
                                    color = if (isCurrent) {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                    border = BorderStroke(
                                        0.75.dp,
                                        if (isCurrent) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                                    ),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(2.dp))
                                        .clickable { remotePath = folder }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Sharp.Folder,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = folder,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = username,
                    onValueChange = {
                        username = it
                        validationError = null
                    },
                    label = { Text("Username") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Text,
                        imeAction = ImeAction.Next
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("nas_username_input")
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        validationError = null
                    },
                    label = {
                        Text(if (isEditing) "Password (leave blank to keep saved)" else "Password")
                    },
                    singleLine = true,
                    visualTransformation = if (passwordVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) {
                                    Icons.Sharp.VisibilityOff
                                } else {
                                    Icons.Sharp.Visibility
                                },
                                contentDescription = if (passwordVisible) "Hide password" else "Show password"
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Next
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("nas_password_input")
                )

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Display Name (optional)") },
                    placeholder = { Text("Home Synology") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("nas_name_input")
                )

                // Test Connection Action
                OutlinedButton(
                    onClick = {
                        validationError = null
                        val urlCheck = NasMusicClient.normalizeAndValidateServerUrl(serverUrl)
                        if (urlCheck.isFailure) {
                            validationError = urlCheck.exceptionOrNull()?.message
                            return@OutlinedButton
                        }
                        if (username.isBlank()) {
                            validationError = "Enter your NAS username."
                            return@OutlinedButton
                        }
                        if (!isEditing && password.isEmpty()) {
                            validationError = "Enter your NAS password."
                            return@OutlinedButton
                        }
                        isTesting = true
                        testResult = null
                        coroutineScope.launch {
                            val result = onTestConnection(
                                serverUrl,
                                remotePath,
                                username,
                                password,
                                protocol,
                                initialConfig?.id
                            )
                            testResult = result
                            if (result.success && result.detectedProtocol != null && protocol == NasProtocol.AUTO) {
                                protocol = result.detectedProtocol
                            }
                            isTesting = false
                        }
                    },
                    enabled = !isTesting,
                    shape = RoundedCornerShape(3.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 44.dp)
                        .testTag("nas_test_connection_button")
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Testing connection…", style = MaterialTheme.typography.labelLarge)
                    } else {
                        Icon(
                            imageVector = Icons.Sharp.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Test Connection & Browse Folders", style = MaterialTheme.typography.labelLarge)
                    }
                }

                validationError?.let { errorMsg ->
                    Surface(
                        shape = RoundedCornerShape(3.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Sharp.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = errorMsg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }

                testResult?.let { result ->
                    Surface(
                        shape = RoundedCornerShape(3.dp),
                        color = if (result.success) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)
                        },
                        border = BorderStroke(
                            0.75.dp,
                            if (result.success) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                            else MaterialTheme.colorScheme.error.copy(alpha = 0.6f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (result.success) Icons.Sharp.CheckCircle else Icons.Sharp.ErrorOutline,
                                contentDescription = null,
                                tint = if (result.success) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = result.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val urlCheck = NasMusicClient.normalizeAndValidateServerUrl(serverUrl)
                    if (urlCheck.isFailure) {
                        validationError = urlCheck.exceptionOrNull()?.message
                        return@Button
                    }
                    if (username.isBlank()) {
                        validationError = "Enter your NAS username."
                        return@Button
                    }
                    if (!isEditing && password.isEmpty()) {
                        validationError = "Enter your NAS password."
                        return@Button
                    }
                    onSave(
                        initialConfig?.id,
                        name,
                        serverUrl,
                        remotePath,
                        username,
                        password,
                        protocol
                    )
                    onDismiss()
                },
                enabled = !isTesting,
                shape = RoundedCornerShape(3.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    contentColor = MaterialTheme.colorScheme.onSurface
                ),
                border = BorderStroke(0.9.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                modifier = Modifier.testTag("nas_save_button")
            ) {
                Text(if (isEditing) "Save & Rescan" else "Connect & Scan")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isTesting,
                shape = RoundedCornerShape(3.dp)
            ) {
                Text("Cancel")
            }
        }
    )
}
