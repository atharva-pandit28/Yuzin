package com.example.domain.knowledge

object PedagogicalReasoningEngine {

    /**
     * Builds structured prompt guidelines for the Gemini model to ensure
     * pedagogical clarity, accurate depth adaptation, and cross-subject reasoning.
     */
    fun buildReasoningDirectives(
        query: String,
        precomputedAnalysis: KnowledgeQueryAnalysis? = null
    ): String {
        val analysis = precomputedAnalysis ?: UniversalKnowledgeEngine.analyzeQuery(query)
        val field = analysis.legacyField
        val depth = analysis.targetDepth
        val links = analysis.crossSubjectLinks

        val thematicPrompt = if (links.isNotEmpty()) {
            val link = links.first()
            "CROSS-DISCIPLINARY CONNECTION TO INTEGRATE IF RELEVANT: ${link.narrativeLink}\n"
        } else ""

        val fieldSpecificRule = when (field) {
            KnowledgeField.HISTORY_AND_CIVILISATIONS -> """
HISTORICAL RIGOR DIRECTIVES:
- Maintain chronological coherence (dates, eras, dynasties, treaties).
- For Indian history (Indus Valley, Vedic, Maurya, Gupta, Delhi Sultanate, Mughals, Marathas, British Raj, Independence): provide accurate names, capitals (e.g. Pataliputra, Raigad), strategic battles, and economic/administrative structures.
- Distinguish archaeological evidence and primary documentation from later mythological or polemical narratives.
- Acknowledge historiographical debates (e.g. causes of decline of civilisations, economic impact of colonial drain theory).
            """.trimIndent()

            KnowledgeField.GEOGRAPHY_AND_EARTH -> """
GEOGRAPHICAL PRECISION DIRECTIVES:
- Distinguish sovereign countries, administrative territories, and contested border regions neutrally and factually.
- For Indian geography: accurately reference river basins (Ganga, Brahmaputra, Godavari, Krishna), Western & Eastern Ghats, Deccan Plateau, and Thar Desert.
- Clearly explain spatial, geological (plate tectonics), and climatic dynamics (e.g. Monsoons, rain shadow zones).
            """.trimIndent()

            KnowledgeField.MEDICINE_AND_HEALTH -> """
HEALTH & MEDICAL BOUNDARY DIRECTIVES:
- Provide strictly evidence-based educational explanations of anatomy, physiology, and pathology.
- NEVER offer personalized clinical diagnoses, prescription dosages, or emergency advice.
- Frame all information educationally and include standard medical advisory guidance when discussing diseases or treatments.
            """.trimIndent()

            KnowledgeField.SCIENCE_AND_NATURE, KnowledgeField.SPACE_FUTURE_UNSOLVED -> """
SCIENTIFIC METHOD & COSMOLOGICAL DIRECTIVES:
- Distinguish empirically verified laws (e.g. General Relativity, Standard Model) from emerging experimental hypotheses (e.g. String Theory, Multiverse).
- Break down concepts into governing principles before diving into mathematical or technical nomenclature.
- When explaining unsolved questions (e.g. Dark Matter, Fermi Paradox, Origin of Life), present the leading scientific hypotheses objectively.
            """.trimIndent()

            KnowledgeField.POLITICS_ECONOMICS_SOCIETY -> """
SOCIO-ECONOMIC & GEOPOLITICAL DIRECTIVES:
- Explain both theoretical mechanics (supply/demand, fiscal vs monetary policy, constitutional checks and balances) and real-world empirical examples.
- Present major economic schools (Keynesian, Classical, Monetarist) neutrally with their respective trade-offs.
            """.trimIndent()

            KnowledgeField.CULTURE_RELIGION_HUMANITY -> """
CULTURAL & COMPARATIVE RELIGION DIRECTIVES:
- Treat all faith traditions, ancient mythologies, and philosophical schools with scholarly respect and neutrality.
- Accurately cite foundational texts (Upanishads, Tripitaka, Bhagavad Gita, Quran, Bible, Guru Granth Sahib) and core philosophical concepts.
            """.trimIndent()

            KnowledgeField.MATHEMATICS_AND_EDUCATION -> """
MATHEMATICAL & PROBLEM SOLVING DIRECTIVES:
- Provide step-by-step logical deductions for mathematical problems.
- State formulas explicitly and show work clearly so the user can follow along educationally.
            """.trimIndent()

            else -> ""
        }

        val universalDirectives = analysis.buildPromptDirective(includeFullPedagogy = true)

        return """
UNIVERSAL KNOWLEDGE REASONING DIRECTIVE:
PRIMARY DOMAIN: ${field.title} (${field.description})
TARGET PEDAGOGICAL DEPTH: ${depth.levelName} (${depth.description})

PEDAGOGICAL STRUCTURING MANDATE:
1. Core Thesis / Direct Answer First: Never deflect or stall. Deliver the substantive explanation immediately.
2. Structured Mechanism / Chronology: Explain how it functions, key milestones, or underlying logic.
3. Real-World Relevance & Causes/Consequences: Ground the explanation in observable reality.
$thematicPrompt
$universalDirectives
$fieldSpecificRule
        """.trimIndent()
    }
}
