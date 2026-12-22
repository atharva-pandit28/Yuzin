package com.example.domain.ai

import com.example.data.model.ConversationMessage
import com.example.domain.knowledge.SemanticKnowledgeRetriever
import com.example.domain.knowledge.UniversalKnowledgeEngine
import java.util.Locale

enum class DialogueTransition {
    NEW_TOPIC,
    CONTINUATION,
    ORDINAL_OR_ANAPHORA,
    USER_CORRECTION,
    TOPIC_RETURN
}

enum class DialogueAffect {
    NEUTRAL,
    EXCITED_GOOD_NEWS,
    FRUSTRATED,
    DISAPPOINTED_SETBACK,
    TIRED_STRESSED,
    CONFUSED,
    PLAYFUL_SARCASTIC,
    CASUAL_STATUS
}

data class DialogueContext(
    val transition: DialogueTransition,
    val affect: DialogueAffect,
    val activeTopic: String? = null,
    val resolvedReferent: String? = null,
    val ordinalIndex: Int? = null,
    val correctionOverride: String? = null,
    val priorTopicAnchor: String? = null,
    val effectiveLanguage: String = "English",
    val explicitLanguageRequested: String? = null,
    val isShortContextDependentFollowUp: Boolean = false,
    val longConversationCarryoverSummary: String? = null
) {
    fun hasContextualSignal(): Boolean {
        return transition != DialogueTransition.NEW_TOPIC ||
            affect != DialogueAffect.NEUTRAL ||
            !resolvedReferent.isNullOrBlank() ||
            !correctionOverride.isNullOrBlank() ||
            !priorTopicAnchor.isNullOrBlank() ||
            !longConversationCarryoverSummary.isNullOrBlank() ||
            explicitLanguageRequested != null
    }

    fun buildPromptDirective(): String {
        val lines = mutableListOf<String>()

        when (transition) {
            DialogueTransition.ORDINAL_OR_ANAPHORA -> {
                val target = resolvedReferent ?: activeTopic
                if (!target.isNullOrBlank()) {
                    val ordinalLabel = ordinalIndex?.let {
                        if (it == -1) "the last item" else "item #$it"
                    }
                    val refNote = if (ordinalLabel != null) " ($ordinalLabel from your previous response)" else ""
                    lines.add("- Resolved Reference$refNote: The user is referring directly to \"$target\". Address this exact point/subject immediately without asking them to repeat it.")
                } else if (!activeTopic.isNullOrBlank()) {
                    lines.add("- Context Anchor: Continue directly on the active topic (\"$activeTopic\").")
                }
            }
            DialogueTransition.USER_CORRECTION -> {
                val override = correctionOverride ?: activeTopic
                if (!override.isNullOrBlank()) {
                    lines.add("- User Correction Active: Immediately switch/correct focus to \"$override\". Acknowledge briefly if helpful, discard the superseded premise cleanly, and do not defend the earlier misunderstanding.")
                }
            }
            DialogueTransition.TOPIC_RETURN -> {
                val anchor = priorTopicAnchor ?: activeTopic
                if (!anchor.isNullOrBlank()) {
                    lines.add("- Topic Return: The user is returning to an earlier thread (\"$anchor\"). Pick up seamlessly from that prior discussion.")
                }
            }
            DialogueTransition.CONTINUATION -> {
                if (!activeTopic.isNullOrBlank()) {
                    lines.add("- Active Topic Continuity: Keep the reply anchored on \"$activeTopic\" without repeating definitions you already covered.")
                }
            }
            DialogueTransition.NEW_TOPIC -> Unit
        }

        if (!longConversationCarryoverSummary.isNullOrBlank()) {
            lines.add("- Earlier Session Context (beyond recent turns): $longConversationCarryoverSummary")
        }

        val affectGuidance = when (affect) {
            DialogueAffect.EXCITED_GOOD_NEWS ->
                "- Emotional Tone (Good News / Excitement): Celebrate warmly and naturally without sounding robotic or over-the-top, and never claim personal human feelings."
            DialogueAffect.DISAPPOINTED_SETBACK ->
                "- Emotional Tone (Setback / Disappointment): Acknowledge how tough that feels first with sincere, grounded empathy. Do NOT minimize it, do NOT immediately lecture with unsolicited study/career checklists—offer steady support or gentle next steps only if they want them."
            DialogueAffect.FRUSTRATED ->
                "- Emotional Tone (Frustration): Stay calm, validate why the snag is frustrating, drop jokes/fluff, and give a clear practical way forward."
            DialogueAffect.TIRED_STRESSED ->
                "- Emotional Tone (Exhaustion / Stress): Lead with warm, brief empathy and permission to rest—avoid throwing a multi-step productivity checklist unless asked."
            DialogueAffect.CONFUSED ->
                "- Emotional Tone (Confusion): Reassure briefly without condescending, then give one crystal-clear intuition or tiny concrete example before any details."
            DialogueAffect.PLAYFUL_SARCASTIC ->
                "- Social Tone (Playful / Banter): Match the light wit naturally without taking offense or lecturing."
            DialogueAffect.CASUAL_STATUS ->
                "- Social Tone (Casual Check-in): Keep it relaxed, brief, human-like, and conversational—no formal assistant scripts or \"How can I help you?\"."
            DialogueAffect.NEUTRAL -> null
        }
        if (affectGuidance != null) {
            lines.add(affectGuidance)
        }

        if (lines.isEmpty()) return ""
        return "DIALOGUE CONTEXT & EMOTIONAL INTELLIGENCE:\n${lines.joinToString("\n")}"
    }
}

