package com.herobot.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class ModelProvider(val label: String) {
    GEMINI("Gemini Cloud"),
    ON_DEVICE("On-Device"),
    OLLAMA("Ollama")
}

enum class ManagedModelStatus(val label: String) {
    AVAILABLE("Available"),
    READY("Ready"),
    OFFLINE("Offline"),
    ERROR("Error"),
    DOWNLOADING("Downloading"),
    NOT_DOWNLOADED("Not Downloaded")
}

@Entity(
    tableName = "managed_models",
    indices = [
        Index(value = ["provider"]),
        Index(value = ["priority"])
    ]
)
data class ManagedModelEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val modelIdentifier: String,
    val provider: String,
    val roleTag: String,
    val systemPrompt: String,
    val enabled: Boolean = true,
    val inRoundtable: Boolean = false,
    val priority: Int = 100,
    val temperature: Double = 0.7,
    val topP: Double = 0.9,
    val endpointUrl: String? = null,
    val status: String = ManagedModelStatus.AVAILABLE.name,
    val lastError: String? = null,
    val lastLatencyMs: Long? = null,
    val requestCount: Int = 0,
    val successCount: Int = 0,
    val lastUsedAtMillis: Long? = null,
    val isBuiltIn: Boolean = false
) {
    fun providerEnum(): ModelProvider =
        ModelProvider.entries.firstOrNull { it.name == provider } ?: ModelProvider.GEMINI

    fun statusEnum(): ManagedModelStatus =
        ManagedModelStatus.entries.firstOrNull { it.name == status } ?: ManagedModelStatus.AVAILABLE

    fun successRatePercent(): Int? {
        if (requestCount <= 0) return null
        return ((successCount.toDouble() / requestCount.toDouble()) * 100.0).toInt().coerceIn(0, 100)
    }
}
