package com.example.domain.knowledge

import com.example.data.model.ConversationMessage
import com.example.domain.ai.AiTaskCategory
import com.example.domain.ai.OfflineKnowledgeBase
import com.example.domain.research.ResearchDomain
import com.example.domain.research.ResearchPlan
import java.util.Locale

/**
 * Fine-grained 20-domain Universal Knowledge taxonomy mapped cleanly onto
 * existing [KnowledgeField] and [ResearchDomain] without duplicating pipelines.
 */
enum class KnowledgeDomain(
    val id: Int,
    val title: String,
    val mappedField: KnowledgeField,
    val mappedResearchDomain: ResearchDomain,
    val rigorRule: String
) {
    SCIENCE_PHYSICS(
        id = 1,
        title = "Science & Physics",
        mappedField = KnowledgeField.SCIENCE_AND_NATURE,
        mappedResearchDomain = ResearchDomain.SCIENCE_TECH,
        rigorRule = "State governing physical laws/units clearly, distinguish classical vs relativistic/quantum regimes, and separate empirical consensus from open hypotheses."
    ),
    CHEMISTRY_BIOLOGY(
        id = 2,
        title = "Chemistry & Biology",
        mappedField = KnowledgeField.SCIENCE_AND_NATURE,
        mappedResearchDomain = ResearchDomain.ACADEMIC,
        rigorRule = "Explain molecular/cellular mechanisms step-by-step (reactants, enzymes, pathways, alleles) accurately without oversimplifying causation."
    ),
    MATHEMATICS_STATISTICS(
        id = 3,
        title = "Mathematics & Statistics",
        mappedField = KnowledgeField.MATHEMATICS_AND_EDUCATION,
        mappedResearchDomain = ResearchDomain.ACADEMIC,
        rigorRule = "Define assumptions/domains, show exact formulas and symbolic steps, distinguish correlation from causation, and verify numerical consistency."
    ),
    CS_PROGRAMMING(
        id = 4,
        title = "Computer Science & Programming",
        mappedField = KnowledgeField.TECHNOLOGY_AND_ENGINEERING,
        mappedResearchDomain = ResearchDomain.SCIENCE_TECH,
        rigorRule = "Focus on exact algorithmic invariants, time/space complexity, memory/concurrency semantics, and verified idiomatic patterns."
    ),
    AI_MACHINE_LEARNING(
        id = 5,
        title = "Artificial Intelligence & Machine Learning",
        mappedField = KnowledgeField.TECHNOLOGY_AND_ENGINEERING,
        mappedResearchDomain = ResearchDomain.SCIENCE_TECH,
        rigorRule = "Explain probabilistic architectures (transformers, attention, loss, training/inference) realistically, including hallucination risks and capability limits."
    ),
    HISTORY_CIVILIZATIONS(
        id = 6,
        title = "History & Civilizations",
        mappedField = KnowledgeField.HISTORY_AND_CIVILISATIONS,
        mappedResearchDomain = ResearchDomain.HISTORICAL,
        rigorRule = "Maintain chronological accuracy, distinguish archaeological/primary records from legend, and note competing historiographical explanations."
    ),
    GEOGRAPHY_WORLD_AFFAIRS(
        id = 7,
        title = "Geography & World Affairs",
        mappedField = KnowledgeField.GEOGRAPHY_AND_EARTH,
        mappedResearchDomain = ResearchDomain.CURRENT_AFFAIRS,
        rigorRule = "Describe physical landforms, climate belts, and sovereign borders neutrally and accurately."
    ),
    ECONOMICS_FINANCE(
        id = 8,
        title = "Economics & Finance Education",
        mappedField = KnowledgeField.POLITICS_ECONOMICS_SOCIETY,
        mappedResearchDomain = ResearchDomain.BUSINESS_ECONOMICS,
        rigorRule = "Explain economic mechanisms, incentives, and trade-offs neutrally; provide financial education only—never promise guaranteed investment returns."
    ),
    POLITICS_GOVERNANCE(
        id = 9,
        title = "Politics, Government & Public Policy",
        mappedField = KnowledgeField.POLITICS_ECONOMICS_SOCIETY,
        mappedResearchDomain = ResearchDomain.POLITICS_POLICY,
        rigorRule = "Present institutional structures, policy mechanisms, and major viewpoints neutrally without partisan bias."
    ),
    LAW_CONSTITUTIONAL(
        id = 10,
        title = "Law & Constitutional Concepts",
        mappedField = KnowledgeField.POLITICS_ECONOMICS_SOCIETY,
        mappedResearchDomain = ResearchDomain.LEGAL_CIVIC,
        rigorRule = "Clarify jurisdiction, distinguish statutory/constitutional principles from disputes, and note this is legal education—not formal legal advice."
    ),
    PHILOSOPHY_LOGIC(
        id = 11,
        title = "Philosophy & Logic",
        mappedField = KnowledgeField.CULTURE_RELIGION_HUMANITY,
        mappedResearchDomain = ResearchDomain.ACADEMIC,
        rigorRule = "Reconstruct arguments charitably, highlight premises vs conclusions and logical fallacies, and compare schools of thought fairly."
    ),
    PSYCHOLOGY_BEHAVIOR(
        id = 12,
        title = "Psychology & Human Behavior",
        mappedField = KnowledgeField.CULTURE_RELIGION_HUMANITY,
        mappedResearchDomain = ResearchDomain.ACADEMIC,
        rigorRule = "Ground behavioral insights in empirical cognitive science rather than pop-psychology myths; distinguish correlation and individual variance."
    ),
    MEDICINE_HEALTH_EDUCATION(
        id = 13,
        title = "Medicine & Health Education",
        mappedField = KnowledgeField.MEDICINE_AND_HEALTH,
        mappedResearchDomain = ResearchDomain.HEALTH_MEDICAL,
        rigorRule = "Offer strictly evidence-based educational physiology/pathology; NEVER diagnose, prescribe dosages, or replace a clinician; advise emergency care for red-flag symptoms."
    ),
    ENGINEERING_TECHNOLOGY(
        id = 14,
        title = "Engineering & Technology",
        mappedField = KnowledgeField.TECHNOLOGY_AND_ENGINEERING,
        mappedResearchDomain = ResearchDomain.SCIENCE_TECH,
        rigorRule = "Connect physical constraints (materials, thermodynamics, efficiency, safety margins) directly to real-world system trade-offs."
    ),
    SPACE_ASTRONOMY(
        id = 15,
        title = "Space, Astronomy & Astrophysics",
        mappedField = KnowledgeField.SPACE_FUTURE_UNSOLVED,
        mappedResearchDomain = ResearchDomain.SCIENCE_TECH,
        rigorRule = "Separate established orbital/astrophysical observations from speculative theories; state astronomical scales clearly."
    ),
    ENVIRONMENT_CLIMATE(
        id = 16,
        title = "Environment & Climate",
        mappedField = KnowledgeField.GEOGRAPHY_AND_EARTH,
        mappedResearchDomain = ResearchDomain.SCIENCE_TECH,
        rigorRule = "Explain radiative forcing, biogeochemical cycles, and ecosystems accurately while distinguishing long-term climate trends from short-term weather."
    ),
    LITERATURE_LANGUAGE_CULTURE(
        id = 17,
        title = "Literature, Language & Culture",
        mappedField = KnowledgeField.CULTURE_RELIGION_HUMANITY,
        mappedResearchDomain = ResearchDomain.ACADEMIC,
        rigorRule = "Analyze literary structure, linguistic roots, historical context, and cultural traditions with nuance and respect."
    ),
    BUSINESS_ENTREPRENEURSHIP(
        id = 18,
        title = "Business & Entrepreneurship",
        mappedField = KnowledgeField.POLITICS_ECONOMICS_SOCIETY,
        mappedResearchDomain = ResearchDomain.BUSINESS_ECONOMICS,
        rigorRule = "Focus on unit economics, distribution, operational constraints, and execution trade-offs rather than motivational clichés."
    ),
    EDUCATION_ACADEMIC(
        id = 19,
        title = "Education & Academic Subjects",
        mappedField = KnowledgeField.MATHEMATICS_AND_EDUCATION,
        mappedResearchDomain = ResearchDomain.ACADEMIC,
        rigorRule = "Use scaffolded pedagogy, clear definitions, worked examples, and active comprehension checks tailored to the learner."
    ),
    EVERYDAY_PRACTICAL(
        id = 20,
        title = "Everyday Practical Knowledge",
        mappedField = KnowledgeField.EVERYDAY_AND_PRACTICAL,
        mappedResearchDomain = ResearchDomain.GENERAL_STATIC,
        rigorRule = "Deliver safe, immediately actionable steps grounded in real-world constraints and common failure modes to avoid."
    )
}

