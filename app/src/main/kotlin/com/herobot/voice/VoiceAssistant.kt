package com.herobot.voice

import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

class VoiceAssistant(context: Context) : TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var ttsReady = false

    @Volatile
    private var activeUtteranceId: String? = null

    private val _speakingMessageId = MutableStateFlow<Long?>(null)
    val speakingMessageId: StateFlow<Long?> = _speakingMessageId.asStateFlow()

    init {
        try {
            tts = TextToSpeech(context.applicationContext, this)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize TTS: ${e.message}")
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS && tts != null) {
            try {
                tts?.language = Locale.US
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit

                    override fun onDone(utteranceId: String?) {
                        if (utteranceId == activeUtteranceId) {
                            activeUtteranceId = null
                            _speakingMessageId.value = null
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    @Suppress("OVERRIDE_DEPRECATION")
                    override fun onError(utteranceId: String?) {
                        if (utteranceId == activeUtteranceId) {
                            activeUtteranceId = null
                            _speakingMessageId.value = null
                        }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        if (utteranceId == activeUtteranceId) {
                            activeUtteranceId = null
                            _speakingMessageId.value = null
                        }
                    }

                    override fun onStop(utteranceId: String?, interrupted: Boolean) {
                        if (utteranceId == activeUtteranceId) {
                            activeUtteranceId = null
                            _speakingMessageId.value = null
                        }
                    }
                })
                ttsReady = true
            } catch (e: Exception) {
                Log.e(TAG, "Failed to set language on TTS: ${e.message}")
            }
        } else {
            Log.e(TAG, "TTS Initialization failed")
        }
    }

    fun speak(text: String, messageId: Long? = null): Boolean {
        val spokenText = sanitizeForSpeech(text)
        if (!ttsReady || tts == null || spokenText.isBlank()) {
            return false
        }
        val utteranceId = "herobot_${messageId ?: "auto"}_${System.currentTimeMillis()}"
        return try {
            activeUtteranceId = utteranceId
            _speakingMessageId.value = messageId
            val result = tts?.speak(
                spokenText,
                TextToSpeech.QUEUE_FLUSH,
                null,
                utteranceId
            )
            if (result == TextToSpeech.ERROR) {
                activeUtteranceId = null
                _speakingMessageId.value = null
                false
            } else {
                true
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to speak: ${e.message}")
            activeUtteranceId = null
            _speakingMessageId.value = null
            false
        }
    }

    fun toggleMessageAudio(messageId: Long, text: String): Boolean {
        return if (_speakingMessageId.value == messageId) {
            stop()
            true
        } else {
            speak(text = text, messageId = messageId)
        }
    }

    fun stop() {
        activeUtteranceId = null
        _speakingMessageId.value = null
        try {
            tts?.stop()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to stop TTS: ${e.message}")
        }
    }

    fun shutdown() {
        activeUtteranceId = null
        _speakingMessageId.value = null
        try {
            tts?.stop()
            tts?.shutdown()
            tts = null
            ttsReady = false
        } catch (e: Exception) {
            Log.e(TAG, "Failed to shutdown TTS: ${e.message}")
        }
    }

    companion object {
        private const val TAG = "VoiceAssistant"

        private val MARKDOWN_LINK_REGEX = Regex("\\[([^\\]]+)]\\([^)]+\\)")
        private val CODE_FENCE_REGEX = Regex("```[a-zA-Z0-9_-]*")
        private val BLOCKQUOTE_PREFIX_REGEX = Regex("(?m)^\\s*>+\\s*")
        private val SILENT_SYMBOLS_REGEX = Regex("[*#\$`~|•]+")
        private val DASH_AND_UNDERSCORE_REGEX = Regex("[-_]+")
        private val MULTI_SPACE_REGEX = Regex("[ \\t]{2,}")
        private val MULTI_NEWLINE_REGEX = Regex("\\n{2,}")

        /**
         * Strips Markdown and formatting symbols (*, #, $, -, `, ~, |, •, >)
         * so TextToSpeech reads natural words instead of symbol names.
         */
        fun sanitizeForSpeech(text: String): String {
            if (text.isBlank()) return ""
            var cleaned = MARKDOWN_LINK_REGEX.replace(text, "$1")
            cleaned = CODE_FENCE_REGEX.replace(cleaned, " ")
            cleaned = BLOCKQUOTE_PREFIX_REGEX.replace(cleaned, "")
            cleaned = SILENT_SYMBOLS_REGEX.replace(cleaned, "")
            cleaned = DASH_AND_UNDERSCORE_REGEX.replace(cleaned, " ")
            cleaned = cleaned.lines()
                .map { MULTI_SPACE_REGEX.replace(it, " ").trim() }
                .filter { it.isNotEmpty() }
                .joinToString("\n")
            return MULTI_NEWLINE_REGEX.replace(cleaned, "\n").trim()
        }

        fun createSpeechInputIntent(): Intent {
            return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Say something...")
            }
        }
    }
}
