package com.herobot.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.herobot.R
import com.herobot.ai.AssistantRole
import com.herobot.ai.ConversationStyle
import com.herobot.ai.LocalAccelerator
import com.herobot.ai.LocalModelStatus
import com.herobot.ai.ReasoningSelection
import com.herobot.data.DBHelper
import com.herobot.data.local.ManagedModelEntity
import com.herobot.data.local.ModelProvider
import com.herobot.engine.OllamaClient
import com.herobot.model.ChatMessage
import com.herobot.ui.components.AccountDialog
import com.herobot.ui.components.ChatMessageRow
import com.herobot.ui.components.HistoryDialog
import com.herobot.ui.components.ModelManagerDialog
import com.herobot.ui.components.OllamaInstallerDialog
import com.herobot.ui.components.ParametersDialog
import com.herobot.ui.components.RoundtableDialog
import com.herobot.ui.components.TermuxConsoleDialog
import com.herobot.ui.components.TrainBotDialog

private val STARTER_PROMPTS = listOf(
    "Why does the sky appear blue? Explain step by step",
    "Solve 2x + 5 = 15 and explain each step",
    "Help me design an offline-first Android app",
    "Compare Kotlin Coroutines vs Flows"
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ChatScreen(
    uiState: ChatUiState,
    onSendInput: (String) -> Unit,
    onVoiceInputClick: () -> Unit,
    onSelectReasoningMode: (ReasoningSelection) -> Unit,
    onToggleGeminiReasoning: (Boolean) -> Unit,
    onRetryError: () -> Unit,
    onDismissError: () -> Unit,
    onToggleTts: () -> Unit,
    onOpenTrainDialog: () -> Unit,
    onDismissTrainDialog: () -> Unit,
    onSaveTraining: (String, String) -> Unit,
    onOpenParametersDialog: () -> Unit,
    onDismissParametersDialog: () -> Unit,
    onUpdateParameter: (String, String) -> Unit,
    onDownloadLocalModel: (String, String) -> Unit,
    onCancelLocalDownload: () -> Unit,
    onImportLocalModel: () -> Unit,
    onLoadLocalModel: () -> Unit,
    onUnloadLocalModel: () -> Unit,
    onDeleteLocalModel: () -> Unit,
    onSelectLocalAccelerator: (LocalAccelerator) -> Unit,
    onOpenAccountDialog: () -> Unit,
    onDismissAccountDialog: () -> Unit,
    onSavePersonalApiKey: (String) -> Unit,
    onClearPersonalApiKey: () -> Unit,
    onOpenHistoryDialog: () -> Unit,
    onDismissHistoryDialog: () -> Unit,
    onHistorySearchChange: (String) -> Unit,
    onPreviewSession: (String) -> Unit,
    onCloseSessionPreview: () -> Unit,
    onSelectSession: (String) -> Unit,
    onNewChatSession: () -> Unit,
    onDeleteSession: (String) -> Unit,
    onOpenModelManagerDialog: () -> Unit,
    onDismissModelManagerDialog: () -> Unit,
    onOpenOllamaInstallerDialog: () -> Unit,
    onDismissOllamaInstallerDialog: () -> Unit,
    onCheckOllamaConnection: (String) -> Unit,
    onPullOllamaModel: (String, String) -> Unit,
    onCancelOllamaPull: () -> Unit,
    onSelectActiveOllamaModel: (String, String) -> Unit,
    onDeleteOllamaServerModel: (String, String) -> Unit,
    onOpenTermuxConsoleDialog: () -> Unit,
    onDismissTermuxConsoleDialog: () -> Unit,
    onRunConsoleCommand: (String) -> Unit,
    onClearConsoleLines: () -> Unit,
    onCheckTermuxUpdate: () -> Unit,
    onCheckLocalModelUpdate: () -> Unit,
    onUpdateLocalModel: () -> Unit,
    onRefreshOllamaDetails: () -> Unit,
    onUpdateOllamaModelFromConsole: (String) -> Unit,
    onUpdateAllOllamaModels: () -> Unit,
    onToggleModelEnabled: (String, Boolean) -> Unit,
    onToggleModelRoundtable: (String, Boolean) -> Unit,
    onMoveModelPriorityUp: (String) -> Unit,
    onMoveModelPriorityDown: (String) -> Unit,
    onPingModel: (ManagedModelEntity) -> Unit,
    onUpdateModelConfig: (String, String, String, String, Double, Double, String?) -> Unit,
    onDeleteCustomModel: (String) -> Unit,
    onSyncOllamaModels: (String) -> Unit,
    onAddCustomModel: (ModelProvider, String, String, String, String, String?) -> Unit,
    onOpenRoundtableDialog: () -> Unit,
    onDismissRoundtableDialog: () -> Unit,
    onToggleRoundtableMode: (Boolean) -> Unit,
    onSelectRoundtableStyle: (ConversationStyle) -> Unit,
    onSelectRoundtableRounds: (Int) -> Unit,
    onToggleRoundtableConsensus: (Boolean) -> Unit,
    onStartRoundtableConversation: (String) -> Unit,
    onStopGeneration: () -> Unit,
    onSignOutClick: () -> Unit,
    onClearChat: () -> Unit,
    speakingMessageId: Long? = null,
    onPlayMessageAudio: (ChatMessage) -> Unit = {}
) {
    var inputText by rememberSaveable { mutableStateOf("") }
    var showOverflowMenu by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    var autoFollowBottom by remember { mutableStateOf(true) }
    val showScrollToBottom by remember {
        derivedStateOf { uiState.messages.isNotEmpty() && listState.canScrollForward }
    }
    val viewportHeight by remember {
        derivedStateOf { listState.layoutInfo.viewportSize.height }
    }

    LaunchedEffect(listState.isScrollInProgress, listState.canScrollForward) {
        if (listState.isScrollInProgress && listState.canScrollForward) {
            autoFollowBottom = false
        } else if (!listState.canScrollForward) {
            autoFollowBottom = true
        }
    }

    LaunchedEffect(uiState.activeSessionId) {
        autoFollowBottom = true
    }

    val lastMessage = uiState.messages.lastOrNull()
    val lastMessageLength = lastMessage?.text?.length ?: 0
    LaunchedEffect(uiState.activeSessionId, uiState.messages.size, lastMessageLength, viewportHeight) {
        if (uiState.messages.isNotEmpty() && autoFollowBottom && !listState.isScrollInProgress) {
            listState.scrollToItem(
                index = uiState.messages.lastIndex,
                scrollOffset = 100_000
            )
        }
    }

    if (uiState.showTrainDialog) {
        TrainBotDialog(
            onDismiss = onDismissTrainDialog,
            onSave = onSaveTraining
        )
    }

    if (uiState.showParametersDialog) {
        ParametersDialog(
            useGeminiReasoning = uiState.useGeminiReasoning,
            parameters = uiState.parameters,
            localModelStatus = uiState.localModelStatus,
            onDeviceEngineState = uiState.onDeviceEngineState,
            localAccelerator = uiState.localAccelerator,
            initialModelUrl = uiState.localModelUrl,
            initialHfToken = uiState.huggingFaceToken,
            onToggleGeminiReasoning = onToggleGeminiReasoning,
            onUpdateParameter = onUpdateParameter,
            onDownloadLocalModel = onDownloadLocalModel,
            onCancelDownload = onCancelLocalDownload,
            onImportLocalModel = onImportLocalModel,
            onLoadLocalModel = onLoadLocalModel,
            onUnloadLocalModel = onUnloadLocalModel,
            onDeleteLocalModel = onDeleteLocalModel,
            onSelectAccelerator = onSelectLocalAccelerator,
            onDismiss = onDismissParametersDialog
        )
    }

    if (uiState.showAccountDialog) {
        AccountDialog(
            displayName = uiState.userDisplayName,
            email = uiState.userEmail,
            hasPersonalApiKey = uiState.hasPersonalApiKey,
            initialApiKey = uiState.personalApiKey,
            onSaveApiKey = onSavePersonalApiKey,
            onClearApiKey = onClearPersonalApiKey,
            onSignOut = {
                onDismissAccountDialog()
                onSignOutClick()
            },
            onDismiss = onDismissAccountDialog
        )
    }

    if (uiState.showHistoryDialog) {
        HistoryDialog(
            sessions = uiState.savedSessions,
            totalMessageCount = uiState.totalRoomMessageCount,
            activeSessionId = uiState.activeSessionId,
            searchQuery = uiState.historySearchQuery,
            searchResults = uiState.historySearchResults,
            isSearching = uiState.isHistorySearching,
            previewSessionId = uiState.previewSessionId,
            previewSessionTitle = uiState.previewSessionTitle,
            previewMessages = uiState.previewSessionMessages,
            isLoadingPreview = uiState.isLoadingPreview,
            onSearchQueryChange = onHistorySearchChange,
            onPreviewSession = onPreviewSession,
            onClosePreview = onCloseSessionPreview,
            onSelectSession = onSelectSession,
            onNewChat = onNewChatSession,
            onDeleteSession = onDeleteSession,
            onDismiss = onDismissHistoryDialog
        )
    }

    if (uiState.showModelManagerDialog) {
        ModelManagerDialog(
            models = uiState.managedModels,
            ollamaBaseUrl = uiState.parameters[DBHelper.KEY_OLLAMA_URL]
                ?.trim()?.takeIf { it.isNotEmpty() } ?: OllamaClient.DEFAULT_ENDPOINT_URL,
            localModelStatus = uiState.localModelStatus,
            onDeviceEngineState = uiState.onDeviceEngineState,
            localAccelerator = uiState.localAccelerator,
            isSyncingOllama = uiState.isSyncingOllama,
            pingingModelId = uiState.pingingModelId,
            statusMessage = uiState.modelManagerStatusMessage,
            onToggleEnabled = onToggleModelEnabled,
            onToggleRoundtable = onToggleModelRoundtable,
            onMovePriorityUp = onMoveModelPriorityUp,
            onMovePriorityDown = onMoveModelPriorityDown,
            onPingModel = onPingModel,
            onUpdateModelConfig = onUpdateModelConfig,
            onDeleteCustomModel = onDeleteCustomModel,
            onSyncOllamaModels = onSyncOllamaModels,
            onAddCustomModel = onAddCustomModel,
            onOpenOnDeviceDownload = {
                onDismissModelManagerDialog()
                onOpenParametersDialog()
            },
            onOpenOllamaInstaller = {
                onDismissModelManagerDialog()
                onOpenOllamaInstallerDialog()
            },
            onOpenParameters = {
                onDismissModelManagerDialog()
                onOpenParametersDialog()
            },
            onLoadOnDeviceEngine = onLoadLocalModel,
            onUnloadOnDeviceEngine = onUnloadLocalModel,
            onSelectAccelerator = onSelectLocalAccelerator,
            onDismiss = onDismissModelManagerDialog
        )
    }

    if (uiState.showOllamaInstallerDialog) {
        OllamaInstallerDialog(
            state = uiState.ollamaInstallerState,
            activeOllamaModel = uiState.parameters[DBHelper.KEY_MODEL]
                ?.trim()?.takeIf { it.isNotEmpty() } ?: OllamaClient.DEFAULT_MODEL,
            isOnDeviceGemmaReady = uiState.localModelStatus is LocalModelStatus.Ready,
            onCheckConnection = onCheckOllamaConnection,
            onPullModel = onPullOllamaModel,
            onCancelPull = onCancelOllamaPull,
            onSelectActiveModel = onSelectActiveOllamaModel,
            onDeleteServerModel = onDeleteOllamaServerModel,
            onOpenOnDeviceInstaller = onOpenParametersDialog,
            onOpenTermuxConsole = onOpenTermuxConsoleDialog,
            onDismiss = onDismissOllamaInstallerDialog
        )
    }

    if (uiState.showTermuxConsoleDialog) {
        TermuxConsoleDialog(
            ollamaUrl = uiState.parameters[DBHelper.KEY_OLLAMA_URL]
                ?.trim()?.takeIf { it.isNotEmpty() } ?: OllamaClient.DEFAULT_ENDPOINT_URL,
            consoleLines = uiState.consoleLines,
            isRunningCommand = uiState.isConsoleRunningCommand,
            termuxUpdateStatus = uiState.termuxUpdateStatus,
            localModelStatus = uiState.localModelStatus,
            localModelUpdateState = uiState.localModelUpdateState,
            localModelMetaLabel = uiState.localModelMetaLabel,
            ollamaInstalledDetails = uiState.ollamaInstalledDetails,
            ollamaRunningModels = uiState.ollamaRunningModels,
            isUpdatingAllOllama = uiState.isUpdatingAllOllama,
            isPullingOllama = uiState.ollamaInstallerState.isPulling,
            pullingModelName = uiState.ollamaInstallerState.pullingModelName,
            onRunCommand = onRunConsoleCommand,
            onClearConsole = onClearConsoleLines,
            onCheckTermuxUpdate = onCheckTermuxUpdate,
            onCheckLocalModelUpdate = onCheckLocalModelUpdate,
            onUpdateLocalModel = onUpdateLocalModel,
            onRefreshOllamaDetails = onRefreshOllamaDetails,
            onUpdateOllamaModel = onUpdateOllamaModelFromConsole,
            onUpdateAllOllamaModels = onUpdateAllOllamaModels,
            onOpenOnDeviceInstaller = onOpenParametersDialog,
            onDismiss = onDismissTermuxConsoleDialog
        )
    }

    if (uiState.showRoundtableDialog) {
        RoundtableDialog(
            models = uiState.managedModels,
            isRoundtableModeEnabled = uiState.isRoundtableMode,
            style = uiState.roundtableStyle,
            rounds = uiState.roundtableRounds,
            includeConsensus = uiState.roundtableIncludeConsensus,
            onToggleRoundtableMode = onToggleRoundtableMode,
            onSelectStyle = onSelectRoundtableStyle,
            onSelectRounds = onSelectRoundtableRounds,
            onToggleConsensus = onToggleRoundtableConsensus,
            onToggleParticipant = onToggleModelRoundtable,
            onStartConversation = onStartRoundtableConversation,
            onOpenModelManager = onOpenModelManagerDialog,
            onDismiss = onDismissRoundtableDialog
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal
        ),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(
                                painter = painterResource(id = R.drawable.img_herobot_avatar),
                                contentDescription = "HeroBot logo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .border(
                                        1.dp,
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                                        CircleShape
                                    )
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = stringResource(R.string.app_name),
                                    style = MaterialTheme.typography.titleLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val quotaLabel = if (uiState.hasPersonalApiKey) "Personal Key" else "Shared Quota"
                                Text(
                                    text = when {
                                        uiState.isSeeding -> "Loading knowledge base…"
                                        uiState.isUsingOnDeviceGemma ->
                                            "On-Device • Gemma 3 1B (${uiState.localAccelerator.label})"
                                        uiState.isUsingOllamaFallback ->
                                            "Ollama Fallback • ${uiState.activeModelName}"
                                        uiState.useGeminiReasoning ->
                                            "${uiState.activeRole.title} • ${uiState.activeModelName} • $quotaLabel"
                                        uiState.localModelStatus is LocalModelStatus.Ready ->
                                            "Local • Gemma 3 1B Ready • ${uiState.knowledgeCount} Q&A"
                                        else -> "Local Engine • ${uiState.knowledgeCount} Q&A pairs"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = onOpenHistoryDialog,
                            modifier = Modifier.testTag("history_action_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.History,
                                contentDescription = stringResource(R.string.history_action_cd)
                            )
                        }
                        IconButton(
                            onClick = onOpenModelManagerDialog,
                            modifier = Modifier.testTag("model_manager_action_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Hub,
                                contentDescription = stringResource(R.string.model_manager_cd)
                            )
                        }
                        Box {
                            IconButton(
                                onClick = { showOverflowMenu = true },
                                modifier = Modifier.testTag("more_options_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = stringResource(R.string.more_options_cd)
                                )
                            }
                            DropdownMenu(
                                expanded = showOverflowMenu,
                                onDismissRequest = { showOverflowMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.menu_model_chat)) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Forum,
                                            contentDescription = null
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        onOpenRoundtableDialog()
                                    },
                                    modifier = Modifier.testTag("menu_roundtable_button")
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.menu_model_manager)) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Hub,
                                            contentDescription = null
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        onOpenModelManagerDialog()
                                    },
                                    modifier = Modifier.testTag("menu_model_manager_button")
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.menu_install_ollama)) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Download,
                                            contentDescription = null
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        onOpenOllamaInstallerDialog()
                                    },
                                    modifier = Modifier.testTag("menu_install_ollama_button")
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.menu_termux_console)) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Terminal,
                                            contentDescription = null
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        onOpenTermuxConsoleDialog()
                                    },
                                    modifier = Modifier.testTag("menu_termux_console_button")
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.settings_action_cd)) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Tune,
                                            contentDescription = null
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        onOpenParametersDialog()
                                    },
                                    modifier = Modifier.testTag("settings_action_button")
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.menu_account)) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.AccountCircle,
                                            contentDescription = null,
                                            tint = if (uiState.hasPersonalApiKey) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        onOpenAccountDialog()
                                    },
                                    modifier = Modifier.testTag("account_action_button")
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            stringResource(
                                                if (uiState.isTtsEnabled) {
                                                    R.string.menu_voice_on
                                                } else {
                                                    R.string.menu_voice_off
                                                }
                                            )
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (uiState.isTtsEnabled) {
                                                Icons.AutoMirrored.Rounded.VolumeUp
                                            } else {
                                                Icons.AutoMirrored.Rounded.VolumeOff
                                            },
                                            contentDescription = null
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        onToggleTts()
                                    },
                                    modifier = Modifier.testTag("tts_toggle_button")
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.menu_train)) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Psychology,
                                            contentDescription = null
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        onOpenTrainDialog()
                                    },
                                    modifier = Modifier.testTag("train_action_button")
                                )
                                if (uiState.messages.isNotEmpty()) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.menu_clear_chat)) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = null
                                            )
                                        },
                                        onClick = {
                                            showOverflowMenu = false
                                            onClearChat()
                                        },
                                        modifier = Modifier.testTag("clear_chat_button")
                                    )
                                }
                            }
                        }
                    }
                )

                if (uiState.useGeminiReasoning || uiState.isRoundtableMode) {
                    RoleSelectorBar(
                        selection = uiState.reasoningSelection,
                        isRoundtableMode = uiState.isRoundtableMode,
                        roundtableCount = uiState.managedModels.count { it.enabled && it.inRoundtable },
                        onOpenRoundtable = onOpenRoundtableDialog,
                        onSelect = { selection ->
                            onToggleRoundtableMode(false)
                            onSelectReasoningMode(selection)
                        }
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    if (uiState.messages.isEmpty()) {
                        EmptyChatWelcome(
                            userDisplayName = uiState.userDisplayName,
                            hasPersonalApiKey = uiState.hasPersonalApiKey,
                            isLocalGemmaReady = uiState.localModelStatus is LocalModelStatus.Ready,
                            activeRole = uiState.activeRole,
                            isAuto = uiState.reasoningSelection is ReasoningSelection.Auto,
                            onPromptClick = onSendInput,
                            onOpenAccountDialog = onOpenAccountDialog,
                            onOpenParametersDialog = onOpenParametersDialog,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    } else {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(top = 12.dp, bottom = 20.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("chat_message_list")
                        ) {
                            items(
                                count = uiState.messages.size,
                                key = { index -> "${uiState.messages[index].id}_$index" }
                            ) { index ->
                                val message = uiState.messages[index]
                                ChatMessageRow(
                                    message = message,
                                    isSpeaking = speakingMessageId == message.id,
                                    onPlayAudioClick = onPlayMessageAudio
                                )
                            }
                        }

                        androidx.compose.animation.AnimatedVisibility(
                            visible = showScrollToBottom,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(12.dp)
                        ) {
                            SmallFloatingActionButton(
                                onClick = {
                                    autoFollowBottom = true
                                    coroutineScope.launch {
                                        if (uiState.messages.isNotEmpty()) {
                                            listState.animateScrollToItem(
                                                index = uiState.messages.lastIndex,
                                                scrollOffset = 100_000
                                            )
                                        }
                                    }
                                },
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.testTag("scroll_to_bottom_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = stringResource(R.string.scroll_to_bottom_cd)
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = uiState.errorMessage != null,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    uiState.errorMessage?.let { errorMsg ->
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                .testTag("error_banner")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ErrorOutline,
                                    contentDescription = "Error",
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = errorMsg,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                if (!uiState.hasPersonalApiKey &&
                                    errorMsg.contains("quota", ignoreCase = true)
                                ) {
                                    TextButton(
                                        onClick = onOpenAccountDialog,
                                        modifier = Modifier.testTag("error_add_key_button")
                                    ) {
                                        Text("Add Key")
                                    }
                                }
                                if (errorMsg.contains("Ollama", ignoreCase = true) ||
                                    errorMsg.contains("Gemma", ignoreCase = true)
                                ) {
                                    TextButton(
                                        onClick = onOpenParametersDialog,
                                        modifier = Modifier.testTag("error_ollama_settings_button")
                                    ) {
                                        Text("Local AI")
                                    }
                                }
                                if (uiState.lastFailedPrompt != null) {
                                    TextButton(
                                        onClick = onRetryError,
                                        modifier = Modifier.testTag("retry_error_button")
                                    ) {
                                        Text("Retry")
                                    }
                                }
                                IconButton(
                                    onClick = onDismissError,
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Dismiss error",
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = uiState.isProcessing,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .testTag("thinking_indicator")
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = when {
                                uiState.isRoundtableRunning && !uiState.roundtableStatusText.isNullOrBlank() ->
                                    uiState.roundtableStatusText
                                uiState.isUsingOnDeviceGemma ->
                                    "On-Device Gemma 3 1B (${uiState.localAccelerator.label}) is reasoning…"
                                uiState.isUsingOllamaFallback ->
                                    "Gemini unavailable • Ollama (${uiState.activeModelName}) is reasoning…"
                                uiState.useGeminiReasoning ->
                                    "${uiState.activeRole.title} (${uiState.activeModelName}) is reasoning…"
                                else ->
                                    "HeroBot is thinking…"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                AnimatedVisibility(
                    visible = uiState.isRoundtableMode,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            val count = uiState.managedModels.count { it.enabled && it.inRoundtable }
                            Text(
                                text = "Model Chat ON • ${uiState.roundtableStyle.label} • $count models • ${uiState.roundtableRounds}R",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onOpenRoundtableDialog) {
                                Text("Configure")
                            }
                            TextButton(onClick = { onToggleRoundtableMode(false) }) {
                                Text("Off")
                            }
                        }
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 3.dp,
                    shadowElevation = 6.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        OutlinedTextField(
                            value = inputText,
                            onValueChange = { inputText = it },
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.input_placeholder),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            },
                            enabled = !uiState.isProcessing,
                            maxLines = 4,
                            shape = RoundedCornerShape(24.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                            ),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(
                                onSend = {
                                    if (inputText.isNotBlank() && !uiState.isProcessing) {
                                        autoFollowBottom = true
                                        onSendInput(inputText)
                                        inputText = ""
                                    }
                                }
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("chat_input_field")
                        )

                        Spacer(modifier = Modifier.width(6.dp))

                        IconButton(
                            onClick = onVoiceInputClick,
                            enabled = !uiState.isProcessing,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("voice_input_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = stringResource(R.string.voice_cd),
                                tint = MaterialTheme.colorScheme.secondary
                            )
                        }

                        Spacer(modifier = Modifier.width(2.dp))

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(
                                    if (uiState.isProcessing) {
                                        MaterialTheme.colorScheme.errorContainer
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    }
                                )
                                .combinedClickable(
                                    onClick = {
                                        if (uiState.isProcessing) {
                                            onStopGeneration()
                                        } else if (inputText.isNotBlank()) {
                                            autoFollowBottom = true
                                            onSendInput(inputText)
                                            inputText = ""
                                        }
                                    },
                                    onLongClick = {
                                        if (!uiState.isProcessing) onOpenTrainDialog()
                                    }
                                )
                                .testTag(if (uiState.isProcessing) "stop_generation_button" else "send_button")
                        ) {
                            Icon(
                                imageVector = if (uiState.isProcessing) {
                                    Icons.Rounded.Stop
                                } else {
                                    Icons.AutoMirrored.Rounded.Send
                                },
                                contentDescription = stringResource(
                                    if (uiState.isProcessing) R.string.stop_generation_cd else R.string.send_cd
                                ),
                                tint = if (uiState.isProcessing) {
                                    MaterialTheme.colorScheme.onErrorContainer
                                } else {
                                    MaterialTheme.colorScheme.onPrimary
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RoleSelectorBar(
    selection: ReasoningSelection,
    isRoundtableMode: Boolean,
    roundtableCount: Int,
    onOpenRoundtable: () -> Unit,
    onSelect: (ReasoningSelection) -> Unit
) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            FilterChip(
                selected = isRoundtableMode,
                onClick = onOpenRoundtable,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Forum,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = {
                    Text(
                        text = if (roundtableCount >= 2) "Model Chat ($roundtableCount)" else "Model Chat",
                        style = MaterialTheme.typography.labelMedium
                    )
                },
                modifier = Modifier.testTag("role_chip_roundtable")
            )

            FilterChip(
                selected = !isRoundtableMode && selection is ReasoningSelection.Auto,
                onClick = { onSelect(ReasoningSelection.Auto) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = {
                    Text(
                        text = "Auto Route",
                        style = MaterialTheme.typography.labelMedium
                    )
                },
                modifier = Modifier.testTag("role_chip_auto")
            )

            AssistantRole.entries.forEach { role ->
                val isSelected = !isRoundtableMode && selection is ReasoningSelection.Fixed && selection.role == role
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelect(ReasoningSelection.Fixed(role)) },
                    label = {
                        Text(
                            text = "${role.shortLabel} (${role.modelName.removePrefix("gemini-")})",
                            style = MaterialTheme.typography.labelMedium
                        )
                    },
                    modifier = Modifier.testTag("role_chip_${role.name.lowercase()}")
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyChatWelcome(
    userDisplayName: String,
    hasPersonalApiKey: Boolean,
    isLocalGemmaReady: Boolean,
    activeRole: AssistantRole,
    isAuto: Boolean,
    onPromptClick: (String) -> Unit,
    onOpenAccountDialog: () -> Unit,
    onOpenParametersDialog: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp)
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_herobot_avatar),
            contentDescription = "HeroBot welcome emblem",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(88.dp)
                .clip(CircleShape)
                .border(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f), CircleShape)
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "Welcome, $userDisplayName",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (isAuto) {
                "Your chats & taught Q&A sync to your Google account. Auto Route balances speed and deep reasoning."
            } else {
                "${activeRole.title} (${activeRole.modelName}): ${activeRole.description}"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (!hasPersonalApiKey) {
            TextButton(
                onClick = onOpenAccountDialog,
                modifier = Modifier.testTag("welcome_add_key_button")
            ) {
                Text("Optional: Add your own Gemini API key")
            }
        }
        if (!isLocalGemmaReady) {
            TextButton(
                onClick = onOpenParametersDialog,
                modifier = Modifier.testTag("welcome_download_gemma_button")
            ) {
                Text("Download On-Device Gemma 3 1B for offline fallback")
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            STARTER_PROMPTS.forEach { prompt ->
                AssistChip(
                    onClick = { onPromptClick(prompt) },
                    label = {
                        Text(
                            text = prompt,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                )
            }
        }
    }
}