enum class QuestionType(val label: String) {
    DIRECT_FACTUAL("Direct Factual"),
    WHY_OR_HOW_MECHANISM("Why / How Mechanism"),
    COMPARATIVE("Comparative / Trade-off"),
    HYPOTHETICAL_SCENARIO("Hypothetical / Counterfactual"),
    MULTI_PART("Multi-Part Question"),
    FALSE_PREMISE("False Premise / Misconception"),
    AMBIGUOUS("Ambiguous / Underspecified"),
    ADAPTIVE_FOLLOWUP("Adaptive Explanation Follow-Up"),
    QUANTITATIVE_SCIENTIFIC("Quantitative / Scientific Calculation"),
    PRACTICAL_APPLICATION("Practical How-To / Application")
}

data class FalsePremiseAnalysis(
    val hasFalsePremise: Boolean,
    val topic: String,
    val correctionSummary: String
)

data class AdaptiveFollowUpDirective(
    val isAdaptiveFollowUp: Boolean,
    val requestedDepth: KnowledgeDepth? = null,
    val requestedStyles: Set<ExplanationStyle> = emptySet(),
    val anchorTopicQuery: String? = null,
    val languageOverride: String? = null
)

data class KnowledgeQueryAnalysis(
    val originalQuery: String,
    val effectiveTopicQuery: String,
    val primaryDomain: KnowledgeDomain,
    val secondaryDomains: List<KnowledgeDomain>,
    val legacyField: KnowledgeField,
    val questionType: QuestionType,
    val targetDepth: KnowledgeDepth,
    val styleModifiers: Set<ExplanationStyle>,
    val subTopics: List<String>,
    val crossSubjectLinks: List<ThematicLink>,
    val falsePremise: FalsePremiseAnalysis?,
    val followUpDirective: AdaptiveFollowUpDirective,
    val suggestedLanguageOverride: String? = followUpDirective.languageOverride,
    val isCybersecurityEducation: Boolean = false
) {
    fun buildPromptDirective(includeFullPedagogy: Boolean = true): String {
        val sb = StringBuilder()

        if (falsePremise?.hasFalsePremise == true) {
            sb.appendLine("FALSE PREMISE CORRECTION PROTOCOL (MANDATORY):")
            sb.appendLine("- The user's question embeds a factual misconception (${falsePremise.topic}).")
            sb.appendLine("- Politely, respectfully, and directly clarify the true fact BEFORE explaining the real mechanism—never validate or build upon the false premise.")
            sb.appendLine("- Core correction cue: ${falsePremise.correctionSummary}")
            sb.appendLine()
        }

        if (followUpDirective.isAdaptiveFollowUp) {
            sb.appendLine("ADAPTIVE FOLLOW-UP CONTINUITY:")
            if (!followUpDirective.anchorTopicQuery.isNullOrBlank()) {
                sb.appendLine("- Stay anchored on the prior topic: \"${followUpDirective.anchorTopicQuery.take(140)}\".")
            }
            if (followUpDirective.languageOverride != null) {
                sb.appendLine("- Output language override requested: respond in natural ${followUpDirective.languageOverride}.")
            }
        }

        if (isCybersecurityEducation) {
            sb.appendLine("CYBERSECURITY EDUCATION BOUNDARY (DEFENSIVE ONLY):")
            sb.appendLine("- Explain defensive security principles (encryption, least privilege, Zero Trust, MFA, input sanitization) strictly for educational defense—never provide exploit payloads.")
            sb.appendLine()
        }

        if (includeFullPedagogy) {
            val crossFieldList = if (secondaryDomains.isNotEmpty()) {
                " | Interdisciplinary intersections: ${secondaryDomains.joinToString(", ") { it.title }}"
            } else ""

            sb.appendLine("UNIVERSAL KNOWLEDGE ARCHITECTURE:")
            val domainLabel = if (isCybersecurityEducation) "${primaryDomain.title} (Cybersecurity Education)" else primaryDomain.title
            sb.appendLine("- Primary Domain: $domainLabel [Field: ${legacyField.title}]$crossFieldList")
            sb.appendLine("- Question Type: ${questionType.label} | Depth: ${targetDepth.levelName} (${targetDepth.description})")
            val effectiveRigor = if (isCybersecurityEducation) {
                "DEFENSIVE ONLY: Focus on defensive cybersecurity principles (encryption, least privilege, Zero Trust, MFA, input sanitization) strictly for educational defense—never provide exploit payloads."
            } else {
                primaryDomain.rigorRule
            }
            sb.appendLine("- Domain Rigor: $effectiveRigor")

            when (questionType) {
                QuestionType.DIRECT_FACTUAL ->
                    sb.appendLine("- Format: State the verified direct answer in sentence 1, then add brief essential context without padding.")
                QuestionType.WHY_OR_HOW_MECHANISM ->
                    sb.appendLine("- Format: Break down core cause/principle -> step-by-step mechanism -> concrete real-world effect.")
                QuestionType.COMPARATIVE ->
                    sb.appendLine("- Format: Compare along explicit dimensions (mechanism, strengths, limitations, best-fit context), then conclude cleanly.")
                QuestionType.HYPOTHETICAL_SCENARIO ->
                    sb.appendLine("- Format: State physical/logical assumptions explicitly, trace likely consequences rigorously, and distinguish established constraints from speculation.")
                QuestionType.MULTI_PART ->
                    sb.appendLine("- Format: Answer every distinct part sequentially so nothing is dropped: ${subTopics.joinToString(" | ")}")
                QuestionType.QUANTITATIVE_SCIENTIFIC ->
                    sb.appendLine("- Format: State governing equation + units, show substitutions, verify dimensional consistency, and double-check arithmetic.")
                QuestionType.AMBIGUOUS ->
                    sb.appendLine("- Format: Briefly state the most likely interpretation or ask 1 targeted clarifying question.")
                QuestionType.PRACTICAL_APPLICATION ->
                    sb.appendLine("- Format: Give concrete, ordered, actionable steps and call out common pitfalls.")
                QuestionType.FALSE_PREMISE, QuestionType.ADAPTIVE_FOLLOWUP -> Unit
            }

            if (styleModifiers.isNotEmpty()) {
                sb.appendLine("- Requested Style Adaptation(s):")
                styleModifiers.forEach { style ->
                    sb.appendLine("  * ${style.label}: ${style.instruction}")
                }
            }

            if (crossSubjectLinks.isNotEmpty() && ExplanationStyle.SHORTER !in styleModifiers) {
                sb.appendLine("- Relevant Cross-Subject Link (weave naturally only if it adds insight): ${crossSubjectLinks.first().narrativeLink}")
            }

            sb.appendLine("- Epistemic Honesty: Distinguish verified consensus from hypothesis; never invent dates, formulas, citations, or fake certainty; admit limits plainly (e.g., NISQ hardware noise in quantum computing, probabilistic hallucinations in LLMs).")
        }

        return sb.toString().trim()
    }
}