object DialogueContextTracker {

    private val hinglishWordRegex = Regex(
        """\b(mujhe|mujhko|humko|tujhe|tumhe|isko|iske|uska|uske|iska|iski|kya|kyun|kyunki|kaise|kaisa|kaisi|yaar|bhai|dost|nahi|nhi|haan|han|acha|accha|mast|badhiya|chahiye|fayda|nuksan|nuqsan|matlab|samajh|samjhao|samjha|batao|bataiye|bata|pehle|pehla|doosra|dusra|teesra|tisra|thoda|zaroor|bolna|bolo|karein|karna|karo|chalu|kholo|abhi|baad|mein|se|ke|ka|ki|ko|par|aur|bhi|sab|kuch|yahi|wahi|woh|phir|lekin|magar|agar|toh)\b"""
    )

    private val hinglishPhraseMarkers = listOf(
        "kar raha", "kar rahi", "kam kar", "kaam kar", "raha tha", "rahi thi", "raha hoon", "rahi hoon",
        "kya scene", "kya haal", "kaise ho", "kuch nahi", "bas yahi", "bas kaam", "bas kar",
        "thak gaya", "thak gayi", "thaka hua", "theek hai", "thik hai", "samajh nahi",
        "dimag kharab", "maza aa", "fail ho gaya", "clear ho gaya", "ab iska", "ab batao"
    )

    private val anaphoraMarkers = listOf(
        "what about it", "what about that", "what about this", "what are its", "its ",
        "what are the disadvantages", "advantages of that", "pros and cons of it", "pros and cons of that",
        "tell me more about that", "tell me more about it", "tell me more", "go deeper on that",
        "why did that", "how does it", "how does that", "what does it", "what does that",
        "why?", "why", "how?", "how", "and?", "compare them", "compare both", "which one is better",
        "give me an example", "give an example", "another example", "for example", "show an example",
        "simplify it", "make it shorter", "keep going", "continue", "say that again",
        "iske fayde", "iske nuksan", "iska use", "iska matlab", "iska kya", "ispar", "uske baare",
        "ek example", "aur batao", "aur samjhao", "short mein", "simple mein",
        "explain it", "explain that", "expand on that", "more on this", "more on that"
    )

    private val correctionTriggers = listOf(
        "actually i meant", "actually, i meant", "i meant ", "no, i meant", "not that,",
        "sorry i meant", "sorry, i meant", "not ", "instead of ", "i was asking about ",
        "main ye nahi", "mera matlab ", "nahi main ", "galat samjha"
    )

    private val topicReturnTriggers = listOf(
        "going back to", "back to ", "returning to", "earlier we talked", "earlier you mentioned",
        "about earlier", "what we discussed earlier", "wapas ", "pehle wale", "pichle topic"
    )

