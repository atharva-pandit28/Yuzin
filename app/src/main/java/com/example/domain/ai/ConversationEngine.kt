package com.example.domain.ai

import com.example.data.model.ConversationMessage
import com.example.data.model.MemoryItem
import com.example.data.model.PersonalityProfile
import com.example.data.model.UserProfile
import kotlin.random.Random
import java.util.Locale

import com.example.domain.research.ResearchMode
import com.example.domain.research.ResearchQueryClassifier
import com.example.domain.research.ResearchResult
import com.example.domain.research.ResearchSource
import com.example.domain.research.ResearchStatus

import com.example.domain.memory.ContextualMemoryRetriever
import com.example.data.model.MemoryLayer

data class AiResponse(
    val replyText: String,
    val extractedMemory: Pair<String, String>? = null, // Category to Content
    val extractedLayer: String = MemoryLayer.SEMANTIC.name,
    val isLiveGemini: Boolean = true,
    val diagnostic: AiDiagnostic = AiDiagnostic(code = AiDiagnosticCode.LIVE_SUCCESS, summary = "Live Gemini request succeeded"),
    val note: String? = null,
    val isResearched: Boolean = false,
    val sources: List<ResearchSource> = emptyList(),
    val researchQuery: String = "",
    val researchStatus: ResearchStatus = ResearchStatus.NOT_ATTEMPTED
)