/**
 * Central Universal Knowledge Engine unifying 20-domain classification, question-type
 * decomposition, false-premise detection, adaptive follow-up resolution, and offline synthesis.
 */
object UniversalKnowledgeEngine {

    private val adaptiveShortCommands = listOf(
        "make it shorter", "shorter", "keep it short", "in short", "briefly", "summarize that", "too long", "chhota karo", "short mein batao",
        "explain like i am a beginner", "explain like i'm a beginner", "for a beginner", "like i am five", "like i am 5", "eli5", "simple language", "simply explain",
        "explain in depth", "go deeper", "deep dive", "more detail", "more details", "detailed explanation", "detail mein batao",
        "give me a real-world example", "real-world example", "real world example", "give an example", "example do", "udaaharan",
        "explain in hinglish", "in hinglish", "hinglish mein", "hinglish me",
        "explain in hindi", "in hindi", "hindi mein", "hindi me",
        "compare these two concepts", "compare these two", "compare both", "compare them",
        "teach me step by step", "step by step", "step-by-step", "steps mein batao",
        "test my understanding", "quiz me", "ask me a question", "test me on this",
        "give me a practical application", "practical application", "how is this used in real life", "real life use"
    )

    fun isAdaptiveFollowUpCommand(query: String, recentMessages: List<ConversationMessage>): Boolean {
        if (recentMessages.none { it.text.isNotBlank() }) return false
        val lower = query.lowercase(Locale.ROOT).trim().trimEnd('.', '!', '?')
        val wordCount = lower.split(Regex("\\s+")).count { it.isNotBlank() }
        if (wordCount > 12) return false
        return adaptiveShortCommands.any { lower == it || lower.contains(it) }
    }

