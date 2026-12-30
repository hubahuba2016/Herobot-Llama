package com.herobot.ui.components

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.herobot.ai.LocalAccelerator
import com.herobot.ai.LocalModelStatus
import com.herobot.ai.OnDeviceEngineState
import com.herobot.data.local.ManagedModelEntity
import com.herobot.data.local.ManagedModelStatus
import com.herobot.data.local.ModelProvider

@Composable
fun ModelManagerDialog(
    models: List<ManagedModelEntity>,
    ollamaBaseUrl: String,
    localModelStatus: LocalModelStatus,
    onDeviceEngineState: OnDeviceEngineState,
    localAccelerator: LocalAccelerator,
    isSyncingOllama: Boolean,
    pingingModelId: String?,
    statusMessage: String?,
    onToggleEnabled: (String, Boolean) -> Unit,
    onToggleRoundtable: (String, Boolean) -> Unit,
    onMovePriorityUp: (String) -> Unit,
    onMovePriorityDown: (String) -> Unit,
    onPingModel: (ManagedModelEntity) -> Unit,
    onUpdateModelConfig: (
        id: String,
        displayName: String,
        roleTag: String,
        systemPrompt: String,
        temperature: Double,
        topP: Double,
        endpointUrl: String?
    ) -> Unit,
    onDeleteCustomModel: (String) -> Unit,
    onSyncOllamaModels: (String) -> Unit,
    onAddCustomModel: (
        provider: ModelProvider,
        modelIdentifier: String,
        displayName: String,
        roleTag: String,
        systemPrompt: String,
        endpointUrl: String?
    ) -> Unit,
    onOpenOnDeviceDownload: () -> Unit,
    onOpenOllamaInstaller: () -> Unit,
    onOpenParameters: () -> Unit,
    onLoadOnDeviceEngine: () -> Unit,
    onUnloadOnDeviceEngine: () -> Unit,
    onSelectAccelerator: (LocalAccelerator) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var editingModel by remember { mutableStateOf<ManagedModelEntity?>(null) }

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
                .fillMaxHeight(0.88f)
                .testTag("model_manager_dialog")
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
                            text = "Model Manager",
                            style = MaterialTheme.typography.titleLarge
                        )
                        val enabledCount = models.count { it.enabled }
                        val roundtableCount = models.count { it.enabled && it.inRoundtable }
                        Text(
                            text = "$enabledCount enabled • $roundtableCount in roundtable",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("model_manager_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close model manager"
                        )
                    }
                }

                if (!statusMessage.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = statusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                val tabs = listOf("Models", "Add & Sync", "Runtime")
                TabRow(selectedTabIndex = selectedTab) {
                    tabs.forEachIndexed { index, title ->
                        Tab(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            text = { Text(title, maxLines = 1) },
                            modifier = Modifier.testTag("model_manager_tab_$index")
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                when (selectedTab) {
                    0 -> ModelsRegistryTab(
                        models = models,
                        pingingModelId = pingingModelId,
                        onToggleEnabled = onToggleEnabled,
                        onToggleRoundtable = onToggleRoundtable,
                        onMovePriorityUp = onMovePriorityUp,
                        onMovePriorityDown = onMovePriorityDown,
                        onPingModel = onPingModel,
                        onEditModel = { editingModel = it },
                        onDeleteCustomModel = onDeleteCustomModel,
                        modifier = Modifier.weight(1f)
                    )
                    1 -> AddAndSyncTab(
                        initialOllamaUrl = ollamaBaseUrl,
                        isSyncingOllama = isSyncingOllama,
                        onSyncOllamaModels = onSyncOllamaModels,
                        onOpenOllamaInstaller = {
                            onDismiss()
                            onOpenOllamaInstaller()
                        },
                        onAddCustomModel = onAddCustomModel,
                        modifier = Modifier.weight(1f)
                    )
                    2 -> RuntimeTab(
                        localModelStatus = localModelStatus,
                        onDeviceEngineState = onDeviceEngineState,
                        localAccelerator = localAccelerator,
                        onOpenOnDeviceDownload = onOpenOnDeviceDownload,
                        onOpenParameters = onOpenParameters,
                        onLoadOnDeviceEngine = onLoadOnDeviceEngine,
                        onUnloadOnDeviceEngine = onUnloadOnDeviceEngine,
                        onSelectAccelerator = onSelectAccelerator,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    editingModel?.let { target ->
        EditModelConfigDialog(
            model = target,
            onSave = { displayName, roleTag, systemPrompt, temp, topP, endpoint ->
                onUpdateModelConfig(target.id, displayName, roleTag, systemPrompt, temp, topP, endpoint)
                editingModel = null
            },
            onDismiss = { editingModel = null }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModelsRegistryTab(
    models: List<ManagedModelEntity>,
    pingingModelId: String?,
    onToggleEnabled: (String, Boolean) -> Unit,
    onToggleRoundtable: (String, Boolean) -> Unit,
    onMovePriorityUp: (String) -> Unit,
    onMovePriorityDown: (String) -> Unit,
    onPingModel: (ManagedModelEntity) -> Unit,
    onEditModel: (ManagedModelEntity) -> Unit,
    onDeleteCustomModel: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("managed_models_list")
    ) {
        itemsIndexed(
            items = models,
            key = { _, item -> item.id }
        ) { index, model ->
            val provider = model.providerEnum()
            val status = model.statusEnum()
            val isPinging = pingingModelId == model.id

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = if (model.inRoundtable && model.enabled) {
                    BorderStroke(1.25.dp, MaterialTheme.colorScheme.primary)
                } else {
                    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("managed_model_card_${model.id}")
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = model.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${provider.label} • ${model.modelIdentifier} • ${model.roleTag}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Switch(
                            checked = model.enabled,
                            onCheckedChange = { onToggleEnabled(model.id, it) },
                            modifier = Modifier.testTag("model_enabled_switch_${model.id}")
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        StatusChip(status = status)
                        model.lastLatencyMs?.let { latency ->
                            MetricPill(text = "${latency} ms")
                        }
                        model.successRatePercent()?.let { rate ->
                            MetricPill(text = "$rate% ok (${model.requestCount})")
                        }
                        MetricPill(text = "T=${"%.1f".format(model.temperature)}")
                    }

                    if (!model.lastError.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = model.lastError,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        FilterChip(
                            selected = model.inRoundtable,
                            onClick = { onToggleRoundtable(model.id, !model.inRoundtable) },
                            label = { Text("Roundtable") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Forum,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            modifier = Modifier.testTag("model_roundtable_chip_${model.id}")
                        )

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { onMovePriorityUp(model.id) },
                                enabled = index > 0,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowUpward,
                                    contentDescription = "Raise priority"
                                )
                            }
                            IconButton(
                                onClick = { onMovePriorityDown(model.id) },
                                enabled = index < models.lastIndex,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowDownward,
                                    contentDescription = "Lower priority"
                                )
                            }
                            IconButton(
                                onClick = { onPingModel(model) },
                                enabled = !isPinging,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("model_ping_button_${model.id}")
                            ) {
                                if (isPinging) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.NetworkCheck,
                                        contentDescription = "Check ${model.displayName}"
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onEditModel(model) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("model_edit_button_${model.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = "Edit ${model.displayName}"
                                )
                            }
                            if (!model.isBuiltIn) {
                                IconButton(
                                    onClick = { onDeleteCustomModel(model.id) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("model_delete_button_${model.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete ${model.displayName}"
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddAndSyncTab(
    initialOllamaUrl: String,
    isSyncingOllama: Boolean,
    onSyncOllamaModels: (String) -> Unit,
    onOpenOllamaInstaller: () -> Unit,
    onAddCustomModel: (
        provider: ModelProvider,
        modelIdentifier: String,
        displayName: String,
        roleTag: String,
        systemPrompt: String,
        endpointUrl: String?
    ) -> Unit,
    modifier: Modifier = Modifier
) {
    var syncUrl by remember(initialOllamaUrl) { mutableStateOf(initialOllamaUrl) }
    var newProvider by remember { mutableStateOf(ModelProvider.OLLAMA) }
    var newModelId by remember { mutableStateOf("") }
    var newDisplayName by remember { mutableStateOf("") }
    var newRoleTag by remember { mutableStateOf("Specialist") }
    var newSystemPrompt by remember {
        mutableStateOf("You are a concise specialist contributing grounded reasoning and practical insights.")
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
    ) {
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
                    text = "Sync Installed Ollama Models",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Calls GET /api/tags on your Ollama server and registers every pulled model in Room.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = syncUrl,
                    onValueChange = { syncUrl = it },
                    label = { Text("Ollama Base URL") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ollama_sync_url_input")
                )
                Button(
                    onClick = { onSyncOllamaModels(syncUrl) },
                    enabled = !isSyncingOllama,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sync_ollama_models_button")
                ) {
                    if (isSyncingOllama) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Sync,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isSyncingOllama) "Syncing…" else "Sync from Ollama")
                }
                OutlinedButton(
                    onClick = onOpenOllamaInstaller,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("open_ollama_installer_from_manager")
                ) {
                    Text("Open Ollama Installer & Setup Menu")
                }
            }
        }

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
                    text = "Register Custom Model",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = newProvider == ModelProvider.OLLAMA,
                        onClick = { newProvider = ModelProvider.OLLAMA },
                        label = { Text("Ollama") }
                    )
                    FilterChip(
                        selected = newProvider == ModelProvider.GEMINI,
                        onClick = { newProvider = ModelProvider.GEMINI },
                        label = { Text("Gemini Cloud") }
                    )
                }
                OutlinedTextField(
                    value = newModelId,
                    onValueChange = { newModelId = it },
                    label = {
                        Text(if (newProvider == ModelProvider.OLLAMA) "Model ID (e.g. llama3.2:3b)" else "Gemini Model ID")
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_model_id_input")
                )
                OutlinedTextField(
                    value = newDisplayName,
                    onValueChange = { newDisplayName = it },
                    label = { Text("Display Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = newRoleTag,
                    onValueChange = { newRoleTag = it },
                    label = { Text("Role Tag (e.g. Critic, Coder)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = newSystemPrompt,
                    onValueChange = { newSystemPrompt = it },
                    label = { Text("Persona / System Prompt") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        onAddCustomModel(
                            newProvider,
                            newModelId,
                            newDisplayName,
                            newRoleTag,
                            newSystemPrompt,
                            if (newProvider == ModelProvider.OLLAMA) syncUrl else null
                        )
                        newModelId = ""
                        newDisplayName = ""
                    },
                    enabled = newModelId.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_custom_model_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add to Model Registry")
                }
            }
        }
    }
}

@Composable
private fun RuntimeTab(
    localModelStatus: LocalModelStatus,
    onDeviceEngineState: OnDeviceEngineState,
    localAccelerator: LocalAccelerator,
    onOpenOnDeviceDownload: () -> Unit,
    onOpenParameters: () -> Unit,
    onLoadOnDeviceEngine: () -> Unit,
    onUnloadOnDeviceEngine: () -> Unit,
    onSelectAccelerator: (LocalAccelerator) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
    ) {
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
                    text = "On-Device Gemma 3 1B Runtime",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                val fileLabel = when (localModelStatus) {
                    is LocalModelStatus.Ready -> "Model ready (${localModelStatus.fileSizeBytes / (1024 * 1024)} MB)"
                    is LocalModelStatus.Downloading -> "Downloading… ${(localModelStatus.downloadedBytes * 100 / localModelStatus.totalBytes.coerceAtLeast(1L))}%"
                    is LocalModelStatus.Importing -> "Importing local .litertlm file…"
                    is LocalModelStatus.Error -> "Error: ${localModelStatus.message}"
                    LocalModelStatus.NotDownloaded -> "Not downloaded yet"
                }
                val engineLabel = when (onDeviceEngineState) {
                    is OnDeviceEngineState.Loaded -> "Engine Loaded (${onDeviceEngineState.accelerator.label})"
                    is OnDeviceEngineState.Loading -> "Loading on ${onDeviceEngineState.accelerator.label}…"
                    is OnDeviceEngineState.Error -> "Engine Error: ${onDeviceEngineState.message}"
                    OnDeviceEngineState.Unloaded -> "Engine Unloaded"
                }
                Text(fileLabel, style = MaterialTheme.typography.bodySmall)
                Text(
                    engineLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (localModelStatus is LocalModelStatus.Downloading) {
                    val progress = (localModelStatus.downloadedBytes.toFloat() /
                        localModelStatus.totalBytes.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LocalAccelerator.entries.forEach { acc ->
                        FilterChip(
                            selected = localAccelerator == acc,
                            onClick = { onSelectAccelerator(acc) },
                            label = { Text(acc.label) }
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (localModelStatus is LocalModelStatus.Ready) {
                        if (onDeviceEngineState is OnDeviceEngineState.Loaded) {
                            OutlinedButton(
                                onClick = onUnloadOnDeviceEngine,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Unload Engine")
                            }
                        } else {
                            Button(
                                onClick = onLoadOnDeviceEngine,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Load Engine")
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = onOpenOnDeviceDownload,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Download / Import")
                    }
                }
            }
        }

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
                    text = "Global Routing & Parameters",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Adjust global Temperature, Top-P, Ollama URL, Gemini reasoning mode, and Remember Across History memory.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = onOpenParameters,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Open Parameters & Memory Settings")
                }
            }
        }
    }
}

@Composable
private fun StatusChip(status: ManagedModelStatus) {
    val (bg, fg) = when (status) {
        ManagedModelStatus.READY -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        ManagedModelStatus.AVAILABLE -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        ManagedModelStatus.DOWNLOADING -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        ManagedModelStatus.ERROR, ManagedModelStatus.OFFLINE ->
            MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        ManagedModelStatus.NOT_DOWNLOADED ->
            MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(shape = RoundedCornerShape(6.dp), color = bg) {
        Text(
            text = status.label,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun MetricPill(text: String) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun EditModelConfigDialog(
    model: ManagedModelEntity,
    onSave: (
        displayName: String,
        roleTag: String,
        systemPrompt: String,
        temperature: Double,
        topP: Double,
        endpointUrl: String?
    ) -> Unit,
    onDismiss: () -> Unit
) {
    var displayName by remember(model.id) { mutableStateOf(model.displayName) }
    var roleTag by remember(model.id) { mutableStateOf(model.roleTag) }
    var systemPrompt by remember(model.id) { mutableStateOf(model.systemPrompt) }
    var tempText by remember(model.id) { mutableStateOf("%.2f".format(model.temperature)) }
    var topPText by remember(model.id) { mutableStateOf("%.2f".format(model.topP)) }
    var endpoint by remember(model.id) { mutableStateOf(model.endpointUrl.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit ${model.displayName}") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("Display Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = roleTag,
                    onValueChange = { roleTag = it },
                    label = { Text("Role Tag") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = systemPrompt,
                    onValueChange = { systemPrompt = it },
                    label = { Text("Persona / System Prompt") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = tempText,
                        onValueChange = { tempText = it },
                        label = { Text("Temp") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = topPText,
                        onValueChange = { topPText = it },
                        label = { Text("Top-P") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (model.providerEnum() == ModelProvider.OLLAMA) {
                    OutlinedTextField(
                        value = endpoint,
                        onValueChange = { endpoint = it },
                        label = { Text("Ollama URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val temp = tempText.toDoubleOrNull() ?: model.temperature
                    val topP = topPText.toDoubleOrNull() ?: model.topP
                    onSave(
                        displayName,
                        roleTag,
                        systemPrompt,
                        temp,
                        topP,
                        endpoint.takeIf { it.isNotBlank() }
                    )
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
