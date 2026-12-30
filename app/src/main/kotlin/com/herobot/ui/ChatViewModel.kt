package com.herobot.ui

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.firestore.FirebaseFirestoreException
import com.herobot.ai.AssistantRole
import com.herobot.ai.ConversationStyle
import com.herobot.ai.GeminiChatService
import com.herobot.ai.GeminiModelRouter
import com.herobot.ai.GeminiStreamEvent
import com.herobot.ai.LocalAccelerator
import com.herobot.ai.LocalModelManager
import com.herobot.ai.LocalModelStatus
import com.herobot.ai.LocalModelUpdateState
import com.herobot.ai.ModelManagerRepository
import com.herobot.ai.MultiModelConversationOrchestrator
import com.herobot.ai.OnDeviceEngineState
import com.herobot.ai.OnDeviceGemmaService
import com.herobot.ai.OnDeviceStreamEvent
import com.herobot.ai.ReasoningSelection
import com.herobot.ai.RoundtableTurnEvent
import com.herobot.data.DBHelper
import com.herobot.data.UserApiKeyStore
import com.herobot.data.local.ConversationHistoryRepository
import com.herobot.data.local.ConversationMessageEntity
import com.herobot.data.local.ConversationSessionSummary
import com.herobot.data.local.CrossSessionMessageRow
import com.herobot.data.local.ManagedModelEntity
import com.herobot.data.local.ModelProvider
import com.herobot.data.remote.UserChatRepository
import com.herobot.engine.ChatbotEngine
import com.herobot.engine.MathEngine
import com.herobot.engine.NLPHelper
import com.herobot.engine.OllamaChatTurn
import com.herobot.engine.OllamaClient
import com.herobot.engine.OllamaInstalledModel
import com.herobot.engine.OllamaPullEvent
import com.herobot.engine.OllamaStreamEvent
import com.herobot.engine.TermuxIntegration
import com.herobot.engine.TermuxUpdateStatus
import com.herobot.model.BotResponse
import com.herobot.model.ChatMessage
import com.herobot.ui.components.ConsoleLine
import com.herobot.ui.components.ConsoleLineLevel
import com.herobot.ui.components.OllamaInstallerUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ChatUiState(
    val messages: List<ChatMessage> = emptyList(),
    val isProcessing: Boolean = false,
    val isSeeding: Boolean = true,
    val knowledgeCount: Int = 0,
    val isTtsEnabled: Boolean = true,
    val useGeminiReasoning: Boolean = true,
    val isUsingOllamaFallback: Boolean = false,
    val isUsingOnDeviceGemma: Boolean = false,
    val reasoningSelection: ReasoningSelection = ReasoningSelection.Auto,
    val activeRole: AssistantRole = AssistantRole.GENERAL,
    val activeModelName: String = AssistantRole.GENERAL.modelName,
    val errorMessage: String? = null,
    val lastFailedPrompt: String? = null,
    val showTrainDialog: Boolean = false,
    val showParametersDialog: Boolean = false,
    val showAccountDialog: Boolean = false,
    val showHistoryDialog: Boolean = false,
    val showModelManagerDialog: Boolean = false,
    val showOllamaInstallerDialog: Boolean = false,
    val showTermuxConsoleDialog: Boolean = false,
    val showRoundtableDialog: Boolean = false,
    val ollamaInstallerState: OllamaInstallerUiState = OllamaInstallerUiState(),
    val termuxUpdateStatus: TermuxUpdateStatus? = null,
    val consoleLines: List<ConsoleLine> = emptyList(),
    val isConsoleRunningCommand: Boolean = false,
    val ollamaInstalledDetails: List<OllamaInstalledModel> = emptyList(),
    val ollamaRunningModels: List<String> = emptyList(),
    val isUpdatingAllOllama: Boolean = false,
    val localModelUpdateState: LocalModelUpdateState = LocalModelUpdateState.Unknown,
    val localModelMetaLabel: String? = null,
    val activeSessionId: String? = null,
    val savedSessions: List<ConversationSessionSummary> = emptyList(),
    val totalRoomMessageCount: Int = 0,
    val historySearchQuery: String = "",
    val historySearchResults: List<CrossSessionMessageRow> = emptyList(),
    val isHistorySearching: Boolean = false,
    val previewSessionId: String? = null,
    val previewSessionTitle: String? = null,
    val previewSessionMessages: List<ConversationMessageEntity> = emptyList(),
    val isLoadingPreview: Boolean = false,
    val managedModels: List<ManagedModelEntity> = emptyList(),
    val isSyncingOllama: Boolean = false,
    val pingingModelId: String? = null,
    val modelManagerStatusMessage: String? = null,
    val isRoundtableMode: Boolean = false,
    val isRoundtableRunning: Boolean = false,
    val roundtableStatusText: String? = null,
    val roundtableStyle: ConversationStyle = ConversationStyle.COLLABORATIVE,
    val roundtableRounds: Int = 1,
    val roundtableIncludeConsensus: Boolean = true,
    val parameters: Map<String, String> = emptyMap(),
    val userDisplayName: String = "HeroBot User",
    val userEmail: String? = null,
    val hasPersonalApiKey: Boolean = false,
    val personalApiKey: String = "",
    val localModelStatus: LocalModelStatus = LocalModelStatus.NotDownloaded,
    val onDeviceEngineState: OnDeviceEngineState = OnDeviceEngineState.Unloaded,
    val localAccelerator: LocalAccelerator = LocalAccelerator.CPU,
    val localModelUrl: String = LocalModelManager.DEFAULT_DOWNLOAD_URL,
    val huggingFaceToken: String = ""
)

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(
    private val localEngine: ChatbotEngine,
    private val userRepository: UserChatRepository,
    private val conversationRepository: ConversationHistoryRepository,
    private val modelManagerRepository: ModelManagerRepository,
    private val apiKeyStore: UserApiKeyStore,
    private val localModelManager: LocalModelManager,
    private val onDeviceGemmaService: OnDeviceGemmaService,
    private val currentUserId: String,
    userDisplayName: String?,
    userEmail: String?,
    private val userPhotoUrl: String?
) : ViewModel() {

    private val geminiService = GeminiChatService()
    private val roundtableOrchestrator = MultiModelConversationOrchestrator(
        geminiChatService = geminiService,
        onDeviceGemmaService = onDeviceGemmaService,
        localModelManager = localModelManager,
        modelManagerRepository = modelManagerRepository
    )

    private var activeGenerationJob: Job? = null
    private var historySearchJob: Job? = null
    private var ollamaPullJob: Job? = null
    private var nextConsoleLineId: Long = 1L
    private val _activeSessionId = MutableStateFlow<String?>(null)
    private var persistedMessages: List<ChatMessage> = emptyList()
    private var pendingUserMessage: ChatMessage? = null
    private var streamingBotMessage: ChatMessage? = null
    private var userLearnedQa: Map<String, String> = emptyMap()

    private val initialPersonalKey = apiKeyStore.getPersonalApiKey(currentUserId).orEmpty()

    private val _uiState = MutableStateFlow(
        ChatUiState(
            userDisplayName = userDisplayName?.trim()?.takeIf { it.isNotEmpty() }
                ?: userEmail?.substringBefore('@')?.takeIf { it.isNotEmpty() }
                ?: "HeroBot User",
            userEmail = userEmail,
            hasPersonalApiKey = initialPersonalKey.isNotEmpty(),
            personalApiKey = initialPersonalKey,
            localModelStatus = localModelManager.status.value,
            localModelUpdateState = localModelManager.updateState.value,
            localModelMetaLabel = localModelManager.getInstalledMetadataLabel(),
            onDeviceEngineState = onDeviceGemmaService.engineState.value,
            localAccelerator = localModelManager.getSavedAccelerator(),
            localModelUrl = localModelManager.getSavedDownloadUrl(),
            huggingFaceToken = localModelManager.getSavedHfToken()
        )
    )
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private val _ttsEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val ttsEvents: SharedFlow<String> = _ttsEvents.asSharedFlow()

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val toastEvents: SharedFlow<String> = _toastEvents.asSharedFlow()

    init {
        viewModelScope.launch {
            val (count, params) = withContext(Dispatchers.IO) {
                val seededCount = localEngine.ensureSeeded()
                val loadedParams = localEngine.getParameters()
                seededCount to loadedParams
            }
            _uiState.update {
                it.copy(
                    isSeeding = false,
                    knowledgeCount = count,
                    parameters = params
                )
            }
        }

        viewModelScope.launch {
            localModelManager.status.collect { status ->
                _uiState.update {
                    it.copy(
                        localModelStatus = status,
                        localModelMetaLabel = localModelManager.getInstalledMetadataLabel()
                    )
                }
            }
        }

        viewModelScope.launch {
            localModelManager.updateState.collect { updateState ->
                _uiState.update { it.copy(localModelUpdateState = updateState) }
            }
        }

        viewModelScope.launch {
            onDeviceGemmaService.engineState.collect { engineState ->
                _uiState.update { it.copy(onDeviceEngineState = engineState) }
            }
        }

        viewModelScope.launch {
            val result = userRepository.ensureUserProfile(
                userId = currentUserId,
                displayName = userDisplayName,
                email = userEmail,
                photoUrl = userPhotoUrl
            )
            result.onFailure { err ->
                Log.w(TAG, "Profile sync warning: ${err.message}")
            }
        }

        observeLocalSessions()
        observeActiveSessionMessages()
        observeTotalMessageCount()
        observeModelRegistry()
        observeUserMessages()
        observeUserLearnedQa()
    }

    private fun observeModelRegistry() {
        viewModelScope.launch {
            val defaultOllama = withContext(Dispatchers.IO) {
                localEngine.getParameters()[DBHelper.KEY_OLLAMA_URL]
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?: OllamaClient.DEFAULT_ENDPOINT_URL
            }
            modelManagerRepository.ensureSeeded(defaultOllama)
            launch {
                modelManagerRepository.observeAndSyncLocalModelStatus()
            }
            modelManagerRepository.models
                .retryWhen { cause, attempt ->
                    if (cause is CancellationException) throw cause
                    Log.w(TAG, "Retrying model registry observation (attempt $attempt)", cause)
                    delay(500L)
                    attempt < 5
                }
                .collect { models ->
                    _uiState.update { it.copy(managedModels = models) }
                }
        }
    }

    private fun observeTotalMessageCount() {
        viewModelScope.launch {
            conversationRepository.observeTotalMessageCount(currentUserId)
                .retryWhen { cause, attempt ->
                    if (cause is CancellationException) throw cause
                    delay(500L)
                    attempt < 5
                }
                .collect { total ->
                    _uiState.update { it.copy(totalRoomMessageCount = total) }
                }
        }
    }

    private fun observeLocalSessions() {
        viewModelScope.launch {
            val initialSessionId = conversationRepository.getOrCreateDefaultSession(currentUserId)
            if (_activeSessionId.value == null) {
                _activeSessionId.value = initialSessionId
                _uiState.update { it.copy(activeSessionId = initialSessionId) }
            }
            conversationRepository.observeSessions(currentUserId)
                .retryWhen { cause, attempt ->
                    if (cause is CancellationException) throw cause
                    Log.w(TAG, "Error observing Room sessions, retrying", cause)
                    delay(500L)
                    attempt < 5
                }
                .collect { sessions ->
                    _uiState.update { it.copy(savedSessions = sessions) }
                }
        }
    }

    private fun observeActiveSessionMessages() {
        viewModelScope.launch {
            _activeSessionId
                .filterNotNull()
                .flatMapLatest { sessionId ->
                    conversationRepository.observeSessionMessages(currentUserId, sessionId)
                }
                .retryWhen { cause, attempt ->
                    if (cause is CancellationException) throw cause
                    Log.w(TAG, "Error observing Room messages, retrying", cause)
                    delay(500L)
                    attempt < 5
                }
                .collect { entities ->
                    persistedMessages = entities.map { it.toChatMessage() }
                    val currentPending = pendingUserMessage
                    if (currentPending != null && persistedMessages.any {
                            it.type == ChatMessage.Type.USER &&
                                it.timestampMillis == currentPending.timestampMillis &&
                                it.text == currentPending.text
                        }
                    ) {
                        pendingUserMessage = null
                    }
                    if (streamingBotMessage == null) {
                        geminiService.restoreHistory(persistedMessages)
                    }
                    refreshVisibleMessages()
                }
        }
    }

    private fun observeUserMessages() {
        viewModelScope.launch {
            userRepository.observeMessages(currentUserId)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Error observing cloud messages", rootError)
                }
                .collect { records ->
                    conversationRepository.syncCloudRecordsIntoPrimarySession(currentUserId, records)
                }
        }
    }

    private fun observeUserLearnedQa() {
        viewModelScope.launch {
            userRepository.observeLearnedQa(currentUserId)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Error observing learned Q&A", rootError)
                }
                .collect { records ->
                    val pairs = records.map { it.question to it.answer }
                    userLearnedQa = records.associate {
                        NLPHelper.normalize(it.question) to it.answer
                    }
                    geminiService.restoreLearnedFacts(pairs)
                }
        }
    }

    private fun refreshVisibleMessages() {
        val combined = buildList {
            addAll(persistedMessages)
            pendingUserMessage?.let { add(it) }
            streamingBotMessage?.let { add(it) }
        }
        _uiState.update { it.copy(messages = combined) }
    }

    private fun buildCurrentSessionPriorMessages(excludeTrailingUserPrompt: String?): List<ChatMessage> {
        val filtered = persistedMessages
            .filter {
                !it.isStreaming &&
                    it.text.isNotBlank() &&
                    it.source != BotResponse.Source.SYSTEM
            }
            .toMutableList()
        val targetPrompt = excludeTrailingUserPrompt?.trim()
        if (!targetPrompt.isNullOrEmpty()) {
            val last = filtered.lastOrNull()
            if (last != null &&
                last.type == ChatMessage.Type.USER &&
                last.text.trim() == targetPrompt
            ) {
                filtered.removeAt(filtered.lastIndex)
            }
        }
        return filtered
    }

    private suspend fun loadCrossSessionMemoriesIfEnabled(prompt: String): List<String> {
        val enabled = _uiState.value.parameters[DBHelper.KEY_CROSS_SESSION_MEMORY]
            ?.toBooleanStrictOrNull() ?: true
        if (!enabled) return emptyList()
        val sid = _activeSessionId.value ?: return emptyList()
        return withContext(Dispatchers.IO) {
            try {
                conversationRepository.getCrossSessionMemories(
                    userId = currentUserId,
                    activeSessionId = sid,
                    currentPrompt = prompt
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Cross-session memory lookup failed", e)
                emptyList()
            }
        }
    }

    fun submitInput(rawInput: String) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty() || _uiState.value.isProcessing) return

        val lower = trimmed.lowercase()
        when {
            lower.startsWith("train:") -> handleInlineTrainCommand(trimmed)
            lower == "train" -> openTrainDialog()
            else -> sendMessage(trimmed)
        }
    }

    fun sendMessage(text: String, appendUserMessage: Boolean = true) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || _uiState.value.isProcessing) return

        val stateSnapshot = _uiState.value
        val userMessage = if (appendUserMessage) {
            ChatMessage(text = trimmed, type = ChatMessage.Type.USER)
        } else {
            null
        }

        if (userMessage != null) {
            pendingUserMessage = userMessage
            refreshVisibleMessages()
            viewModelScope.launch {
                val docId = "u_${userMessage.timestampMillis}_${userMessage.id}"
                persistMessage(docId, userMessage)
            }
        }

        if (stateSnapshot.isRoundtableMode) {
            startRoundtableConversation(trimmed, appendUserMessage = appendUserMessage)
        } else if (stateSnapshot.useGeminiReasoning) {
            sendGeminiMessage(
                prompt = trimmed,
                selection = stateSnapshot.reasoningSelection,
                personalApiKey = stateSnapshot.personalApiKey.takeIf { it.isNotBlank() }
            )
        } else {
            sendLocalEngineMessage(trimmed)
        }
    }

    fun startRoundtableConversation(topic: String, appendUserMessage: Boolean = true) {
        val trimmed = topic.trim()
        if (trimmed.isEmpty() || _uiState.value.isProcessing) return

        val participants = _uiState.value.managedModels
            .filter { it.enabled && it.inRoundtable }
        if (participants.size < 2) {
            _toastEvents.tryEmit("Select at least 2 enabled models in Multi-Model Chat.")
            _uiState.update { it.copy(showRoundtableDialog = true) }
            return
        }

        if (appendUserMessage && pendingUserMessage == null) {
            val userMsg = ChatMessage(text = trimmed, type = ChatMessage.Type.USER)
            pendingUserMessage = userMsg
            refreshVisibleMessages()
            viewModelScope.launch {
                persistMessage("u_${userMsg.timestampMillis}_${userMsg.id}", userMsg)
            }
        }

        val stateSnapshot = _uiState.value
        val defaultOllamaUrl = stateSnapshot.parameters[DBHelper.KEY_OLLAMA_URL]
            ?.trim()?.takeIf { it.isNotEmpty() } ?: OllamaClient.DEFAULT_ENDPOINT_URL
        val priorContext = buildCurrentSessionPriorMessages(excludeTrailingUserPrompt = trimmed)
            .takeLast(6)
            .joinToString("\n") { msg ->
                val who = if (msg.type == ChatMessage.Type.USER) "User" else (msg.roleTitle ?: "Assistant")
                "$who: ${msg.text.take(240)}"
            }

        _uiState.update {
            it.copy(
                isProcessing = true,
                isRoundtableRunning = true,
                roundtableStatusText = "Starting multi-model conversation (${participants.size} models)…",
                errorMessage = null,
                lastFailedPrompt = null
            )
        }

        activeGenerationJob?.cancel()
        activeGenerationJob = viewModelScope.launch {
            val crossSessionMemories = loadCrossSessionMemoriesIfEnabled(trimmed)
            val activeSid = _activeSessionId.value ?: "roundtable"
            try {
                roundtableOrchestrator.runConversation(
                    topic = trimmed,
                    participants = participants,
                    style = stateSnapshot.roundtableStyle,
                    rounds = stateSnapshot.roundtableRounds,
                    includeConsensus = stateSnapshot.roundtableIncludeConsensus,
                    priorSessionContext = priorContext,
                    crossSessionMemories = crossSessionMemories,
                    personalApiKey = stateSnapshot.personalApiKey.takeIf { it.isNotBlank() },
                    defaultOllamaEndpoint = defaultOllamaUrl,
                    localAccelerator = stateSnapshot.localAccelerator,
                    sessionId = activeSid
                ).collect { event ->
                    when (event) {
                        is RoundtableTurnEvent.TurnStarted -> {
                            val rolePrefix = if (event.isSynthesis) "Synthesis" else "Roundtable R${event.round}"
                            val source = when (event.participant.providerEnum()) {
                                ModelProvider.GEMINI -> BotResponse.Source.GEMINI
                                ModelProvider.ON_DEVICE, ModelProvider.OLLAMA -> BotResponse.Source.LLM
                            }
                            streamingBotMessage = ChatMessage(
                                text = "",
                                type = ChatMessage.Type.BOT,
                                source = source,
                                modelId = event.participant.modelIdentifier,
                                roleTitle = "$rolePrefix • ${event.participant.displayName}",
                                isStreaming = true
                            )
                            _uiState.update {
                                it.copy(
                                    activeModelName = event.participant.modelIdentifier,
                                    roundtableStatusText = if (event.isSynthesis) {
                                        "Synthesizing consensus via ${event.participant.displayName}…"
                                    } else {
                                        "Round ${event.round} (${event.turnIndex + 1}/${event.totalTurns}): ${event.participant.displayName}…"
                                    }
                                )
                            }
                            refreshVisibleMessages()
                        }

                        is RoundtableTurnEvent.TurnChunk -> {
                            streamingBotMessage = streamingBotMessage?.copy(
                                text = event.accumulatedText,
                                isStreaming = true
                            )
                            refreshVisibleMessages()
                        }

                        is RoundtableTurnEvent.TurnCompleted -> {
                            val base = streamingBotMessage ?: ChatMessage(
                                text = event.fullText,
                                type = ChatMessage.Type.BOT,
                                source = BotResponse.Source.GEMINI,
                                modelId = event.participant.modelIdentifier,
                                roleTitle = if (event.isSynthesis) {
                                    "Synthesis • ${event.participant.displayName}"
                                } else {
                                    "Roundtable • ${event.participant.displayName}"
                                }
                            )
                            val completed = base.copy(text = event.fullText, isStreaming = false)
                            streamingBotMessage = null
                            val docId = "rt_${completed.timestampMillis}_${event.turnIndex}_${completed.id}"
                            persistMessage(docId, completed)
                            refreshVisibleMessages()
                        }

                        is RoundtableTurnEvent.TurnError -> {
                            streamingBotMessage = null
                            val errorMsg = ChatMessage(
                                text = "${event.participant.displayName} could not reply: ${event.message}",
                                type = ChatMessage.Type.BOT,
                                source = BotResponse.Source.SYSTEM,
                                modelId = event.participant.modelIdentifier,
                                roleTitle = "Roundtable Notice"
                            )
                            persistMessage("rte_${errorMsg.timestampMillis}_${event.turnIndex}_${errorMsg.id}", errorMsg)
                            refreshVisibleMessages()
                        }

                        is RoundtableTurnEvent.RoundtableCompleted -> {
                            streamingBotMessage = null
                            _uiState.update {
                                it.copy(
                                    isProcessing = false,
                                    isRoundtableRunning = false,
                                    roundtableStatusText = null
                                )
                            }
                            refreshVisibleMessages()
                            if (event.completedTurns == 0 && event.failedTurns > 0) {
                                _uiState.update {
                                    it.copy(errorMessage = "None of the selected models responded. Check Model Manager status.")
                                }
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                streamingBotMessage = null
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        isRoundtableRunning = false,
                        roundtableStatusText = null
                    )
                }
                refreshVisibleMessages()
                throw e
            } catch (e: Exception) {
                streamingBotMessage = null
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        isRoundtableRunning = false,
                        roundtableStatusText = null,
                        errorMessage = e.localizedMessage ?: "Multi-model conversation failed."
                    )
                }
                refreshVisibleMessages()
            }
        }
    }

    fun stopGeneration() {
        activeGenerationJob?.cancel()
        activeGenerationJob = null
        val partial = streamingBotMessage?.takeIf { it.text.isNotBlank() }?.copy(isStreaming = false)
        streamingBotMessage = null
        _uiState.update {
            it.copy(
                isProcessing = false,
                isRoundtableRunning = false,
                roundtableStatusText = null,
                isUsingOllamaFallback = false,
                isUsingOnDeviceGemma = false
            )
        }
        if (partial != null) {
            viewModelScope.launch {
                persistMessage("b_${partial.timestampMillis}_${partial.id}", partial)
            }
        }
        refreshVisibleMessages()
    }

    private fun sendGeminiMessage(
        prompt: String,
        selection: ReasoningSelection,
        personalApiKey: String?
    ) {
        val resolvedRole = GeminiModelRouter.resolveRole(prompt, selection)
        val placeholderBotMessage = ChatMessage(
            text = "",
            type = ChatMessage.Type.BOT,
            source = BotResponse.Source.GEMINI,
            modelId = resolvedRole.modelName,
            roleTitle = resolvedRole.title,
            isStreaming = true
        )

        streamingBotMessage = placeholderBotMessage
        _uiState.update { state ->
            state.copy(
                isProcessing = true,
                isUsingOllamaFallback = false,
                isUsingOnDeviceGemma = false,
                activeRole = resolvedRole,
                activeModelName = resolvedRole.modelName,
                errorMessage = null,
                lastFailedPrompt = null
            )
        }
        refreshVisibleMessages()

        activeGenerationJob?.cancel()
        activeGenerationJob = viewModelScope.launch {
            val localHint = withContext(Dispatchers.IO) {
                MathEngine.solveLinearEquation(prompt)
                    ?: MathEngine.evaluateTrigonometricExpression(prompt)
                    ?: MathEngine.evaluateArithmeticExpression(prompt)
            }
            val crossSessionMemories = loadCrossSessionMemoriesIfEnabled(prompt)
            geminiService.restoreHistory(
                buildCurrentSessionPriorMessages(excludeTrailingUserPrompt = prompt)
            )

            val requestStartedAt = System.currentTimeMillis()
            geminiService.sendMessageStream(
                userPrompt = prompt,
                selection = selection,
                localHint = localHint,
                personalApiKey = personalApiKey,
                crossSessionMemories = crossSessionMemories
            ).collect { event ->
                when (event) {
                    is GeminiStreamEvent.Started -> {
                        streamingBotMessage = streamingBotMessage?.copy(
                            modelId = event.modelName,
                            roleTitle = event.role.title
                        )
                        _uiState.update { state ->
                            state.copy(
                                activeRole = event.role,
                                activeModelName = event.modelName
                            )
                        }
                        refreshVisibleMessages()
                    }

                    is GeminiStreamEvent.Chunk -> {
                        streamingBotMessage = streamingBotMessage?.copy(
                            text = event.accumulatedText,
                            modelId = event.modelName,
                            roleTitle = event.role.title,
                            isStreaming = true
                        )
                        _uiState.update { state ->
                            state.copy(
                                activeRole = event.role,
                                activeModelName = event.modelName
                            )
                        }
                        refreshVisibleMessages()
                    }

                    is GeminiStreamEvent.Completed -> {
                        val latencyMs = (System.currentTimeMillis() - requestStartedAt).coerceAtLeast(1L)
                        modelManagerRepository.recordGeminiUsageByModelName(
                            modelName = event.modelName,
                            latencyMs = latencyMs,
                            success = true,
                            errorMessage = null
                        )
                        val completedMsg = (streamingBotMessage ?: placeholderBotMessage).copy(
                            text = event.fullText,
                            modelId = event.modelName,
                            roleTitle = event.role.title,
                            isStreaming = false
                        )
                        streamingBotMessage = null
                        _uiState.update { state ->
                            state.copy(
                                isProcessing = false,
                                isUsingOllamaFallback = false,
                                isUsingOnDeviceGemma = false,
                                activeRole = event.role,
                                activeModelName = event.modelName,
                                errorMessage = null,
                                lastFailedPrompt = null
                            )
                        }

                        val docId = "b_${completedMsg.timestampMillis}_${completedMsg.id}"
                        persistMessage(docId, completedMsg)
                        refreshVisibleMessages()

                        if (_uiState.value.isTtsEnabled) {
                            _ttsEvents.tryEmit(event.fullText)
                        }
                    }

                    is GeminiStreamEvent.Error -> {
                        val latencyMs = (System.currentTimeMillis() - requestStartedAt).coerceAtLeast(1L)
                        val failedModel = streamingBotMessage?.modelId ?: _uiState.value.activeModelName
                        modelManagerRepository.recordGeminiUsageByModelName(
                            modelName = failedModel,
                            latencyMs = latencyMs,
                            success = false,
                            errorMessage = event.message
                        )
                        val partial = streamingBotMessage?.takeIf { it.text.isNotBlank() }?.copy(
                            isStreaming = false
                        )
                        if (partial != null) {
                            streamingBotMessage = null
                            val docId = "b_${partial.timestampMillis}_${partial.id}"
                            persistMessage(docId, partial)
                            _uiState.update { state ->
                                state.copy(
                                    isProcessing = false,
                                    isUsingOllamaFallback = false,
                                    isUsingOnDeviceGemma = false,
                                    errorMessage = event.message,
                                    lastFailedPrompt = prompt
                                )
                            }
                            refreshVisibleMessages()
                        } else {
                            fallbackToLocalAi(
                                prompt = prompt,
                                localHint = localHint,
                                geminiError = event.message,
                                placeholderBotMessage = placeholderBotMessage,
                                crossSessionMemories = crossSessionMemories
                            )
                        }
                    }
                }
            }
        }
    }

    private suspend fun fallbackToLocalAi(
        prompt: String,
        localHint: String?,
        geminiError: String,
        placeholderBotMessage: ChatMessage,
        crossSessionMemories: List<String>
    ) {
        val readyModelPath = localModelManager.getReadyModelPath()
        if (readyModelPath != null) {
            val onDeviceSucceeded = runOnDeviceGemmaFallback(
                modelPath = readyModelPath,
                prompt = prompt,
                localHint = localHint,
                placeholderBotMessage = placeholderBotMessage,
                announceToast = true,
                crossSessionMemories = crossSessionMemories
            )
            if (onDeviceSucceeded) return
        }

        fallbackToOllama(
            prompt = prompt,
            localHint = localHint,
            geminiError = geminiError,
            placeholderBotMessage = placeholderBotMessage,
            crossSessionMemories = crossSessionMemories
        )
    }

    private suspend fun runOnDeviceGemmaFallback(
        modelPath: String,
        prompt: String,
        localHint: String?,
        placeholderBotMessage: ChatMessage,
        announceToast: Boolean,
        crossSessionMemories: List<String>
    ): Boolean {
        val params = _uiState.value.parameters
        val temperature = params[DBHelper.KEY_TEMPERATURE]?.toDoubleOrNull() ?: 0.7
        val topP = params[DBHelper.KEY_TOP_P]?.toDoubleOrNull() ?: 0.9
        val accelerator = _uiState.value.localAccelerator

        if (announceToast) {
            _toastEvents.tryEmit("Gemini unavailable — using On-Device Gemma 3 1B")
        }

        val priorHistory = buildCurrentSessionPriorMessages(excludeTrailingUserPrompt = prompt)
            .takeLast(8)
            .map { msg ->
                val role = if (msg.type == ChatMessage.Type.USER) "User" else "HeroBot"
                role to msg.text.trim()
            }

        streamingBotMessage = placeholderBotMessage.copy(
            text = "",
            source = BotResponse.Source.LLM,
            modelId = LocalModelManager.MODEL_ID,
            roleTitle = ON_DEVICE_GEMMA_ROLE,
            isStreaming = true
        )
        _uiState.update { state ->
            state.copy(
                isUsingOnDeviceGemma = true,
                isUsingOllamaFallback = false,
                activeModelName = LocalModelManager.MODEL_ID
            )
        }
        refreshVisibleMessages()

        var succeeded = false
        val startedAt = System.currentTimeMillis()
        onDeviceGemmaService.sendMessageStream(
            modelPath = modelPath,
            accelerator = accelerator,
            userPrompt = prompt,
            priorHistory = priorHistory,
            learnedMemories = userLearnedQa.entries.map { it.key to it.value }.takeLast(4),
            localHint = localHint,
            temperature = temperature,
            topP = topP,
            sessionId = _activeSessionId.value ?: "default",
            crossSessionMemories = crossSessionMemories
        ).collect { event ->
            when (event) {
                is OnDeviceStreamEvent.Started -> {
                    streamingBotMessage = streamingBotMessage?.copy(
                        source = BotResponse.Source.LLM,
                        modelId = event.modelName,
                        roleTitle = ON_DEVICE_GEMMA_ROLE
                    )
                    _uiState.update { state ->
                        state.copy(
                            isUsingOnDeviceGemma = true,
                            activeModelName = event.modelName,
                            localAccelerator = event.accelerator
                        )
                    }
                    refreshVisibleMessages()
                }

                is OnDeviceStreamEvent.Chunk -> {
                    streamingBotMessage = streamingBotMessage?.copy(
                        text = event.accumulatedText,
                        source = BotResponse.Source.LLM,
                        modelId = event.modelName,
                        roleTitle = ON_DEVICE_GEMMA_ROLE,
                        isStreaming = true
                    )
                    refreshVisibleMessages()
                }

                is OnDeviceStreamEvent.Completed -> {
                    val latencyMs = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
                    modelManagerRepository.recordInferenceResult(
                        id = ModelManagerRepository.ON_DEVICE_MODEL_ID,
                        latencyMs = latencyMs,
                        success = true,
                        errorMessage = null
                    )
                    val completedMsg = (streamingBotMessage ?: placeholderBotMessage).copy(
                        text = event.fullText,
                        source = BotResponse.Source.LLM,
                        modelId = event.modelName,
                        roleTitle = ON_DEVICE_GEMMA_ROLE,
                        isStreaming = false
                    )
                    streamingBotMessage = null
                    geminiService.appendTurn(prompt, event.fullText)
                    _uiState.update { state ->
                        state.copy(
                            isProcessing = false,
                            isUsingOnDeviceGemma = false,
                            isUsingOllamaFallback = false,
                            activeModelName = event.modelName,
                            errorMessage = null,
                            lastFailedPrompt = null
                        )
                    }

                    val docId = "b_${completedMsg.timestampMillis}_${completedMsg.id}"
                    persistMessage(docId, completedMsg)
                    refreshVisibleMessages()

                    if (_uiState.value.isTtsEnabled) {
                        _ttsEvents.tryEmit(event.fullText)
                    }
                    succeeded = true
                }

                is OnDeviceStreamEvent.Error -> {
                    val latencyMs = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
                    modelManagerRepository.recordInferenceResult(
                        id = ModelManagerRepository.ON_DEVICE_MODEL_ID,
                        latencyMs = latencyMs,
                        success = false,
                        errorMessage = event.message
                    )
                    Log.w(TAG, "On-device Gemma 3 1B failed: ${event.message}")
                    val partial = streamingBotMessage?.takeIf { it.text.isNotBlank() }?.copy(
                        isStreaming = false
                    )
                    streamingBotMessage = null
                    if (partial != null) {
                        val docId = "b_${partial.timestampMillis}_${partial.id}"
                        persistMessage(docId, partial)
                        _uiState.update { state ->
                            state.copy(
                                isProcessing = false,
                                isUsingOnDeviceGemma = false,
                                errorMessage = event.message,
                                lastFailedPrompt = prompt
                            )
                        }
                        refreshVisibleMessages()
                        succeeded = true
                    } else {
                        _uiState.update { state ->
                            state.copy(isUsingOnDeviceGemma = false)
                        }
                    }
                }
            }
        }
        return succeeded
    }

    private suspend fun fallbackToOllama(
        prompt: String,
        localHint: String?,
        geminiError: String,
        placeholderBotMessage: ChatMessage,
        crossSessionMemories: List<String>
    ) {
        val params = _uiState.value.parameters
        val ollamaModel = params[DBHelper.KEY_MODEL]
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: OllamaClient.DEFAULT_MODEL
        val ollamaUrl = params[DBHelper.KEY_OLLAMA_URL]
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: OllamaClient.DEFAULT_ENDPOINT_URL
        val temperature = params[DBHelper.KEY_TEMPERATURE]?.toDoubleOrNull() ?: 0.7
        val topP = params[DBHelper.KEY_TOP_P]?.toDoubleOrNull() ?: 0.9

        _toastEvents.tryEmit("Gemini unavailable — trying Ollama ($ollamaModel)")

        val historySnapshot = buildCurrentSessionPriorMessages(excludeTrailingUserPrompt = prompt)
            .takeLast(16)
            .map { msg ->
                OllamaChatTurn(
                    role = if (msg.type == ChatMessage.Type.USER) "user" else "assistant",
                    text = msg.text.trim()
                )
            }

        streamingBotMessage = placeholderBotMessage.copy(
            text = "",
            source = BotResponse.Source.LLM,
            modelId = ollamaModel,
            roleTitle = OLLAMA_FALLBACK_ROLE,
            isStreaming = true
        )
        _uiState.update { state ->
            state.copy(
                isUsingOllamaFallback = true,
                isUsingOnDeviceGemma = false,
                activeModelName = ollamaModel
            )
        }
        refreshVisibleMessages()

        val startedAt = System.currentTimeMillis()
        OllamaClient.streamChat(
            userPrompt = prompt,
            history = historySnapshot,
            learnedMemories = userLearnedQa.entries.map { it.key to it.value }.takeLast(5),
            localHint = localHint,
            model = ollamaModel,
            temperature = temperature,
            topP = topP,
            endpointUrl = ollamaUrl,
            crossSessionMemories = crossSessionMemories
        ).collect { ollamaEvent ->
            when (ollamaEvent) {
                is OllamaStreamEvent.Started -> {
                    streamingBotMessage = streamingBotMessage?.copy(
                        source = BotResponse.Source.LLM,
                        modelId = ollamaEvent.modelName,
                        roleTitle = OLLAMA_FALLBACK_ROLE
                    )
                    _uiState.update { state ->
                        state.copy(
                            isUsingOllamaFallback = true,
                            activeModelName = ollamaEvent.modelName
                        )
                    }
                    refreshVisibleMessages()
                }

                is OllamaStreamEvent.Chunk -> {
                    streamingBotMessage = streamingBotMessage?.copy(
                        text = ollamaEvent.accumulatedText,
                        source = BotResponse.Source.LLM,
                        modelId = ollamaEvent.modelName,
                        roleTitle = OLLAMA_FALLBACK_ROLE,
                        isStreaming = true
                    )
                    refreshVisibleMessages()
                }

                is OllamaStreamEvent.Completed -> {
                    val latencyMs = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
                    modelManagerRepository.recordOllamaUsageByModelName(
                        modelName = ollamaEvent.modelName,
                        latencyMs = latencyMs,
                        success = true,
                        errorMessage = null
                    )
                    val completedMsg = (streamingBotMessage ?: placeholderBotMessage).copy(
                        text = ollamaEvent.fullText,
                        source = BotResponse.Source.LLM,
                        modelId = ollamaEvent.modelName,
                        roleTitle = OLLAMA_FALLBACK_ROLE,
                        isStreaming = false
                    )
                    streamingBotMessage = null
                    geminiService.appendTurn(prompt, ollamaEvent.fullText)
                    _uiState.update { state ->
                        state.copy(
                            isProcessing = false,
                            isUsingOllamaFallback = false,
                            isUsingOnDeviceGemma = false,
                            activeModelName = ollamaEvent.modelName,
                            errorMessage = null,
                            lastFailedPrompt = null
                        )
                    }

                    val docId = "b_${completedMsg.timestampMillis}_${completedMsg.id}"
                    persistMessage(docId, completedMsg)
                    refreshVisibleMessages()

                    if (_uiState.value.isTtsEnabled) {
                        _ttsEvents.tryEmit(ollamaEvent.fullText)
                    }
                }

                is OllamaStreamEvent.Error -> {
                    val latencyMs = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
                    modelManagerRepository.recordOllamaUsageByModelName(
                        modelName = ollamaModel,
                        latencyMs = latencyMs,
                        success = false,
                        errorMessage = ollamaEvent.message
                    )
                    val partialOllama = streamingBotMessage?.takeIf { it.text.isNotBlank() }?.copy(
                        isStreaming = false
                    )
                    streamingBotMessage = null
                    if (partialOllama != null) {
                        val docId = "b_${partialOllama.timestampMillis}_${partialOllama.id}"
                        persistMessage(docId, partialOllama)
                        _uiState.update { state ->
                            state.copy(
                                isProcessing = false,
                                isUsingOllamaFallback = false,
                                isUsingOnDeviceGemma = false,
                                errorMessage = ollamaEvent.message,
                                lastFailedPrompt = prompt
                            )
                        }
                        refreshVisibleMessages()
                        return@collect
                    }

                    val offlineReply = withContext(Dispatchers.IO) {
                        localEngine.reply(prompt, allowLocalLlm = false)
                    }
                    if (offlineReply.source != BotResponse.Source.NONE) {
                        val offlineMsg = ChatMessage(
                            text = offlineReply.text,
                            type = ChatMessage.Type.BOT,
                            source = offlineReply.source,
                            modelId = offlineReply.modelId,
                            roleTitle = offlineReply.roleTitle ?: "Offline Local"
                        )
                        _uiState.update { state ->
                            state.copy(
                                isProcessing = false,
                                isUsingOllamaFallback = false,
                                isUsingOnDeviceGemma = false,
                                errorMessage = null,
                                lastFailedPrompt = null
                            )
                        }
                        val docId = "b_${offlineMsg.timestampMillis}_${offlineMsg.id}"
                        persistMessage(docId, offlineMsg)
                        refreshVisibleMessages()
                        if (_uiState.value.isTtsEnabled) {
                            _ttsEvents.tryEmit(offlineReply.text)
                        }
                    } else {
                        val hintMsg = if (localModelManager.getReadyModelPath() == null) {
                            "Gemini unavailable ($geminiError). Download On-Device Gemma 3 1B in Settings or start Ollama (${ollamaModel})."
                        } else {
                            "Gemini unavailable ($geminiError). Ollama fallback failed: ${ollamaEvent.message}"
                        }
                        _uiState.update { state ->
                            state.copy(
                                isProcessing = false,
                                isUsingOllamaFallback = false,
                                isUsingOnDeviceGemma = false,
                                errorMessage = hintMsg,
                                lastFailedPrompt = prompt
                            )
                        }
                        refreshVisibleMessages()
                    }
                }
            }
        }
    }

    private fun sendLocalEngineMessage(prompt: String) {
        _uiState.update { state ->
            state.copy(
                isProcessing = true,
                isUsingOllamaFallback = false,
                isUsingOnDeviceGemma = false,
                errorMessage = null,
                lastFailedPrompt = null
            )
        }

        activeGenerationJob?.cancel()
        activeGenerationJob = viewModelScope.launch {
            val userTaughtAnswer = userLearnedQa[NLPHelper.normalize(prompt)]
            if (userTaughtAnswer != null) {
                deliverLocalBotResponse(
                    BotResponse(text = userTaughtAnswer, source = BotResponse.Source.DATABASE)
                )
                return@launch
            }

            // Try built-in math, local Q&A, greetings, or web search first without blocking on LLM
            val quickResponse = withContext(Dispatchers.IO) {
                localEngine.reply(prompt, allowLocalLlm = false)
            }
            if (quickResponse.source != BotResponse.Source.NONE) {
                deliverLocalBotResponse(quickResponse)
                return@launch
            }

            val crossSessionMemories = loadCrossSessionMemoriesIfEnabled(prompt)

            // If On-Device Gemma 3 1B (.litertlm) is downloaded, run it directly inside the app
            val readyModelPath = localModelManager.getReadyModelPath()
            if (readyModelPath != null) {
                val placeholder = ChatMessage(
                    text = "",
                    type = ChatMessage.Type.BOT,
                    source = BotResponse.Source.LLM,
                    modelId = LocalModelManager.MODEL_ID,
                    roleTitle = ON_DEVICE_GEMMA_ROLE,
                    isStreaming = true
                )
                val ranOnDevice = runOnDeviceGemmaFallback(
                    modelPath = readyModelPath,
                    prompt = prompt,
                    localHint = null,
                    placeholderBotMessage = placeholder,
                    announceToast = false,
                    crossSessionMemories = crossSessionMemories
                )
                if (ranOnDevice) return@launch
            }

            val externalHistory = buildCurrentSessionPriorMessages(excludeTrailingUserPrompt = prompt)
                .takeLast(12)
                .map { msg ->
                    val prefix = if (msg.type == ChatMessage.Type.USER) "User" else "HeroBot"
                    "$prefix: ${msg.text.trim()}"
                }

            // Otherwise try external Ollama server or return final local response
            val fullLocalResponse = withContext(Dispatchers.IO) {
                localEngine.reply(
                    input = prompt,
                    allowLocalLlm = true,
                    externalHistory = externalHistory,
                    crossSessionMemories = crossSessionMemories
                )
            }
            deliverLocalBotResponse(fullLocalResponse)
        }
    }

    private suspend fun deliverLocalBotResponse(response: BotResponse) {
        val botMessage = ChatMessage(
            text = response.text,
            type = ChatMessage.Type.BOT,
            source = response.source,
            modelId = response.modelId,
            roleTitle = response.roleTitle
        )
        _uiState.update { it.copy(isProcessing = false, isUsingOnDeviceGemma = false) }
        val docId = "b_${botMessage.timestampMillis}_${botMessage.id}"
        persistMessage(docId, botMessage)
        refreshVisibleMessages()
        if (_uiState.value.isTtsEnabled) {
            _ttsEvents.tryEmit(response.text)
        }
    }

    private suspend fun persistMessage(docId: String, message: ChatMessage) {
        val sid = _activeSessionId.value ?: conversationRepository.getOrCreateDefaultSession(currentUserId).also {
            _activeSessionId.value = it
            _uiState.update { state -> state.copy(activeSessionId = it) }
        }
        try {
            conversationRepository.saveMessage(
                userId = currentUserId,
                sessionId = sid,
                messageId = docId,
                message = message
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to persist message to Room", e)
        }

        if (sid == ConversationHistoryRepository.primarySessionId(currentUserId)) {
            userRepository.saveMessage(currentUserId, docId, message).onFailure { err ->
                Log.w(TAG, "Cloud sync warning: ${err.message}")
            }
        }
    }

    fun downloadOnDeviceGemma(url: String, hfToken: String) {
        _uiState.update {
            it.copy(
                localModelUrl = url.trim().ifEmpty { LocalModelManager.DEFAULT_DOWNLOAD_URL },
                huggingFaceToken = hfToken.trim()
            )
        }
        localModelManager.startDownload(url, hfToken)
    }

    fun importOnDeviceGemma(uri: Uri) {
        localModelManager.importFromUri(uri)
    }

    fun cancelOnDeviceDownload() {
        localModelManager.cancelDownload()
    }

    fun deleteOnDeviceGemma() {
        viewModelScope.launch {
            onDeviceGemmaService.unload()
            localModelManager.deleteModel()
            _toastEvents.tryEmit("Removed on-device Gemma 3 1B model")
        }
    }

    fun setLocalAccelerator(accelerator: LocalAccelerator) {
        localModelManager.saveAccelerator(accelerator)
        _uiState.update { it.copy(localAccelerator = accelerator) }
    }

    fun loadOnDeviceGemma() {
        val path = localModelManager.getReadyModelPath() ?: run {
            _toastEvents.tryEmit("Download or import Gemma 3 1B first")
            return
        }
        viewModelScope.launch {
            val params = _uiState.value.parameters
            val temperature = params[DBHelper.KEY_TEMPERATURE]?.toDoubleOrNull() ?: 0.7
            val topP = params[DBHelper.KEY_TOP_P]?.toDoubleOrNull() ?: 0.9
            val result = onDeviceGemmaService.loadModel(
                modelPath = path,
                accelerator = _uiState.value.localAccelerator,
                temperature = temperature,
                topP = topP
            )
            result.onSuccess { activeAccel ->
                _uiState.update { it.copy(localAccelerator = activeAccel) }
                _toastEvents.tryEmit("On-device Gemma 3 1B ready (${activeAccel.label})")
            }.onFailure { err ->
                _toastEvents.tryEmit(err.localizedMessage ?: "Failed to load on-device model")
            }
        }
    }

    fun unloadOnDeviceGemma() {
        onDeviceGemmaService.unload()
        _toastEvents.tryEmit("Unloaded on-device Gemma 3 1B")
    }

    fun retryLastFailedPrompt() {
        val prompt = _uiState.value.lastFailedPrompt ?: return
        sendMessage(prompt, appendUserMessage = false)
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null, lastFailedPrompt = null) }
    }

    fun selectReasoningMode(selection: ReasoningSelection) {
        _uiState.update { state ->
            val previewRole = when (selection) {
                ReasoningSelection.Auto -> state.activeRole
                is ReasoningSelection.Fixed -> selection.role
            }
            state.copy(
                reasoningSelection = selection,
                activeRole = previewRole,
                activeModelName = previewRole.modelName,
                useGeminiReasoning = true
            )
        }
    }

    fun setUseGeminiReasoning(enabled: Boolean) {
        _uiState.update {
            it.copy(
                useGeminiReasoning = enabled,
                isUsingOllamaFallback = false,
                isUsingOnDeviceGemma = false,
                errorMessage = null
            )
        }
    }

    fun train(question: String, answer: String) {
        val q = question.trim()
        val a = answer.trim()
        if (q.isEmpty() || a.isEmpty()) {
            _toastEvents.tryEmit("Both question and answer are required")
            return
        }

        viewModelScope.launch {
            val updatedCount = withContext(Dispatchers.IO) {
                localEngine.train(q, a)
            }
            geminiService.recordLearnedFact(q, a)
            val qaDocId = "qa_${NLPHelper.normalize(q).hashCode().toString().replace('-', 'n')}"
            userRepository.saveLearnedQa(currentUserId, qaDocId, q, a).onFailure { err ->
                Log.w(TAG, "Failed to sync learned Q&A to Firestore: ${err.message}")
            }

            val systemText = "System: HeroBot has learned a new response."
            val systemMsg = ChatMessage(
                text = systemText,
                type = ChatMessage.Type.BOT,
                source = BotResponse.Source.SYSTEM
            )
            val msgDocId = "s_${systemMsg.timestampMillis}_${systemMsg.id}"
            persistMessage(msgDocId, systemMsg)

            _uiState.update {
                it.copy(
                    knowledgeCount = updatedCount,
                    showTrainDialog = false
                )
            }
            if (_uiState.value.isTtsEnabled) {
                _ttsEvents.tryEmit(systemText)
            }
        }
    }

    private fun handleInlineTrainCommand(userMsg: String) {
        val content = userMsg.substring(6).trim()
        val parts = content.split("|")
        if (parts.size == 2 && parts[0].trim().isNotEmpty() && parts[1].trim().isNotEmpty()) {
            train(parts[0].trim(), parts[1].trim())
        } else {
            _toastEvents.tryEmit("Error in format. Use 'train: Q | A'")
        }
    }

    fun openTrainDialog() {
        _uiState.update { it.copy(showTrainDialog = true) }
    }

    fun dismissTrainDialog() {
        _uiState.update { it.copy(showTrainDialog = false) }
    }

    fun openParametersDialog() {
        viewModelScope.launch {
            val params = withContext(Dispatchers.IO) { localEngine.getParameters() }
            _uiState.update { it.copy(showParametersDialog = true, parameters = params) }
        }
    }

    fun dismissParametersDialog() {
        _uiState.update { it.copy(showParametersDialog = false) }
    }

    fun openAccountDialog() {
        _uiState.update { it.copy(showAccountDialog = true) }
    }

    fun dismissAccountDialog() {
        _uiState.update { it.copy(showAccountDialog = false) }
    }

    fun openHistoryDialog() {
        _uiState.update {
            it.copy(
                showHistoryDialog = true,
                previewSessionId = null,
                previewSessionTitle = null,
                previewSessionMessages = emptyList()
            )
        }
    }

    fun dismissHistoryDialog() {
        historySearchJob?.cancel()
        _uiState.update {
            it.copy(
                showHistoryDialog = false,
                historySearchQuery = "",
                historySearchResults = emptyList(),
                isHistorySearching = false,
                previewSessionId = null,
                previewSessionTitle = null,
                previewSessionMessages = emptyList(),
                isLoadingPreview = false
            )
        }
    }

    fun updateHistorySearchQuery(query: String) {
        _uiState.update { it.copy(historySearchQuery = query) }
        historySearchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(historySearchResults = emptyList(), isHistorySearching = false) }
            return
        }
        historySearchJob = viewModelScope.launch {
            _uiState.update { it.copy(isHistorySearching = true) }
            delay(180L)
            val results = withContext(Dispatchers.IO) {
                conversationRepository.searchMessagesAcrossRooms(currentUserId, trimmed)
            }
            _uiState.update {
                it.copy(
                    historySearchResults = results,
                    isHistorySearching = false
                )
            }
        }
    }

    fun previewRoomTranscript(sessionId: String) {
        val roomTitle = _uiState.value.savedSessions
            .firstOrNull { it.session.id == sessionId }
            ?.session?.title
            ?: "Room Transcript"
        _uiState.update {
            it.copy(
                previewSessionId = sessionId,
                previewSessionTitle = roomTitle,
                previewSessionMessages = emptyList(),
                isLoadingPreview = true
            )
        }
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                conversationRepository.getMessagesForSessionOnce(currentUserId, sessionId)
            }
            _uiState.update {
                if (it.previewSessionId == sessionId) {
                    it.copy(previewSessionMessages = loaded, isLoadingPreview = false)
                } else {
                    it
                }
            }
        }
    }

    fun closeRoomTranscriptPreview() {
        _uiState.update {
            it.copy(
                previewSessionId = null,
                previewSessionTitle = null,
                previewSessionMessages = emptyList(),
                isLoadingPreview = false
            )
        }
    }

    fun openModelManagerDialog() {
        _uiState.update {
            it.copy(
                showModelManagerDialog = true,
                modelManagerStatusMessage = null
            )
        }
    }

    fun dismissModelManagerDialog() {
        _uiState.update {
            it.copy(
                showModelManagerDialog = false,
                modelManagerStatusMessage = null
            )
        }
    }

    fun openOllamaInstallerDialog() {
        val currentUrl = _uiState.value.parameters[DBHelper.KEY_OLLAMA_URL]
            ?.trim()?.takeIf { it.isNotEmpty() } ?: OllamaClient.DEFAULT_ENDPOINT_URL
        _uiState.update {
            it.copy(
                showOllamaInstallerDialog = true,
                ollamaInstallerState = it.ollamaInstallerState.copy(
                    serverUrl = OllamaClient.resolveBaseUrl(currentUrl)
                )
            )
        }
        checkOllamaConnection(currentUrl)
    }

    fun dismissOllamaInstallerDialog() {
        _uiState.update { it.copy(showOllamaInstallerDialog = false) }
    }

    fun checkOllamaConnection(endpointUrl: String) {
        val cleanedUrl = OllamaClient.resolveBaseUrl(endpointUrl)
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    ollamaInstallerState = it.ollamaInstallerState.copy(
                        serverUrl = cleanedUrl,
                        isCheckingServer = true,
                        statusMessage = "Checking Ollama at $cleanedUrl…"
                    )
                )
            }
            updateParameter(DBHelper.KEY_OLLAMA_URL, cleanedUrl)
            val healthResult = withContext(Dispatchers.IO) {
                OllamaClient.checkServerHealth(cleanedUrl)
            }
            healthResult.onSuccess { health ->
                modelManagerRepository.syncOllamaModels(cleanedUrl)
                _uiState.update {
                    it.copy(
                        ollamaInstallerState = it.ollamaInstallerState.copy(
                            serverUrl = health.baseUrl,
                            isCheckingServer = false,
                            serverConnected = true,
                            serverVersion = health.version,
                            installedModels = health.installedModels,
                            statusMessage = if (health.installedModels.isEmpty()) {
                                "Connected to Ollama v${health.version}. No models installed yet — pull one below."
                            } else {
                                "Connected to Ollama v${health.version} (${health.installedModels.size} installed)."
                            }
                        )
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        ollamaInstallerState = it.ollamaInstallerState.copy(
                            serverUrl = cleanedUrl,
                            isCheckingServer = false,
                            serverConnected = false,
                            serverVersion = null,
                            installedModels = emptyList(),
                            statusMessage = err.localizedMessage ?: "Ollama is not reachable at $cleanedUrl."
                        )
                    )
                }
            }
        }
    }

    fun pullOllamaModel(modelName: String, endpointUrl: String) {
        val resolvedModel = modelName.trim()
        val cleanedUrl = OllamaClient.resolveBaseUrl(endpointUrl)
        if (resolvedModel.isEmpty()) {
            _toastEvents.tryEmit("Enter a model name (e.g., gemma3:1b)")
            return
        }
        ollamaPullJob?.cancel()
        ollamaPullJob = viewModelScope.launch {
            updateParameter(DBHelper.KEY_OLLAMA_URL, cleanedUrl)
            _uiState.update {
                it.copy(
                    ollamaInstallerState = it.ollamaInstallerState.copy(
                        serverUrl = cleanedUrl,
                        isPulling = true,
                        pullingModelName = resolvedModel,
                        pullStatusText = "Starting install for $resolvedModel…",
                        pullCompletedBytes = 0L,
                        pullTotalBytes = 0L,
                        statusMessage = null
                    )
                )
            }
            try {
                OllamaClient.pullModelStream(resolvedModel, cleanedUrl).collect { event ->
                    when (event) {
                        is OllamaPullEvent.Progress -> {
                            _uiState.update {
                                it.copy(
                                    ollamaInstallerState = it.ollamaInstallerState.copy(
                                        serverConnected = true,
                                        isPulling = true,
                                        pullingModelName = event.modelName,
                                        pullStatusText = event.status,
                                        pullCompletedBytes = event.completedBytes,
                                        pullTotalBytes = event.totalBytes
                                    )
                                )
                            }
                        }

                        is OllamaPullEvent.Completed -> {
                            updateParameter(DBHelper.KEY_MODEL, event.modelName)
                            modelManagerRepository.syncOllamaModels(cleanedUrl)
                            val updatedModels = withContext(Dispatchers.IO) {
                                OllamaClient.fetchInstalledModels(cleanedUrl).getOrDefault(emptyList())
                            }
                            _uiState.update {
                                it.copy(
                                    ollamaInstallerState = it.ollamaInstallerState.copy(
                                        serverConnected = true,
                                        installedModels = updatedModels,
                                        isPulling = false,
                                        pullingModelName = null,
                                        pullStatusText = null,
                                        pullCompletedBytes = 0L,
                                        pullTotalBytes = 0L,
                                        statusMessage = "Installed '${event.modelName}' and set as default Ollama model."
                                    )
                                )
                            }
                            _toastEvents.tryEmit("Installed Ollama model: ${event.modelName}")
                        }

                        is OllamaPullEvent.Error -> {
                            _uiState.update {
                                it.copy(
                                    ollamaInstallerState = it.ollamaInstallerState.copy(
                                        isPulling = false,
                                        pullingModelName = null,
                                        pullStatusText = null,
                                        pullCompletedBytes = 0L,
                                        pullTotalBytes = 0L,
                                        statusMessage = event.message
                                    )
                                )
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                _uiState.update {
                    it.copy(
                        ollamaInstallerState = it.ollamaInstallerState.copy(
                            isPulling = false,
                            pullingModelName = null,
                            pullStatusText = null,
                            pullCompletedBytes = 0L,
                            pullTotalBytes = 0L,
                            statusMessage = "Install cancelled."
                        )
                    )
                }
                throw e
            }
        }
    }

    fun cancelOllamaPull() {
        ollamaPullJob?.cancel()
        ollamaPullJob = null
    }

    fun selectActiveOllamaModel(modelName: String, endpointUrl: String) {
        val cleanedModel = modelName.trim()
        val cleanedUrl = OllamaClient.resolveBaseUrl(endpointUrl)
        if (cleanedModel.isEmpty()) return
        updateParameter(DBHelper.KEY_MODEL, cleanedModel)
        updateParameter(DBHelper.KEY_OLLAMA_URL, cleanedUrl)
        _toastEvents.tryEmit("Default Ollama model set to $cleanedModel")
    }

    fun deleteOllamaServerModel(modelName: String, endpointUrl: String) {
        val cleanedModel = modelName.trim()
        val cleanedUrl = OllamaClient.resolveBaseUrl(endpointUrl)
        if (cleanedModel.isEmpty()) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    ollamaInstallerState = it.ollamaInstallerState.copy(
                        deletingModelName = cleanedModel
                    )
                )
            }
            val result = withContext(Dispatchers.IO) {
                OllamaClient.deleteModel(cleanedModel, cleanedUrl)
            }
            result.onSuccess {
                modelManagerRepository.syncOllamaModels(cleanedUrl)
                val updatedModels = withContext(Dispatchers.IO) {
                    OllamaClient.fetchInstalledModels(cleanedUrl).getOrDefault(emptyList())
                }
                _uiState.update {
                    it.copy(
                        ollamaInstallerState = it.ollamaInstallerState.copy(
                            deletingModelName = null,
                            installedModels = updatedModels,
                            statusMessage = "Removed '$cleanedModel' from Ollama server."
                        )
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        ollamaInstallerState = it.ollamaInstallerState.copy(
                            deletingModelName = null,
                            statusMessage = err.localizedMessage ?: "Failed to remove '$cleanedModel'."
                        )
                    )
                }
            }
        }
    }

    private fun appendConsoleLine(text: String, level: ConsoleLineLevel = ConsoleLineLevel.OUTPUT) {
        val line = ConsoleLine(id = nextConsoleLineId++, text = text, level = level)
        _uiState.update { state ->
            val updated = (state.consoleLines + line).takeLast(250)
            state.copy(consoleLines = updated)
        }
    }

    fun clearConsoleLines() {
        _uiState.update { it.copy(consoleLines = emptyList()) }
    }

    fun openTermuxConsoleDialog(context: Context) {
        val localTermux = TermuxIntegration.inspectLocalInstallation(context)
        val existingLines = _uiState.value.consoleLines
        _uiState.update {
            it.copy(
                showTermuxConsoleDialog = true,
                termuxUpdateStatus = it.termuxUpdateStatus?.copy(localInfo = localTermux)
                    ?: TermuxUpdateStatus(localInfo = localTermux)
            )
        }
        if (existingLines.isEmpty()) {
            appendConsoleLine("HeroBot Termux Companion Console — type 'help' for commands.", ConsoleLineLevel.INFO)
            appendConsoleLine(
                "Note: Commands run via Ollama HTTP API & F-Droid update API (no sideloaded binaries).",
                ConsoleLineLevel.INFO
            )
        }
        checkTermuxUpdateFromFDroid(context)
        refreshOllamaDetails()
    }

    fun dismissTermuxConsoleDialog() {
        _uiState.update { it.copy(showTermuxConsoleDialog = false) }
    }

    fun checkTermuxUpdateFromFDroid(context: Context) {
        val localInfo = TermuxIntegration.inspectLocalInstallation(context)
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    termuxUpdateStatus = TermuxUpdateStatus(
                        localInfo = localInfo,
                        remoteInfo = it.termuxUpdateStatus?.remoteInfo,
                        isChecking = true
                    )
                )
            }
            val result = TermuxIntegration.fetchLatestTermuxFromFDroid()
            result.onSuccess { remote ->
                val status = TermuxUpdateStatus(
                    localInfo = localInfo,
                    remoteInfo = remote,
                    isChecking = false,
                    errorMessage = null
                )
                _uiState.update { it.copy(termuxUpdateStatus = status) }
            }.onFailure { err ->
                val status = TermuxUpdateStatus(
                    localInfo = localInfo,
                    remoteInfo = null,
                    isChecking = false,
                    errorMessage = err.localizedMessage ?: "Could not reach F-Droid API."
                )
                _uiState.update { it.copy(termuxUpdateStatus = status) }
            }
        }
    }

    fun checkLocalModelUpdate() {
        viewModelScope.launch {
            val url = _uiState.value.localModelUrl
            val token = _uiState.value.huggingFaceToken
            localModelManager.checkForUpdate(url, token)
        }
    }

    fun updateOnDeviceGemma() {
        downloadOnDeviceGemma(_uiState.value.localModelUrl, _uiState.value.huggingFaceToken)
    }

    fun refreshOllamaDetails(endpointUrl: String? = null) {
        val resolvedUrl = OllamaClient.resolveBaseUrl(
            endpointUrl
                ?: _uiState.value.parameters[DBHelper.KEY_OLLAMA_URL]
                ?.trim()?.takeIf { it.isNotEmpty() }
                ?: OllamaClient.DEFAULT_ENDPOINT_URL
        )
        viewModelScope.launch {
            val detailsResult = withContext(Dispatchers.IO) {
                OllamaClient.fetchInstalledModelDetails(resolvedUrl)
            }
            val runningResult = withContext(Dispatchers.IO) {
                OllamaClient.fetchRunningModels(resolvedUrl)
            }
            detailsResult.onSuccess { details ->
                _uiState.update {
                    it.copy(
                        ollamaInstalledDetails = details,
                        ollamaRunningModels = runningResult.getOrDefault(emptyList()),
                        ollamaInstallerState = it.ollamaInstallerState.copy(
                            serverUrl = resolvedUrl,
                            serverConnected = true,
                            installedModels = details.map { m -> m.name }
                        )
                    )
                }
            }.onFailure {
                _uiState.update { state ->
                    state.copy(
                        ollamaRunningModels = emptyList()
                    )
                }
            }
        }
    }

    fun updateOllamaModelFromConsole(modelName: String) {
        val resolvedUrl = OllamaClient.resolveBaseUrl(
            _uiState.value.parameters[DBHelper.KEY_OLLAMA_URL]
                ?.trim()?.takeIf { it.isNotEmpty() }
                ?: OllamaClient.DEFAULT_ENDPOINT_URL
        )
        val cleaned = modelName.trim()
        if (cleaned.isEmpty()) return
        appendConsoleLine("$ ollama pull $cleaned", ConsoleLineLevel.PROMPT)
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isConsoleRunningCommand = true,
                    ollamaInstallerState = it.ollamaInstallerState.copy(
                        isPulling = true,
                        pullingModelName = cleaned
                    )
                )
            }
            var lastLoggedStatus = ""
            OllamaClient.pullModelStream(cleaned, resolvedUrl).collect { event ->
                when (event) {
                    is OllamaPullEvent.Progress -> {
                        val pctSuffix = if (event.totalBytes > 0L) {
                            val pct = ((event.completedBytes * 100L) / event.totalBytes).toInt()
                            " ($pct%)"
                        } else ""
                        val summary = "${event.status}$pctSuffix"
                        if (summary != lastLoggedStatus && (pctSuffix.isEmpty() || summary.endsWith("0%)") || summary.endsWith("5%)") || summary.contains("100%"))) {
                            lastLoggedStatus = summary
                            appendConsoleLine("  $summary", ConsoleLineLevel.INFO)
                        }
                    }
                    is OllamaPullEvent.Completed -> {
                        appendConsoleLine("✓ Updated/installed '${event.modelName}'.", ConsoleLineLevel.SUCCESS)
                        modelManagerRepository.syncOllamaModels(resolvedUrl)
                    }
                    is OllamaPullEvent.Error -> {
                        appendConsoleLine("✗ ${event.message}", ConsoleLineLevel.ERROR)
                    }
                }
            }
            _uiState.update {
                it.copy(
                    isConsoleRunningCommand = false,
                    ollamaInstallerState = it.ollamaInstallerState.copy(
                        isPulling = false,
                        pullingModelName = null
                    )
                )
            }
            refreshOllamaDetails(resolvedUrl)
        }
    }

    fun updateAllOllamaModels() {
        val resolvedUrl = OllamaClient.resolveBaseUrl(
            _uiState.value.parameters[DBHelper.KEY_OLLAMA_URL]
                ?.trim()?.takeIf { it.isNotEmpty() }
                ?: OllamaClient.DEFAULT_ENDPOINT_URL
        )
        viewModelScope.launch {
            _uiState.update { it.copy(isUpdatingAllOllama = true, isConsoleRunningCommand = true) }
            appendConsoleLine("$ ollama update --all", ConsoleLineLevel.PROMPT)
            val listResult = withContext(Dispatchers.IO) {
                OllamaClient.fetchInstalledModelDetails(resolvedUrl)
            }
            val models = listResult.getOrNull().orEmpty()
            if (listResult.isFailure) {
                appendConsoleLine("✗ ${listResult.exceptionOrNull()?.localizedMessage ?: "Ollama unreachable at $resolvedUrl"}", ConsoleLineLevel.ERROR)
                _uiState.update { it.copy(isUpdatingAllOllama = false, isConsoleRunningCommand = false) }
                return@launch
            }
            if (models.isEmpty()) {
                appendConsoleLine("No installed Ollama models found to update.", ConsoleLineLevel.INFO)
                _uiState.update { it.copy(isUpdatingAllOllama = false, isConsoleRunningCommand = false) }
                return@launch
            }
            appendConsoleLine("Updating ${models.size} installed Ollama model(s)…", ConsoleLineLevel.INFO)
            var successCount = 0
            for (model in models) {
                appendConsoleLine("→ Pulling ${model.name}…", ConsoleLineLevel.INFO)
                _uiState.update {
                    it.copy(
                        ollamaInstallerState = it.ollamaInstallerState.copy(
                            isPulling = true,
                            pullingModelName = model.name
                        )
                    )
                }
                OllamaClient.pullModelStream(model.name, resolvedUrl).collect { event ->
                    when (event) {
                        is OllamaPullEvent.Completed -> {
                            successCount++
                            appendConsoleLine("  ✓ ${event.modelName} is up to date.", ConsoleLineLevel.SUCCESS)
                        }
                        is OllamaPullEvent.Error -> {
                            appendConsoleLine("  ✗ ${model.name}: ${event.message}", ConsoleLineLevel.ERROR)
                        }
                        is OllamaPullEvent.Progress -> Unit
                    }
                }
            }
            modelManagerRepository.syncOllamaModels(resolvedUrl)
            appendConsoleLine("Finished updating $successCount/${models.size} Ollama model(s).", ConsoleLineLevel.SUCCESS)
            _uiState.update {
                it.copy(
                    isUpdatingAllOllama = false,
                    isConsoleRunningCommand = false,
                    ollamaInstallerState = it.ollamaInstallerState.copy(
                        isPulling = false,
                        pullingModelName = null
                    )
                )
            }
            refreshOllamaDetails(resolvedUrl)
        }
    }

    fun runConsoleCommand(rawCommand: String, context: Context) {
        val cmd = rawCommand.trim()
        if (cmd.isEmpty()) return
        if (cmd.equals("clear", ignoreCase = true)) {
            clearConsoleLines()
            return
        }
        if (cmd.startsWith("ollama pull ", ignoreCase = true) ||
            cmd.startsWith("ollama update ", ignoreCase = true)
        ) {
            val arg = cmd.substringAfter(" ").substringAfter(" ").trim()
            if (arg.equals("--all", ignoreCase = true) || arg.equals("all", ignoreCase = true)) {
                updateAllOllamaModels()
            } else {
                updateOllamaModelFromConsole(arg)
            }
            return
        }

        appendConsoleLine("$ $cmd", ConsoleLineLevel.PROMPT)
        val resolvedUrl = OllamaClient.resolveBaseUrl(
            _uiState.value.parameters[DBHelper.KEY_OLLAMA_URL]
                ?.trim()?.takeIf { it.isNotEmpty() }
                ?: OllamaClient.DEFAULT_ENDPOINT_URL
        )

        viewModelScope.launch {
            _uiState.update { it.copy(isConsoleRunningCommand = true) }
            try {
                when {
                    cmd.equals("help", ignoreCase = true) -> {
                        appendConsoleLine("Available commands:", ConsoleLineLevel.INFO)
                        appendConsoleLine("  status                  Show Termux, Gemma 3 1B & Ollama status")
                        appendConsoleLine("  ollama version          Check Ollama server version")
                        appendConsoleLine("  ollama list             List installed Ollama models + size/digest")
                        appendConsoleLine("  ollama ps               Show currently loaded/running models")
                        appendConsoleLine("  ollama pull <model>     Install or update an Ollama model")
                        appendConsoleLine("  ollama update <model>   Refresh layers for an installed model")
                        appendConsoleLine("  ollama update --all     Update every installed Ollama model")
                        appendConsoleLine("  ollama rm <model>       Delete a model from Ollama server")
                        appendConsoleLine("  termux-check            Check latest Termux version on F-Droid")
                        appendConsoleLine("  gemma-check             Check remote update for On-Device Gemma 3 1B")
                        appendConsoleLine("  clear                   Clear console output")
                    }

                    cmd.equals("status", ignoreCase = true) -> {
                        val termuxInfo = TermuxIntegration.inspectLocalInstallation(context)
                        val termuxStr = if (termuxInfo.isTermuxInstalled) {
                            "Installed (v${termuxInfo.installedVersionName ?: "?"})"
                        } else {
                            "Not installed (get from F-Droid in Updates tab)"
                        }
                        val gemmaStr = when (val s = _uiState.value.localModelStatus) {
                            is LocalModelStatus.Ready -> "Ready (${s.fileSizeBytes / (1024 * 1024)} MB)"
                            is LocalModelStatus.Downloading -> "Downloading…"
                            is LocalModelStatus.Importing -> "Importing…"
                            is LocalModelStatus.NotDownloaded -> "Not downloaded"
                            is LocalModelStatus.Error -> "Error: ${s.message}"
                        }
                        appendConsoleLine("Termux (F-Droid): $termuxStr")
                        appendConsoleLine("F-Droid client:   ${if (termuxInfo.isFDroidInstalled) "Installed" else "Not installed"}")
                        appendConsoleLine("On-Device Gemma:  $gemmaStr")
                        appendConsoleLine("Ollama endpoint:  $resolvedUrl")
                        val health = withContext(Dispatchers.IO) { OllamaClient.checkServerHealth(resolvedUrl) }
                        health.onSuccess {
                            appendConsoleLine("Ollama server:    Online v${it.version} (${it.installedModels.size} models)", ConsoleLineLevel.SUCCESS)
                        }.onFailure {
                            appendConsoleLine("Ollama server:    Offline (${it.localizedMessage})", ConsoleLineLevel.ERROR)
                        }
                    }

                    cmd.equals("ollama version", ignoreCase = true) ||
                        cmd.equals("ollama --version", ignoreCase = true) -> {
                        val health = withContext(Dispatchers.IO) { OllamaClient.checkServerHealth(resolvedUrl) }
                        health.onSuccess {
                            appendConsoleLine("ollama version is ${it.version} ($resolvedUrl)", ConsoleLineLevel.SUCCESS)
                        }.onFailure {
                            appendConsoleLine("✗ ${it.localizedMessage ?: "Ollama offline."}", ConsoleLineLevel.ERROR)
                        }
                    }

                    cmd.equals("ollama list", ignoreCase = true) -> {
                        val details = withContext(Dispatchers.IO) {
                            OllamaClient.fetchInstalledModelDetails(resolvedUrl)
                        }
                        details.onSuccess { list ->
                            _uiState.update { it.copy(ollamaInstalledDetails = list) }
                            if (list.isEmpty()) {
                                appendConsoleLine("No Ollama models installed at $resolvedUrl.", ConsoleLineLevel.INFO)
                            } else {
                                appendConsoleLine("NAME                       SIZE        DIGEST", ConsoleLineLevel.INFO)
                                list.forEach { m ->
                                    val sizeLabel = if (m.sizeBytes > 0L) {
                                        val mb = m.sizeBytes / (1024 * 1024)
                                        if (mb >= 1024) "%.1f GB".format(mb / 1024.0) else "$mb MB"
                                    } else "?"
                                    val digest = m.digest?.take(10) ?: "-"
                                    appendConsoleLine("${m.name.padEnd(26)} ${sizeLabel.padEnd(11)} $digest")
                                }
                            }
                        }.onFailure {
                            appendConsoleLine("✗ ${it.localizedMessage ?: "Failed to list models."}", ConsoleLineLevel.ERROR)
                        }
                    }

                    cmd.equals("ollama ps", ignoreCase = true) -> {
                        val running = withContext(Dispatchers.IO) {
                            OllamaClient.fetchRunningModels(resolvedUrl)
                        }
                        running.onSuccess { list ->
                            _uiState.update { it.copy(ollamaRunningModels = list) }
                            if (list.isEmpty()) {
                                appendConsoleLine("No models currently loaded in memory.", ConsoleLineLevel.INFO)
                            } else {
                                appendConsoleLine("Running models:", ConsoleLineLevel.SUCCESS)
                                list.forEach { name -> appendConsoleLine("  • $name") }
                            }
                        }.onFailure {
                            appendConsoleLine("✗ ${it.localizedMessage ?: "Failed to check /api/ps."}", ConsoleLineLevel.ERROR)
                        }
                    }

                    cmd.startsWith("ollama rm ", ignoreCase = true) ||
                        cmd.startsWith("ollama delete ", ignoreCase = true) -> {
                        val target = cmd.substringAfter(" ").substringAfter(" ").trim()
                        if (target.isEmpty()) {
                            appendConsoleLine("Usage: ollama rm <model>", ConsoleLineLevel.ERROR)
                        } else {
                            val del = withContext(Dispatchers.IO) {
                                OllamaClient.deleteModel(target, resolvedUrl)
                            }
                            del.onSuccess {
                                modelManagerRepository.syncOllamaModels(resolvedUrl)
                                appendConsoleLine("✓ Deleted '$target'.", ConsoleLineLevel.SUCCESS)
                                refreshOllamaDetails(resolvedUrl)
                            }.onFailure {
                                appendConsoleLine("✗ ${it.localizedMessage ?: "Delete failed."}", ConsoleLineLevel.ERROR)
                            }
                        }
                    }

                    cmd.equals("termux-check", ignoreCase = true) ||
                        cmd.equals("termux-update", ignoreCase = true) -> {
                        val localInfo = TermuxIntegration.inspectLocalInstallation(context)
                        val remote = TermuxIntegration.fetchLatestTermuxFromFDroid()
                        remote.onSuccess { info ->
                            val status = TermuxUpdateStatus(localInfo = localInfo, remoteInfo = info)
                            _uiState.update { it.copy(termuxUpdateStatus = status) }
                            appendConsoleLine("Local Termux:  ${if (localInfo.isTermuxInstalled) "v${localInfo.installedVersionName} (code ${localInfo.installedVersionCode})" else "Not installed"}")
                            appendConsoleLine("F-Droid latest: v${info.latestVersionName ?: "?"} (code ${info.latestVersionCode})")
                            val msg = when {
                                !localInfo.isTermuxInstalled -> "Install Termux from F-Droid in the Updates tab."
                                status.isUpdateAvailable -> "Update available! Open Updates tab → Update via F-Droid."
                                else -> "Termux is up to date."
                            }
                            appendConsoleLine(msg, if (status.isUpToDate) ConsoleLineLevel.SUCCESS else ConsoleLineLevel.INFO)
                        }.onFailure {
                            appendConsoleLine("✗ ${it.localizedMessage ?: "F-Droid check failed."}", ConsoleLineLevel.ERROR)
                        }
                    }

                    cmd.equals("gemma-check", ignoreCase = true) -> {
                        val result = localModelManager.checkForUpdate(
                            _uiState.value.localModelUrl,
                            _uiState.value.huggingFaceToken
                        )
                        when (result) {
                            is LocalModelUpdateState.UpToDate ->
                                appendConsoleLine("✓ On-device Gemma 3 1B is up to date.", ConsoleLineLevel.SUCCESS)
                            is LocalModelUpdateState.UpdateAvailable ->
                                appendConsoleLine("↑ Update available: ${result.reason}", ConsoleLineLevel.INFO)
                            is LocalModelUpdateState.Error ->
                                appendConsoleLine("✗ ${result.message}", ConsoleLineLevel.ERROR)
                            else -> Unit
                        }
                    }

                    else -> {
                        appendConsoleLine(
                            "Unknown command: '$cmd'. Type 'help' for supported commands, or copy shell scripts from the Scripts tab to run directly in Termux.",
                            ConsoleLineLevel.ERROR
                        )
                    }
                }
            } finally {
                _uiState.update { it.copy(isConsoleRunningCommand = false) }
            }
        }
    }

    fun openRoundtableDialog() {
        _uiState.update { it.copy(showRoundtableDialog = true) }
    }

    fun dismissRoundtableDialog() {
        _uiState.update { it.copy(showRoundtableDialog = false) }
    }

    fun setRoundtableMode(enabled: Boolean) {
        _uiState.update { it.copy(isRoundtableMode = enabled) }
    }

    fun setRoundtableStyle(style: ConversationStyle) {
        _uiState.update { it.copy(roundtableStyle = style) }
    }

    fun setRoundtableRounds(rounds: Int) {
        _uiState.update { it.copy(roundtableRounds = rounds.coerceIn(1, 2)) }
    }

    fun setRoundtableIncludeConsensus(include: Boolean) {
        _uiState.update { it.copy(roundtableIncludeConsensus = include) }
    }

    fun setModelEnabled(id: String, enabled: Boolean) {
        viewModelScope.launch {
            modelManagerRepository.setEnabled(id, enabled)
        }
    }

    fun setModelInRoundtable(id: String, included: Boolean) {
        viewModelScope.launch {
            modelManagerRepository.setInRoundtable(id, included)
        }
    }

    fun moveModelPriorityUp(id: String) {
        viewModelScope.launch {
            modelManagerRepository.movePriorityUp(id)
        }
    }

    fun moveModelPriorityDown(id: String) {
        viewModelScope.launch {
            modelManagerRepository.movePriorityDown(id)
        }
    }

    fun updateModelConfig(
        id: String,
        displayName: String,
        roleTag: String,
        systemPrompt: String,
        temperature: Double,
        topP: Double,
        endpointUrl: String?
    ) {
        viewModelScope.launch {
            modelManagerRepository.updateModelConfig(
                id = id,
                displayName = displayName,
                roleTag = roleTag,
                systemPrompt = systemPrompt,
                temperature = temperature,
                topP = topP,
                endpointUrl = endpointUrl
            )
            _uiState.update { it.copy(modelManagerStatusMessage = "Saved configuration for $displayName.") }
        }
    }

    fun addCustomModel(
        provider: ModelProvider,
        modelIdentifier: String,
        displayName: String,
        roleTag: String,
        systemPrompt: String,
        endpointUrl: String?
    ) {
        viewModelScope.launch {
            val result = modelManagerRepository.addCustomModel(
                provider = provider,
                modelIdentifier = modelIdentifier,
                displayName = displayName,
                roleTag = roleTag,
                systemPrompt = systemPrompt,
                endpointUrl = endpointUrl
            )
            result.onSuccess { added ->
                _uiState.update {
                    it.copy(modelManagerStatusMessage = "Registered ${added.displayName} (${added.modelIdentifier}).")
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(modelManagerStatusMessage = err.localizedMessage ?: "Failed to add model.")
                }
            }
        }
    }

    fun deleteCustomModel(id: String) {
        viewModelScope.launch {
            val deleted = modelManagerRepository.deleteCustomModel(id)
            if (deleted) {
                _uiState.update { it.copy(modelManagerStatusMessage = "Removed custom model.") }
            }
        }
    }

    fun syncOllamaModels(endpointUrl: String) {
        val cleanedUrl = OllamaClient.resolveBaseUrl(endpointUrl)
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSyncingOllama = true,
                    modelManagerStatusMessage = "Syncing models from $cleanedUrl…"
                )
            }
            updateParameter(DBHelper.KEY_OLLAMA_URL, cleanedUrl)
            val result = modelManagerRepository.syncOllamaModels(cleanedUrl)
            result.onSuccess { count ->
                _uiState.update {
                    it.copy(
                        isSyncingOllama = false,
                        modelManagerStatusMessage = if (count == 0) {
                            "Connected to Ollama, but no pulled models were found."
                        } else {
                            "Synced $count installed Ollama model${if (count == 1) "" else "s"} from $cleanedUrl."
                        }
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isSyncingOllama = false,
                        modelManagerStatusMessage = err.localizedMessage ?: "Ollama sync failed."
                    )
                }
            }
        }
    }

    fun pingModel(model: ManagedModelEntity) {
        viewModelScope.launch {
            val defaultOllama = _uiState.value.parameters[DBHelper.KEY_OLLAMA_URL]
                ?.trim()?.takeIf { it.isNotEmpty() } ?: OllamaClient.DEFAULT_ENDPOINT_URL
            val apiKey = _uiState.value.personalApiKey.takeIf { it.isNotBlank() }
            _uiState.update {
                it.copy(
                    pingingModelId = model.id,
                    modelManagerStatusMessage = "Checking ${model.displayName}…"
                )
            }
            val result = modelManagerRepository.pingModel(
                model = model,
                defaultOllamaEndpoint = defaultOllama,
                personalApiKey = apiKey,
                geminiChatService = geminiService
            )
            result.onSuccess { okMsg ->
                _uiState.update {
                    it.copy(pingingModelId = null, modelManagerStatusMessage = okMsg)
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        pingingModelId = null,
                        modelManagerStatusMessage = err.localizedMessage ?: "Health check failed."
                    )
                }
            }
        }
    }

    fun selectSession(sessionId: String) {
        activeGenerationJob?.cancel()
        streamingBotMessage = null
        pendingUserMessage = null
        geminiService.clearHistory()
        onDeviceGemmaService.resetConversation()
        _activeSessionId.value = sessionId
        _uiState.update {
            it.copy(
                activeSessionId = sessionId,
                isProcessing = false,
                isRoundtableRunning = false,
                roundtableStatusText = null,
                isUsingOllamaFallback = false,
                isUsingOnDeviceGemma = false,
                errorMessage = null,
                lastFailedPrompt = null
            )
        }
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                conversationRepository.getMessagesForSessionOnce(currentUserId, sessionId)
            }
            if (_activeSessionId.value == sessionId) {
                persistedMessages = loaded.map { it.toChatMessage() }
                geminiService.restoreHistory(persistedMessages)
                refreshVisibleMessages()
            }
        }
    }

    fun startNewSession() {
        activeGenerationJob?.cancel()
        streamingBotMessage = null
        pendingUserMessage = null
        persistedMessages = emptyList()
        geminiService.clearHistory()
        onDeviceGemmaService.resetConversation()
        refreshVisibleMessages()
        viewModelScope.launch {
            val newSessionId = conversationRepository.createNewSession(currentUserId)
            _activeSessionId.value = newSessionId
            _uiState.update {
                it.copy(
                    activeSessionId = newSessionId,
                    isProcessing = false,
                    isRoundtableRunning = false,
                    roundtableStatusText = null,
                    isUsingOllamaFallback = false,
                    isUsingOnDeviceGemma = false,
                    errorMessage = null,
                    lastFailedPrompt = null
                )
            }
        }
    }

    fun deleteSession(sessionId: String) {
        viewModelScope.launch {
            val deletingActive = sessionId == _activeSessionId.value
            conversationRepository.deleteSession(currentUserId, sessionId)
            if (sessionId == ConversationHistoryRepository.primarySessionId(currentUserId)) {
                userRepository.clearMessages(currentUserId)
            }
            if (deletingActive) {
                activeGenerationJob?.cancel()
                streamingBotMessage = null
                pendingUserMessage = null
                persistedMessages = emptyList()
                geminiService.clearHistory()
                onDeviceGemmaService.resetConversation()
                val nextSessionId = conversationRepository.getOrCreateDefaultSession(currentUserId)
                _activeSessionId.value = nextSessionId
                _uiState.update {
                    it.copy(
                        activeSessionId = nextSessionId,
                        isProcessing = false,
                        isRoundtableRunning = false,
                        roundtableStatusText = null,
                        isUsingOllamaFallback = false,
                        isUsingOnDeviceGemma = false,
                        errorMessage = null,
                        lastFailedPrompt = null
                    )
                }
                refreshVisibleMessages()
            }
        }
    }

    fun savePersonalApiKey(apiKey: String) {
        val cleaned = apiKey.trim()
        apiKeyStore.setPersonalApiKey(currentUserId, cleaned)
        _uiState.update {
            it.copy(
                hasPersonalApiKey = cleaned.isNotEmpty(),
                personalApiKey = cleaned,
                errorMessage = null
            )
        }
        if (cleaned.isNotEmpty()) {
            _toastEvents.tryEmit("Using your personal Gemini API key")
        }
    }

    fun clearPersonalApiKey() {
        apiKeyStore.clearPersonalApiKey(currentUserId)
        _uiState.update {
            it.copy(
                hasPersonalApiKey = false,
                personalApiKey = "",
                errorMessage = null
            )
        }
        _toastEvents.tryEmit("Switched back to shared app quota")
    }

    fun updateParameter(key: String, value: String) {
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                localEngine.setParameter(key, value)
                localEngine.getParameters()
            }
            _uiState.update { it.copy(parameters = updated) }
        }
    }

    fun toggleTts() {
        _uiState.update { it.copy(isTtsEnabled = !it.isTtsEnabled) }
    }

    fun clearChat() {
        activeGenerationJob?.cancel()
        streamingBotMessage = null
        pendingUserMessage = null
        geminiService.clearHistory()
        onDeviceGemmaService.resetConversation()
        _uiState.update {
            it.copy(
                isProcessing = false,
                isRoundtableRunning = false,
                roundtableStatusText = null,
                isUsingOllamaFallback = false,
                isUsingOnDeviceGemma = false,
                errorMessage = null,
                lastFailedPrompt = null
            )
        }
        val sid = _activeSessionId.value ?: return
        viewModelScope.launch {
            conversationRepository.clearSessionMessages(currentUserId, sid)
            if (sid == ConversationHistoryRepository.primarySessionId(currentUserId)) {
                userRepository.clearMessages(currentUserId).onFailure { err ->
                    Log.w(TAG, "Cloud clear warning: ${err.message}")
                }
            }
        }
    }

    fun prepareForSignOut() {
        activeGenerationJob?.cancel()
        streamingBotMessage = null
        pendingUserMessage = null
        onDeviceGemmaService.unload()
    }

    override fun onCleared() {
        onDeviceGemmaService.shutdown()
        super.onCleared()
    }

    companion object {
        private const val TAG = "ChatVM"
        private const val OLLAMA_FALLBACK_ROLE = "Ollama Fallback"
        private const val ON_DEVICE_GEMMA_ROLE = "On-Device Gemma"
    }
}