    fun analyzeQuery(
        query: String,
        recentMessages: List<ConversationMessage> = emptyList(),
        taskCategory: AiTaskCategory? = null,
        researchPlan: ResearchPlan? = null
    ): KnowledgeQueryAnalysis {
        val trimmed = query.trim()
        val lower = trimmed.lowercase(Locale.ROOT)
        val styles = KnowledgeDepth.resolveStyles(trimmed)
        val followUp = resolveAdaptiveFollowUp(trimmed, styles, recentMessages)
        val effectiveTopicQuery = followUp.anchorTopicQuery
            ?.takeIf { followUp.isAdaptiveFollowUp && it.isNotBlank() }
            ?: trimmed

        val domain = detectDomain(effectiveTopicQuery, taskCategory)
        val secondary = detectSecondaryDomains(effectiveTopicQuery, domain)
        val legacyField = KnowledgeField.detectField(effectiveTopicQuery).let { detected ->
            // Prefer stronger 20-domain mapping when legacy field fell back generically
            if (detected == KnowledgeField.SCIENCE_AND_NATURE && domain.mappedField != KnowledgeField.SCIENCE_AND_NATURE) {
                domain.mappedField
            } else {
                detected
            }
        }
        val falsePremise = detectFalsePremise(effectiveTopicQuery)
        val subTopics = extractSubTopics(trimmed)
        val depth = followUp.requestedDepth ?: KnowledgeDepth.resolveDepth(trimmed, recentMessages)
        val questionType = classifyQuestionType(
            lower = lower,
            hasFalsePremise = falsePremise?.hasFalsePremise == true,
            isAdaptiveFollowUp = followUp.isAdaptiveFollowUp,
            subTopics = subTopics,
            taskCategory = taskCategory
        )
        val isCybersecurity = isCybersecurityQuery(effectiveTopicQuery)
        val links = CrossSubjectConnector.findRelevantLinks(effectiveTopicQuery, legacyField)

        return KnowledgeQueryAnalysis(
            originalQuery = trimmed,
            effectiveTopicQuery = effectiveTopicQuery,
            primaryDomain = domain,
            secondaryDomains = secondary,
            legacyField = legacyField,
            questionType = questionType,
            targetDepth = depth,
            styleModifiers = styles,
            subTopics = subTopics,
            crossSubjectLinks = links,
            falsePremise = falsePremise,
            followUpDirective = followUp,
            isCybersecurityEducation = isCybersecurity
        )
    }

    fun isCybersecurityQuery(query: String): Boolean {
        val lower = query.lowercase(Locale.ROOT)
        return hasAny(
            lower,
            "cybersecurity", "cyber security", "phishing", "ransomware", "zero trust", "zero-trust",
            "sql injection", "multi-factor authentication", "mfa", "two-factor", "passkey",
            "encryption", "aes-256", "tls handshake", "firewall", "malware", "defense in depth",
            "साइबर सुरक्षा", "एन्क्रिप्शन", "फ़िशिंग"
        )
    }

