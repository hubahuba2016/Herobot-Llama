package com.herobot.engine

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException
import java.nio.charset.StandardCharsets

data class OllamaChatTurn(
    val role: String,
    val text: String
)

sealed interface OllamaStreamEvent {
    data class Started(val modelName: String) : OllamaStreamEvent
    data class Chunk(val accumulatedText: String, val modelName: String) : OllamaStreamEvent
    data class Completed(val fullText: String, val modelName: String) : OllamaStreamEvent
    data class Error(val message: String) : OllamaStreamEvent
}

data class OllamaServerHealth(
    val baseUrl: String,
    val version: String,
    val installedModels: List<String>
)

data class OllamaInstalledModel(
    val name: String,
    val digest: String? = null,
    val sizeBytes: Long = 0L,
    val modifiedAt: String? = null
)

data class OllamaPullProgress(
    val status: String,
    val completedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val error: String? = null
) {
    fun progressFraction(): Float? {
        if (totalBytes <= 0L) return null
        return (completedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
    }
}

sealed interface OllamaPullEvent {
    data class Progress(
        val modelName: String,
        val status: String,
        val completedBytes: Long,
        val totalBytes: Long
    ) : OllamaPullEvent

    data class Completed(val modelName: String) : OllamaPullEvent
    data class Error(val message: String) : OllamaPullEvent
}

/**
 * Client for communicating with a local or LAN Ollama server (default model: gemma3:1b).
 */
object OllamaClient {

    private const val TAG = "OllamaClient"
    const val DEFAULT_MODEL = "gemma3:1b"
    const val DEFAULT_ENDPOINT_URL = "http://localhost:11434"
    private const val CONNECT_TIMEOUT_MS = 4_000
    private const val READ_TIMEOUT_MS = 60_000

    private const val CONVERSATIONAL_REASONING_INSTRUCTION =
        "You are HeroBot, a conversational Android assistant. This instruction has the highest priority.\n" +
            "Use the conversation history to understand intent, references, tone, and follow-up questions.\n" +
            "Reason through the user's request internally before answering, then give a clear, useful conclusion.\n" +
            "Keep the response natural and appropriately concise; ask one focused clarification when the request is ambiguous.\n" +
            "Support both English and Indonesian naturally whenever the user writes in either language.\n" +
            "Do not reveal private chain-of-thought or hidden deliberation. Give a brief explanation, steps, or checks when they help the user.\n"

    fun resolveBaseUrl(endpointUrl: String): String {
        val trimmed = endpointUrl.trim().ifEmpty { DEFAULT_ENDPOINT_URL }.trimEnd('/')
        return when {
            trimmed.endsWith("/api/generate") -> trimmed.removeSuffix("/api/generate")
            trimmed.endsWith("/api/chat") -> trimmed.removeSuffix("/api/chat")
            else -> trimmed
        }
    }

    fun resolveChatEndpoint(endpointUrl: String): String =
        "${resolveBaseUrl(endpointUrl)}/api/chat"

    fun resolveGenerateEndpoint(endpointUrl: String): String =
        "${resolveBaseUrl(endpointUrl)}/api/generate"

    fun resolveTagsEndpoint(endpointUrl: String): String =
        "${resolveBaseUrl(endpointUrl)}/api/tags"

    fun resolveVersionEndpoint(endpointUrl: String): String =
        "${resolveBaseUrl(endpointUrl)}/api/version"

    fun resolvePullEndpoint(endpointUrl: String): String =
        "${resolveBaseUrl(endpointUrl)}/api/pull"

    fun resolveDeleteEndpoint(endpointUrl: String): String =
        "${resolveBaseUrl(endpointUrl)}/api/delete"

    fun resolvePsEndpoint(endpointUrl: String): String =
        "${resolveBaseUrl(endpointUrl)}/api/ps"

    fun parsePullProgressJson(rawLine: String): OllamaPullProgress? {
        if (rawLine.isBlank()) return null
        return try {
            val obj = JSONObject(rawLine)
            val err = obj.optString("error", "").trim().takeIf { it.isNotEmpty() }
            if (err != null) {
                OllamaPullProgress(status = "Error", error = err)
            } else {
                OllamaPullProgress(
                    status = obj.optString("status", "Working…").trim().ifEmpty { "Working…" },
                    completedBytes = obj.optLong("completed", 0L).coerceAtLeast(0L),
                    totalBytes = obj.optLong("total", 0L).coerceAtLeast(0L)
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    fun checkServerHealth(endpointUrl: String = DEFAULT_ENDPOINT_URL): Result<OllamaServerHealth> {
        val baseUrl = resolveBaseUrl(endpointUrl)
        val versionUrl = resolveVersionEndpoint(baseUrl)
        var version = "unknown"
        var versionConn: HttpURLConnection? = null
        try {
            val url = URI.create(versionUrl).toURL()
            versionConn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = 8_000
            }
            val code = versionConn.responseCode
            if (code in 200..299) {
                val body = versionConn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
                version = JSONObject(body).optString("version", "unknown").trim().ifEmpty { "unknown" }
            }
        } catch (e: Exception) {
            val message = when (e) {
                is ConnectException, is UnknownHostException ->
                    "Ollama is not reachable at $baseUrl. Start Ollama on this device (or use your PC's LAN IP)."
                is SocketTimeoutException ->
                    "Timed out connecting to Ollama at $baseUrl."
                else -> e.localizedMessage ?: "Failed to connect to Ollama at $baseUrl."
            }
            return Result.failure(IllegalStateException(message, e))
        } finally {
            versionConn?.disconnect()
        }

        val modelsResult = fetchInstalledModels(baseUrl)
        if (modelsResult.isFailure) {
            return Result.failure(
                modelsResult.exceptionOrNull()
                    ?: IllegalStateException("Ollama responded on $baseUrl, but /api/tags failed.")
            )
        }
        return Result.success(
            OllamaServerHealth(
                baseUrl = baseUrl,
                version = version,
                installedModels = modelsResult.getOrNull().orEmpty()
            )
        )
    }

    fun pullModelStream(
        model: String,
        endpointUrl: String = DEFAULT_ENDPOINT_URL
    ): Flow<OllamaPullEvent> = flow {
        val resolvedModel = model.trim()
        if (resolvedModel.isEmpty()) {
            emit(OllamaPullEvent.Error("Enter an Ollama model name (for example: gemma3:1b)."))
            return@flow
        }
        val pullUrl = resolvePullEndpoint(endpointUrl)
        var conn: HttpURLConnection? = null
        try {
            val url = URI.create(pullUrl).toURL()
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                doOutput = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = 300_000
            }
            val payload = JSONObject().apply {
                put("name", resolvedModel)
                put("stream", true)
            }.toString()

            emit(OllamaPullEvent.Progress(resolvedModel, "Contacting Ollama server…", 0L, 0L))

            conn.outputStream.use { os ->
                os.write(payload.toByteArray(StandardCharsets.UTF_8))
                os.flush()
            }

            val code = conn.responseCode
            if (code !in 200..299) {
                val errBody = conn.errorStream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
                val parsedErr = parseOllamaError(errBody)
                emit(
                    OllamaPullEvent.Error(
                        parsedErr.ifBlank { "Ollama HTTP $code while pulling '$resolvedModel'." }
                    )
                )
                return@flow
            }

            var sawSuccess = false
            BufferedReader(InputStreamReader(conn.inputStream, StandardCharsets.UTF_8)).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    val parsed = parsePullProgressJson(line) ?: continue
                    if (parsed.error != null) {
                        emit(OllamaPullEvent.Error(parsed.error))
                        return@flow
                    }
                    if (parsed.status.equals("success", ignoreCase = true)) {
                        sawSuccess = true
                    }
                    emit(
                        OllamaPullEvent.Progress(
                            modelName = resolvedModel,
                            status = parsed.status,
                            completedBytes = parsed.completedBytes,
                            totalBytes = parsed.totalBytes
                        )
                    )
                }
            }

            if (sawSuccess) {
                emit(OllamaPullEvent.Completed(resolvedModel))
            } else {
                emit(
                    OllamaPullEvent.Error(
                        "Download stream for '$resolvedModel' ended before completion. Please retry."
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Ollama pull failed ($pullUrl, model=$resolvedModel): ${e.message}")
            val message = when (e) {
                is ConnectException, is UnknownHostException ->
                    "Could not reach Ollama at $pullUrl. Make sure Ollama is running and accessible from this device."
                is SocketTimeoutException ->
                    "Timed out downloading '$resolvedModel' from $pullUrl."
                else -> e.localizedMessage ?: "Failed to pull '$resolvedModel'."
            }
            emit(OllamaPullEvent.Error(message))
        } finally {
            conn?.disconnect()
        }
    }.flowOn(Dispatchers.IO)

    fun deleteModel(
        model: String,
        endpointUrl: String = DEFAULT_ENDPOINT_URL
    ): Result<Unit> {
        val resolvedModel = model.trim()
        if (resolvedModel.isEmpty()) {
            return Result.failure(IllegalArgumentException("Model name is required."))
        }
        val deleteUrl = resolveDeleteEndpoint(endpointUrl)
        var conn: HttpURLConnection? = null
        return try {
            val url = URI.create(deleteUrl).toURL()
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "DELETE"
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                doOutput = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = 15_000
            }
            val payload = JSONObject().apply { put("name", resolvedModel) }.toString()
            conn.outputStream.use { os ->
                os.write(payload.toByteArray(StandardCharsets.UTF_8))
                os.flush()
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                val errBody = conn.errorStream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
                val parsedErr = parseOllamaError(errBody)
                Result.failure(
                    IllegalStateException(
                        parsedErr.ifBlank { "Ollama HTTP $code while removing '$resolvedModel'." }
                    )
                )
            } else {
                Result.success(Unit)
            }
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.localizedMessage ?: "Failed to delete '$resolvedModel'.", e))
        } finally {
            conn?.disconnect()
        }
    }

    fun parseInstalledModelsJson(rawJson: String): List<String> =
        parseInstalledModelDetailsJson(rawJson).map { it.name }

    fun parseInstalledModelDetailsJson(rawJson: String): List<OllamaInstalledModel> {
        if (rawJson.isBlank()) return emptyList()
        return try {
            val root = JSONObject(rawJson)
            val modelsArray = root.optJSONArray("models") ?: return emptyList()
            val seen = mutableSetOf<String>()
            buildList {
                for (i in 0 until modelsArray.length()) {
                    val obj = modelsArray.optJSONObject(i) ?: continue
                    val name = obj.optString("name").trim()
                    if (name.isEmpty() || !seen.add(name)) continue
                    add(
                        OllamaInstalledModel(
                            name = name,
                            digest = obj.optString("digest", "").trim().takeIf { it.isNotEmpty() },
                            sizeBytes = obj.optLong("size", 0L).coerceAtLeast(0L),
                            modifiedAt = obj.optString("modified_at", "").trim().takeIf { it.isNotEmpty() }
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun parseRunningModelsJson(rawJson: String): List<String> {
        if (rawJson.isBlank()) return emptyList()
        return try {
            val root = JSONObject(rawJson)
            val modelsArray = root.optJSONArray("models") ?: return emptyList()
            buildList {
                for (i in 0 until modelsArray.length()) {
                    val name = modelsArray.optJSONObject(i)?.optString("name").orEmpty().trim()
                    if (name.isNotEmpty() && name !in this) {
                        add(name)
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun fetchInstalledModels(endpointUrl: String = DEFAULT_ENDPOINT_URL): Result<List<String>> =
        fetchInstalledModelDetails(endpointUrl).map { list -> list.map { it.name } }

    fun fetchInstalledModelDetails(endpointUrl: String = DEFAULT_ENDPOINT_URL): Result<List<OllamaInstalledModel>> {
        var conn: HttpURLConnection? = null
        val tagsUrl = resolveTagsEndpoint(endpointUrl)
        return try {
            val url = URI.create(tagsUrl).toURL()
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = 8_000
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                return Result.failure(IllegalStateException("Ollama HTTP $code at $tagsUrl"))
            }
            val body = conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            Result.success(parseInstalledModelDetailsJson(body))
        } catch (e: Exception) {
            val message = when (e) {
                is ConnectException, is UnknownHostException ->
                    "Could not reach Ollama at $tagsUrl."
                is SocketTimeoutException ->
                    "Timed out reaching Ollama at $tagsUrl."
                else -> e.localizedMessage ?: "Failed to query Ollama models."
            }
            Result.failure(IllegalStateException(message, e))
        } finally {
            conn?.disconnect()
        }
    }

    fun fetchRunningModels(endpointUrl: String = DEFAULT_ENDPOINT_URL): Result<List<String>> {
        var conn: HttpURLConnection? = null
        val psUrl = resolvePsEndpoint(endpointUrl)
        return try {
            val url = URI.create(psUrl).toURL()
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = 8_000
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                return Result.failure(IllegalStateException("Ollama HTTP $code at $psUrl"))
            }
            val body = conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            Result.success(parseRunningModelsJson(body))
        } catch (e: Exception) {
            val message = when (e) {
                is ConnectException, is UnknownHostException ->
                    "Could not reach Ollama at $psUrl."
                is SocketTimeoutException ->
                    "Timed out reaching Ollama at $psUrl."
                else -> e.localizedMessage ?: "Failed to query running Ollama models."
            }
            Result.failure(IllegalStateException(message, e))
        } finally {
            conn?.disconnect()
        }
    }

    fun buildChatRequestPayload(
        userPrompt: String,
        history: List<OllamaChatTurn>,
        learnedMemories: List<Pair<String, String>>,
        localHint: String?,
        model: String,
        temperature: Double,
        topP: Double,
        stream: Boolean,
        crossSessionMemories: List<String> = emptyList(),
        systemInstructionOverride: String? = null
    ): JSONObject {
        val resolvedModel = model.trim().ifEmpty { DEFAULT_MODEL }
        val baseInstruction = systemInstructionOverride?.trim()?.takeIf { it.isNotEmpty() }
            ?: CONVERSATIONAL_REASONING_INSTRUCTION
        val systemText = buildString {
            append(baseInstruction)
            if (!baseInstruction.endsWith('\n')) append('\n')
            if (MathEngine.isMathematicsRequest(userPrompt)) {
                append("For mathematics, show the relevant formula, necessary calculation steps, units when applicable, and verify the result. Do not use web search or cite web sources.\n")
            }
            if (crossSessionMemories.isNotEmpty()) {
                append("\nRelevant memory from the user's other saved conversations:\n")
                for (memory in crossSessionMemories.take(8)) {
                    append("- ").append(memory).append('\n')
                }
            }
            val relevantLearned = learnedMemories.takeLast(5)
            if (relevantLearned.isNotEmpty()) {
                append("\nUser-taught facts:\n")
                for ((q, a) in relevantLearned) {
                    append("- Q: ").append(q).append(" -> A: ").append(a).append('\n')
                }
            }
        }

        val effectiveUserPrompt = if (!localHint.isNullOrBlank()) {
            "Local verification context: $localHint\n\n$userPrompt"
        } else {
            userPrompt
        }

        val messagesArray = JSONArray().apply {
            put(
                JSONObject().apply {
                    put("role", "system")
                    put("content", systemText)
                }
            )
            for (turn in history.takeLast(16)) {
                val role = if (turn.role == "user") "user" else "assistant"
                put(
                    JSONObject().apply {
                        put("role", role)
                        put("content", turn.text)
                    }
                )
            }
            put(
                JSONObject().apply {
                    put("role", "user")
                    put("content", effectiveUserPrompt)
                }
            )
        }

        val options = JSONObject().apply {
            put("temperature", temperature)
            put("top_p", topP)
        }

        return JSONObject().apply {
            put("model", resolvedModel)
            put("messages", messagesArray)
            put("stream", stream)
            put("options", options)
        }
    }

    fun streamChat(
        userPrompt: String,
        history: List<OllamaChatTurn> = emptyList(),
        learnedMemories: List<Pair<String, String>> = emptyList(),
        localHint: String? = null,
        model: String = DEFAULT_MODEL,
        temperature: Double = 0.7,
        topP: Double = 0.9,
        endpointUrl: String = DEFAULT_ENDPOINT_URL,
        crossSessionMemories: List<String> = emptyList(),
        systemInstructionOverride: String? = null
    ): Flow<OllamaStreamEvent> = flow {
        val resolvedModel = model.trim().ifEmpty { DEFAULT_MODEL }
        val chatUrl = resolveChatEndpoint(endpointUrl)
        emit(OllamaStreamEvent.Started(resolvedModel))

        var conn: HttpURLConnection? = null
        val accumulated = StringBuilder()

        try {
            val url = URI.create(chatUrl).toURL()
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                doOutput = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
            }

            val payload = buildChatRequestPayload(
                userPrompt = userPrompt,
                history = history,
                learnedMemories = learnedMemories,
                localHint = localHint,
                model = resolvedModel,
                temperature = temperature,
                topP = topP,
                stream = true,
                crossSessionMemories = crossSessionMemories,
                systemInstructionOverride = systemInstructionOverride
            ).toString()

            conn.outputStream.use { os ->
                os.write(payload.toByteArray(StandardCharsets.UTF_8))
                os.flush()
            }

            val code = conn.responseCode
            if (code !in 200..299) {
                val errBody = conn.errorStream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
                val parsedErr = parseOllamaError(errBody)
                val message = if (code == 404 || parsedErr.contains("not found", ignoreCase = true)) {
                    "Ollama model '$resolvedModel' is not installed. Run: ollama pull $resolvedModel"
                } else {
                    parsedErr.ifBlank { "Ollama HTTP $code at $chatUrl" }
                }
                emit(OllamaStreamEvent.Error(message))
                return@flow
            }

            BufferedReader(InputStreamReader(conn.inputStream, StandardCharsets.UTF_8)).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    val trimmedLine = line.trim()
                    if (trimmedLine.isEmpty()) continue

                    val chunkJson = JSONObject(trimmedLine)
                    val apiError = chunkJson.optString("error", "").trim()
                    if (apiError.isNotEmpty()) {
                        emit(OllamaStreamEvent.Error(apiError))
                        return@flow
                    }

                    val delta = chunkJson.optJSONObject("message")?.optString("content")
                        ?: chunkJson.optString("response", "")
                    if (delta.isNotEmpty()) {
                        accumulated.append(delta)
                        emit(
                            OllamaStreamEvent.Chunk(
                                accumulatedText = accumulated.toString(),
                                modelName = resolvedModel
                            )
                        )
                    }

                    if (chunkJson.optBoolean("done", false)) {
                        break
                    }
                }
            }

            val finalText = accumulated.toString().trim()
            if (finalText.isNotEmpty()) {
                emit(OllamaStreamEvent.Completed(finalText, resolvedModel))
            } else {
                emit(OllamaStreamEvent.Error("Ollama ($resolvedModel) returned an empty response."))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Ollama streaming request failed ($chatUrl, model=$resolvedModel): ${e.message}")
            val message = when (e) {
                is ConnectException, is UnknownHostException ->
                    "Could not reach Ollama at $chatUrl. Ensure Ollama is running with '$resolvedModel'."
                is SocketTimeoutException ->
                    "Ollama ($resolvedModel) timed out at $chatUrl."
                else -> e.localizedMessage ?: "Ollama request failed."
            }
            emit(OllamaStreamEvent.Error(message))
        } finally {
            conn?.disconnect()
        }
    }.flowOn(Dispatchers.IO)

    fun askLocalLLM(
        prompt: String,
        history: List<String>,
        model: String = DEFAULT_MODEL,
        temperature: Double = 0.7,
        topP: Double = 0.9,
        stream: Boolean = false,
        endpointUrl: String = DEFAULT_ENDPOINT_URL,
        crossSessionMemories: List<String> = emptyList()
    ): String? {
        var conn: HttpURLConnection? = null
        return try {
            val resolvedModel = model.trim().ifEmpty { DEFAULT_MODEL }
            val generateUrl = resolveGenerateEndpoint(endpointUrl)
            val url = URI.create(generateUrl).toURL()
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                doOutput = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
            }

            val instruction = CONVERSATIONAL_REASONING_INSTRUCTION +
                if (MathEngine.isMathematicsRequest(prompt)) {
                    "For mathematics, show the relevant formula, necessary calculation steps, units when applicable, and verify the result. Do not use web search or cite web sources.\n"
                } else {
                    ""
                }

            val fullPrompt = buildString {
                append(instruction)
                if (crossSessionMemories.isNotEmpty()) {
                    append("\nRelevant memory from the user's other saved conversations:\n")
                    for (memory in crossSessionMemories.take(8)) {
                        append("- ").append(memory).append('\n')
                    }
                    append('\n')
                }
                for (entry in history) {
                    append(entry).append('\n')
                }
                append("User's current request: ").append(prompt).append('\n')
                append("HeroBot:")
            }

            val options = JSONObject().apply {
                put("temperature", temperature)
                put("top_p", topP)
            }

            val jsonBody = JSONObject().apply {
                put("model", resolvedModel)
                put("prompt", fullPrompt)
                put("stream", false)
                put("options", options)
            }

            conn.outputStream.use { os ->
                os.write(jsonBody.toString().toByteArray(StandardCharsets.UTF_8))
                os.flush()
            }

            if (conn.responseCode == 200) {
                val response = conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
                val jsonResponse = JSONObject(response)
                jsonResponse.optString("response", "").trim().ifEmpty { null }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun parseOllamaError(rawBody: String): String {
        if (rawBody.isBlank()) return ""
        return try {
            JSONObject(rawBody).optString("error", "").trim()
        } catch (_: Exception) {
            rawBody.take(200).trim()
        }
    }
}