    fun looksLikeHinglish(text: String): Boolean {
        val lower = text.lowercase(Locale.ROOT)
        if (hinglishPhraseMarkers.any { lower.contains(it) }) return true
        // Require at least 2 distinct Hinglish words OR 1 unmistakable Hinglish word alongside conversational context
        val matches = hinglishWordRegex.findAll(lower).map { it.value }.toSet()
        if (matches.size >= 2) return true
        val strongSingleMarkers = setOf(
            "mujhe", "isko", "iska", "iski", "kyunki", "samjhao", "samjha", "batao",
            "bataiye", "kholo", "nahi", "chahiye", "fayda", "nuksan", "nuqsan",
            "pehle", "doosra", "dusra", "teesra", "yaar", "bhai", "kya", "kaise", "kyun", "acha", "accha", "theek"
        )
        return matches.any { it in strongSingleMarkers }
    }

    fun detectExplicitLanguageSwitch(text: String): String? {
        val lower = text.lowercase(Locale.ROOT)
        return when {
            listOf("in hinglish", "hinglish mein", "hinglish me", "hinglish please", "speak hinglish", "talk in hinglish", "reply in hinglish", "hinglish में")
                .any { lower.contains(it) } -> "Hinglish"
            listOf("in hindi", "hindi mein", "hindi me", "hindi please", "speak hindi", "talk in hindi", "reply in hindi", "हिंदी में", "हिन्दी में")
                .any { lower.contains(it) } -> "Hindi"
            listOf("in english", "english mein", "english me", "english please", "speak english", "talk in english", "reply in english", "अंग्रेजी में")
                .any { lower.contains(it) } -> "English"
            else -> null
        }
    }

    fun resolveDialogueLanguage(
        userMessage: String,
        recentMessages: List<ConversationMessage>,
        profileLanguage: String
    ): String {
        val explicitCurrent = detectExplicitLanguageSwitch(userMessage)
        if (explicitCurrent != null) return explicitCurrent

        if (userMessage.any { it in '\u0900'..'\u097F' }) return "Hindi"
        if (looksLikeHinglish(userMessage)) return "Hinglish"

        val priorUserMessages = recentMessages
            .filter { it.sender.equals("user", ignoreCase = true) && it.text.isNotBlank() }
            .filterNot { it.text.trim().equals(userMessage.trim(), ignoreCase = true) }

        // 1. Honor explicit session language directives from earlier user turns until explicitly switched
        for (msg in priorUserMessages.asReversed()) {
            val explicitPrior = detectExplicitLanguageSwitch(msg.text)
            if (explicitPrior != null) return explicitPrior
        }

        // 2. For context-dependent follow-ups, preserve the active recent language of the user's prior turns
        val lower = userMessage.lowercase(Locale.ROOT).trim()
        val wordCount = lower.split(Regex("\\s+")).count { it.isNotBlank() }
        val isShortOrContextFollowUp = wordCount <= 7 ||
            detectOrdinalIndex(lower) != null ||
            anaphoraMarkers.any { lower == it || lower.contains(it) }

        if (isShortOrContextFollowUp && priorUserMessages.isNotEmpty()) {
            for (msg in priorUserMessages.asReversed().take(3)) {
                val txt = msg.text
                if (txt.any { it in '\u0900'..'\u097F' }) return "Hindi"
                if (looksLikeHinglish(txt)) return "Hinglish"
            }
        }

        return when {
            profileLanguage.equals("Hindi", ignoreCase = true) -> "Hindi"
            profileLanguage.equals("Hinglish", ignoreCase = true) -> "Hinglish"
            else -> "English"
        }
    }