    fun detectDomain(query: String, taskCategory: AiTaskCategory? = null): KnowledgeDomain {
        val lower = query.lowercase(Locale.ROOT).trim()

        // Explicit priority checks across all 20 domains (most specific technical/professional first)
        if (isCybersecurityQuery(lower)) {
            return KnowledgeDomain.CS_PROGRAMMING
        }

        if (taskCategory == AiTaskCategory.PROGRAMMING_CODE ||
            hasAny(lower, "kotlin", "python", "java ", "javascript", "typescript", "c++", "rust ", "algorithm", "data structure", "big o", "binary search", "compiler", "operating system", "concurrency", "coroutine", "database", "sql", "ram ", "storage", "ssd", "programming", "software engineering", "api ")
        ) {
            return KnowledgeDomain.CS_PROGRAMMING
        }

        if (hasAny(lower, "artificial intelligence", "machine learning", "deep learning", "neural network", "transformer", "large language model", "llm", "gradient descent", "backpropagation", "hallucination", "generative ai", "reinforcement learning", "rag ", "आर्टिफिशियल", "न्यूरल")
        ) {
            return KnowledgeDomain.AI_MACHINE_LEARNING
        }

        if (taskCategory == AiTaskCategory.MATHEMATICS ||
            hasAny(lower, "calculate", "solve", "equation", "quadratic", "derivative", "integral", "calculus", "algebra", "trigonometry", "sin(", "cos(", "tan(", "logarithm", "probability", "permutation", "combination", "statistics", "standard deviation", "variance", "median", "mean of", "bayes", "matrix", "eigenvalue", "pythagoras", "hypotenuse", "factorial", "percent", "गणित", "समीकरण", "कैलकुलस")
        ) {
            return KnowledgeDomain.MATHEMATICS_STATISTICS
        }

        if (hasAny(lower, "vaccine", "mrna", "antibody", "antibodies", "immune", "disease", "symptom", "anatomy", "heart", "cardiac", "circulatory", "diabetes", "hypertension", "infection", "virus", "bacteria", "antibiotic", "vitamin c", "diagnosis", "clinical", "medical", "nutrition", "रोग", "रक्त", "परिसंचरण", "शरीर")
        ) {
            return KnowledgeDomain.MEDICINE_HEALTH_EDUCATION
        }

        if (hasAny(lower, "psychology", "cognitive bias", "confirmation bias", "dopamine", "placebo", "conditioning", "habit loop", "behavior", "behaviour", "memory bias", "attention span", "cognitive dissonance", "freud", "emotional regulation", "mental model", "10% of their brain", "10% of brain", "ten percent of their brain")
        ) {
            return KnowledgeDomain.PSYCHOLOGY_BEHAVIOR
        }

        if (hasAny(lower, "philosophy", "logic", "fallacy", "syllogism", "epistemology", "stoicism", "existentialism", "utilitarianism", "kant", "socrates", "plato", "aristotle", "advaita", "vedanta", "madhyamaka", "upanishad", "ética", "ethics", "paradox", "दर्शन")
        ) {
            return KnowledgeDomain.PHILOSOPHY_LOGIC
        }

        if (hasAny(lower, "constitution", "fundamental rights", "basic structure", "supreme court", "high court", "jurisdiction", "statute", "tort law", "contract law", "habeas corpus", "due process", "writ petition", "judicial review", "article 21", "ambedkar", "legal", "संविधान") ||
            Regex("""\bpetition\b""").containsMatchIn(lower)
        ) {
            return KnowledgeDomain.LAW_CONSTITUTIONAL
        }

        if (hasAny(lower, "inflation", "gdp", "central bank", "monetary policy", "fiscal policy", "repo rate", "rbi", "federal reserve", "compound interest", "supply and demand", "microeconomics", "macroeconomics", "bond yield", "opportunity cost", "recession", "tariff", "अर्थव्यवस्था", "मौद्रिक", "रेपो रेट")
        ) {
            return KnowledgeDomain.ECONOMICS_FINANCE
        }

        if (hasAny(lower, "startup", "business model", "unit economics", "moat", "product-market fit", "margin", "entrepreneurship", "bootstrapping", "venture capital", "pricing strategy", "customer acquisition", "cac", "ltv")
        ) {
            return KnowledgeDomain.BUSINESS_ENTREPRENEURSHIP
        }

        if (hasAny(lower, "democracy", "parliament", "federalism", "geopolitics", "public policy", "sovereignty", "election", "united nations", "foreign policy", "cabinet", "governance", "treaty", "sanctions")
        ) {
            return KnowledgeDomain.POLITICS_GOVERNANCE
        }

        if (hasAny(lower, "black hole", "event horizon", "hawking radiation", "fermi paradox", "exoplanet", "galaxy", "big bang", "dark matter", "dark energy", "orbit", "isro", "nasa", "chandrayaan", "gaganyaan", "moon", "sun revolve", "solar system", "astrophysics", "cosmos", "अंतरिक्ष", "ब्रह्मांड", "चंद्रयान", "गगनयान")
        ) {
            return KnowledgeDomain.SPACE_ASTRONOMY
        }

        if (hasAny(lower, "climate change", "greenhouse", "global warming", "carbon cycle", "biodiversity", "ecosystem", "deforestation", "ocean acidification", "ozone", "renewable energy", "paris agreement", "ecology", "sustainability")
        ) {
            return KnowledgeDomain.ENVIRONMENT_CLIMATE
        }

        if (hasAny(lower, "semiconductor", "transistor", "chip", "lithography", "moore's law", "quantum computing", "qubit", "internal combustion", "bridge", "aerodynamics", "robotics", "battery", "solid-state", "solar panel", "electric motor")
        ) {
            return KnowledgeDomain.ENGINEERING_TECHNOLOGY
        }

        if (hasAny(lower, "chemistry", "atom", "molecule", "periodic table", "covalent", "ionic", "acid", "base", "ph ", "stoichiometry", "catalyst", "photosynthesis", "dna", "rna", "genetics", "evolution", "natural selection", "cell division", "mitosis", "enzyme", "प्रकाश संश्लेषण", "डीएनए")
        ) {
            return KnowledgeDomain.CHEMISTRY_BIOLOGY
        }

        if (hasAny(lower, "physics", "relativity", "gravity", "rayleigh", "wavelength", "photon", "quantum", "entropy", "thermodynamics", "newton", "momentum", "kinetic energy", "ohm", "electromagnetism", "wave", "sky appear", "sky blue", "sunset", "आकाश", "तरंगदैर्घ्य")
        ) {
            return KnowledgeDomain.SCIENCE_PHYSICS
        }

        if (hasAny(lower, "history", "empire", "dynasty", "civilisation", "civilization", "world war", "maurya", "gupta", "maratha", "indus valley", "harappa", "mohenjo", "ashoka", "shivaji", "roman", "renaissance", "industrial revolution", "cold war", "french revolution", "इतिहास", "सभ्यता", "साम्राज्य")
        ) {
            return KnowledgeDomain.HISTORY_CIVILIZATIONS
        }

        if (hasAny(lower, "geography", "plate tectonics", "himalaya", "river", "ganga", "continent", "monsoon", "mountain", "earthquake", "volcano", "latitude", "equator", "ocean current", "border", "capital of", "भूगोल", "नदी", "राजधानी")
        ) {
            return KnowledgeDomain.GEOGRAPHY_WORLD_AFFAIRS
        }

        if (hasAny(lower, "literature", "poetry", "novel", "shakespeare", "kalidasa", "metaphor", "linguistics", "etymology", "grammar", "syntax", "religion", "mythology", "gita", "vedas", "buddhism", "hinduism", "culture", "saitya", "साहित्य", "धर्म")
        ) {
            return KnowledgeDomain.LITERATURE_LANGUAGE_CULTURE
        }

        if (hasAny(lower, "study", "exam", "memorize", "spaced repetition", "flashcard", "curriculum", "syllabus", "homework", "pedagogy", "essay structure")
        ) {
            return KnowledgeDomain.EDUCATION_ACADEMIC
        }

        if (hasAny(lower, "recipe", "cooking", "maillard", "macronutrient", "productivity", "time management", "budgeting", "sleep hygiene", "stress management", "routine", "habit")
        ) {
            return KnowledgeDomain.EVERYDAY_PRACTICAL
        }

        return when (taskCategory) {
            AiTaskCategory.CURRENT_INFO -> KnowledgeDomain.GEOGRAPHY_WORLD_AFFAIRS
            else -> KnowledgeDomain.SCIENCE_PHYSICS
        }
    }

    private fun detectSecondaryDomains(query: String, primary: KnowledgeDomain): List<KnowledgeDomain> {
        val lower = query.lowercase(Locale.ROOT)
        val out = mutableListOf<KnowledgeDomain>()
        fun addIfNotPrimary(d: KnowledgeDomain) {
            if (d != primary && d !in out) out.add(d)
        }
        if (hasAny(lower, "quantum computing", "transistor", "semiconductor")) addIfNotPrimary(KnowledgeDomain.SCIENCE_PHYSICS)
        if (hasAny(lower, "ai ethics", "copyright", "regulation", "constitutional", "law")) addIfNotPrimary(KnowledgeDomain.LAW_CONSTITUTIONAL)
        if (hasAny(lower, "climate", "carbon", "energy")) addIfNotPrimary(KnowledgeDomain.ECONOMICS_FINANCE)
        if (hasAny(lower, "mrna", "vaccine", "dna")) addIfNotPrimary(KnowledgeDomain.CHEMISTRY_BIOLOGY)
        if (hasAny(lower, "bayes", "probability", "machine learning", "neural")) addIfNotPrimary(KnowledgeDomain.MATHEMATICS_STATISTICS)
        if (hasAny(lower, "river", "himalaya", "silk road", "colonial")) addIfNotPrimary(KnowledgeDomain.HISTORY_CIVILIZATIONS)
        if (hasAny(lower, "behavioral economics", "inflation psychology", "decision")) addIfNotPrimary(KnowledgeDomain.PSYCHOLOGY_BEHAVIOR)
        return out.take(2)
    }

