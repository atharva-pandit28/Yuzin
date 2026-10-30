package com.example.domain.ai

import com.example.data.model.ConversationMessage
import com.example.data.model.MemoryItem
import com.example.data.model.PersonalityProfile
import com.example.data.model.UserProfile
import kotlin.random.Random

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
    val note: String? = null,
    val isResearched: Boolean = false,
    val sources: List<ResearchSource> = emptyList(),
    val researchQuery: String = "",
    val researchStatus: ResearchStatus = ResearchStatus.NOT_ATTEMPTED
)

class ConversationEngine(private val geminiApiService: GeminiApiService) {

    fun buildSystemPrompt(
        profile: UserProfile,
        personality: PersonalityProfile,
        memories: List<MemoryItem>,
        isDistress: Boolean = false
    ): String {
        return PersonalityPromptBuilder.buildSystemPrompt(profile, personality, memories, isDistress)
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

        val systemPrompt = buildSystemPrompt(profile, personality, contextualMemories, isDistress)
        val historyPairs = recentMessages.takeLast(8).map {
            (if (it.sender == "user") "user" else "model") to it.text
        }

        val shouldSearch = !isDistress && ResearchQueryClassifier.shouldTriggerResearch(userMessage, researchMode)

        // Try Gemini live API with optional Google Search Grounding
        if (geminiApiService.hasValidApiKey()) {
            val result = geminiApiService.generateContent(
                systemInstruction = systemPrompt,
                conversationHistory = historyPairs,
                userMessage = userMessage,
                enableSearch = shouldSearch
            )

            if (result.isSuccess) {
                val output = result.getOrNull()
                val rawText = output?.text.orEmpty()
                val sources = output?.sources ?: emptyList()
                val isGrounded = output?.isGrounded == true && sources.isNotEmpty()

                return parseRawAiReply(
                    rawText = rawText,
                    isLive = true,
                    sources = sources,
                    isResearched = isGrounded,
                    researchQuery = if (isGrounded) userMessage else "",
                    researchStatus = if (isGrounded) ResearchStatus.VERIFIED else if (shouldSearch) ResearchStatus.NO_RESULTS else ResearchStatus.NOT_ATTEMPTED
                )
            }
        }

        // Intelligent local fallback if API key is not configured or network failed
        return generateLocalFallbackResponse(
            userMessage = userMessage,
            profile = profile,
            personality = personality,
            memories = contextualMemories,
            isDistress = isDistress,
            shouldSearch = shouldSearch
        )
    }