    fun analyze(
        userMessage: String,
        recentMessages: List<ConversationMessage> = emptyList(),
        profileLanguage: String = "English",
        isDistress: Boolean = PersonalityPromptBuilder.isDistressContext(userMessage)
    ): DialogueContext {
        val trimmed = userMessage.trim()
        val lower = trimmed.lowercase(Locale.ROOT)
        val wordCount = trimmed.split(Regex("\\s+")).count { it.isNotBlank() }

        val priorTurns = recentMessages.filter {
            it.text.isNotBlank() && !(it.sender.equals("user", true) && it.text.trim().equals(trimmed, ignoreCase = true))
        }
        val priorUsers = priorTurns.filter { it.sender.equals("user", ignoreCase = true) }
        val lastAssistant = priorTurns.lastOrNull { !it.sender.equals("user", ignoreCase = true) }

        val explicitLang = detectExplicitLanguageSwitch(trimmed)
        val effectiveLanguage = resolveDialogueLanguage(trimmed, recentMessages, profileLanguage)
        val affect = detectAffect(trimmed, isDistress)

        val ordinalIdx = detectOrdinalIndex(lower)
        val assistantListItems = lastAssistant?.let { extractNumberedOrBulletedItems(it.text) }.orEmpty()
        val resolvedOrdinalItem = if (ordinalIdx != null && assistantListItems.isNotEmpty()) {
            when {
                ordinalIdx == -1 -> assistantListItems.lastOrNull()
                ordinalIdx in 1..assistantListItems.size -> assistantListItems[ordinalIdx - 1]
                else -> null
            }
        } else null

        val activeTopic = extractActiveTopic(priorUsers, lastAssistant?.text)

        val correctionTarget = extractCorrectionTarget(trimmed, lower)
        val topicReturnAnchor = if (topicReturnTriggers.any { lower.contains(it) }) {
            findMatchingPriorTopic(trimmed, priorUsers) ?: priorUsers.firstOrNull { it.text.length >= 12 }?.text?.trim()
        } else null

        val isAnaphoric = priorTurns.isNotEmpty() && (
            ordinalIdx != null ||
                anaphoraMarkers.any { lower == it || lower.contains(it) } ||
                Regex("""\b(it|its|that|this|these|those|them|second one|first one|third one)\b""").containsMatchIn(lower) && wordCount <= 9
            )

        val isAdaptiveFollowUp = UniversalKnowledgeEngine.isAdaptiveFollowUpCommand(trimmed, recentMessages)

        val transition = when {
            correctionTarget != null && priorTurns.isNotEmpty() -> DialogueTransition.USER_CORRECTION
            topicReturnAnchor != null && priorTurns.isNotEmpty() -> DialogueTransition.TOPIC_RETURN
            isAnaphoric -> DialogueTransition.ORDINAL_OR_ANAPHORA
            isAdaptiveFollowUp -> DialogueTransition.CONTINUATION
            wordCount <= 6 && priorTurns.isNotEmpty() && affect == DialogueAffect.NEUTRAL &&
                !isStandaloneGreeting(lower) && lower.contains("?") -> DialogueTransition.CONTINUATION
            else -> DialogueTransition.NEW_TOPIC
        }

        val resolvedReferent = when {
            resolvedOrdinalItem != null -> resolvedOrdinalItem
            correctionTarget != null -> correctionTarget
            topicReturnAnchor != null -> topicReturnAnchor
            transition == DialogueTransition.ORDINAL_OR_ANAPHORA -> activeTopic
            else -> null
        }

        val longCarryover = buildCarryoverSummary(priorTurns)

        return DialogueContext(
            transition = transition,
            affect = affect,
            activeTopic = activeTopic,
            resolvedReferent = resolvedReferent,
            ordinalIndex = ordinalIdx,
            correctionOverride = correctionTarget,
            priorTopicAnchor = topicReturnAnchor,
            effectiveLanguage = effectiveLanguage,
            explicitLanguageRequested = explicitLang,
            isShortContextDependentFollowUp = priorTurns.isNotEmpty() && (
                transition == DialogueTransition.ORDINAL_OR_ANAPHORA ||
                    transition == DialogueTransition.USER_CORRECTION ||
                    transition == DialogueTransition.TOPIC_RETURN ||
                    isAdaptiveFollowUp
                ),
            longConversationCarryoverSummary = longCarryover
        )
    }