    fun detectFalsePremise(query: String): FalsePremiseAnalysis? {
        val lower = query.lowercase(Locale.ROOT).trim()

        // 1. Geocentric false premise
        if ((lower.contains("sun revolve around the earth") || lower.contains("sun revolves around the earth") ||
                lower.contains("sun go around the earth") || lower.contains("sun goes around the earth") ||
                lower.contains("sun orbit the earth") || lower.contains("sun orbits the earth")) &&
            !lower.contains("not revolve") && !lower.contains("not orbit")
        ) {
            return FalsePremiseAnalysis(
                hasFalsePremise = true,
                topic = "Heliocentrism vs Geocentrism",
                correctionSummary = "The Sun does not revolve around Earth—Earth orbits the Sun (along with the other planets, ~149.6 million km away, 365.25 days per orbit), while Earth's 24-hour axial rotation creates the apparent daily motion of the Sun across our sky."
            )
        }

        // 2. 10% brain myth
        if ((lower.contains("10% of") || lower.contains("ten percent of")) && lower.contains("brain")) {
            return FalsePremiseAnalysis(
                hasFalsePremise = true,
                topic = "10% Brain Myth",
                correctionSummary = "Humans do NOT use only 10% of their brains. Functional neuroimaging (fMRI/PET) shows virtually the entire brain is metabolically active across the day—even during sleep—consuming ~20% of the body's resting energy."
            )
        }

        // 3. Antibiotics vs viruses
        if ((lower.contains("antibiotic") || lower.contains("antibiotics")) &&
            (lower.contains("virus") || lower.contains("viruses") || lower.contains("viral") || lower.contains("cold") || lower.contains("flu")) &&
            (lower.contains("cure") || lower.contains("kill") || lower.contains("treat") || lower.contains("work against") || lower.contains("why do"))
        ) {
            return FalsePremiseAnalysis(
                hasFalsePremise = true,
                topic = "Antibiotics vs Viral Infections",
                correctionSummary = "Antibiotics do NOT kill viruses (such as the common cold or influenza). Antibiotics target bacterial structures like peptidoglycan cell walls or bacterial ribosomes; taking antibiotics unnecessarily for viral illnesses offers zero benefit and drives antibiotic resistance."
            )
        }

        // 4. Flat Earth premise
        if (lower.contains("why is the earth flat") || lower.contains("proof the earth is flat") ||
            lower.contains("edge of the flat earth") || lower.contains("earth is flat")
        ) {
            return FalsePremiseAnalysis(
                hasFalsePremise = true,
                topic = "Earth's Shape (Oblate Spheroid)",
                correctionSummary = "Earth is not flat—it is an oblate spheroid (~12,742 km equatorial diameter). Multiple independent observations confirm this: ship hulls vanishing bottom-first over the horizon, varying star constellations with latitude, circular Earth shadows on the Moon during lunar eclipses, and direct orbital photography."
            )
        }

        // 5. Moon emitting light
        if ((lower.contains("moon emit") || lower.contains("moon produce") || lower.contains("moon shine on its own") ||
                lower.contains("light does the moon generate")) &&
            !lower.contains("not emit") && !lower.contains("does the moon emit")
        ) {
            return FalsePremiseAnalysis(
                hasFalsePremise = true,
                topic = "Moonlight Mechanism",
                correctionSummary = "The Moon does not generate its own visible light—moonlight is sunlight reflected off the Moon's dark silicate regolith (average albedo ~0.12)."
            )
        }

        // 6. Cold weather alone causes viruses
        if (lower.contains("cold weather causes flu") || lower.contains("being cold gives you a cold") ||
            lower.contains("wet hair causes cold") || lower.contains("rain directly causes fever")
        ) {
            return FalsePremiseAnalysis(
                hasFalsePremise = true,
                topic = "Pathogen vs Temperature Causation",
                correctionSummary = "Cold temperatures alone do not create colds or influenza—viral pathogens (rhinoviruses, influenza viruses) are required. Cold dry air mainly increases transmission indirectly via indoor crowding and slightly slower nasal mucosal clearance."
            )
        }

        // 7. Goldfish 3-second memory myth
        if (lower.contains("goldfish") && (lower.contains("3 second") || lower.contains("three second") || lower.contains("3-second"))) {
            return FalsePremiseAnalysis(
                hasFalsePremise = true,
                topic = "Goldfish Memory Span",
                correctionSummary = "Goldfish do not have a 3-second memory—controlled conditioning experiments show goldfish remember feeding cues, mazes, and acoustic signals for weeks to months."
            )
        }

        // 8. Great Wall visible from Moon myth
        if (lower.contains("great wall") && (lower.contains("moon") || lower.contains("naked eye from space"))) {
            return FalsePremiseAnalysis(
                hasFalsePremise = true,
                topic = "Visibility of Great Wall from Space",
                correctionSummary = "The Great Wall of China is not visible to the unaided human eye from the Moon—and is extremely difficult to spot even from low Earth orbit because it is only a few meters wide and matches surrounding stone tones."
            )
        }

        // 9. Vitamin C curing viral infections overnight
        if (lower.contains("vitamin c") && (lower.contains("cure") || lower.contains("eliminates")) &&
            (lower.contains("overnight") || lower.contains("covid") || lower.contains("virus immediately"))
        ) {
            return FalsePremiseAnalysis(
                hasFalsePremise = true,
                topic = "Vitamin C & Viral Illness",
                correctionSummary = "Vitamin C supports normal immune cell function, but high doses do not cure viral infections overnight; large clinical trials show routine supplementation has minimal impact on preventing colds in most people."
            )
        }

        // 10. Division by zero valid
        if (lower.contains("why does dividing by zero equal infinity") || lower.contains("prove 1/0 =") ||
            lower.contains("why is division by zero equal to")
        ) {
            return FalsePremiseAnalysis(
                hasFalsePremise = true,
                topic = "Division by Zero",
                correctionSummary = "In standard real and complex arithmetic, division by zero is undefined—not equal to infinity. If 1/0 = ∞ were treated as an ordinary number, arithmetic consistency collapses (allowing invalid proofs like 1 = 2)."
            )
        }

        // 11. Deoxygenated blood is blue myth (EN + HI/Hinglish)
        if ((lower.contains("blood") || lower.contains("khoon") || lower.contains("खून")) &&
            (lower.contains("blue") || lower.contains("neela") || lower.contains("नीला")) &&
            (lower.contains("vein") || lower.contains("oxygen") || lower.contains("nasa") || lower.contains("नस"))
        ) {
            return FalsePremiseAnalysis(
                hasFalsePremise = true,
                topic = "Color of Human Blood",
                correctionSummary = "Human blood is NEVER blue inside the body. Oxygen-rich blood is bright red and oxygen-poor venous blood is dark crimson red; veins look bluish through skin only because red wavelengths absorb while shorter blue wavelengths scatter back from subcutaneous tissue."
            )
        }

        // 12. Dark side of the Moon never sees sunlight
        if (lower.contains("dark side of the moon") &&
            (lower.contains("never gets sunlight") || lower.contains("always dark") || lower.contains("no sunlight") ||
                lower.contains("receive sunlight") || lower.contains("receives sunlight") ||
                lower.contains("get sunlight") || lower.contains("gets sunlight") ||
                lower.contains("permanently dark") || lower.contains("no light"))
        ) {
            return FalsePremiseAnalysis(
                hasFalsePremise = true,
                topic = "Far Side of the Moon Illumination",
                correctionSummary = "The 'far side' of the Moon receives just as much sunlight over a lunar month as the near side—it is unseen from Earth because of tidal locking (same ~27.3-day orbital and rotational period), not permanent darkness."
            )
        }

        // 13. Summer happens because Earth is closer to the Sun (EN + HI/Hinglish)
        if ((lower.contains("summer") || lower.contains("garmi") || lower.contains("गर्मी")) &&
            (lower.contains("closer to the sun") || lower.contains("closest to the sun") || lower.contains("suraj ke paas") || lower.contains("सूर्य के पास"))
        ) {
            return FalsePremiseAnalysis(
                hasFalsePremise = true,
                topic = "Cause of Earth's Seasons (Axial Tilt)",
                correctionSummary = "Earth's seasons are NOT caused by distance to the Sun—Earth's ~23.5° axial tilt changes the angle and duration of sunlight hitting each hemisphere (in fact, Earth reaches perihelion/closest approach in early January during Northern Hemisphere winter)."
            )
        }

        // 14. Sugar causes ADHD / clinical hyperactivity myth
        if (lower.contains("sugar") && (lower.contains("hyperactive") || lower.contains("adhd"))) {
            return FalsePremiseAnalysis(
                hasFalsePremise = true,
                topic = "Sugar and Childhood Hyperactivity",
                correctionSummary = "Double-blind controlled trials consistently find that dietary sugar does NOT cause hyperactivity or ADHD—perceived excitement at parties typically stems from social context and parent expectation bias."
            )
        }

        // 15. Microwave ovens make food radioactive myth
        if (lower.contains("microwave") && (lower.contains("radioactive") || lower.contains("nuclear radiation"))) {
            return FalsePremiseAnalysis(
                hasFalsePremise = true,
                topic = "Non-Ionizing Microwave Heating",
                correctionSummary = "Microwave ovens do NOT make food radioactive. They emit non-ionizing ~2.45 GHz electromagnetic waves that rotate polar water molecules to heat food via dielectric friction—lacking the energy to alter atomic nuclei or DNA."
            )
        }

        // 16. Hinglish / Hindi geocentric & 10% brain & flat earth checks
        val isHindiOrHinglishGeocentric = (lower.contains("suraj") || lower.contains("surya") || lower.contains("सूर्य") || lower.contains("सूरज")) &&
            (lower.contains("dharti") || lower.contains("prithvi") || lower.contains("पृथ्वी") || lower.contains("धरती")) &&
            (lower.contains("chakkar") || lower.contains("ghoom") || lower.contains("चारों ओर") || lower.contains("घूम"))
        val isHindiOrHinglishBrainMyth = (lower.contains("dimag") || lower.contains("dimaag") || lower.contains("दिमाग") || lower.contains("मस्तिष्क")) &&
            (lower.contains("10%") || lower.contains("10 percent") || lower.contains("10 प्रतिशत") || lower.contains("दस प्रतिशत"))
        val isHindiOrHinglishFlatEarth = (lower.contains("dharti") || lower.contains("prithvi") || lower.contains("पृथ्वी") || lower.contains("धरती")) &&
            (lower.contains("chapti") || lower.contains("flat") || lower.contains("चपटी"))

        if (isHindiOrHinglishGeocentric || isHindiOrHinglishBrainMyth || isHindiOrHinglishFlatEarth) {
            return FalsePremiseAnalysis(
                hasFalsePremise = true,
                topic = "Scientific Misconception Clarification",
                correctionSummary = "Verified science confirms Earth (an oblate spheroid) orbits the Sun (~149.6M km), and fMRI neuroimaging proves humans actively use virtually 100% of their brain—not just 10%."
            )
        }

        return null
    }