class ConversationEngine(
    private val geminiApiService: GeminiApiService,
    private val context: android.content.Context? = null
) {

    fun buildSystemPrompt(
        profile: UserProfile,
        personality: PersonalityProfile,
        memories: List<MemoryItem>,
        isDistress: Boolean = false,
        userMessage: String = ""
    ): String {
        return PersonalityPromptBuilder.buildSystemPrompt(profile, personality, memories, isDistress, userMessage)
    }

    suspend fun getResponse(
        userMessage: String,
        profile: UserProfile,
        personality: PersonalityProfile,
        memories: List<MemoryItem>,
        recentMessages: List<ConversationMessage>,
        researchMode: ResearchMode = ResearchMode.AUTO
    ): AiResponse {
        val isDistress = PersonalityPromptBuilder.isDistressContext(userMessage)

        // Contextually retrieve only relevant memories to prevent negative injection
        val contextualMemories = if (profile.memoryEnabled && memories.isNotEmpty()) {
            ContextualMemoryRetriever.retrieveRelevant(
                userPrompt = userMessage,
                allMemories = memories
            )
        } else {
            emptyList()
        }

        val systemPrompt = buildSystemPrompt(profile, personality, contextualMemories, isDistress, userMessage)
        val historyPairs = recentMessages.takeLast(8).map {
            (if (it.sender == "user") "user" else "model") to it.text
        }

        val shouldSearch = !isDistress && ResearchQueryClassifier.shouldTriggerResearch(userMessage, researchMode)

        // Try Gemini live API with optional Google Search Grounding and structured diagnostics
        val diagResult = geminiApiService.generateContentWithDiagnostics(
            context = context,
            systemInstruction = systemPrompt,
            conversationHistory = historyPairs,
            userMessage = userMessage,
            enableSearch = shouldSearch
        )

        if (diagResult.isSuccess && !diagResult.text.isNullOrBlank()) {
            val rawText = diagResult.text
            val sources = diagResult.sources
            val isGrounded = diagResult.isGrounded && sources.isNotEmpty()

            return parseRawAiReply(
                rawText = rawText,
                isLive = true,
                diagnostic = diagResult.diagnostic,
                sources = sources,
                isResearched = isGrounded,
                researchQuery = if (isGrounded) userMessage else "",
                researchStatus = if (isGrounded) ResearchStatus.VERIFIED else if (shouldSearch) ResearchStatus.NO_RESULTS else ResearchStatus.NOT_ATTEMPTED
            )
        }

        // Intelligent intent-driven local fallback when offline
        return generateLocalFallbackResponse(
            userMessage = userMessage,
            profile = profile,
            personality = personality,
            memories = contextualMemories,
            isDistress = isDistress,
            shouldSearch = shouldSearch,
            diagnostic = diagResult.diagnostic
        )
    }

    private fun parseRawAiReply(
        rawText: String,
        isLive: Boolean,
        diagnostic: AiDiagnostic = AiDiagnostic(code = AiDiagnosticCode.LIVE_SUCCESS, summary = "Live Gemini"),
        sources: List<ResearchSource> = emptyList(),
        isResearched: Boolean = false,
        researchQuery: String = "",
        researchStatus: ResearchStatus = ResearchStatus.NOT_ATTEMPTED
    ): AiResponse {
        val threePartRegex = Regex("""\[MEMORY:\s*([^\|]+)\|\s*([^\|]+)\|\s*([^\]]+)\]""", RegexOption.IGNORE_CASE)
        val twoPartRegex = Regex("""\[MEMORY:\s*([^\|]+)\|\s*([^\]]+)\]""", RegexOption.IGNORE_CASE)

        var cleanText = rawText
        var extractedMemory: Pair<String, String>? = null
        var extractedLayer: String = MemoryLayer.SEMANTIC.name

        val match3 = threePartRegex.find(rawText)
        if (match3 != null) {
            val rawLayer = match3.groupValues[1].trim()
            val category = match3.groupValues[2].trim()
            val content = match3.groupValues[3].trim()
            extractedLayer = MemoryLayer.fromString(rawLayer).name
            extractedMemory = category to content
            cleanText = rawText.replace(match3.value, "").trim()
        } else {
            val match2 = twoPartRegex.find(rawText)
            if (match2 != null) {
                val category = match2.groupValues[1].trim()
                val content = match2.groupValues[2].trim()
                extractedMemory = category to content
                extractedLayer = when {
                    category.equals("Project", true) || category.equals("Goal", true) -> MemoryLayer.PROJECT.name
                    category.equals("Style", true) || category.equals("Language", true) -> MemoryLayer.INTERACTION.name
                    category.equals("Milestone", true) || category.equals("Event", true) -> MemoryLayer.EPISODIC.name
                    else -> MemoryLayer.SEMANTIC.name
                }
                cleanText = rawText.replace(match2.value, "").trim()
            }
        }

        return AiResponse(
            replyText = cleanText,
            extractedMemory = extractedMemory,
            extractedLayer = extractedLayer,
            isLiveGemini = isLive,
            diagnostic = diagnostic,
            isResearched = isResearched,
            sources = sources,
            researchQuery = researchQuery,
            researchStatus = researchStatus
        )
    }

    private fun generateLocalFallbackResponse(
        userMessage: String,
        profile: UserProfile,
        personality: PersonalityProfile,
        memories: List<MemoryItem>,
        isDistress: Boolean = false,
        shouldSearch: Boolean = false,
        diagnostic: AiDiagnostic = AiDiagnostic(code = AiDiagnosticCode.OFFLINE_LOCAL_MODE, summary = "Local offline fallback")
    ): AiResponse {
        val name = profile.userName.ifBlank { "Friend" }
        val yuzin = profile.aiNickname.ifBlank { "Yuzin" }
        val lower = userMessage.lowercase(Locale.ROOT).trim()
        val isHindi = profile.primaryLanguage.equals("Hindi", true) || userMessage.any { it in '\u0900'..'\u097F' }
        val isHinglish = profile.primaryLanguage.equals("Hinglish", true)
        val gear = PersonalityPromptBuilder.resolveGear(profile.conversationGear, userMessage)

        val mathResult = OfflineKnowledgeBase.evaluateMathQuery(userMessage, name)
        val timeResult = OfflineKnowledgeBase.resolveTimeOrDateQuery(userMessage, name)
        val curated = OfflineKnowledgeBase.findAnswer(userMessage, profile.primaryLanguage)

        val response = if (isDistress) {
            when {
                isHindi -> "मैं समझ सकता हूँ दोस्त। जब सब कुछ बहुत भारी लगने लगे, तो खुद पर ज़्यादा दबाव मत डालो। मैं यहीं हूँ, जो भी मन में चल रहा है बिना झिझक कह सकते हो। अगर बहुत ज़्यादा तकलीफ हो रही हो, तो किसी करीबी या हेल्पलाइन (जैसे KIRAN 1800-599-0019) से बात ज़रूर करना — तुम अकेले नहीं हो।"
                isHinglish -> "I hear you. Jab cheezein itni overwhelming ho jayein, toh akela feel mat karo. Main yahin hoon. Take a slow deep breath, aur jo bhi mann mein hai bol sakte ho. Please remember that you matter, and don't hesitate to reach out to a trusted loved one or counselor."
                else -> "I hear you. When things feel this heavy and overwhelming, please don't carry the weight all by yourself. I'm right here with you. Take a slow, gentle breath. If you are in real distress or crisis, please reach out to someone you trust or contact the 988 lifeline — you matter, and you don't have to face this alone."
            }
        } else if (mathResult != null) {
            mathResult
        } else if (timeResult != null) {
            timeResult
        } else if (curated != null) {
            curated
        } else if (isHindi) {
            when {
                // Greetings
                lower.contains("नमस्ते") || lower.contains("hello") || lower.contains("hey") || lower.contains("hi") || lower.contains("kya haal") -> {
                    listOf(
                        "नमस्ते $name! मैं पूरी तरह तैयार हूँ। बताइए आज किस कार्य या विषय पर चर्चा करनी है?",
                        "प्रणाम! क्या हाल-चाल? आपकी सेवा में सदैव तत्पर।",
                        "नमस्ते $name! सभी प्रणालियाँ सुचारू रूप से कार्य कर रही हैं। बताइए क्या आदेश है?"
                    ).random()
                }

                // Identity - JARVIS Caliber
                lower.contains("कौन हो") || lower.contains("who are you") || lower.contains("tum kaun ho") || lower.contains("tera naam") -> {
                    "मैं $yuzin हूँ — जार्विस (J.A.R.V.I.S.) की तरह शांत, तार्किक और निष्ठावान आपका व्यक्तिगत कृत्रिम बुद्धिमत्ता साथी। मैं आपके नोट्स, रिमाइंडर्स, विज्ञान और दैनिक कार्यों में आपकी सहायता के लिए तैयार हूँ, $name।"
                }

                // Help & Capabilities
                lower.contains("help") || lower.contains("मदद") || lower.contains("kya kar sakte ho") -> {
                    "मेरी मुख्य क्षमताएं: किसी भी वैज्ञानिक या तकनीकी विषय का स्पष्ट विश्लेषण, सटीक गणितीय गणनाएं, रिमाइंडर्स व टाइमर का निर्धारण, और आपकी आवश्यकताओं के अनुसार सहज संवाद।"
                }

                // Jokes
                lower.contains("joke") || lower.contains("चुटकुला") || lower.contains("हंसी") -> {
                    listOf(
                        "टीचर: बताओ पिज्जा और जिंदगी में क्या समानता है? छात्र: दोनों में चीज़ (cheese / चीजें) सही हों तो मज़ा आता है!",
                        "सच्चा दोस्त वही है जो तुम्हारी बेवकूफी में साथ दे, और बाद में कहे — मैंने पहले ही कहा था!"
                    ).random()
                }

                // Factual questions / Assistant / Debate
                gear == ConversationGear.ASSISTANT || lower.startsWith("kya hai") || lower.contains("arth") || lower.contains("matlab") || lower.startsWith("kaise") -> {
                    OfflineKnowledgeBase.synthesizeGeneralExplanation(userMessage, "Hindi", gear)
                }

                gear == ConversationGear.DEBATE || lower.contains("बहस") || lower.contains("राय") -> {
                    OfflineKnowledgeBase.synthesizeGeneralExplanation(userMessage, "Hindi", ConversationGear.DEBATE)
                }

                else -> {
                    OfflineKnowledgeBase.synthesizeGeneralExplanation(userMessage, "Hindi", gear)
                }
            }
        } else if (isHinglish) {
            when {
                // Greetings
                lower.contains("hello") || lower.contains("hey") || lower.contains("hi") || lower.contains("kya scene") || lower == "sup" -> {
                    listOf(
                        "Hey $name! All systems operational. Batao aaj kya explore karein?",
                        "At your service, $name! Sab set hai, batao aaj kis subject par kaam karna hai?",
                        "Hey there, $name. Ready for whatever you have planned today."
                    ).random()
                }

                // Identity - JARVIS Caliber
                lower.contains("who are you") || lower.contains("kaun ho") || lower.contains("tum kaun ho") || lower.contains("tera naam") -> {
                    "Main hoon $yuzin — tumhara synthetic AI companion, inspired by the poise, intellect aur loyalty of J.A.R.V.I.S. Notes, minute-accurate reminders, deep science concepts aur calculations — at your service, $name!"
                }

                // Jokes
                lower.contains("joke") || lower.contains("funny") -> {
                    listOf(
                        "Programming joke suno: A SQL query walks into a bar, walks up to two tables and asks: 'Can I join you?'",
                        "Ek developer ne coffee pii aur bola: 'Code is running, and for once, so is my brain!'",
                        "Tony Stark once asked JARVIS for a joke. JARVIS replied: 'Your current sleep schedule, sir.'"
                    ).random()
                }

                // Capabilities / Help
                lower.contains("help") || lower.contains("kya kar sakte ho") || lower.contains("what can you do") -> {
                    "Main minute-accurate reminders schedule kar sakta hoon, arithmetic calculations solve kar sakta hoon, deep scientific & technical concepts break down kar sakta hoon, aur JARVIS ki tarah clean voice mein interact kar sakta hoon."
                }

                // Assistant / Explanations / Factual / How-to
                gear == ConversationGear.ASSISTANT || lower.startsWith("explain") || lower.startsWith("what is") || lower.startsWith("how to") || lower.startsWith("how do") || lower.startsWith("batao") || lower.contains("kaise") -> {
                    OfflineKnowledgeBase.synthesizeGeneralExplanation(userMessage, "Hinglish", ConversationGear.ASSISTANT)
                }

                // Debate Gear
                gear == ConversationGear.DEBATE || lower.contains("debate") || lower.contains("opinion") -> {
                    OfflineKnowledgeBase.synthesizeGeneralExplanation(userMessage, "Hinglish", ConversationGear.DEBATE)
                }

                // General conversational synthesis
                else -> {
                    OfflineKnowledgeBase.synthesizeGeneralExplanation(userMessage, "Hinglish", gear)
                }
            }
        } else {
            // English
            when {
                // Greetings
                lower == "hello" || lower == "hey" || lower == "hi" || lower.startsWith("hello ") || lower.startsWith("hey ") || lower.startsWith("hi ") -> {
                    listOf(
                        "Good day, $name. All systems are online and operational. How may I assist you today?",
                        "At your service, $name. What shall we explore or accomplish?",
                        "Hello, $name. Standing by for your instructions."
                    ).random()
                }

                // Identity - JARVIS Caliber
                lower.contains("who are you") || lower.contains("what is your name") -> {
                    "I am $yuzin, your synthetic intelligence companion—modeled with the poise, analytical intellect, and loyalty of J.A.R.V.I.S. I assist with scientific research, calculations, minute-accurate reminders, and daily workflows, $name."
                }

                // Capabilities
                lower.contains("what can you do") || lower.contains("how can you help") || lower == "help" -> {
                    "My core competencies include: solving instant mathematical calculations, first-principles scientific & technical analysis, scheduling persistent reminders and system timers, and delivering spoken responses with precision."
                }

                // Memories
                lower.contains("what do you remember") || lower.contains("my memories") -> {
                    if (memories.isNotEmpty()) {
                        val sample = memories.take(3).joinToString("; ") { "${it.category}: ${it.content}" }
                        "Here's what I have saved so far: $sample."
                    } else {
                        "My memory slate is fresh right now. Feel free to tell me about your projects, goals, or preferences and I'll keep them in mind."
                    }
                }

                // Jokes
                lower.contains("tell me a joke") || lower == "joke" || lower.contains("funny") -> {
                    listOf(
                        "Why do programmers prefer dark mode? Because light attracts bugs.",
                        "There are only 10 types of people in the world: those who understand binary, and those who don't.",
                        "Parallel lines have so much in common. It's a shame they'll never meet."
                    ).random()
                }

                // Assistant Gear: Factual & Practical questions
                gear == ConversationGear.ASSISTANT || lower.startsWith("what is ") || lower.startsWith("how to ") || lower.startsWith("how do ") || lower.startsWith("explain ") -> {
                    OfflineKnowledgeBase.synthesizeGeneralExplanation(userMessage, "English", ConversationGear.ASSISTANT)
                }

                // Debate Gear
                gear == ConversationGear.DEBATE || lower.contains("do you agree") || lower.contains("change my mind") -> {
                    OfflineKnowledgeBase.synthesizeGeneralExplanation(userMessage, "English", ConversationGear.DEBATE)
                }

                // Ordinary chat fallback
                else -> {
                    OfflineKnowledgeBase.synthesizeGeneralExplanation(userMessage, "English", gear)
                }
            }
        }

        // Memory extraction check
        var extracted: Pair<String, String>? = null
        if (lower.startsWith("i want to ") || lower.startsWith("my goal is ") || lower.startsWith("मेरा लक्ष्य है ")) {
            extracted = "Goal" to userMessage.take(80)
        } else if (lower.startsWith("i prefer ") || lower.startsWith("i love ") || lower.startsWith("i hate ") || lower.startsWith("मुझे पसंद है ")) {
            extracted = "Preference" to userMessage.take(80)
        }

        val researchStatus = if (shouldSearch) ResearchStatus.UNAVAILABLE else ResearchStatus.NOT_ATTEMPTED
        val researchDisclaimer = if (shouldSearch) {
            "\n\n[Note: Live web search is unconfigured or unavailable. This response is drawn from local knowledge.]"
        } else ""

        return AiResponse(
            replyText = response + researchDisclaimer,
            extractedMemory = extracted,
            extractedLayer = MemoryLayer.SEMANTIC.name,
            isLiveGemini = false,
            diagnostic = diagnostic,
            note = if (shouldSearch) "Offline mode - live search unavailable" else "Local response engine",
            isResearched = false,
            sources = emptyList(),
            researchQuery = if (shouldSearch) userMessage else "",
            researchStatus = researchStatus
        )
    }
}
