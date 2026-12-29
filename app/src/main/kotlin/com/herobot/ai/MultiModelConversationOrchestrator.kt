package com.herobot.ai

import com.herobot.data.local.ManagedModelEntity
import com.herobot.data.local.ModelProvider
import com.herobot.engine.OllamaClient
import com.herobot.engine.OllamaStreamEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

enum class ConversationStyle(
    val label: String,
    val description: String,
    val guidance: String
) {
    COLLABORATIVE(
        label = "Collaborative",
        description = "Models build on each other's ideas toward the best answer.",
        guidance = "Build constructively on what earlier models said. Add missing insights, sharpen weak points, and avoid repeating points verbatim."
    ),
    DEBATE(
        label = "Debate",
        description = "Models challenge assumptions and argue distinct angles.",
        guidance = "Actively stress-test earlier models' claims. Surface counterarguments, edge cases, and trade-offs while staying respectful and grounded."
    ),
    PEER_REVIEW(
        label = "Peer Review",
        description = "Models critique accuracy, logic, and practical clarity.",
        guidance = "Review the previous model responses for factual gaps, hidden assumptions, or clarity issues, then propose concrete improvements."
    )
}

data class RoundtableTranscriptEntry(
    val speakerName: String,
    val modelId: String,
    val providerLabel: String,
    val text: String
)

sealed interface RoundtableTurnEvent {
    data class TurnStarted(
        val turnIndex: Int,
        val totalTurns: Int,
        val round: Int,
        val participant: ManagedModelEntity,
        val isSynthesis: Boolean
    ) : RoundtableTurnEvent

    data class TurnChunk(
        val turnIndex: Int,
        val participant: ManagedModelEntity,
        val accumulatedText: String,
        val isSynthesis: Boolean
    ) : RoundtableTurnEvent

    data class TurnCompleted(
        val turnIndex: Int,
        val participant: ManagedModelEntity,
        val fullText: String,
        val latencyMs: Long,
        val isSynthesis: Boolean
    ) : RoundtableTurnEvent

    data class TurnError(
        val turnIndex: Int,
        val participant: ManagedModelEntity,
        val message: String,
        val isSynthesis: Boolean
    ) : RoundtableTurnEvent

    data class RoundtableCompleted(
        val completedTurns: Int,
        val failedTurns: Int
    ) : RoundtableTurnEvent
}

