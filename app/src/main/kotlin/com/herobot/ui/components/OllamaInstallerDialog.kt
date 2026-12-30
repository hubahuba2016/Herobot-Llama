package com.herobot.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.herobot.engine.OllamaClient

data class OllamaPresetModel(
    val id: String,
    val label: String,
    val sizeHint: String
)

private val POPULAR_OLLAMA_MODELS = listOf(
    OllamaPresetModel("gemma3:1b", "Gemma 3 1B", "~815 MB"),
    OllamaPresetModel("llama3.2:1b", "Llama 3.2 1B", "~1.3 GB"),
    OllamaPresetModel("qwen2.5:1.5b", "Qwen 2.5 1.5B", "~986 MB"),
    OllamaPresetModel("phi3:mini", "Phi-3 Mini", "~2.2 GB"),
    OllamaPresetModel("mistral:7b", "Mistral 7B", "~4.1 GB")
)

private const val EMULATOR_OLLAMA_URL = "http://10.0.2.2:11434"

data class OllamaInstallerUiState(
    val serverUrl: String = OllamaClient.DEFAULT_ENDPOINT_URL,
    val isCheckingServer: Boolean = false,
    val serverConnected: Boolean? = null,
    val serverVersion: String? = null,
    val installedModels: List<String> = emptyList(),
    val statusMessage: String? = null,
    val isPulling: Boolean = false,
    val pullingModelName: String? = null,
    val pullStatusText: String? = null,
    val pullCompletedBytes: Long = 0L,
    val pullTotalBytes: Long = 0L,
    val deletingModelName: String? = null
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OllamaInstallerDialog(
    state: OllamaInstallerUiState,
    activeOllamaModel: String,
    isOnDeviceGemmaReady: Boolean,
    onCheckConnection: (String) -> Unit,
    onPullModel: (modelName: String, serverUrl: String) -> Unit,
    onCancelPull: () -> Unit,
    onSelectActiveModel: (modelName: String, serverUrl: String) -> Unit,
    onDeleteServerModel: (modelName: String, serverUrl: String) -> Unit,
    onOpenOnDeviceInstaller: () -> Unit,
    onOpenTermuxConsole: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var urlInput by remember(state.serverUrl) { mutableStateOf(state.serverUrl) }
    var modelInput by remember {
        mutableStateOf(activeOllamaModel.ifBlank { OllamaClient.DEFAULT_MODEL })
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.9f)
                .testTag("ollama_installer_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .padding(16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Install Ollama Models",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = "Connect to Ollama, pull models, or switch to on-device Gemma 3 1B.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("ollama_installer_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close Ollama installer"
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                ) {
                    // 1. Server Connection Card
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = when (state.serverConnected) {
                            true -> BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                            false -> BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.7f))
                            null -> null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "1. Ollama Server",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                when (state.serverConnected) {
                                    true -> Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer
                                    ) {
                                        Text(
                                            text = "Connected${state.serverVersion?.let { " • v$it" } ?: ""}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                    false -> Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.errorContainer
                                    ) {
                                        Text(
                                            text = "Offline",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                    null -> Unit
                                }
                            }

                            OutlinedTextField(
                                value = urlInput,
                                onValueChange = { urlInput = it },
                                label = { Text("Server URL") },
                                placeholder = { Text(OllamaClient.DEFAULT_ENDPOINT_URL) },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("ollama_installer_url_input")
                            )

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                FilterChip(
                                    selected = OllamaClient.resolveBaseUrl(urlInput) == OllamaClient.DEFAULT_ENDPOINT_URL,
                                    onClick = { urlInput = OllamaClient.DEFAULT_ENDPOINT_URL },
                                    label = { Text("This Device (localhost)") },
                                    modifier = Modifier.testTag("ollama_preset_localhost")
                                )
                                FilterChip(
                                    selected = OllamaClient.resolveBaseUrl(urlInput) == EMULATOR_OLLAMA_URL,
                                    onClick = { urlInput = EMULATOR_OLLAMA_URL },
                                    label = { Text("Emulator (10.0.2.2)") },
                                    modifier = Modifier.testTag("ollama_preset_emulator")
                                )
                            }

                            Button(
                                onClick = { onCheckConnection(urlInput) },
                                enabled = !state.isCheckingServer && !state.isPulling,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("ollama_test_connection_button")
                            ) {
                                if (state.isCheckingServer) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.NetworkCheck,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (state.isCheckingServer) "Checking Server…" else "Test & Load Installed Models")
                            }

                            if (!state.statusMessage.isNullOrBlank()) {
                                Text(
                                    text = state.statusMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (state.serverConnected == false) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }

                    // 2. Pull / Install Model Card
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Text(
                                text = "2. Pull / Install a Model",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Downloads directly onto your connected Ollama server using POST /api/pull and registers it in Model Manager.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                POPULAR_OLLAMA_MODELS.forEach { preset ->
                                    FilterChip(
                                        selected = modelInput.trim().equals(preset.id, ignoreCase = true),
                                        onClick = { modelInput = preset.id },
                                        label = { Text("${preset.label} (${preset.sizeHint})") },
                                        modifier = Modifier.testTag("ollama_model_preset_${preset.id}")
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = modelInput,
                                onValueChange = { modelInput = it },
                                label = { Text("Model Tag") },
                                placeholder = { Text("gemma3:1b") },
                                singleLine = true,
                                enabled = !state.isPulling,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("ollama_pull_model_input")
                            )

                            if (state.isPulling) {
                                val fraction = if (state.pullTotalBytes > 0L) {
                                    (state.pullCompletedBytes.toFloat() / state.pullTotalBytes.toFloat())
                                        .coerceIn(0f, 1f)
                                } else {
                                    null
                                }
                                if (fraction != null) {
                                    LinearProgressIndicator(
                                        progress = { fraction },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                } else {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }
                                val progressLabel = buildString {
                                    append(state.pullStatusText ?: "Downloading ${state.pullingModelName.orEmpty()}…")
                                    if (state.pullTotalBytes > 0L) {
                                        val doneMb = state.pullCompletedBytes / (1024 * 1024)
                                        val totalMb = (state.pullTotalBytes / (1024 * 1024)).coerceAtLeast(1L)
                                        val pct = ((state.pullCompletedBytes * 100) / state.pullTotalBytes).toInt()
                                        append(" • $pct% ($doneMb / $totalMb MB)")
                                    }
                                }
                                Text(
                                    text = progressLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedButton(
                                    onClick = onCancelPull,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("ollama_cancel_pull_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Stop,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Cancel Install")
                                }
                            } else {
                                Button(
                                    onClick = { onPullModel(modelInput.trim(), urlInput) },
                                    enabled = modelInput.isNotBlank(),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("ollama_pull_model_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Install ${modelInput.trim().ifEmpty { "Model" }}")
                                }
                            }
                        }
                    }

                    // 3. Installed Models on Server
                    if (state.installedModels.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(14.dp)
                            ) {
                                Text(
                                    text = "Installed on Server (${state.installedModels.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                state.installedModels.forEachIndexed { idx, name ->
                                    val isDefault = name.equals(activeOllamaModel, ignoreCase = true)
                                    val isDeleting = state.deletingModelName == name
                                    if (idx > 0) {
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = null,
                                            tint = if (isDefault) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = if (isDefault) FontWeight.SemiBold else FontWeight.Normal,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (isDefault) {
                                                Text(
                                                    text = "Active default Ollama model",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                        if (!isDefault) {
                                            TextButton(
                                                onClick = { onSelectActiveModel(name, urlInput) },
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .testTag("ollama_use_model_$name")
                                            ) {
                                                Text("Use")
                                            }
                                        }
                                        IconButton(
                                            onClick = { onDeleteServerModel(name, urlInput) },
                                            enabled = !isDeleting && !state.isPulling,
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("ollama_delete_model_$name")
                                        ) {
                                            if (isDeleting) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(16.dp),
                                                    strokeWidth = 2.dp
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = Icons.Rounded.DeleteOutline,
                                                    contentDescription = "Remove $name from Ollama"
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 4. Built-in Offline Option (No Ollama Server Required)
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Memory,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "No Ollama Server? Run Gemma 3 1B On-Device",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text(
                                text = if (isOnDeviceGemmaReady) {
                                    "On-device Gemma 3 1B is already downloaded and ready to run inside HeroBot with zero server setup."
                                } else {
                                    "HeroBot can download and run Gemma 3 1B (.litertlm, ~557 MB) directly on your Android phone without installing Ollama or Termux."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = {
                                    onDismiss()
                                    onOpenOnDeviceInstaller()
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("ollama_switch_on_device_button")
                            ) {
                                Text(
                                    if (isOnDeviceGemmaReady) "Manage On-Device Gemma 3 1B"
                                    else "Open On-Device Gemma 3 1B Installer"
                                )
                            }
                        }
                    }

                    // 5. Setup Commands Guide
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Terminal,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Quick Setup Commands",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text(
                                text = "Android cannot bundle the Ollama server binary inside an APK. Run Ollama on your computer on the same Wi-Fi (or inside Termux on this phone), then tap Test above:",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            CommandCopyRow(
                                label = "PC / Mac / Linux (LAN access)",
                                command = "OLLAMA_HOST=0.0.0.0:11434 ollama serve",
                                onCopy = { copyToClipboard(context, "Ollama serve command", it) }
                            )
                            CommandCopyRow(
                                label = "Install Gemma 3 1B via CLI",
                                command = "ollama pull ${modelInput.trim().ifEmpty { OllamaClient.DEFAULT_MODEL }}",
                                onCopy = { copyToClipboard(context, "Ollama pull command", it) }
                            )
                            CommandCopyRow(
                                label = "Termux on Android",
                                command = "pkg install ollama && ollama serve",
                                onCopy = { copyToClipboard(context, "Termux Ollama command", it) }
                            )
                            OutlinedButton(
                                onClick = {
                                    onDismiss()
                                    onOpenTermuxConsole()
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("ollama_open_termux_console_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Terminal,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Open Termux Console & Model Updater")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CommandCopyRow(
    label: String,
    command: String,
    onCopy: (String) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = command,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = { onCopy(command) },
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = "Copy $label",
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "Copied: $text", Toast.LENGTH_SHORT).show()
}