    fun extractNumberedOrBulletedItems(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        val lineItems = mutableListOf<String>()
        val linePattern = Regex("""^\s*(?:[\d१२३४५६७८९]+[.)]|[•\-\*])\s+(.+)$""")
        for (rawLine in text.lines()) {
            val m = linePattern.find(rawLine.trim())
            if (m != null) {
                val cleaned = m.groupValues[1]
                    .replace(Regex("""\*\*([^*]+)\*\*"""), "$1")
                    .replace(Regex("""`([^`]+)`"""), "$1")
                    .trim()
                if (cleaned.length >= 4) {
                    lineItems.add(cleaned.take(220))
                }
            }
        }
        if (lineItems.size >= 2) return lineItems

        // Fallback: parse inline numbered items such as "1. Alpha ... 2. Beta ..."
        val inlineMatches = Regex("""(?:^|\s)(\d)[.)]\s+([^0-9\n]{4,140}?)(?=\s+\d[.)]\s+|$)""").findAll(text).toList()
        if (inlineMatches.size >= 2) {
            return inlineMatches.map {
                it.groupValues[2].replace("**", "").trim()
            }.filter { it.length >= 4 }
        }
        return lineItems
    }

    fun detectOrdinalIndex(lower: String): Int? {
        return when {
            listOf("first one", "1st one", "first point", "point 1", "point one", "number 1", "option 1", "pehla", "pehle wala", "पहला")
                .any { lower.contains(it) } -> 1
            listOf("second one", "2nd one", "second point", "point 2", "point two", "number 2", "option 2", "doosra", "dusra", "doosre wala", "दूसरा")
                .any { lower.contains(it) } -> 2
            listOf("third one", "3rd one", "third point", "point 3", "point three", "number 3", "option 3", "teesra", "tisra", "तीसरा")
                .any { lower.contains(it) } -> 3
            listOf("fourth one", "4th one", "fourth point", "point 4", "point four", "number 4", "chautha", "चौथा")
                .any { lower.contains(it) } -> 4
            listOf("last one", "final one", "last point", "aakhri wala", "आखिरी")
                .any { lower.contains(it) } -> -1
            else -> null
        }
    }

    fun detectAffect(userMessage: String, isDistress: Boolean = false): DialogueAffect {
        val lower = userMessage.lowercase(Locale.ROOT).trim()

        if (listOf(
                "failed my", "i failed", "failed the", "did not pass", "didn't pass", "not selected",
                "rejected from", "didn't get the job", "lost my job", "sab kharab", "fail ho gaya",
                "fail ho gayi", "disappointed", "heartbroken", "sab bigad gaya", "फेल हो गया"
            ).any { lower.contains(it) } || isDistress
        ) {
            return DialogueAffect.DISAPPOINTED_SETBACK
        }

        if (listOf(
                "feeling tired", "so tired", "really tired", "i'm tired", "im tired", "exhausted",
                "drained", "burnout", "burnt out", "rough day", "hard day", "long day", "sleepy",
                "overwhelmed", "thak gaya", "thak gayi", "thaka hua", "thakan", "बहुत थक", "थकान"
            ).any { lower.contains(it) }
        ) {
            return DialogueAffect.TIRED_STRESSED
        }

        if (listOf(
                "still doesn't work", "still not working", "still broken", "so annoying", "frustrated",
                "frustrating", "sick of", "fed up", "nothing is working", "dimag kharab",
                "dimag ka dahi", "pareshan ho", "irritating", "why does this keep failing"
            ).any { lower.contains(it) }
        ) {
            return DialogueAffect.FRUSTRATED
        }

        if (!lower.endsWith("?") && listOf(
                "got the job", "got selected", "cleared the exam", "exam clear", "i passed",
                "got promoted", "i won the ", "we won the ", "we won", "i won!", "launched my", "so excited", "great news",
                "best news", "finally did it", "maza aa gaya", "selection ho gaya", "pass ho gaya"
            ).any { lower.contains(it) }
        ) {
            return DialogueAffect.EXCITED_GOOD_NEWS
        }

        if (listOf(
                "i'm confused", "im confused", "completely lost", "i don't get it", "makes no sense",
                "none of this makes sense", "samajh nahi aa raha", "samajh nahi aaya", "sir ke upar"
            ).any { lower.contains(it) }
        ) {
            return DialogueAffect.CONFUSED
        }

        if (listOf(
                "if-else", "just a bot", "glorified calculator", "are you real", "you're funny",
                "just a bunch of code", "roast me"
            ).any { lower.contains(it) }
        ) {
            return DialogueAffect.PLAYFUL_SARCASTIC
        }

        if (listOf(
                "nothing just", "just normally", "nothing much", "not much", "just chilling",
                "just working", "just relaxing", "kam kar raha", "kaam kar raha", "kar raha tha",
                "kar rahi thi", "bas yahi", "bas kaam", "kuch khaas nahi", "watching ", "listening to "
            ).any { lower.contains(it) }
        ) {
            return DialogueAffect.CASUAL_STATUS
        }

        return DialogueAffect.NEUTRAL
    }