class MultiModelConversationOrchestrator(
    private val geminiChatService: GeminiChatService,
    private val onDeviceGemmaService: OnDeviceGemmaService,
    private val localModelManager: LocalModelManager,
    private val modelManagerRepository: ModelManagerRepository
) {

    fun runConversation(
        topic: String,
        participants: List<ManagedModelEntity>,
        style: ConversationStyle,
        rounds: Int,
        includeConsensus: Boolean,
        priorSessionContext: String = "",
        crossSessionMemories: List<String> = emptyList(),
        personalApiKey: String? = null,
        defaultOllamaEndpoint: String = OllamaClient.DEFAULT_ENDPOINT_URL,
        localAccelerator: LocalAccelerator = LocalAccelerator.CPU,
        sessionId: String = "roundtable"
    ): Flow<RoundtableTurnEvent> = flow {
        val activeParticipants = participants.filter { it.enabled }.distinctBy { it.id }
        if (activeParticipants.size < 2) {
            throw IllegalArgumentException("Select at least 2 enabled models to start a model-to-model conversation.")
        }

        val clampedRounds = rounds.coerceIn(1, 2)
        val synthesizer = if (includeConsensus) {
            activeParticipants.firstOrNull { it.providerEnum() == ModelProvider.GEMINI }
                ?: activeParticipants.first()
        } else {
            null
        }
        val totalTurns = activeParticipants.size * clampedRounds + if (synthesizer != null) 1 else 0

        val transcript = mutableListOf<RoundtableTranscriptEntry>()
        var turnIndex = 0
        var completedTurns = 0
        var failedTurns = 0

        for (round in 1..clampedRounds) {
            for (participant in activeParticipants) {
                emit(
                    RoundtableTurnEvent.TurnStarted(
                        turnIndex = turnIndex,
                        totalTurns = totalTurns,
                        round = round,
                        participant = participant,
                        isSynthesis = false
                    )
                )

                val turnPrompt = buildTurnPrompt(
                    topic = topic,
                    participant = participant,
                    style = style,
                    round = round,
                    totalRounds = clampedRounds,
                    transcript = transcript,
                    priorSessionContext = priorSessionContext,
                    crossSessionMemories = crossSessionMemories
                )
                val systemInstruction = buildParticipantSystemInstruction(participant, style)

                val startedAt = System.currentTimeMillis()
                val outcome = executeSingleModelTurn(
                    participant = participant,
                    systemInstruction = systemInstruction,
                    prompt = turnPrompt,
                    personalApiKey = personalApiKey,
                    defaultOllamaEndpoint = defaultOllamaEndpoint,
                    localAccelerator = localAccelerator,
                    sessionId = "$sessionId:rt:$turnIndex"
                ) { chunkText ->
                    emit(
                        RoundtableTurnEvent.TurnChunk(
                            turnIndex = turnIndex,
                            participant = participant,
                            accumulatedText = chunkText,
                            isSynthesis = false
                        )
                    )
                }
                val latencyMs = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)

                if (outcome.text != null) {
                    completedTurns++
                    transcript.add(
                        RoundtableTranscriptEntry(
                            speakerName = participant.displayName,
                            modelId = participant.modelIdentifier,
                            providerLabel = participant.providerEnum().label,
                            text = outcome.text
                        )
                    )
                    modelManagerRepository.recordInferenceResult(
                        id = participant.id,
                        latencyMs = latencyMs,
                        success = true,
                        errorMessage = null
                    )
                    emit(
                        RoundtableTurnEvent.TurnCompleted(
                            turnIndex = turnIndex,
                            participant = participant,
                            fullText = outcome.text,
                            latencyMs = latencyMs,
                            isSynthesis = false
                        )
                    )
                } else {
                    failedTurns++
                    val err = outcome.error ?: "${participant.displayName} did not return a reply."
                    modelManagerRepository.recordInferenceResult(
                        id = participant.id,
                        latencyMs = latencyMs,
                        success = false,
                        errorMessage = err
                    )
                    emit(
                        RoundtableTurnEvent.TurnError(
                            turnIndex = turnIndex,
                            participant = participant,
                            message = err,
                            isSynthesis = false
                        )
                    )
                }
                turnIndex++
            }
        }

        if (synthesizer != null && transcript.isNotEmpty()) {
            emit(
                RoundtableTurnEvent.TurnStarted(
                    turnIndex = turnIndex,
                    totalTurns = totalTurns,
                    round = clampedRounds,
                    participant = synthesizer,
                    isSynthesis = true
                )
            )

            val synthesisPrompt = buildConsensusPrompt(topic = topic, style = style, transcript = transcript)
            val synthesisSystem = "You are ${synthesizer.displayName}, acting as the neutral moderator synthesizing a multi-model conversation. Be concise, accurate, and credit key insights or disagreements by model name."

            val startedAt = System.currentTimeMillis()
            val outcome = executeSingleModelTurn(
                participant = synthesizer,
                systemInstruction = synthesisSystem,
                prompt = synthesisPrompt,
                personalApiKey = personalApiKey,
                defaultOllamaEndpoint = defaultOllamaEndpoint,
                localAccelerator = localAccelerator,
                sessionId = "$sessionId:rt:synthesis"
            ) { chunkText ->
                emit(
                    RoundtableTurnEvent.TurnChunk(
                        turnIndex = turnIndex,
                        participant = synthesizer,
                        accumulatedText = chunkText,
                        isSynthesis = true
                    )
                )
            }
            val latencyMs = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)

            if (outcome.text != null) {
                completedTurns++
                modelManagerRepository.recordInferenceResult(
                    id = synthesizer.id,
                    latencyMs = latencyMs,
                    success = true,
                    errorMessage = null
                )
                emit(
                    RoundtableTurnEvent.TurnCompleted(
                        turnIndex = turnIndex,
                        participant = synthesizer,
                        fullText = outcome.text,
                        latencyMs = latencyMs,
                        isSynthesis = true
                    )
                )
            } else {
                failedTurns++
                val err = outcome.error ?: "Synthesis failed."
                modelManagerRepository.recordInferenceResult(
                    id = synthesizer.id,
                    latencyMs = latencyMs,
                    success = false,
                    errorMessage = err
                )
                emit(
                    RoundtableTurnEvent.TurnError(
                        turnIndex = turnIndex,
                        participant = synthesizer,
                        message = err,
                        isSynthesis = true
                    )
                )
            }
        }

        emit(RoundtableTurnEvent.RoundtableCompleted(completedTurns, failedTurns))
    }

    private data class TurnOutcome(
        val text: String? = null,
        val error: String? = null
    )

    private suspend fun executeSingleModelTurn(
        participant: ManagedModelEntity,
        systemInstruction: String,
        prompt: String,
        personalApiKey: String?,
        defaultOllamaEndpoint: String,
        localAccelerator: LocalAccelerator,
        sessionId: String,
        onChunk: suspend (String) -> Unit
    ): TurnOutcome {
        return try {
            when (participant.providerEnum()) {
                ModelProvider.GEMINI -> {
                    var finalReply: String? = null
                    var errorMsg: String? = null
                    geminiChatService.streamDirectModelTurn(
                        modelName = participant.modelIdentifier,
                        systemInstruction = systemInstruction,
                        userPrompt = prompt,
                        temperature = participant.temperature,
                        topP = participant.topP,
                        personalApiKey = personalApiKey
                    ).collect { event ->
                        when (event) {
                            is DirectModelStreamEvent.Chunk -> onChunk(event.accumulatedText)
                            is DirectModelStreamEvent.Completed -> finalReply = event.fullText
                            is DirectModelStreamEvent.Error -> errorMsg = event.message
                            is DirectModelStreamEvent.Started -> Unit
                        }
                    }
                    TurnOutcome(text = finalReply, error = errorMsg)
                }

                ModelProvider.OLLAMA -> {
                    var finalReply: String? = null
                    var errorMsg: String? = null
                    val endpoint = OllamaClient.resolveBaseUrl(participant.endpointUrl ?: defaultOllamaEndpoint)
                    OllamaClient.streamChat(
                        userPrompt = prompt,
                        history = emptyList(),
                        model = participant.modelIdentifier,
                        temperature = participant.temperature,
                        topP = participant.topP,
                        endpointUrl = endpoint,
                        systemInstructionOverride = systemInstruction
                    ).collect { event ->
                        when (event) {
                            is OllamaStreamEvent.Chunk -> onChunk(event.accumulatedText)
                            is OllamaStreamEvent.Completed -> finalReply = event.fullText
                            is OllamaStreamEvent.Error -> errorMsg = event.message
                            is OllamaStreamEvent.Started -> Unit
                        }
                    }
                    TurnOutcome(text = finalReply, error = errorMsg)
                }

                ModelProvider.ON_DEVICE -> {
                    val readyPath = localModelManager.getReadyModelPath()
                        ?: return TurnOutcome(
                            error = "On-device Gemma 3 1B is not downloaded yet. Open Model Manager to download or import it."
                        )
                    var finalReply: String? = null
                    var errorMsg: String? = null
                    onDeviceGemmaService.sendMessageStream(
                        modelPath = readyPath,
                        accelerator = localAccelerator,
                        userPrompt = prompt,
                        priorHistory = emptyList(),
                        learnedMemories = emptyList(),
                        localHint = null,
                        temperature = participant.temperature,
                        topP = participant.topP,
                        sessionId = sessionId,
                        systemInstructionOverride = systemInstruction
                    ).collect { event ->
                        when (event) {
                            is OnDeviceStreamEvent.Chunk -> onChunk(event.accumulatedText)
                            is OnDeviceStreamEvent.Completed -> finalReply = event.fullText
                            is OnDeviceStreamEvent.Error -> errorMsg = event.message
                            is OnDeviceStreamEvent.Started -> Unit
                        }
                    }
                    TurnOutcome(text = finalReply, error = errorMsg)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TurnOutcome(error = e.localizedMessage ?: "Model call failed.")
        }
    }

    companion object {
        fun buildParticipantSystemInstruction(
            participant: ManagedModelEntity,
            style: ConversationStyle
        ): String {
            return buildString {
                append(participant.systemPrompt.trim())
                append("\n\n")
                append("You are speaking as \"${participant.displayName}\" (${participant.roleTag}, model ${participant.modelIdentifier}) in a multi-model roundtable conversation.\n")
                append("Style: ${style.label} — ${style.guidance}\n")
                append("Address earlier models by name when reacting to their ideas. Keep your response concise (under ~180 words) and easy to read on mobile.")
            }
        }

        fun buildTurnPrompt(
            topic: String,
            participant: ManagedModelEntity,
            style: ConversationStyle,
            round: Int,
            totalRounds: Int,
            transcript: List<RoundtableTranscriptEntry>,
            priorSessionContext: String = "",
            crossSessionMemories: List<String> = emptyList()
        ): String {
            return buildString {
                if (crossSessionMemories.isNotEmpty()) {
                    append("Saved memory from previous rooms:\n")
                    crossSessionMemories.take(5).forEach { memory ->
                        append("- ").append(memory.take(200)).append('\n')
                    }
                    append('\n')
                }
                if (priorSessionContext.isNotBlank()) {
                    append("Recent context from the current room:\n")
                    append(priorSessionContext.take(1200)).append("\n\n")
                }
                append("User topic:\n").append(topic.trim()).append("\n\n")
                append("Round $round of $totalRounds | Mode: ${style.label}\n\n")

                if (transcript.isEmpty()) {
                    append("You are speaking first as ${participant.displayName}. Share your initial perspective clearly.")
                } else {
                    append("Transcript so far from the other models:\n")
                    transcript.takeLast(8).forEach { entry ->
                        append("[${entry.speakerName} | ${entry.modelId}]:\n")
                        append(entry.text.take(900)).append("\n\n")
                    }
                    append("Now respond directly to the models above as ${participant.displayName}. Reference specific points you agree with, refine, or challenge.")
                }
            }
        }

        fun buildConsensusPrompt(
            topic: String,
            style: ConversationStyle,
            transcript: List<RoundtableTranscriptEntry>
        ): String {
            return buildString {
                append("Topic: ").append(topic.trim()).append("\n")
                append("Discussion mode: ").append(style.label).append("\n\n")
                append("Full model conversation:\n")
                transcript.forEach { entry ->
                    append("[${entry.speakerName} | ${entry.modelId}]:\n")
                    append(entry.text.take(1000)).append("\n\n")
                }
                append("Produce a concise final synthesis covering:\n")
                append("1. Where the models agree\n")
                append("2. Key differences or trade-offs raised\n")
                append("3. Recommended conclusion or next step for the user")
            }
        }
    }
}