    private fun resolveAdaptiveFollowUp(
        trimmedQuery: String,
        styles: Set<ExplanationStyle>,
        recentMessages: List<ConversationMessage>
    ): AdaptiveFollowUpDirective {
        val isCmd = isAdaptiveFollowUpCommand(trimmedQuery, recentMessages)
        val langOverride = when {
            ExplanationStyle.HINGLISH_ADAPT in styles -> "Hinglish"
            ExplanationStyle.HINDI_ADAPT in styles -> "Hindi"
            else -> null
        }
        val lower = trimmedQuery.lowercase(Locale.ROOT)
        val depthOverride = when {
            hasAny(lower, "beginner", "like i am five", "like i am 5", "eli5", "simple", "shorter", "short", "brief") -> KnowledgeDepth.SIMPLE
            hasAny(lower, "in depth", "deep dive", "more detail", "detailed") -> KnowledgeDepth.ADVANCED
            else -> null
        }

        if (!isCmd) {
            return AdaptiveFollowUpDirective(
                isAdaptiveFollowUp = false,
                requestedDepth = depthOverride,
                requestedStyles = styles,
                languageOverride = langOverride
            )
        }

        // Find the most substantive prior user topic (skipping earlier short adaptive pivots)
        val priorUsers = recentMessages.filter { it.sender == "user" && it.text.isNotBlank() }
        val anchorUser = priorUsers.lastOrNull { msg ->
            !adaptiveShortCommands.any { msg.text.lowercase(Locale.ROOT).trim().contains(it) }
        } ?: recentMessages.lastOrNull { it.text.isNotBlank() }

        return AdaptiveFollowUpDirective(
            isAdaptiveFollowUp = true,
            requestedDepth = depthOverride,
            requestedStyles = styles,
            anchorTopicQuery = anchorUser?.text?.trim(),
            languageOverride = langOverride
        )
    }

