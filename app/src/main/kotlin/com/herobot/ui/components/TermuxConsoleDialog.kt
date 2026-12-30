package com.herobot.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.herobot.ai.LocalModelStatus
import com.herobot.ai.LocalModelUpdateState
import com.herobot.engine.OllamaInstalledModel
import com.herobot.engine.TermuxIntegration
import com.herobot.engine.TermuxUpdateStatus

enum class ConsoleLineLevel {
    PROMPT,
    INFO,
    OUTPUT,
    SUCCESS,
    ERROR
}

data class ConsoleLine(
    val id: Long,
    val text: String,
    val level: ConsoleLineLevel = ConsoleLineLevel.OUTPUT
)

private data class TermuxScriptItem(
    val id: String,
    val title: String,
    val description: String,
    val command: String
)

private val QUICK_CONSOLE_COMMANDS = listOf(
    "status",
    "ollama version",
    "ollama list",
    "ollama ps",
    "ollama update --all",
    "termux-check",
    "help",
    "clear"
)

private val TERMUX_SCRIPTS = listOf(
    TermuxScriptItem(
        id = "termux_pkg_update",
        title = "Update Termux & Packages",
        description = "Refreshes F-Droid Termux repositories and upgrades installed packages.",
        command = "pkg update && pkg upgrade -y"
    ),
    TermuxScriptItem(
        id = "install_ollama",
        title = "Install or Update Ollama",
        description = "Installs the latest Termux Ollama package for offline LLM serving.",
        command = "pkg update -y && pkg install ollama -y"
    ),
    TermuxScriptItem(
        id = "serve_ollama",
        title = "Start Ollama Server (localhost)",
        description = "Starts the local server that HeroBot connects to on http://localhost:11434.",
        command = "ollama serve"
    ),
    TermuxScriptItem(
        id = "serve_ollama_lan",
        title = "Start Ollama for LAN Devices",
        description = "Allows another phone or PC on the same Wi-Fi to reach this Ollama server.",
        command = "OLLAMA_HOST=0.0.0.0:11434 ollama serve"
    ),
    TermuxScriptItem(
        id = "pull_gemma",
        title = "Pull Gemma 3 1B",
        description = "Downloads a fast lightweight offline model into Ollama.",
        command = "ollama pull gemma3:1b"
    ),
    TermuxScriptItem(
        id = "update_all_ollama",
        title = "Update All Ollama Models",
        description = "Re-pulls every installed Ollama model to fetch newer quantized layers.",
        command = "ollama list | awk 'NR>1 {print \$1}' | xargs -r -n1 ollama pull"
    ),
    TermuxScriptItem(
        id = "install_llamacpp",
        title = "Install or Update llama.cpp",
        description = "Installs llama.cpp in Termux for running GGUF offline LLMs directly.",
        command = "pkg update -y && pkg install llama-cpp -y"
    )
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TermuxConsoleDialog(
    ollamaUrl: String,
    consoleLines: List<ConsoleLine>,
    isRunningCommand: Boolean,
    termuxUpdateStatus: TermuxUpdateStatus?,
    localModelStatus: LocalModelStatus,
    localModelUpdateState: LocalModelUpdateState,
    localModelMetaLabel: String?,
    ollamaInstalledDetails: List<OllamaInstalledModel>,
    ollamaRunningModels: List<String>,
    isUpdatingAllOllama: Boolean,
    isPullingOllama: Boolean,
    pullingModelName: String?,
    onRunCommand: (String) -> Unit,
    onClearConsole: () -> Unit,
    onCheckTermuxUpdate: () -> Unit,
    onCheckLocalModelUpdate: () -> Unit,
    onUpdateLocalModel: () -> Unit,
    onRefreshOllamaDetails: () -> Unit,
    onUpdateOllamaModel: (String) -> Unit,
    onUpdateAllOllamaModels: () -> Unit,
    onOpenOnDeviceInstaller: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Console", "Updates", "Scripts")

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .fillMaxHeight(0.92f)
                .testTag("termux_console_dialog")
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
                    Icon(
                        imageVector = Icons.Rounded.Terminal,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Termux Console & Updates",
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Offline LLM console, F-Droid Termux & model updaters • $ollamaUrl",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("termux_console_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close Termux console"
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                PrimaryTabRow(selectedTabIndex = selectedTab) {
                    tabs.forEachIndexed { index, title ->
                        Tab(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            text = { Text(title, maxLines = 1) },
                            modifier = Modifier.testTag("termux_tab_${title.lowercase()}")
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                when (selectedTab) {
                    0 -> ConsoleTab(
                        consoleLines = consoleLines,
                        isRunningCommand = isRunningCommand,
                        onRunCommand = onRunCommand,
                        onClearConsole = onClearConsole,
                        onCopyLog = {
                            val text = consoleLines.joinToString("\n") { it.text }
                            copyText(context, "HeroBot Console Log", text)
                        },
                        onLaunchTermux = {
                            if (!TermuxIntegration.launchTermux(context)) {
                                Toast.makeText(
                                    context,
                                    "Termux is not installed. Open Updates tab to install from F-Droid.",
                                    Toast.LENGTH_SHORT
                                ).show()
                                selectedTab = 1
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )

                    1 -> UpdatesTab(
                        termuxUpdateStatus = termuxUpdateStatus,
                        localModelStatus = localModelStatus,
                        localModelUpdateState = localModelUpdateState,
                        localModelMetaLabel = localModelMetaLabel,
                        ollamaInstalledDetails = ollamaInstalledDetails,
                        ollamaRunningModels = ollamaRunningModels,
                        isUpdatingAllOllama = isUpdatingAllOllama,
                        isPullingOllama = isPullingOllama,
                        pullingModelName = pullingModelName,
                        onCheckTermuxUpdate = onCheckTermuxUpdate,
                        onOpenTermuxOnFDroid = {
                            if (!TermuxIntegration.openTermuxOnFDroid(context)) {
                                Toast.makeText(
                                    context,
                                    "No browser or F-Droid app available to open link.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        onOpenFDroidWebsite = {
                            if (!TermuxIntegration.openFDroidWebsite(context)) {
                                Toast.makeText(
                                    context,
                                    "Unable to open f-droid.org.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        onLaunchTermux = {
                            if (!TermuxIntegration.launchTermux(context)) {
                                Toast.makeText(
                                    context,
                                    "Termux is not installed yet.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        onCheckLocalModelUpdate = onCheckLocalModelUpdate,
                        onUpdateLocalModel = onUpdateLocalModel,
                        onOpenOnDeviceInstaller = {
                            onDismiss()
                            onOpenOnDeviceInstaller()
                        },
                        onRefreshOllamaDetails = onRefreshOllamaDetails,
                        onUpdateOllamaModel = onUpdateOllamaModel,
                        onUpdateAllOllamaModels = onUpdateAllOllamaModels,
                        onCopyCommand = { label, cmd -> copyText(context, label, cmd) },
                        modifier = Modifier.weight(1f)
                    )

                    2 -> ScriptsTab(
                        onCopyCommand = { label, cmd -> copyText(context, label, cmd) },
                        onCopyAndOpenTermux = { label, cmd ->
                            copyText(context, label, cmd)
                            if (!TermuxIntegration.launchTermux(context)) {
                                Toast.makeText(
                                    context,
                                    "Copied command. Install Termux from F-Droid in the Updates tab.",
                                    Toast.LENGTH_SHORT
                                ).show()
                                selectedTab = 1
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun ConsoleTab(
    consoleLines: List<ConsoleLine>,
    isRunningCommand: Boolean,
    onRunCommand: (String) -> Unit,
    onClearConsole: () -> Unit,
    onCopyLog: () -> Unit,
    onLaunchTermux: () -> Unit,
    modifier: Modifier = Modifier
) {
    var commandInput by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(consoleLines.size) {
        if (consoleLines.isNotEmpty()) {
            listState.animateScrollToItem(consoleLines.lastIndex)
        }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedButton(
                onClick = onLaunchTermux,
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .testTag("console_open_termux_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Open Termux", maxLines = 1)
            }
            IconButton(
                onClick = onCopyLog,
                enabled = consoleLines.isNotEmpty(),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("console_copy_log_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = "Copy console output"
                )
            }
            IconButton(
                onClick = onClearConsole,
                enabled = consoleLines.isNotEmpty(),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("console_clear_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteSweep,
                    contentDescription = "Clear console"
                )
            }
        }

        // Terminal output viewport
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.inverseSurface,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("termux_console_output")
        ) {
            LazyColumn(
                state = listState,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp)
            ) {
                items(items = consoleLines, key = { it.id }) { line ->
                    val textColor = when (line.level) {
                        ConsoleLineLevel.PROMPT -> MaterialTheme.colorScheme.primaryContainer
                        ConsoleLineLevel.SUCCESS -> MaterialTheme.colorScheme.tertiaryContainer
                        ConsoleLineLevel.ERROR -> MaterialTheme.colorScheme.errorContainer
                        ConsoleLineLevel.INFO -> MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.78f)
                        ConsoleLineLevel.OUTPUT -> MaterialTheme.colorScheme.inverseOnSurface
                    }
                    Text(
                        text = line.text,
                        color = textColor,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }
                if (isRunningCommand) {
                    item(key = "running_indicator") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 4.dp)
                        ) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Running…",
                                color = MaterialTheme.colorScheme.primaryContainer,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }

        // Quick command chips
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
        ) {
            QUICK_CONSOLE_COMMANDS.forEach { cmd ->
                FilterChip(
                    selected = false,
                    enabled = !isRunningCommand,
                    onClick = { onRunCommand(cmd) },
                    label = {
                        Text(
                            text = cmd,
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    modifier = Modifier.testTag("console_chip_${cmd.replace(" ", "_")}")
                )
            }
        }

        // Input prompt bar
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedTextField(
                value = commandInput,
                onValueChange = { commandInput = it },
                placeholder = {
                    Text(
                        text = "Type ollama list, pull gemma3:1b, help…",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace
                    )
                },
                leadingIcon = {
                    Text(
                        text = "$",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                },
                singleLine = true,
                enabled = !isRunningCommand,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        if (commandInput.isNotBlank() && !isRunningCommand) {
                            val cmd = commandInput.trim()
                            commandInput = ""
                            onRunCommand(cmd)
                        }
                    }
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("termux_console_input")
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .background(
                        color = if (!isRunningCommand && commandInput.isNotBlank()) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        shape = RoundedCornerShape(14.dp)
                    )
            ) {
                IconButton(
                    onClick = {
                        val cmd = commandInput.trim()
                        if (cmd.isNotEmpty() && !isRunningCommand) {
                            commandInput = ""
                            onRunCommand(cmd)
                        }
                    },
                    enabled = !isRunningCommand && commandInput.isNotBlank(),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("termux_console_run_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Run command",
                        tint = if (!isRunningCommand && commandInput.isNotBlank()) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UpdatesTab(
    termuxUpdateStatus: TermuxUpdateStatus?,
    localModelStatus: LocalModelStatus,
    localModelUpdateState: LocalModelUpdateState,
    localModelMetaLabel: String?,
    ollamaInstalledDetails: List<OllamaInstalledModel>,
    ollamaRunningModels: List<String>,
    isUpdatingAllOllama: Boolean,
    isPullingOllama: Boolean,
    pullingModelName: String?,
    onCheckTermuxUpdate: () -> Unit,
    onOpenTermuxOnFDroid: () -> Unit,
    onOpenFDroidWebsite: () -> Unit,
    onLaunchTermux: () -> Unit,
    onCheckLocalModelUpdate: () -> Unit,
    onUpdateLocalModel: () -> Unit,
    onOpenOnDeviceInstaller: () -> Unit,
    onRefreshOllamaDetails: () -> Unit,
    onUpdateOllamaModel: (String) -> Unit,
    onUpdateAllOllamaModels: () -> Unit,
    onCopyCommand: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
    ) {
        // 1. Termux (F-Droid) Updater Card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            border = if (termuxUpdateStatus?.isUpdateAvailable == true) {
                BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
            } else {
                null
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.SystemUpdate,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Termux (F-Droid)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    TermuxStatusBadge(termuxUpdateStatus)
                }

                val localInfo = termuxUpdateStatus?.localInfo
                val remoteInfo = termuxUpdateStatus?.remoteInfo
                Text(
                    text = buildString {
                        if (localInfo?.isTermuxInstalled == true) {
                            append("Installed: v${localInfo.installedVersionName ?: "?"} (code ${localInfo.installedVersionCode ?: "?"})")
                        } else {
                            append("Installed: Not detected on this device")
                        }
                        if (remoteInfo != null) {
                            append("\nLatest on F-Droid: v${remoteInfo.latestVersionName ?: "?"} (code ${remoteInfo.latestVersionCode})")
                        }
                        if (localInfo != null) {
                            append("\nF-Droid app: ${if (localInfo.isFDroidInstalled) "Installed" else "Not installed (opens web page)"}")
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (!termuxUpdateStatus?.errorMessage.isNullOrBlank()) {
                    Text(
                        text = termuxUpdateStatus?.errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    OutlinedButton(
                        onClick = onCheckTermuxUpdate,
                        enabled = termuxUpdateStatus?.isChecking != true,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("termux_check_fdroid_button")
                    ) {
                        if (termuxUpdateStatus?.isChecking == true) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(14.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Check F-Droid")
                    }

                    Button(
                        onClick = onOpenTermuxOnFDroid,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("termux_open_fdroid_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            when {
                                localInfo?.isTermuxInstalled != true -> "Get on F-Droid"
                                termuxUpdateStatus.isUpdateAvailable -> "Update via F-Droid"
                                else -> "Open in F-Droid"
                            }
                        )
                    }

                    if (localInfo?.isTermuxInstalled == true) {
                        OutlinedButton(
                            onClick = onLaunchTermux,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("termux_launch_from_updates_button")
                        ) {
                            Text("Launch Termux")
                        }
                    } else if (localInfo?.isFDroidInstalled == false) {
                        TextButton(
                            onClick = onOpenFDroidWebsite,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("fdroid_website_button")
                        ) {
                            Text("Get F-Droid")
                        }
                    }
                }

                Text(
                    text = "Tip: Inside Termux, run `pkg update && pkg upgrade -y` to update Ollama and llama.cpp packages. HeroBot uses F-Droid links instead of sideloading APKs for security.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 2. On-Device Gemma 3 1B Updater Card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            border = if (localModelUpdateState is LocalModelUpdateState.UpdateAvailable) {
                BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
            } else {
                null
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Memory,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "On-Device Gemma 3 1B",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    LocalModelUpdateBadge(localModelUpdateState)
                }

                Text(
                    text = when (localModelStatus) {
                        is LocalModelStatus.Ready -> {
                            val mb = localModelStatus.fileSizeBytes / (1024 * 1024)
                            "Installed • $mb MB${localModelMetaLabel?.let { " • $it" } ?: ""}"
                        }
                        is LocalModelStatus.Downloading -> {
                            val doneMb = localModelStatus.downloadedBytes / (1024 * 1024)
                            val totalMb = (localModelStatus.totalBytes / (1024 * 1024)).coerceAtLeast(1L)
                            "Downloading update… $doneMb / $totalMb MB"
                        }
                        is LocalModelStatus.Importing -> "Importing local model file…"
                        is LocalModelStatus.NotDownloaded -> "Not downloaded yet (~557 MB .litertlm)."
                        is LocalModelStatus.Error -> "Error: ${localModelStatus.message}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (localModelStatus is LocalModelStatus.Downloading) {
                    val progress = if (localModelStatus.totalBytes > 0L) {
                        (localModelStatus.downloadedBytes.toFloat() / localModelStatus.totalBytes.toFloat())
                            .coerceIn(0f, 1f)
                    } else {
                        null
                    }
                    if (progress != null) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }

                when (localModelUpdateState) {
                    is LocalModelUpdateState.UpdateAvailable -> Text(
                        text = localModelUpdateState.reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    is LocalModelUpdateState.Error -> Text(
                        text = localModelUpdateState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    else -> Unit
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    OutlinedButton(
                        onClick = onCheckLocalModelUpdate,
                        enabled = localModelUpdateState !is LocalModelUpdateState.Checking &&
                            localModelStatus !is LocalModelStatus.Downloading,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("local_model_check_update_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Check Update")
                    }

                    Button(
                        onClick = onUpdateLocalModel,
                        enabled = localModelStatus !is LocalModelStatus.Downloading &&
                            localModelStatus !is LocalModelStatus.Importing,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("local_model_update_now_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            if (localModelStatus is LocalModelStatus.Ready) "Update Model" else "Download Model"
                        )
                    }

                    TextButton(
                        onClick = onOpenOnDeviceInstaller,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text("Token / File Settings")
                    }
                }
            }
        }

        // 3. Ollama Installed Models Updater Card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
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
                        text = "Ollama Models (${ollamaInstalledDetails.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    OutlinedButton(
                        onClick = onRefreshOllamaDetails,
                        enabled = !isPullingOllama && !isUpdatingAllOllama,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("ollama_refresh_updates_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Refresh")
                    }
                }

                if (ollamaInstalledDetails.isEmpty()) {
                    Text(
                        text = "No installed Ollama models loaded yet. Start Ollama in Termux (or on your PC) and tap Refresh.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(
                        onClick = { onCopyCommand("Start Ollama", "ollama serve") },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Copy: ollama serve")
                    }
                } else {
                    Button(
                        onClick = onUpdateAllOllamaModels,
                        enabled = !isUpdatingAllOllama && !isPullingOllama,
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("ollama_update_all_button")
                    ) {
                        if (isUpdatingAllOllama) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.SystemUpdate,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            if (isUpdatingAllOllama) "Updating Ollama Models…" else "Update All Ollama Models"
                        )
                    }

                    ollamaInstalledDetails.forEachIndexed { index, model ->
                        if (index > 0) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            )
                        }
                        val isRunning = ollamaRunningModels.any { it.equals(model.name, ignoreCase = true) }
                        val isThisUpdating = isPullingOllama && pullingModelName.equals(model.name, ignoreCase = true)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = model.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (isRunning) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer
                                        ) {
                                            Text(
                                                text = "Running",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = buildString {
                                        if (model.sizeBytes > 0L) {
                                            val mb = model.sizeBytes / (1024 * 1024)
                                            append(if (mb >= 1024) "%.1f GB".format(mb / 1024.0) else "$mb MB")
                                        }
                                        model.digest?.take(10)?.let {
                                            if (isNotEmpty()) append(" • ")
                                            append(it)
                                        }
                                    }.ifBlank { "Installed on server" },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                            TextButton(
                                onClick = { onUpdateOllamaModel(model.name) },
                                enabled = !isPullingOllama && !isUpdatingAllOllama,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("ollama_update_model_${model.name}")
                            ) {
                                Text(if (isThisUpdating) "Updating…" else "Update")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScriptsTab(
    onCopyCommand: (String, String) -> Unit,
    onCopyAndOpenTermux: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
    ) {
        Text(
            text = "Tap Copy & Open to paste any command directly inside Termux on this device.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        TERMUX_SCRIPTS.forEach { script ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(12.dp)
                ) {
                    Text(
                        text = script.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = script.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.inverseSurface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = script.command,
                            color = MaterialTheme.colorScheme.inverseOnSurface,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            onClick = { onCopyCommand(script.title, script.command) },
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("script_copy_${script.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Copy")
                        }
                        Button(
                            onClick = { onCopyAndOpenTermux(script.title, script.command) },
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("script_launch_${script.id}")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Copy & Open")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TermuxStatusBadge(status: TermuxUpdateStatus?) {
    val (label, containerColor, contentColor, icon) = when {
        status == null || status.isChecking -> Quadruple(
            "Checking…",
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
            null
        )
        !status.localInfo.isTermuxInstalled -> Quadruple(
            "Not Installed",
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
            Icons.Rounded.Warning
        )
        status.isUpdateAvailable -> Quadruple(
            "Update Available",
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
            Icons.Rounded.SystemUpdate
        )
        status.isUpToDate -> Quadruple(
            "Up to Date",
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
            Icons.Rounded.CheckCircle
        )
        else -> Quadruple(
            "Installed",
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
            Icons.Rounded.CheckCircle
        )
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = containerColor
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(12.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = contentColor
            )
        }
    }
}

@Composable
private fun LocalModelUpdateBadge(state: LocalModelUpdateState) {
    val (label, containerColor, contentColor) = when (state) {
        LocalModelUpdateState.Unknown -> Triple(
            "Not Checked",
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
        LocalModelUpdateState.Checking -> Triple(
            "Checking…",
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
        is LocalModelUpdateState.UpToDate -> Triple(
            "Up to Date",
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer
        )
        is LocalModelUpdateState.UpdateAvailable -> Triple(
            "Update Available",
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer
        )
        is LocalModelUpdateState.Error -> Triple(
            "Check Failed",
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer
        )
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = containerColor
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

private fun copyText(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "Copied: $label", Toast.LENGTH_SHORT).show()
}