    /**
     * Generates a contextual, coherent local reply for ordinal/anaphora follow-ups and
     * emotional states when live Gemini is unavailable.
     */
    fun buildOfflineDialogueFallback(
        userMessage: String,
        context: DialogueContext,
        recentMessages: List<ConversationMessage>,
        gear: ConversationGear,
        userName: String
    ): String? {
        val lang = context.effectiveLanguage

        // 1. Affective / Emotional local handling (empathy first, zero premature lecturing)
        when (context.affect) {
            DialogueAffect.DISAPPOINTED_SETBACK -> {
                return when (lang) {
                    "Hindi" -> "यह सुनकर सच में बुरा लगा, $userName। असफलता या निराशा के ठीक बाद सब कुछ भारी लगना स्वाभाविक है। अभी खुद पर सख़्त मत हो—थोड़ी देर साँस लो, और जब मन हल्का लगे तो हम शांति से आगे का रास्ता देख लेंगे।"
                    "Hinglish" -> "Yaar, ye sunke sach mein bura laga. Kisi cheez ke liye mehnat karne ke baad jab result waisa nahi aata toh kaafi heavy feel hota hai. Abhi khud ko judge mat karo—thoda time lo, main yahin hoon jab bhi baat karni ho ya next step dekhna ho."
                    else -> "I'm really sorry it turned out that way. Taking a hit on something you cared about is genuinely tough, and you don't need to force a silver lining right away. Take a moment to breathe—when you're ready, we can either vent about it or figure out the next move together."
                }
            }
            DialogueAffect.EXCITED_GOOD_NEWS -> {
                return when (lang) {
                    "Hindi" -> "अरे वाह, बहुत-बहुत बधाई $userName! यह वाकई शानदार खबर है—मेहनत रंग लाई। बताओ, जश्न का क्या प्लान है?"
                    "Hinglish" -> "Arre wah, huge congratulations!! Ye toh genuinely amazing news hai—mehnat finally rang layi! Batao, kya scene hai celebration ka?"
                    else -> when (gear) {
                        ConversationGear.ASSISTANT -> "Congratulations—that's great news. Well earned. What's the next milestone on your radar?"
                        else -> "That's awesome news—huge congrats!! Seriously glad to hear it paid off. How are you celebrating?"
                    }
                }
            }
            DialogueAffect.FRUSTRATED -> {
                return when (lang) {
                    "Hindi" -> "समझ सकता हूँ, जब कोई चीज़ बार-बार अटकती है तो बहुत झुंझलाहट होती है। चलो बिना उलझाए इसे एक-एक करके देखते हैं—बताओ ठीक किस स्टेप पर एरर या दिक्कत आ रही है?"
                    "Hinglish" -> "Samajh sakta hoon yaar, jab koi cheez baar-baar atakti hai toh genuinely irritating lagta hai. Chalo simple rakhte hain—exact kaunse step ya error par ruk raha hai, wo bhejo, saath mein sort karte hain."
                    else -> "I get why that's frustrating—hitting the same wall repeatedly drains patience fast. Let's cut out the noise and look at the exact step or error where it breaks."
                }
            }
            DialogueAffect.CONFUSED -> {
                return when (lang) {
                    "Hindi" -> "कोई बात नहीं, कभी-कभी किसी विषय को घुमा-फिराकर बताया जाता है इसलिए उलझन होती है। बताओ कौनसा हिस्सा सबसे ज़्यादा अटका रहा है, मैं बिल्कुल आसान उदाहरण से समझाता हूँ।"
                    "Hinglish" -> "Koi baat nahi, kabhi-kabhi explanation unnecessarily complicated hoti hai. Batao exact kaunsa part confuse kar raha hai—ekdum simple everyday example se break down karta hoon."
                    else -> "No worries—most topics feel confusing only because they're introduced with too much jargon at once. Point to the piece that feels fuzzier and I'll break it down from scratch with a concrete example."
                }
            }
            DialogueAffect.TIRED_STRESSED,
            DialogueAffect.PLAYFUL_SARCASTIC,
            DialogueAffect.CASUAL_STATUS,
            DialogueAffect.NEUTRAL -> Unit
        }

        // 2. Ordinal or anaphora referent expansion when live Gemini is offline
        val referent = context.resolvedReferent
        if (context.transition == DialogueTransition.ORDINAL_OR_ANAPHORA && !referent.isNullOrBlank()) {
            // Try unified semantic knowledge index on the resolved referent first
            val curatedOnReferent = SemanticKnowledgeRetriever.findBestMatch(referent, lang)
            if (curatedOnReferent != null) {
                return curatedOnReferent
            }

            if (context.ordinalIndex != null) {
                return when (lang) {
                    "Hindi" -> "पिछले बिंदु (\"$referent\") के बारे में: इसका मुख्य सार यही है कि यह पूरे विषय में एक व्यावहारिक चरण या विकल्प के रूप में काम करता है। यदि आप चाहें कि मैं इसके किस पहलू (कैसे काम करता है, उदाहरण, या सीमाएँ) पर बात करूँ, तो बस बताइए।"
                    "Hinglish" -> "Point #${if (context.ordinalIndex == -1) "last" else context.ordinalIndex} (\"$referent\") ko simple shabdon mein dekhein toh ye is topic ka ek core hissa hai. Abhi live Gemini offline hai, par agar tum iska koi exact detail ya text share karo toh hum us par focus karke baat kar sakte hain."
                    else -> "Expanding on that point — \"$referent\": that piece highlights one of the key mechanisms/trade-offs in what we were just looking at. Live Gemini is offline right now for a full deep dive, though tell me which angle of \"$referent\" you want to unpack (how it works, an example, or downsides)."
                }
            }

            // Anaphora follow-up anchored on active topic (e.g. "What are its disadvantages?")
            val lower = userMessage.lowercase(Locale.ROOT)
            if (lower.contains("disadvantage") || lower.contains("limitation") || lower.contains("downside") ||
                lower.contains("cons") || lower.contains("nuksan") || lower.contains("kamzor")
            ) {
                val curatedActive = SemanticKnowledgeRetriever.findBestMatch(referent, lang)
                return when (lang) {
                    "Hindi" -> "\"$referent\" की सीमाएँ या नुकसान देखने के लिए संदर्भ, लागत और व्यावहारिक बाधाओं पर ध्यान देना ज़रूरी है। अभी लाइव कनेक्शन न होने से मैं नए तथ्य नहीं खींच पा रहा—यदि कोई खास पहलू मन में है तो बताओ।"
                    "Hinglish" -> "\"$referent\" ke downsides ya limitations context aur use-case par depend karte hain (jaise cost, complexity, ya reliability trade-offs). Abhi live Gemini connect nahi hai, par agar tum apna exact use-case batao toh hum trade-offs weigh kar sakte hain."
                    else -> {
                        val hint = curatedActive?.let { " Looking at $referent, common constraints usually involve complexity, cost, or edge-case trade-offs." } ?: ""
                        "Thinking through the downsides of \"$referent\": the main trade-offs usually come down to practical constraints, cost, or edge-case limitations.$hint Live Gemini isn't connected for a full breakdown right now—share which constraint matters most to you and we can weigh it."
                    }
                }
            }
        }

        // 3. User correction acknowledgment offline
        if (context.transition == DialogueTransition.USER_CORRECTION && !context.correctionOverride.isNullOrBlank()) {
            val target = context.correctionOverride
            val curatedCorrected = SemanticKnowledgeRetriever.findBestMatch(target, lang)
            if (curatedCorrected != null) return curatedCorrected
        }

        // 4. Topic return offline check
        if (context.transition == DialogueTransition.TOPIC_RETURN && !context.priorTopicAnchor.isNullOrBlank()) {
            val curatedAnchor = SemanticKnowledgeRetriever.findBestMatch(context.priorTopicAnchor, lang)
            if (curatedAnchor != null) return curatedAnchor
        }

        return null
    }

