package com.herobot.ai

import com.herobot.data.local.ManagedModelEntity
import com.herobot.data.local.ManagedModelStatus
import com.herobot.data.local.ModelProvider
import com.herobot.data.local.ModelRegistryDao
import com.herobot.engine.OllamaClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import java.util.Locale

class ModelManagerRepository(
    private val dao: ModelRegistryDao,
    private val localModelManager: LocalModelManager,
    private val onDeviceGemmaService: OnDeviceGemmaService
) {

    val models: Flow<List<ManagedModelEntity>> = dao.observeAllModels()

    suspend fun ensureSeeded(defaultOllamaEndpoint: String = OllamaClient.DEFAULT_ENDPOINT_URL) {
        val cleanedEndpoint = OllamaClient.resolveBaseUrl(defaultOllamaEndpoint)
        dao.insertIfMissing(buildDefaultModels(cleanedEndpoint))
        syncLocalModelStatusSnapshot(
            fileStatus = localModelManager.status.value,
            engineState = onDeviceGemmaService.engineState.value
        )
    }

    suspend fun observeAndSyncLocalModelStatus() {
        combine(
            localModelManager.status,
            onDeviceGemmaService.engineState
        ) { fileStatus, engineState ->
            fileStatus to engineState
        }.collect { (fileStatus, engineState) ->
            syncLocalModelStatusSnapshot(fileStatus, engineState)
        }
    }

    private suspend fun syncLocalModelStatusSnapshot(
        fileStatus: LocalModelStatus,
        engineState: OnDeviceEngineState
    ) {
        val (status, error) = when {
            engineState is OnDeviceEngineState.Loaded -> ManagedModelStatus.READY to null
            engineState is OnDeviceEngineState.Error -> ManagedModelStatus.ERROR to engineState.message
            fileStatus is LocalModelStatus.Downloading -> ManagedModelStatus.DOWNLOADING to null
            fileStatus is LocalModelStatus.Importing -> ManagedModelStatus.DOWNLOADING to null
            fileStatus is LocalModelStatus.Ready -> ManagedModelStatus.AVAILABLE to null
            fileStatus is LocalModelStatus.Error -> ManagedModelStatus.ERROR to fileStatus.message
            else -> ManagedModelStatus.NOT_DOWNLOADED to null
        }
        dao.updateStatus(
            id = ON_DEVICE_MODEL_ID,
            status = status.name,
            lastError = error
        )
    }

    suspend fun setEnabled(id: String, enabled: Boolean) {
        dao.setEnabled(id, enabled)
    }

    suspend fun setInRoundtable(id: String, included: Boolean) {
        dao.setInRoundtable(id, included)
    }

    suspend fun updateModelConfig(
        id: String,
        displayName: String,
        roleTag: String,
        systemPrompt: String,
        temperature: Double,
        topP: Double,
        endpointUrl: String?
    ) {
        val existing = dao.getModelById(id) ?: return
        val updated = existing.copy(
            displayName = displayName.trim().ifEmpty { existing.displayName },
            roleTag = roleTag.trim().ifEmpty { existing.roleTag },
            systemPrompt = systemPrompt.trim().ifEmpty { existing.systemPrompt },
            temperature = temperature.coerceIn(0.0, 2.0),
            topP = topP.coerceIn(0.05, 1.0),
            endpointUrl = endpointUrl?.trim()?.takeIf { it.isNotEmpty() }
                ?.let { if (existing.providerEnum() == ModelProvider.OLLAMA) OllamaClient.resolveBaseUrl(it) else it }
        )
        dao.upsertModel(updated)
    }

    suspend fun movePriorityUp(id: String) {
        reorderRelative(id, moveUp = true)
    }

    suspend fun movePriorityDown(id: String) {
        reorderRelative(id, moveUp = false)
    }

    private suspend fun reorderRelative(id: String, moveUp: Boolean) {
        val all = dao.getAllModels().toMutableList()
        val index = all.indexOfFirst { it.id == id }
        if (index == -1) return
        val targetIndex = if (moveUp) index - 1 else index + 1
        if (targetIndex !in all.indices) return
        val moved = all.removeAt(index)
        all.add(targetIndex, moved)
        all.forEachIndexed { idx, entity ->
            val newPriority = (idx + 1) * 10
            if (entity.priority != newPriority) {
                dao.setPriority(entity.id, newPriority)
            }
        }
    }

    suspend fun addCustomModel(
        provider: ModelProvider,
        modelIdentifier: String,
        displayName: String,
        roleTag: String,
        systemPrompt: String,
        endpointUrl: String? = null,
        temperature: Double = 0.7,
        topP: Double = 0.9,
        inRoundtable: Boolean = false
    ): Result<ManagedModelEntity> {
        val cleanModelId = modelIdentifier.trim()
        if (cleanModelId.isEmpty()) {
            return Result.failure(IllegalArgumentException("Model identifier is required."))
        }
        val cleanProvider = if (provider == ModelProvider.ON_DEVICE) ModelProvider.OLLAMA else provider
        val prefix = when (cleanProvider) {
            ModelProvider.GEMINI -> "gemini"
            ModelProvider.OLLAMA -> "ollama"
            ModelProvider.ON_DEVICE -> "local"
        }
        val id = "$prefix:$cleanModelId"
        val existing = dao.getModelById(id)
        val allModels = dao.getAllModels()
        val nextPriority = (allModels.maxOfOrNull { it.priority } ?: 100) + 10
        val resolvedEndpoint = if (cleanProvider == ModelProvider.OLLAMA) {
            OllamaClient.resolveBaseUrl(endpointUrl.orEmpty())
        } else {
            null
        }
        val entity = ManagedModelEntity(
            id = id,
            displayName = displayName.trim().ifEmpty { cleanModelId },
            modelIdentifier = cleanModelId,
            provider = cleanProvider.name,
            roleTag = roleTag.trim().ifEmpty { cleanProvider.label },
            systemPrompt = systemPrompt.trim().ifEmpty {
                "You are a helpful AI specialist contributing clear, accurate answers."
            },
            enabled = true,
            inRoundtable = inRoundtable,
            priority = existing?.priority ?: nextPriority,
            temperature = temperature.coerceIn(0.0, 2.0),
            topP = topP.coerceIn(0.05, 1.0),
            endpointUrl = resolvedEndpoint,
            status = ManagedModelStatus.AVAILABLE.name,
            isBuiltIn = existing?.isBuiltIn ?: false
        )
        dao.upsertModel(entity)
        return Result.success(entity)
    }

    suspend fun deleteCustomModel(id: String): Boolean {
        return dao.deleteCustomModel(id) > 0
    }

    suspend fun syncOllamaModels(endpointUrl: String): Result<Int> = withContext(Dispatchers.IO) {
        val baseUrl = OllamaClient.resolveBaseUrl(endpointUrl)
        val result = OllamaClient.fetchInstalledModels(baseUrl)
        if (result.isFailure) {
            val message = result.exceptionOrNull()?.message ?: "Ollama server unreachable at $baseUrl."
            val existingOllama = dao.getAllModels().filter { it.providerEnum() == ModelProvider.OLLAMA }
            for (model in existingOllama) {
                dao.updateStatus(model.id, ManagedModelStatus.OFFLINE.name, message)
            }
            return@withContext Result.failure(IllegalStateException(message))
        }

        val discoveredNames = result.getOrNull().orEmpty()
        val discoveredSet = discoveredNames.toSet()
        val existingModels = dao.getAllModels()
        var nextPriority = (existingModels.maxOfOrNull { it.priority } ?: 100) + 10
        var addedOrUpdated = 0

        for (modelName in discoveredNames) {
            val id = "ollama:$modelName"
            val existing = existingModels.firstOrNull { it.id == id }
            if (existing != null) {
                dao.upsertModel(
                    existing.copy(
                        endpointUrl = baseUrl,
                        status = ManagedModelStatus.READY.name,
                        lastError = null
                    )
                )
            } else {
                dao.upsertModel(
                    ManagedModelEntity(
                        id = id,
                        displayName = formatOllamaDisplayName(modelName),
                        modelIdentifier = modelName,
                        provider = ModelProvider.OLLAMA.name,
                        roleTag = "Local Server",
                        systemPrompt = "You are a local Ollama model participating in HeroBot conversations. Give concise, helpful, grounded answers.",
                        enabled = true,
                        inRoundtable = false,
                        priority = nextPriority,
                        temperature = 0.7,
                        topP = 0.9,
                        endpointUrl = baseUrl,
                        status = ManagedModelStatus.READY.name,
                        isBuiltIn = false
                    )
                )
                nextPriority += 10
            }
            addedOrUpdated++
        }

        // Mark previously saved Ollama models missing from this endpoint as Offline.
        existingModels
            .filter { it.providerEnum() == ModelProvider.OLLAMA && it.modelIdentifier !in discoveredSet }
            .forEach { missing ->
                dao.updateStatus(
                    missing.id,
                    ManagedModelStatus.OFFLINE.name,
                    "Not listed on $baseUrl. Run: ollama pull ${missing.modelIdentifier}"
                )
            }

        Result.success(addedOrUpdated)
    }

    suspend fun pingModel(
        model: ManagedModelEntity,
        defaultOllamaEndpoint: String,
        personalApiKey: String?,
        geminiChatService: GeminiChatService
    ): Result<String> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        when (model.providerEnum()) {
            ModelProvider.OLLAMA -> {
                val baseUrl = OllamaClient.resolveBaseUrl(model.endpointUrl ?: defaultOllamaEndpoint)
                val tagsResult = OllamaClient.fetchInstalledModels(baseUrl)
                val latency = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
                if (tagsResult.isFailure) {
                    val err = tagsResult.exceptionOrNull()?.message ?: "Ollama unreachable."
                    recordInferenceResult(model.id, latency, false, err)
                    return@withContext Result.failure(IllegalStateException(err))
                }
                val installed = tagsResult.getOrNull().orEmpty()
                if (model.modelIdentifier in installed) {
                    recordInferenceResult(model.id, latency, true, null)
                    Result.success("${model.displayName} is ready on $baseUrl (${latency} ms).")
                } else {
                    val err = "Model '${model.modelIdentifier}' not found on $baseUrl."
                    recordInferenceResult(model.id, latency, false, err)
                    Result.failure(IllegalStateException(err))
                }
            }

            ModelProvider.ON_DEVICE -> {
                val readyPath = localModelManager.getReadyModelPath()
                val engineState = onDeviceGemmaService.engineState.value
                val latency = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
                when {
                    readyPath == null -> {
                        val err = "On-device model file is not downloaded yet."
                        dao.updateStatus(model.id, ManagedModelStatus.NOT_DOWNLOADED.name, err)
                        Result.failure(IllegalStateException(err))
                    }
                    engineState is OnDeviceEngineState.Loaded -> {
                        recordInferenceResult(model.id, latency, true, null)
                        Result.success("Loaded on ${engineState.accelerator.label} and ready.")
                    }
                    engineState is OnDeviceEngineState.Error -> {
                        recordInferenceResult(model.id, latency, false, engineState.message)
                        Result.failure(IllegalStateException(engineState.message))
                    }
                    else -> {
                        dao.updateStatus(model.id, ManagedModelStatus.AVAILABLE.name, null)
                        Result.success("Model file ready locally. Tap Load Engine or send a message to initialize.")
                    }
                }
            }

            ModelProvider.GEMINI -> {
                val events = geminiChatService.streamDirectModelTurn(
                    modelName = model.modelIdentifier,
                    systemInstruction = "Respond with exactly: OK",
                    userPrompt = "Ping check. Reply with OK.",
                    temperature = 0.0,
                    topP = 0.9,
                    personalApiKey = personalApiKey
                )
                var reply: String? = null
                var error: String? = null
                events.collect { event ->
                    when (event) {
                        is DirectModelStreamEvent.Completed -> reply = event.fullText
                        is DirectModelStreamEvent.Error -> error = event.message
                        else -> Unit
                    }
                }
                val latency = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
                if (!reply.isNullOrBlank()) {
                    recordInferenceResult(model.id, latency, true, null)
                    Result.success("${model.displayName} responded in ${latency} ms.")
                } else {
                    val err = error ?: "No response from ${model.modelIdentifier}."
                    recordInferenceResult(model.id, latency, false, err)
                    Result.failure(IllegalStateException(err))
                }
            }
        }
    }

    suspend fun recordInferenceResult(
        id: String,
        latencyMs: Long?,
        success: Boolean,
        errorMessage: String?
    ) {
        val status = if (success) ManagedModelStatus.READY else ManagedModelStatus.ERROR
        dao.recordInferenceTelemetry(
            id = id,
            status = status.name,
            lastError = if (success) null else errorMessage?.take(240),
            latencyMs = latencyMs,
            successDelta = if (success) 1 else 0,
            timestampMillis = System.currentTimeMillis()
        )
    }

    suspend fun recordGeminiUsageByModelName(
        modelName: String,
        latencyMs: Long?,
        success: Boolean,
        errorMessage: String?
    ) {
        val id = "gemini:$modelName"
        if (dao.getModelById(id) != null) {
            recordInferenceResult(id, latencyMs, success, errorMessage)
        }
    }

    suspend fun recordOllamaUsageByModelName(
        modelName: String,
        latencyMs: Long?,
        success: Boolean,
        errorMessage: String?
    ) {
        val id = "ollama:$modelName"
        if (dao.getModelById(id) != null) {
            recordInferenceResult(id, latencyMs, success, errorMessage)
        }
    }

    suspend fun getRoundtableParticipants(): List<ManagedModelEntity> {
        return dao.getRoundtableModels()
    }

    suspend fun getAllModelsOnce(): List<ManagedModelEntity> {
        return dao.getAllModels()
    }

    private fun formatOllamaDisplayName(modelName: String): String {
        val cleaned = modelName.replace(':', ' ').replace('-', ' ')
        return cleaned.split(' ')
            .filter { it.isNotBlank() }
            .joinToString(" ") { part ->
                part.replaceFirstChar { ch ->
                    if (ch.isLowerCase()) ch.titlecase(Locale.getDefault()) else ch.toString()
                }
            }
            .ifEmpty { modelName }
    }

    companion object {
        const val ON_DEVICE_MODEL_ID = "local:${LocalModelManager.MODEL_ID}"
        const val DEFAULT_OLLAMA_MODEL_ID = "ollama:${OllamaClient.DEFAULT_MODEL}"

        fun buildDefaultModels(defaultOllamaEndpoint: String): List<ManagedModelEntity> {
            return listOf(
                ManagedModelEntity(
                    id = "gemini:${AssistantRole.DEEP_REASONING.modelName}",
                    displayName = "Gemini Deep Reasoner",
                    modelIdentifier = AssistantRole.DEEP_REASONING.modelName,
                    provider = ModelProvider.GEMINI.name,
                    roleTag = "Analyst",
                    systemPrompt = AssistantRole.DEEP_REASONING.systemInstruction,
                    enabled = true,
                    inRoundtable = true,
                    priority = 10,
                    temperature = 0.5,
                    topP = 0.9,
                    status = ManagedModelStatus.AVAILABLE.name,
                    isBuiltIn = true
                ),
                ManagedModelEntity(
                    id = "gemini:${AssistantRole.INTERACTIVE.modelName}",
                    displayName = "Gemini Strategist",
                    modelIdentifier = AssistantRole.INTERACTIVE.modelName,
                    provider = ModelProvider.GEMINI.name,
                    roleTag = "Strategist",
                    systemPrompt = AssistantRole.INTERACTIVE.systemInstruction,
                    enabled = true,
                    inRoundtable = true,
                    priority = 20,
                    temperature = 0.7,
                    topP = 0.9,
                    status = ManagedModelStatus.AVAILABLE.name,
                    isBuiltIn = true
                ),
                ManagedModelEntity(
                    id = "gemini:${AssistantRole.GENERAL.modelName}",
                    displayName = "Gemini General",
                    modelIdentifier = AssistantRole.GENERAL.modelName,
                    provider = ModelProvider.GEMINI.name,
                    roleTag = "General",
                    systemPrompt = AssistantRole.GENERAL.systemInstruction,
                    enabled = true,
                    inRoundtable = false,
                    priority = 30,
                    temperature = 0.7,
                    topP = 0.9,
                    status = ManagedModelStatus.AVAILABLE.name,
                    isBuiltIn = true
                ),
                ManagedModelEntity(
                    id = "gemini:${AssistantRole.FAST.modelName}",
                    displayName = "Gemini Quick Responder",
                    modelIdentifier = AssistantRole.FAST.modelName,
                    provider = ModelProvider.GEMINI.name,
                    roleTag = "Fast",
                    systemPrompt = AssistantRole.FAST.systemInstruction,
                    enabled = true,
                    inRoundtable = false,
                    priority = 40,
                    temperature = 0.6,
                    topP = 0.9,
                    status = ManagedModelStatus.AVAILABLE.name,
                    isBuiltIn = true
                ),
                ManagedModelEntity(
                    id = "gemini:gemini-3.8-flash",
                    displayName = "Gemini 3.8 Flash",
                    modelIdentifier = "gemini-3.8-flash",
                    provider = ModelProvider.GEMINI.name,
                    roleTag = "Balanced",
                    systemPrompt = "You are a clear, balanced AI assistant. Provide well-structured answers with practical examples.",
                    enabled = true,
                    inRoundtable = false,
                    priority = 50,
                    temperature = 0.7,
                    topP = 0.9,
                    status = ManagedModelStatus.AVAILABLE.name,
                    isBuiltIn = true
                ),
                ManagedModelEntity(
                    id = "gemini:gemini-3.5-flash-lite",
                    displayName = "Gemini 3.5 Flash-Lite",
                    modelIdentifier = "gemini-3.5-flash-lite",
                    provider = ModelProvider.GEMINI.name,
                    roleTag = "Lightweight",
                    systemPrompt = "You are a concise, fast AI assistant. Keep answers crisp and direct.",
                    enabled = true,
                    inRoundtable = false,
                    priority = 60,
                    temperature = 0.6,
                    topP = 0.9,
                    status = ManagedModelStatus.AVAILABLE.name,
                    isBuiltIn = true
                ),
                ManagedModelEntity(
                    id = ON_DEVICE_MODEL_ID,
                    displayName = LocalModelManager.MODEL_DISPLAY_NAME,
                    modelIdentifier = LocalModelManager.MODEL_ID,
                    provider = ModelProvider.ON_DEVICE.name,
                    roleTag = "Offline Local",
                    systemPrompt = "You are Gemma 3 1B running privately on-device. Give concise, pragmatic feedback and respond clearly to other models.",
                    enabled = true,
                    inRoundtable = false,
                    priority = 70,
                    temperature = 0.7,
                    topP = 0.9,
                    status = ManagedModelStatus.NOT_DOWNLOADED.name,
                    isBuiltIn = true
                ),
                ManagedModelEntity(
                    id = DEFAULT_OLLAMA_MODEL_ID,
                    displayName = "Ollama Gemma 3 1B",
                    modelIdentifier = OllamaClient.DEFAULT_MODEL,
                    provider = ModelProvider.OLLAMA.name,
                    roleTag = "Local Server",
                    systemPrompt = "You are Gemma 3 1B served by Ollama. Be direct, grounded, and build thoughtfully on other models' points.",
                    enabled = true,
                    inRoundtable = false,
                    priority = 80,
                    temperature = 0.7,
                    topP = 0.9,
                    endpointUrl = defaultOllamaEndpoint,
                    status = ManagedModelStatus.AVAILABLE.name,
                    isBuiltIn = true
                )
            )
        }
    }
}
