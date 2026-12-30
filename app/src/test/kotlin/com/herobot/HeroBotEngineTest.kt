package com.herobot

import com.herobot.ai.AssistantRole
import com.herobot.ai.ConversationStyle
import com.herobot.ai.GeminiChatService
import com.herobot.ai.GeminiModelRouter
import com.herobot.ai.LocalModelManager
import com.herobot.ai.LocalModelUpdateState
import com.herobot.ai.MultiModelConversationOrchestrator
import com.herobot.ai.ReasoningSelection
import com.herobot.ai.RoundtableTranscriptEntry
import com.herobot.data.local.ConversationHistoryRepository
import com.herobot.data.local.ConversationMessageEntity
import com.herobot.data.local.CrossSessionMessageRow
import com.herobot.data.local.ManagedModelEntity
import com.herobot.data.local.ManagedModelStatus
import com.herobot.data.local.ModelProvider
import com.herobot.engine.ChatbotEngine
import com.herobot.engine.MathEngine
import com.herobot.engine.NLPHelper
import com.herobot.engine.OllamaChatTurn
import com.herobot.engine.OllamaClient
import com.herobot.engine.TermuxInstallInfo
import com.herobot.engine.TermuxIntegration
import com.herobot.engine.TermuxUpdateStatus
import com.herobot.engine.WebSearchService
import com.herobot.model.BotResponse
import com.herobot.model.ChatMessage
import com.herobot.voice.VoiceAssistant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HeroBotEngineTest {

    @Test
    fun explicitSearchRequestsShouldUseWebSearch() {
        assertTrue(WebSearchService.shouldAttemptWebSearch("can you search the web for python", true))
        assertTrue(WebSearchService.shouldAttemptWebSearch("look up the latest news", true))
        assertTrue(WebSearchService.shouldAttemptWebSearch("find me current weather", true))
    }

    @Test
    fun webSearchCanBeDisabled() {
        assertFalse(WebSearchService.shouldAttemptWebSearch("hello there", false))
        assertFalse(WebSearchService.shouldAttemptWebSearch("what is a chatbot", false))
    }

    @Test
    fun mathematicsRequestsShouldBeHandledLocallyBeforeWebSearch() {
        assertTrue(MathEngine.isMathematicsRequest("solve 2x + 5 = 15"))
        assertTrue(MathEngine.isMathematicsRequest("calculate 15 percent of 240"))
        assertTrue(ChatbotEngine.shouldPreferLocalPromptBeforeWeb("solve 2x + 5 = 15"))
        assertTrue(ChatbotEngine.shouldPreferLocalPromptBeforeWeb("explain the derivative of x squared"))
        assertTrue(MathEngine.evaluateArithmeticExpression("1+1")!!.contains("= 2"))
        assertTrue(MathEngine.evaluateArithmeticExpression("3*9")!!.contains("= 27"))
        assertTrue(MathEngine.evaluateArithmeticExpression("3×9")!!.contains("= 27"))
        assertTrue(MathEngine.evaluateArithmeticExpression("2*-3")!!.contains("= -6"))
        assertTrue(MathEngine.evaluateArithmeticExpression("-3*2")!!.contains("= -6"))
        assertTrue(MathEngine.isMathematicsRequest("3×9"))
        assertTrue(MathEngine.isMathematicsRequest("2 log 8"))
        assertTrue(MathEngine.evaluateArithmeticExpression("2 log 8")!!.contains("= 3"))
        assertTrue(MathEngine.evaluateTrigonometricExpression("sin 30")!!.contains("0.5"))
        assertTrue(MathEngine.evaluateTrigonometricExpression("cos 60")!!.contains("0.5"))
        assertTrue(MathEngine.evaluateTrigonometricExpression("tan 45")!!.contains("1"))
        assertTrue(MathEngine.explainMathConcept("infinity")!!.contains("without bound"))
    }

    @Test
    fun linearEquationsWithVariablesShouldBeSolvedLocally() {
        assertEquals("x = 5", MathEngine.solveLinearEquation("solve 2x + 5 = 15"))
        assertEquals("x = 5", MathEngine.solveLinearEquation("find x: 3 * (x - 2) = 9"))
        assertEquals("x = 5", MathEngine.solveLinearEquation("find x: 3 × (x - 2) = 9"))
        assertEquals("y = 2", MathEngine.solveLinearEquation("4 = 2y"))
        assertEquals("x = 8", MathEngine.solveLinearEquation("x / 2 + 3 = 7"))
    }

    @Test
    fun linearEquationSolverShouldReportDegenerateEquationsAndRejectUnsupportedOnes() {
        assertTrue(MathEngine.solveLinearEquation("2x + 1 = 2x + 1")!!.contains("Every value"))
        assertTrue(MathEngine.solveLinearEquation("2x + 1 = 2x + 3")!!.contains("no solution"))
        assertNull(MathEngine.solveLinearEquation("x^2 = 4"))
        assertNull(MathEngine.solveLinearEquation("x + y = 4"))
        assertNull(MathEngine.solveLinearEquation("not an equation"))
    }

    @Test
    fun variableConceptShouldBeExplained() {
        assertTrue(MathEngine.explainMathConcept("what is a variable")!!.contains("symbol"))
    }

    @Test
    fun extractsSnippetFromGoogleSearchHtml() {
        val html = "<html><body><div class=\"BNeawe vvjwJb AP7Wnd\">Paris is the capital of France</div></body></html>"
        assertEquals("Paris is the capital of France", WebSearchService.extractSearchResultSnippet(html))
    }

    @Test
    fun returnsGoogleSearchUrlWhenSnippetMissing() {
        val url = WebSearchService.fetchGoogleSearchUrl("paris capital of france")
        assertEquals("https://www.google.com/search?hl=en&q=paris+capital+of+france", url)
    }

    @Test
    fun tokenizeShouldSupportEnglishAndIndonesianWords() {
        val input = "apa itu kecerdasan buatan dan artificial intelligence"
        val tokens = NLPHelper.tokenize(input)
        assertTrue(tokens.contains("apa"))
        assertTrue(tokens.contains("itu"))
        assertTrue(tokens.contains("kecerdasan"))
        assertTrue(tokens.contains("buatan"))
        assertTrue(tokens.contains("artificial"))
        assertTrue(tokens.contains("intelligence"))
    }

    @Test
    fun shouldPreferLocalPromptBeforeWebLookup() {
        assertTrue(ChatbotEngine.shouldPreferLocalPromptBeforeWeb("what is java"))
        assertTrue(ChatbotEngine.shouldPreferLocalPromptBeforeWeb("hello there"))
    }

    @Test
    fun geminiRouterSelectsExpectedModelsAndRoles() {
        val deepRole = GeminiModelRouter.resolveRole(
            "Why does 2x + 5 = 15 solve to 5? Prove it step by step.",
            ReasoningSelection.Auto
        )
        assertEquals(AssistantRole.DEEP_REASONING, deepRole)
        assertEquals("gemini-4-carbon", deepRole.modelName)

        val interactiveRole = GeminiModelRouter.resolveRole(
            "Help me design and architect a multi-screen Kotlin Compose app.",
            ReasoningSelection.Auto
        )
        assertEquals(AssistantRole.INTERACTIVE, interactiveRole)
        assertEquals("gemini-4-neon", interactiveRole.modelName)

        val fastRole = GeminiModelRouter.resolveRole("hello", ReasoningSelection.Auto)
        assertEquals(AssistantRole.FAST, fastRole)
        assertEquals("gemini-3.1-flash-lite", fastRole.modelName)

        val generalRole = GeminiModelRouter.resolveRole(
            "Tell me an interesting story about space exploration today.",
            ReasoningSelection.Auto
        )
        assertEquals(AssistantRole.GENERAL, generalRole)
        assertEquals("gemini-4-hydrogen", generalRole.modelName)

        val fixedRole = GeminiModelRouter.resolveRole(
            "hello",
            ReasoningSelection.Fixed(AssistantRole.DEEP_REASONING)
        )
        assertEquals(AssistantRole.DEEP_REASONING, fixedRole)

        val fallbackCandidates = GeminiModelRouter.resolveCandidateModels(
            role = AssistantRole.DEEP_REASONING,
            selection = ReasoningSelection.Auto,
            exhaustedModels = setOf("gemini-4-carbon")
        )
        assertFalse(fallbackCandidates.contains("gemini-4-carbon"))
        assertEquals("gemini-4-hydrogen", fallbackCandidates.first())
        assertTrue(fallbackCandidates.contains("gemini-3.8-flash"))
        assertTrue(fallbackCandidates.contains("gemini-3.5-flash-lite"))
    }

    @Test
    fun voiceAssistantSanitizesSymbolsBeforeSpeaking() {
        val raw = "### Step-by-Step\n* **Solve** \$2x + 5 = 15\$\n- Answer: `x = 5`\n---"
        val spoken = VoiceAssistant.sanitizeForSpeech(raw)

        assertFalse(spoken.contains("*"))
        assertFalse(spoken.contains("#"))
        assertFalse(spoken.contains("$"))
        assertFalse(spoken.contains("-"))
        assertFalse(spoken.contains("`"))
        assertEquals("Step by Step\nSolve 2x + 5 = 15\nAnswer: x = 5", spoken)
    }

    @Test
    fun ollamaClientDefaultsToGemma3AndResolvesEndpoints() {
        assertEquals("gemma3:1b", OllamaClient.DEFAULT_MODEL)
        assertEquals(
            "http://localhost:11434/api/chat",
            OllamaClient.resolveChatEndpoint("http://localhost:11434")
        )
        assertEquals(
            "http://localhost:11434/api/chat",
            OllamaClient.resolveChatEndpoint("http://localhost:11434/api/generate/")
        )
        assertEquals(
            "http://192.168.1.25:11434/api/generate",
            OllamaClient.resolveGenerateEndpoint("http://192.168.1.25:11434/api/chat")
        )
    }

    @Test
    fun ollamaChatPayloadIncludesGemmaModelHistoryAndOptions() {
        val payload = OllamaClient.buildChatRequestPayload(
            userPrompt = "What is Kotlin?",
            history = listOf(OllamaChatTurn("user", "Hi"), OllamaChatTurn("assistant", "Hello!")),
            learnedMemories = listOf("creator" to "HeroBot Team"),
            localHint = null,
            model = "",
            temperature = 0.6,
            topP = 0.85,
            stream = true
        )

        assertEquals("gemma3:1b", payload.getString("model"))
        assertTrue(payload.getBoolean("stream"))
        val options = payload.getJSONObject("options")
        assertEquals(0.6, options.getDouble("temperature"), 0.0001)
        assertEquals(0.85, options.getDouble("top_p"), 0.0001)

        val messages = payload.getJSONArray("messages")
        assertEquals(4, messages.length())
        assertEquals("system", messages.getJSONObject(0).getString("role"))
        assertTrue(messages.getJSONObject(0).getString("content").contains("HeroBot Team"))
        assertEquals("user", messages.getJSONObject(1).getString("role"))
        assertEquals("assistant", messages.getJSONObject(2).getString("role"))
        assertEquals("What is Kotlin?", messages.getJSONObject(3).getString("content"))
    }

    @Test
    fun roomMessageEntityMapsToChatMessageAccurately() {
        val entity = ConversationMessageEntity(
            id = "b_1732680000000_12",
            sessionId = "primary_uid123",
            userId = "uid123",
            text = "Here is the local Gemma 3 1B reply.",
            senderType = ChatMessage.Type.BOT.name,
            source = BotResponse.Source.LLM.name,
            modelId = "gemma3-1b-it",
            roleTitle = "On-Device Gemma",
            clientTimestampMillis = 1732680000000L
        )

        val mapped = entity.toChatMessage()
        assertEquals(ChatMessage.Type.BOT, mapped.type)
        assertEquals(BotResponse.Source.LLM, mapped.source)
        assertEquals("gemma3-1b-it", mapped.modelId)
        assertEquals("On-Device Gemma", mapped.roleTitle)
        assertEquals("Here is the local Gemma 3 1B reply.", mapped.text)
        assertEquals(1732680000000L, mapped.timestampMillis)
        assertFalse(mapped.isStreaming)
    }

    @Test
    fun selectCrossSessionMemoriesSurfacesRelevantAndPersonalHistory() {
        val rows = listOf(
            CrossSessionMessageRow(
                sessionId = "s2",
                sessionTitle = "Weather Chat",
                text = "Today is sunny in Jakarta.",
                senderType = ChatMessage.Type.USER.name,
                source = null,
                clientTimestampMillis = 4000L
            ),
            CrossSessionMessageRow(
                sessionId = "s1",
                sessionTitle = "Intro Chat",
                text = "System: HeroBot has learned a new response.",
                senderType = ChatMessage.Type.BOT.name,
                source = BotResponse.Source.SYSTEM.name,
                clientTimestampMillis = 3000L
            ),
            CrossSessionMessageRow(
                sessionId = "s1",
                sessionTitle = "Intro Chat",
                text = "My name is Budi and I use a Samsung M15.",
                senderType = ChatMessage.Type.USER.name,
                source = null,
                clientTimestampMillis = 2000L
            ),
            CrossSessionMessageRow(
                sessionId = "s1",
                sessionTitle = "Intro Chat",
                text = "Nice to meet you, Budi!",
                senderType = ChatMessage.Type.BOT.name,
                source = BotResponse.Source.GEMINI.name,
                clientTimestampMillis = 2500L
            )
        )

        val memories = ConversationHistoryRepository.selectCrossSessionMemories(
            rows = rows,
            currentPrompt = "What phone do I use and what is my name?",
            maxItems = 3
        )

        assertTrue(memories.any { it.contains("Budi") && it.contains("Samsung M15") })
        assertFalse(memories.any { it.contains("learned a new response") })
    }

    @Test
    fun geminiNormalizeHistoryEnforcesAlternatingUserModelTurns() {
        val raw = listOf(
            ChatMessage(text = "System: boot", type = ChatMessage.Type.BOT, source = BotResponse.Source.SYSTEM),
            ChatMessage(text = "Orphan bot greeting", type = ChatMessage.Type.BOT, source = BotResponse.Source.GEMINI),
            ChatMessage(text = "First question", type = ChatMessage.Type.USER),
            ChatMessage(text = "Follow-up before reply", type = ChatMessage.Type.USER),
            ChatMessage(text = "Combined reply", type = ChatMessage.Type.BOT, source = BotResponse.Source.GEMINI)
        )

        val normalized = GeminiChatService.normalizeMessagesForGemini(raw)
        assertEquals(2, normalized.size)
        assertEquals("user", normalized[0].role)
        assertTrue(normalized[0].text.contains("First question"))
        assertTrue(normalized[0].text.contains("Follow-up before reply"))
        assertEquals("model", normalized[1].role)
        assertEquals("Combined reply", normalized[1].text)
    }

    @Test
    fun ollamaPayloadIncludesCrossSessionMemoriesInSystemPrompt() {
        val payload = OllamaClient.buildChatRequestPayload(
            userPrompt = "What is my name?",
            history = emptyList(),
            learnedMemories = emptyList(),
            localHint = null,
            model = OllamaClient.DEFAULT_MODEL,
            temperature = 0.7,
            topP = 0.9,
            stream = false,
            crossSessionMemories = listOf("[Intro] User: My name is Budi")
        )

        val systemMsg = payload.getJSONArray("messages").getJSONObject(0).getString("content")
        assertTrue(systemMsg.contains("My name is Budi"))
    }

    @Test
    fun ollamaTagsEndpointAndInstalledModelsParsingWork() {
        assertEquals(
            "http://localhost:11434/api/tags",
            OllamaClient.resolveTagsEndpoint("http://localhost:11434/api/chat")
        )
        val raw = """
            {
              "models": [
                {"name": "gemma3:1b"},
                {"name": "llama3.2:3b"},
                {"name": "gemma3:1b"},
                {"name": "  "}
              ]
            }
        """.trimIndent()
        val parsed = OllamaClient.parseInstalledModelsJson(raw)
        assertEquals(listOf("gemma3:1b", "llama3.2:3b"), parsed)
        assertTrue(OllamaClient.parseInstalledModelsJson("invalid json").isEmpty())
    }

    @Test
    fun managedModelEntityComputesSuccessRateAndEnums() {
        val empty = ManagedModelEntity(
            id = "ollama:gemma3:1b",
            displayName = "Ollama Gemma 3 1B",
            modelIdentifier = "gemma3:1b",
            provider = ModelProvider.OLLAMA.name,
            roleTag = "Local Server",
            systemPrompt = "Helpful",
            status = ManagedModelStatus.READY.name
        )
        assertNull(empty.successRatePercent())
        assertEquals(ModelProvider.OLLAMA, empty.providerEnum())
        assertEquals(ManagedModelStatus.READY, empty.statusEnum())

        val tracked = empty.copy(requestCount = 4, successCount = 3)
        assertEquals(75, tracked.successRatePercent())
    }

    @Test
    fun roundtablePromptIncludesAttributedTranscriptFromEarlierModels() {
        val analyst = ManagedModelEntity(
            id = "gemini:gemini-4-carbon",
            displayName = "Gemini Deep Reasoner",
            modelIdentifier = "gemini-4-carbon",
            provider = ModelProvider.GEMINI.name,
            roleTag = "Analyst",
            systemPrompt = "Analyze carefully."
        )
        val prompt = MultiModelConversationOrchestrator.buildTurnPrompt(
            topic = "Should we pick Kotlin or Rust for a CLI tool?",
            participant = analyst,
            style = ConversationStyle.DEBATE,
            round = 1,
            totalRounds = 2,
            transcript = listOf(
                RoundtableTranscriptEntry(
                    speakerName = "Ollama Gemma 3 1B",
                    modelId = "gemma3:1b",
                    providerLabel = "Ollama",
                    text = "Rust compiles to a tiny static binary with instant startup."
                )
            )
        )
        assertTrue(prompt.contains("Should we pick Kotlin or Rust"))
        assertTrue(prompt.contains("Ollama Gemma 3 1B | gemma3:1b"))
        assertTrue(prompt.contains("tiny static binary"))
        assertTrue(prompt.contains("Debate"))

        val synthesis = MultiModelConversationOrchestrator.buildConsensusPrompt(
            topic = "CLI language",
            style = ConversationStyle.DEBATE,
            transcript = listOf(
                RoundtableTranscriptEntry("A", "m1", "Gemini Cloud", "Point one"),
                RoundtableTranscriptEntry("B", "m2", "Ollama", "Point two")
            )
        )
        assertTrue(synthesis.contains("[A | m1]"))
        assertTrue(synthesis.contains("[B | m2]"))
        assertTrue(synthesis.contains("Recommended conclusion"))
    }

    @Test
    fun ollamaPullDeleteAndVersionHelpersWork() {
        assertEquals(
            "http://10.0.2.2:11434/api/version",
            OllamaClient.resolveVersionEndpoint("http://10.0.2.2:11434/api/chat")
        )
        assertEquals(
            "http://localhost:11434/api/pull",
            OllamaClient.resolvePullEndpoint("http://localhost:11434/")
        )
        assertEquals(
            "http://localhost:11434/api/delete",
            OllamaClient.resolveDeleteEndpoint("http://localhost:11434/api/generate")
        )

        val progress = OllamaClient.parsePullProgressJson(
            """{"status":"pulling layer","completed":250,"total":1000}"""
        )
        assertEquals("pulling layer", progress?.status)
        assertEquals(250L, progress?.completedBytes)
        assertEquals(1000L, progress?.totalBytes)
        assertEquals(0.25f, progress?.progressFraction() ?: 0f, 0.001f)
        assertNull(progress?.error)

        val errorChunk = OllamaClient.parsePullProgressJson("""{"error":"pull model manifest: file does not exist"}""")
        assertEquals("pull model manifest: file does not exist", errorChunk?.error)
        assertNull(OllamaClient.parsePullProgressJson("not-json"))
    }

    @Test
    fun termuxFDroidParsingAndUpdateStatusWork() {
        val raw = """
            {
              "packageName": "com.termux",
              "suggestedVersionCode": 1002,
              "packages": [
                {"versionName": "0.118.1", "versionCode": 1000},
                {"versionName": "0.118.3", "versionCode": 1002}
              ]
            }
        """.trimIndent()
        val parsed = TermuxIntegration.parseFDroidPackageJson(raw)
        assertEquals("com.termux", parsed?.packageName)
        assertEquals("0.118.3", parsed?.latestVersionName)
        assertEquals(1002L, parsed?.latestVersionCode)
        assertNull(TermuxIntegration.parseFDroidPackageJson("not-json"))

        val outdated = TermuxUpdateStatus(
            localInfo = TermuxInstallInfo(
                isTermuxInstalled = true,
                installedVersionName = "0.118.1",
                installedVersionCode = 1000L,
                isFDroidInstalled = true
            ),
            remoteInfo = parsed
        )
        assertTrue(outdated.isUpdateAvailable)
        assertFalse(outdated.isUpToDate)

        val current = TermuxUpdateStatus(
            localInfo = TermuxInstallInfo(
                isTermuxInstalled = true,
                installedVersionName = "0.118.3",
                installedVersionCode = 1002L
            ),
            remoteInfo = parsed
        )
        assertFalse(current.isUpdateAvailable)
        assertTrue(current.isUpToDate)
    }

    @Test
    fun localModelUpdateEvaluationDetectsRevisionAndSizeChanges() {
        val sameTag = LocalModelManager.evaluateRemoteUpdate(
            localSizeBytes = 500L,
            installedETag = "\"abc123\"",
            installedLastModified = null,
            installedSizeBytes = 500L,
            remoteETag = "abc123",
            remoteLastModified = null,
            remoteSizeBytes = 500L
        )
        assertTrue(sameTag is LocalModelUpdateState.UpToDate)

        val changedTag = LocalModelManager.evaluateRemoteUpdate(
            localSizeBytes = 500L,
            installedETag = "abc123",
            installedLastModified = null,
            installedSizeBytes = 500L,
            remoteETag = "def456",
            remoteLastModified = "Tue, 01 Dec 2026 00:00:00 GMT",
            remoteSizeBytes = 512L
        )
        assertTrue(changedTag is LocalModelUpdateState.UpdateAvailable)

        val changedSize = LocalModelManager.evaluateRemoteUpdate(
            localSizeBytes = 500L,
            installedETag = null,
            installedLastModified = null,
            installedSizeBytes = 500L,
            remoteETag = null,
            remoteLastModified = null,
            remoteSizeBytes = 600L
        )
        assertTrue(changedSize is LocalModelUpdateState.UpdateAvailable)
    }

    @Test
    fun ollamaDetailsAndRunningModelsParsingWork() {
        assertEquals(
            "http://localhost:11434/api/ps",
            OllamaClient.resolvePsEndpoint("http://localhost:11434/api/chat")
        )
        val tagsJson = """
            {
              "models": [
                {"name": "gemma3:1b", "digest": "sha256:abcdef1234", "size": 815000000, "modified_at": "2026-12-01T00:00:00Z"},
                {"name": "llama3.2:1b", "digest": "sha256:9876543210", "size": 1300000000}
              ]
            }
        """.trimIndent()
        val details = OllamaClient.parseInstalledModelDetailsJson(tagsJson)
        assertEquals(2, details.size)
        assertEquals("gemma3:1b", details[0].name)
        assertEquals(815000000L, details[0].sizeBytes)
        assertEquals("sha256:abcdef1234", details[0].digest)

        val psJson = """{"models":[{"name":"gemma3:1b"},{"name":"gemma3:1b"}]}"""
        assertEquals(listOf("gemma3:1b"), OllamaClient.parseRunningModelsJson(psJson))
    }
}