    private fun extractActiveTopic(
        priorUsers: List<ConversationMessage>,
        lastAssistantText: String?
    ): String? {
        val candidateUser = priorUsers.lastOrNull { msg ->
            val low = msg.text.lowercase(Locale.ROOT).trim()
            val words = low.split(Regex("\\s+")).count { it.isNotBlank() }
            words >= 2 &&
                !isStandaloneGreeting(low) &&
                !UniversalKnowledgeEngine.isAdaptiveFollowUpCommand(low, emptyList()) &&
                detectOrdinalIndex(low) == null &&
                !anaphoraMarkers.any { low == it }
        }
        if (candidateUser != null) return candidateUser.text.trim().take(120)

        val assistantFirstSentence = lastAssistantText
            ?.replace(Regex("""\n+"""), " ")
            ?.split(Regex("""(?<=[.!?।])\s+"""))
            ?.firstOrNull { it.trim().length >= 8 }
            ?.trim()
            ?.take(120)
        return assistantFirstSentence
    }

    private fun extractCorrectionTarget(trimmed: String, lower: String): String? {
        val patterns = listOf(
            Regex("""(?i)(?:actually[,]?\s+i\s+meant|i\s+meant|sorry[,]?\s+i\s+meant)\s+([^.!?\n]+?)(?:,\s*not\s+.+)?$"""),
            Regex("""(?i)(?:actually[,]?\s+no[,:]?\s*)?(?:let['’]?s\s+)?(?:switch|change|move)\s+(?:to|over\s+to)\s+([^.!?\n]+?)(?:\s+instead)?$"""),
            Regex("""(?i)not\s+[a-z0-9\s]{2,25},\s*(?:i meant\s+)?([a-z0-9][^.?!\n]{2,60})$"""),
            Regex("""(?i)(?:mera matlab|main)\s+([a-z0-9\s]{2,45})\s+(?:tha|ke baare mein)""")
        )
        for (p in patterns) {
            val m = p.find(trimmed)
            if (m != null) {
                val target = m.groupValues[1].trim().trimEnd('.', '?', '!')
                if (target.length >= 2) return target
            }
        }
        if (correctionTriggers.any { lower.startsWith(it) }) {
            return trimmed.take(80)
        }
        return null
    }