    private fun extractSubTopics(trimmed: String): List<String> {
        val parts = trimmed.split(Regex("""\?\s+|;\s+|\band\s+also\b|\bsecondly\b|\bfinally\b""", RegexOption.IGNORE_CASE))
            .map { it.trim() }
            .filter { it.length >= 8 }
        return if (parts.size >= 2) parts.take(4) else emptyList()
    }

    private fun classifyQuestionType(
        lower: String,
        hasFalsePremise: Boolean,
        isAdaptiveFollowUp: Boolean,
        subTopics: List<String>,
        taskCategory: AiTaskCategory?
    ): QuestionType {
        if (hasFalsePremise) return QuestionType.FALSE_PREMISE
        if (isAdaptiveFollowUp) return QuestionType.ADAPTIVE_FOLLOWUP
        if (taskCategory == AiTaskCategory.MATHEMATICS) return QuestionType.QUANTITATIVE_SCIENTIFIC
        if (subTopics.size >= 2) return QuestionType.MULTI_PART
        if (hasAny(lower, "what if ", "suppose ", "hypothetically", "if the earth stopped", "if gravity doubled", "if there were no")) {
            return QuestionType.HYPOTHETICAL_SCENARIO
        }
        if (hasAny(lower, "compare ", " vs ", "versus", "difference between", "trade-off", "pros and cons")) {
            return QuestionType.COMPARATIVE
        }
        if (hasAny(lower, "how to ", "practical", "steps to ", "best way to ")) {
            return QuestionType.PRACTICAL_APPLICATION
        }
        if (lower.startsWith("why ") || lower.startsWith("how ") || lower.contains("how does ") || lower.contains("mechanism")) {
            return QuestionType.WHY_OR_HOW_MECHANISM
        }
        return QuestionType.DIRECT_FACTUAL
    }

    /**
     * Generates deterministic, honest local follow-up adaptations and false-premise
     * corrections when remote Gemini is offline or over budget.
     */
    fun buildOfflineKnowledgeAdaptation(
        analysis: KnowledgeQueryAnalysis,
        recentMessages: List<ConversationMessage>,
        effectiveLanguage: String,
        userName: String
    ): String? {
        // 1. Offline polite false-premise correction (always preferred over deflecting)
        if (analysis.falsePremise?.hasFalsePremise == true) {
            val correction = analysis.falsePremise.correctionSummary
            return when (effectiveLanguage) {
                "Hinglish" -> "Ek chhota fact check: $correction"
                "Hindi" -> "तथ्यात्मक स्पष्टीकरण: $correction"
                else -> "Actually, there's a common misconception in that question: $correction"
            }
        }

        if (!analysis.followUpDirective.isAdaptiveFollowUp) return null

        val lastAssistantReply = recentMessages.lastOrNull { it.sender != "user" && it.text.isNotBlank() }?.text?.trim()
        val anchorTopic = analysis.followUpDirective.anchorTopicQuery.orEmpty()
        val targetLang = analysis.suggestedLanguageOverride ?: effectiveLanguage

        // 2. "Make it shorter" -> concisely condense the previous assistant explanation
        if (ExplanationStyle.SHORTER in analysis.styleModifiers && !lastAssistantReply.isNullOrBlank()) {
            val sentences = lastAssistantReply
                .replace(Regex("""\n+"""), " ")
                .split(Regex("""(?<=[.!?।])\s+"""))
                .filter { it.isNotBlank() }
            val condensed = sentences.take(2).joinToString(" ")
            return when (targetLang) {
                "Hinglish" -> "Short mein: $condensed"
                "Hindi" -> "संक्षेप में: $condensed"
                else -> "In short: $condensed"
            }
        }

        // 3. "Explain in Hinglish / Hindi" or "Explain like I am a beginner" over a known anchor topic
        if (anchorTopic.isNotBlank()) {
            val topicMath = OfflineKnowledgeBase.evaluateMathQuery(anchorTopic, userName)
            val topicCurated = SemanticKnowledgeRetriever.findBestMatch(
                query = anchorTopic,
                languageCode = targetLang,
                preferredDomain = analysis.primaryDomain
            )

            if (ExplanationStyle.TEST_UNDERSTANDING in analysis.styleModifiers) {
                return when (targetLang) {
                    "Hinglish" -> "Quick check (${anchorTopic.take(70)}): Iska core mechanism ya main cause apne shabdon mein 1-2 lines mein kya bologe? Apna answer likho, main verify kar dunga."
                    "Hindi" -> "समझ की जाँच (${anchorTopic.take(70)}): इसका मुख्य कारण या सिद्धांत अपने शब्दों में 1-2 वाक्यों में बताएं, मैं उसकी समीक्षा करूँगा।"
                    else -> "Quick check on \"${anchorTopic.take(70)}\": In 1–2 sentences, what is the core mechanism or driving cause here, and why does it matter? Share your answer and I'll review it."
                }
            }

            if (topicCurated != null) {
                if (analysis.targetDepth == KnowledgeDepth.SIMPLE) {
                    val shortLines = topicCurated.lines().filter { it.isNotBlank() }.take(3).joinToString("\n\n")
                    return when (targetLang) {
                        "Hinglish" -> "Beginner breakdown:\n$shortLines"
                        "Hindi" -> "सरल समझ:\n$shortLines"
                        else -> "Beginner summary:\n$shortLines"
                    }
                }
                if (ExplanationStyle.STEP_BY_STEP in analysis.styleModifiers) {
                    return "Step-by-step breakdown:\n\n$topicCurated"
                }
                return topicCurated
            }

            if (topicMath != null) {
                return "Step-by-step review:\n$topicMath"
            }
        }

        return null
    }

    private fun hasAny(lower: String, vararg terms: String): Boolean {
        return terms.any { lower.contains(it) }
    }
}