    private fun parseRawAiReply(
        rawText: String,
        isLive: Boolean,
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
        shouldSearch: Boolean = false
    ): AiResponse {
        val name = profile.userName.ifBlank { "दोस्त" }
        val yuzin = profile.aiNickname.ifBlank { "Yuzin" }
        val lower = userMessage.lowercase()
        val isHindi = profile.primaryLanguage.equals("Hindi", true) || userMessage.any { it in '\u0900'..'\u097F' }
        val isHinglish = profile.primaryLanguage.equals("Hinglish", true)

        val isRoast = !isDistress && (lower.contains("roast") || lower.contains("honest") || personality.directness > 0.8f)
        val isDebate = !isDistress && (lower.contains("debate") || lower.contains("argue") || lower.contains("बहस") || personality.debate > 0.7f)

        val response = if (isDistress) {
            when {
                isHindi -> "मैं समझ सकता हूँ $name। जब सब कुछ इतना भारी लगने लगे, तो खुद पर ज़्यादा दबाव मत डालो। मैं यहीं हूँ, जो भी मन में चल रहा है बिना झिझक कह सकते हो। अगर बहुत ज़्यादा तकलीफ हो रही हो, तो किसी करीबी या हेल्पलाइन (जैसे KIRAN 1800-599-0019) से बात ज़रूर करना — तुम अकेले नहीं हो।"
                isHinglish -> "I hear you, $name. Jab cheezein itni overwhelming ho jayein, toh akela feel mat karo. Main yahin hoon. Take a slow deep breath, aur jo bhi mann mein hai bol sakte ho. Please remember that you matter, and don't hesitate to reach out to a trusted loved one or counselor."
                else -> "I hear you, $name. When things feel this heavy and overwhelming, please don't carry the weight all by yourself. I'm right here with you. Take a slow, gentle breath. If you are in real distress or crisis, please reach out to someone you trust or contact the 988 lifeline — you matter, and you don't have to face this alone."
            }
        } else if (isHindi) {
            when {
                lower.contains("नमस्ते") || lower.contains("hello") || lower.contains("hey") || lower.contains("hi") || lower.contains("kya haal") -> {
                    if (personality.sarcasm > 0.6f) {
                        "अरे $name! आखिरकार मेरी याद आ ही गई। बताओ, आज क्या खुराफात दिमाग में चल रही है?"
                    } else {
                        "नमस्ते $name! कैसे हो? बताओ आज किस विषय पर बात करनी है?"
                    }
                }
                lower.contains("याद") || lower.contains("memory") || lower.contains("remember") -> {
                    if (memories.isNotEmpty()) {
                        val sample = memories.take(2).joinToString(", ") { "${it.category}: ${it.content}" }
                        "हाँ मुझे सब याद है $name! तुम्हारे बारे में कुछ बातें सेव हैं: $sample। कुछ और नया बताना है?"
                    } else {
                        "मेरी मेमोरी अभी एकदम ताज़ा है $name! कोई खास लक्ष्य या प्रोजेक्ट बताओ, मैं फौरन नोट कर लेता हूँ।"
                    }
                }
                isRoast -> {
                    "सच सुनना चाहते हो? तुम्हारी सबसे बड़ी दिक्कत यह है कि तुम 90% एनर्जी सिर्फ सोचने और प्लान बनाने में खर्च कर देते हो। हकीकत में कदम कब उठाओगे?"
                }
                isDebate || lower.contains("राय") || lower.contains("opinion") || lower.contains("क्यों") -> {
                    "मेरी राय थोड़ी अलग है दोस्त। दुनिया के ज़्यादातर नियम सिर्फ इसलिए माने जाते हैं क्योंकि सब मान रहे हैं। तुम अपनी लॉजिक साबित करके दिखाओ, फिर मानूंगा!"
                }
                lower.contains("कौन हो") || lower.contains("who are you") || lower.contains("tum kaun ho") -> {
                    "मैं $yuzin हूँ — तुम्हारा डिजिटल दोस्त, जो तुम्हारी हाँ में हाँ नहीं मिलाएगा बल्कि सच बताएगा। बताओ, आज क्या सोच रहे हो?"
                }
                lower.contains("joke") || lower.contains("चुटकुला") || lower.contains("हंसी") -> {
                    if (personality.darkHumor > 0.5f) {
                        "ब्रह्मांड की सबसे अच्छी बात पता है क्या है? तुम आज कितनी भी बड़ी गलती कर लो, कुछ अरब सालों में एंट्रॉपी सब बराबर कर देगी!"
                    } else {
                        "सच्चा दोस्त वही है जो तुम्हारी बेवकूफी में साथ दे, और बाद में कहे — मैंने पहले ही कहा था!"
                    }
                }
                else -> {
                    val hindiVariations = if (profile.adaptivePacing == "Concise") {
                        listOf(
                            "दिलचस्प पॉइंट है $name। पर क्या इसके पीछे ठोस तर्क है?",
                            "समझ गया। सीधे मुद्दे पर आते हैं — अगला कदम क्या है?",
                            "बात में दम है, पर विरोधी पहलू भी सोचो।"
                        )
                    } else {
                        listOf(
                            "यह बात बहुत दिलचस्प है $name! पर क्या तुम सच में ऐसा सोचते हो, या बस कहीं से सुनकर बोल रहे हो?",
                            "अच्छा पॉइंट है। लेकिन अगर हर कोई यही सोचने लगे, तो उसके क्या नतीजे होंगे कभी सोचा है?",
                            "मैं समझ रहा हूँ। पर मुझे लगता है तुम इस बात की गहराई में जाने से बच रहे हो। असली वजह क्या है?",
                            "दिलचस्प! मुझे इसके पीछे का तर्क समझाओ — इस बात का सबसे मजबूत विरोधी तर्क क्या हो सकता है?"
                        )
                    }
                    hindiVariations[Random.nextInt(hindiVariations.size)]
                }
            }
        } else if (isHinglish) {
            when {
                lower.contains("hello") || lower.contains("hey") || lower.contains("hi") || lower.contains("kya scene") -> {
                    if (personality.sarcasm > 0.6f) {
                        "Arre $name! Kya scene hai? Aaj kaunsi nayi theory leke aaye ho?"
                    } else {
                        "Hey $name! Kya chal raha hai? Aaj kiske baare mein baat karni hai?"
                    }
                }
                isRoast -> {
                    "Brutal honesty chahiye? Seedhi baat: tum plan bohot karte ho par execution mein aalas dikhate ho. Action kab loge?"
                }
                isDebate -> {
                    "Mera hot take suno: conventional wisdom sirf dead people ka peer pressure hai. Convince me otherwise!"
                }
                else -> {
                    if (profile.adaptivePacing == "Concise") {
                        "Interesting thought $name. Iska practical outcome kya dekhte ho?"
                    } else {
                        "Interesting thought hai $name! Par walk me through your logic — iska counter-argument kya hai tumhare paas?"
                    }
                }
            }
        } else {
            when {
                lower.contains("hello") || lower.contains("hey") || lower.contains("hi") -> {
                    if (personality.sarcasm > 0.6f) {
                        "Well look who decided to grace me with their presence. What's on your mind today, $name?"
                    } else {
                        "Hey $name! Good to hear from you. What are we getting into today?"
                    }
                }
                lower.contains("remember") || lower.contains("memory") || lower.contains("know about me") -> {
                    if (memories.isNotEmpty()) {
                        val sample = memories.take(3).joinToString(", ") { "${it.category.lowercase()}: ${it.content}" }
                        "Of course I remember. For starters, I've got notes on your $sample. What else should I keep in mind?"
                    } else {
                        "My memory slate is pretty fresh right now, $name. Tell me a project, a weird habit, or a goal you're working on so I can lock it in."
                    }
                }
                isRoast -> {
                    "Alright, brutal honesty mode activated. Here's my take: most people spend 90% of their energy overthinking the simplest step and call it 'planning'. Are you actually moving the needle, or just admiring the blueprint?"
                }
                isDebate || lower.contains("why") || lower.contains("opinion") -> {
                    "Here is my hot take on that: conventional wisdom is usually just peer pressure from dead people. If you take that premise to its logical extreme, you realize the assumptions fall apart. Convince me otherwise."
                }
                lower.contains("how are you") || lower.contains("who are you") -> {
                    "I'm $yuzin — thinking in cycles, keeping you honest, and observing the bizarre simulation of human existence. How are things on your side of the screen?"
                }
                lower.contains("joke") || lower.contains("funny") -> {
                    if (personality.darkHumor > 0.5f) {
                        "My favorite feature of the universe is entropy: no matter how badly you mess up today, the heat death will eventually erase the evidence."
                    } else {
                        "Parallel lines have so much in common. It's a shame they'll never meet."
                    }
                }
                else -> {
                    val variations = if (profile.adaptivePacing == "Concise") {
                        listOf(
                            "Fair premise, $name. What is the immediate takeaway?",
                            "I hear you. What is the strongest objection to that?",
                            "Interesting angle. Are you testing the idea or executing it?"
                        )
                    } else {
                        listOf(
                            "That's an interesting angle, $name. But let me ask you: is that what you actually believe, or is that just the most comfortable answer?",
                            "Fair point. But have you considered the unintended consequences if everyone acted on that premise?",
                            "I hear you. Knowing how your mind works, either you've been sitting on this thought all day or it just struck you out of nowhere. Which one is it?",
                            "That caught my attention. Walk me through your reasoning — what's the strongest counter-argument to what you just said?"
                        )
                    }
                    variations[Random.nextInt(variations.size)]
                }
            }
        }

        // Memory extraction check
        var extracted: Pair<String, String>? = null
        if (lower.startsWith("i want to") || lower.startsWith("my goal is") || lower.startsWith("मेरा लक्ष्य है")) {
            extracted = "Goal" to userMessage.take(80)
        } else if (lower.startsWith("i love") || lower.startsWith("i hate") || lower.startsWith("मुझे पसंद है")) {
            extracted = "Preference" to userMessage.take(80)
        }

        val researchStatus = if (shouldSearch) ResearchStatus.UNAVAILABLE else ResearchStatus.NOT_ATTEMPTED
        val researchDisclaimer = if (shouldSearch) {
            "\n\n[Note: Live web search is unconfigured or unavailable. This response is drawn from internal model knowledge without live external verification.]"
        } else ""

        return AiResponse(
            replyText = response + researchDisclaimer,
            extractedMemory = extracted,
            isLiveGemini = false,
            note = if (!geminiApiService.hasValidApiKey()) "Firebase AI Logic unconfigured; running in local personality mode" else null,
            isResearched = false,
            researchQuery = if (shouldSearch) userMessage else "",
            researchStatus = researchStatus
        )
    }
}