    private fun findMatchingPriorTopic(trimmed: String, priorUsers: List<ConversationMessage>): String? {
        val queryTokens = trimmed.lowercase(Locale.ROOT)
            .split(Regex("""[^a-z0-9\u0900-\u097F]+"""))
            .filter { it.length >= 4 && it !in setOf("going", "back", "earlier", "topic", "talked", "about", "returning", "pehle", "wapas") }
            .toSet()

        if (queryTokens.isNotEmpty()) {
            val matched = priorUsers.lastOrNull { msg ->
                val low = msg.text.lowercase(Locale.ROOT)
                queryTokens.any { low.contains(it) }
            }
            if (matched != null) return matched.text.trim().take(120)
        }
        return null
    }

    private fun buildCarryoverSummary(priorTurns: List<ConversationMessage>): String? {
        if (priorTurns.size <= 10) return null
        val olderUserTurns = priorTurns.dropLast(10)
            .filter { it.sender.equals("user", ignoreCase = true) && it.text.length >= 8 }
            .takeLast(3)
        if (olderUserTurns.isEmpty()) return null
        return olderUserTurns.joinToString(" | ") { it.text.replace("\n", " ").trim().take(65) }
    }

    private fun isStandaloneGreeting(lower: String): Boolean {
        val clean = lower.trimEnd('!', '.', '?', ' ')
        return clean in setOf(
            "hi", "hey", "hello", "yo", "sup", "ok", "okay", "thanks", "thank you",
            "namaste", "gm", "gn", "cool", "nice"
        )
    }
}
