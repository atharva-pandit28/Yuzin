package com.example.domain.knowledge

import com.example.domain.ai.OfflineKnowledgeBase
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.sqrt

/**
 * Pure-Kotlin, zero-dependency unified semantic & multilingual knowledge retrieval engine
 * indexing [WorldKnowledgeEngine.Entries], [ExtendedDomainKnowledgeCatalog.Entries],
 * non-duplicate curated entries from [OfflineKnowledgeBase], and owner-approved
 * Phase 25 Knowledge Library chunks.
 *
 * Combines:
 * 1. Word-boundary-safe exact & phrase keyword matching.
 * 2. Multilingual (English, Hinglish, Hindi) concept synonym expansion.
 * 3. Morphological root stemming + character 3-gram cosine similarity tie-breaking.
 * 4. Source reliability & publication recency ranking signals for Knowledge Library chunks.
 * 5. Strict minimum-confidence gating and owner isolation.
 */
object SemanticKnowledgeRetriever {

    data class IndexedEntry(
        val id: String,
        val field: KnowledgeField,
        val domain: KnowledgeDomain?,
        val keywords: List<String>,
        val semanticConcepts: List<String>,
        val english: String,
        val hinglish: String,
        val hindi: String
    ) {
        val searchTokens: Set<String> by lazy {
            (keywords + semanticConcepts)
                .flatMap { tokenizeNormalized(it) }
                .flatMap { expandSynonyms(it) }
                .toSet()
        }

        val trigramVector: Map<String, Float> by lazy {
            buildTrigramVector((keywords + semanticConcepts).joinToString(" "))
        }
    }

    data class RetrievalMatch(
        val entry: IndexedEntry,
        val score: Float,
        val matchedTerms: List<String>,
        val answerText: String
    )

    data class LibraryIndexedChunk(
        val chunkId: String,
        val docId: String,
        val ownerId: String,
        val sectionTitle: String,
        val content: String,
        val contentHashSha256: String,
        val domainTitle: String,
        val mappedDomain: KnowledgeDomain,
        val language: String,
        val sourceLabel: String,
        val authorOrPublisher: String? = null,
        val publicationDate: String? = null,
        val importDateMillis: Long = 0L,
        val keywords: List<String> = emptyList(),
        val confidenceScore: Float = 0.7f,
        val reliabilityScore: Float = 0.7f,
        val isApprovedAndPublished: Boolean = true,
        val documentTitle: String = sectionTitle,
        val ordinal: Int = 0,
        val parentSummaryExcerpt: String? = null,
        val collectionId: String = "general_library"
    ) {
        val searchTokens: Set<String> by lazy {
            (listOf(documentTitle, sectionTitle, domainTitle) + keywords + listOf(content.take(1200)))
                .flatMap { tokenizeNormalized(it) }
                .flatMap { expandSynonyms(it) }
                .toSet()
        }

        val rawTerms: List<String> by lazy {
            tokenizeNormalized("$documentTitle $sectionTitle ${keywords.joinToString(" ")} $content")
        }

        val trigramVector: Map<String, Float> by lazy {
            buildTrigramVector("$documentTitle $sectionTitle ${keywords.joinToString(" ")} ${content.take(500)}")
        }
    }

    data class LibraryRetrievalMatch(
        val chunk: LibraryIndexedChunk,
        val score: Float,
        val matchedTerms: List<String>,
        val attributionLine: String,
        val parentContext: com.example.domain.knowledge.rag.ParentContextExpansion? = null,
        val rrfUsed: Boolean = false
    )

    private val libraryChunksByOwner = ConcurrentHashMap<String, List<LibraryIndexedChunk>>()

    private val STOP_WORDS = setOf(
        "the", "is", "are", "was", "were", "what", "why", "how", "when", "where", "who",
        "which", "explain", "tell", "about", "define", "give", "with", "from", "into",
        "that", "this", "these", "those", "does", "did", "can", "could", "would", "should",
        "between", "difference", "and", "for", "your", "you", "please", "simply", "detail",
        "kya", "hai", "hain", "kaise", "kyun", "batao", "bataiye", "samjhao", "bare",
        "baare", "mein", "aur", "par", "se", "ko", "ka", "ki", "ke", "क्या", "है", "कैसे",
        "क्यों", "बताओ", "बताइए", "समझाओ", "बारे", "में", "और"
    )

    // Bilingual concept expansion map (English <-> Hindi / Hinglish / Conceptual Synonyms)
    private val CONCEPT_SYNONYMS: Map<String, Set<String>> = buildMap {
        fun group(vararg terms: String) {
            val set = terms.toSet()
            terms.forEach { t -> put(t, set) }
        }
        group("cybersecurity", "security", "साइबर", "सुरक्षा")
        group("encryption", "cryptography", "tls", "https", "एन्क्रिप्शन")
        group("calculus", "differentiation", "integration", "कैलकुलस", "अवकलन", "समाकलन")
        group("derivative", "slope", "tangent")
        group("bayes", "bayesian", "बेयस")
        group("probability", "likelihood", "संभाव्यता")
        group("quantum", "wavefunction", "क्वांटम")
        group("cosmology", "cosmos", "universe", "ब्रह्मांड")
        group("acid", "अम्ल")
        group("base", "क्षार")
        group("diabetes", "insulin", "glucose", "मधुमेह")
        group("hypertension", "रक्तचाप")
        group("antibiotic", "anti-bacterial", "एंटीबायोटिक")
        group("bacteria", "microbiology", "जीवाणु")
        group("vaccine", "immunization", "वैक्सीन", "टीका")
        group("immunity", "antibody", "antibodies", "प्रतिरक्षा")
        group("transformer", "attention", "ट्रांसफॉर्मर")
        group("backpropagation", "gradient", "बैकप्रोपेगेशन")
        group("renaissance", "पुनर्जागरण")
        group("monsoon", "rainfall", "मानसून", "वर्षा")
        group("compounding", "compound", "चक्रवृद्धि")
        group("investment", "investing", "mutual", "निवेश")
        group("federalism", "संघवाद")
        group("parliamentary", "संसदीय")
        group("constitution", "constitutional", "संविधान")
        group("fallacy", "fallacies", "तर्क")
        group("bias", "heuristic", "पूर्वाग्रह")
        group("habit", "आदत")
        group("battery", "batteries", "बैटरी")
        group("solar", "photovoltaic", "सौर")
        group("biodiversity", "ecosystem", "विविधता", "पारिस्थितिकी")
        group("literature", "poetics", "साहित्य")
        group("metaphor", "अलंकार")
        group("startup", "स्टार्टअप")
        group("nutrition", "macronutrient", "पोषण")
        group("sleep", "circadian", "melatonin", "नींद")
        group("sky", "aasman", "aakash", "आसमान", "आकाश")
        group("blue", "neela", "neeli", "नीला")
        group("sunset", "sunrise", "सूर्यास्त")
        group("ram", "volatile", "रैम")
        group("storage", "ssd", "hdd", "स्टोरेज")
        group("dna", "genetics", "डीएनए", "आनुवंशिकी")
        group("internet", "tcp", "dns", "इंटरनेट")
        group("democracy", "लोकतंत्र")
        group("gravity", "gravitational", "गुरुत्वाकर्षण")
        group("relativity", "सापेक्षता")
        group("inflation", "मुद्रास्फीति")
        group("heart", "cardiac", "हृदय")
        group("semiconductor", "silicon", "transistor", "सेमीकंडक्टर")
        group("evolution", "darwin", "विकासवाद")
        group("earthquake", "tectonic", "भूकंप")
        group("indus", "harappa", "mohenjo", "सिंधु", "हड़प्पा")
        group("maurya", "ashoka", "chandragupta", "मौर्य", "अशोक")
        group("maratha", "shivaji", "मराठा", "शिवाजी")
        group("rome", "roman", "रोमन")
        group("photosynthesis", "chlorophyll", "calvin", "प्रकाश", "संश्लेषण", "prakash", "sanshleshan")
        group("chloroplast", "thylakoid", "stroma", "क्लोरोप्लास्ट")
        group("mitosis", "somatic", "prophase", "metaphase", "anaphase", "telophase", "माइटोसिस", "समसूत्री")
        group("meiosis", "gamete", "haploid", "मीओसिस", "अर्धसूत्री")
        group("respiration", "atp", "glycolysis", "mitochondria", "श्वसन")
        group("enzyme", "catalyst", "substrate", "एंजाइम")
        group("cell", "cellular", "organelle", "कोशिका")
        group("neutron", "proton", "electron", "atom", "atomic", "परमाणु")
        group("voltage", "current", "resistance", "ohm", "वोल्टेज", "विद्युत")
        group("algorithm", "complexity", "sorting", "search", "एल्गोरिदम")
        group("neural", "perceptron", "backprop", "weights", "न्यूरल")
        group("retrieval", "rag", "chunking", "indexing", "embedding", "पुनर्प्राप्ति")
        group("stages", "phases", "steps", "चरण", "charan")
        group("advantage", "advantages", "benefit", "benefits", "fayde", "लाभ", "फायदे")
        group("disadvantage", "disadvantages", "limitation", "limitations", "nuksan", "सीमाएं", "नुकसान")
        group("boiling", "evaporation", "vaporization", "क्वथनांक")
        group("temperature", "celsius", "kelvin", "तापमान")
        group("water", "h2o", "aqueous", "पानी", "जल")
    }

    // Scientific identifiers, acronyms, chemical notations, and biological terms kept intact from stemming
    internal val PRESERVED_SCIENTIFIC_TERMS: Set<String> = setOf(
        "dna", "mrna", "rna", "atp", "adp", "nadph", "crispr", "cas9", "co2", "h2o",
        "o2", "n2", "ph", "tcp", "udp", "dns", "http", "https", "tls", "ssl", "api",
        "rest", "json", "jsonl", "csv", "pdf", "docx", "cpu", "gpu", "ram", "ssd",
        "ai", "ml", "llm", "rag", "nlp", "rrf", "bm25", "mrr", "ndcg", "mitosis",
        "meiosis", "photosynthesis", "osmosis", "entropy", "enthalpy", "quicksort",
        "mergesort", "isro", "nasa", "rbi", "who", "icmr", "cdc", "fda"
    )

    // Metadata for OfflineKnowledgeBase curated keys not already in WorldKnowledgeEngine
    private val curatedMetadata: Map<String, Pair<List<String>, List<String>>> = mapOf(
        "jarvis_lore" to (
            listOf("jarvis", "j.a.r.v.i.s", "iron man", "tony stark", "stark industries", "avengers", "जार्विस") to
                listOf("vision", "paul bettany", "malibu", "suit avionics")
            ),
        "arc_reactor" to (
            listOf("arc reactor", "आर्क रिएक्टर") to
                listOf("stark", "palladium", "fusion core", "tokamak", "iron man")
            ),
        "speed_of_light" to (
            listOf("speed of light", "light speed", "299792458", "प्रकाश की गति") to
                listOf("photon", "causality", "vacuum", "relativity", "cosmic limit")
            ),
        "quantum_computing" to (
            listOf("quantum computing", "quantum computer", "qubit", "qubits", "superposition", "entanglement", "क्वांटम कंप्यूटिंग") to
                listOf("quantum gate", "hadamard", "cryptography", "nisq")
            ),
        "mrna_vaccine" to (
            listOf("mrna", "mrna vaccine", "vaccine", "vaccines", "वैक्सीन", "टीका") to
                listOf("lipid nanoparticle", "spike protein", "antibodies", "immune memory", "immunization")
            ),
        "photosynthesis" to (
            listOf("photosynthesis", "chlorophyll", "calvin cycle", "प्रकाश संश्लेषण") to
                listOf("glucose", "sunlight", "carbon dioxide", "thylakoid", "plant energy")
            ),
        "artificial_intelligence" to (
            listOf("artificial intelligence", "machine learning", "deep learning", "what is ai", "आर्टिफिशियल इंटेलिजेंस") to
                listOf("rlhf", "neural network", "pattern synthesis", "cognitive")
            ),
        "black_holes" to (
            listOf("black hole", "black holes", "event horizon", "hawking radiation", "schwarzschild", "ब्लैक होल") to
                listOf("singularity", "gravitational collapse", "spacetime")
            ),
        "binary_search" to (
            listOf("binary search", "o(log n)", "बाइनरी सर्च") to
                listOf("sorted array", "divide and conquer", "midpoint", "algorithm")
            ),
        "dependency_injection" to (
            listOf("dependency injection", "inversion of control", "डिपेंडेंसी") to
                listOf("decoupling", "testability", "constructor injection", "architecture")
            ),
        "relativity" to (
            listOf("relativity", "special relativity", "general relativity", "time dilation", "e=mc2", "einstein", "सापेक्षता") to
                listOf("inertial frame", "spacetime curvature", "mass energy equivalence")
            ),
        "crispr_technology" to (
            listOf("crispr", "cas9", "gene editing", "genome editing") to
                listOf("guide rna", "pam sequence", "dna cleavage", "molecular biology")
            ),
        "thermodynamics" to (
            listOf("thermodynamics", "laws of thermodynamics", "entropy", "absolute zero", "ऊष्मागतिकी") to
                listOf("heat engine", "conservation of energy", "kelvin", "disorder")
            ),
        "nuclear_fusion" to (
            listOf("nuclear fusion", "tokamak", "stellarator", "deuterium", "tritium", "परमाणु संलयन") to
                listOf("plasma", "coulomb barrier", "clean fusion", "mass defect")
            ),
        "rest_api" to (
            listOf("rest api", "restful", "http method", "stateless api") to
                listOf("get", "post", "put", "delete", "json", "endpoint", "client server")
            ),
        "android_architecture" to (
            listOf("android architecture", "how android works", "android runtime", "binder ipc") to
                listOf("linux kernel", "android os layers", "dex bytecode", "hardware abstraction layer")
            ),
        "blockchain" to (
            listOf("blockchain", "distributed ledger", "proof of work", "proof of stake", "sha-256 ledger") to
                listOf("decentralized", "cryptographic hash", "consensus", "bitcoin")
            ),
        "human_brain" to (
            listOf("human brain", "neuroscience", "neuroplasticity", "synaptic", "मानव मस्तिष्क") to
                listOf("86 billion neurons", "action potential", "dopamine", "serotonin", "gaba")
            ),
        "stoicism" to (
            listOf("stoicism", "marcus aurelius", "epictetus", "seneca", "dichotomy of control", "stoic") to
                listOf("amor fati", "hellenistic philosophy", "equanimity")
            ),
        "stress_management" to (
            listOf("stress management", "manage stress", "physiological sigh", "burnout", "तनाव प्रबंधन") to
                listOf("locus of control", "cortisol", "anxiety relief", "overwhelmed")
            ),
        "world_war_3" to (
            listOf("world war 3", "world war iii", "ww3", "wwiii", "तीसरा विश्व युद्ध") to
                listOf("mutually assured destruction", "nuclear deterrence", "hypersonic")
            ),
        "world_war_2" to (
            listOf("world war 2", "world war ii", "ww2", "wwii", "stalingrad", "d-day", "दूसरा विश्व युद्ध") to
                listOf("allied powers", "axis powers", "hiroshima", "united nations")
            ),
        "world_war_1" to (
            listOf("world war 1", "world war i", "ww1", "wwi", "franz ferdinand", "versailles", "पहला विश्व युद्ध") to
                listOf("trench warfare", "great war", "armistice")
            ),
        "gravity_mechanics" to (
            listOf("gravity", "gravitational waves", "ligo", "गुरुत्वाकर्षण") to
                listOf("newtonian gravity", "inverse square", "geodesics")
            ),
        "climate_change" to (
            listOf("climate change", "global warming", "greenhouse effect", "जलवायु परिवर्तन") to
                listOf("carbon dioxide", "methane", "polar ice", "sea level", "renewable energy")
            ),
        "bermuda_triangle" to (
            listOf("bermuda triangle", "devil's triangle", "devils triangle", "बरमूडा ट्रायंगल") to
                listOf("miami", "puerto rico", "gulf stream", "atlantic ocean", "ships", "aircraft", "disappearances", "supernatural")
            )
    )

    private val timeSensitiveRejectMarkers = listOf(
        "2025", "2026", "2027", "today", "latest", "breaking", "yesterday",
        "clinical trial", "stock price", "protest", "cjp", "verdict", "live score"
    )

    private val unifiedIndex: List<IndexedEntry> by lazy {
        val seenIds = mutableSetOf<String>()
        val entries = mutableListOf<IndexedEntry>()

        // 1. ExtendedDomainKnowledgeCatalog (covers all 20 domains + Cybersecurity)
        for (item in ExtendedDomainKnowledgeCatalog.Entries) {
            if (seenIds.add(item.id)) {
                entries.add(
                    IndexedEntry(
                        id = item.id,
                        field = item.field,
                        domain = item.domain,
                        keywords = item.keywords,
                        semanticConcepts = item.semanticConcepts,
                        english = item.english,
                        hinglish = item.hinglish,
                        hindi = item.hindi
                    )
                )
            }
        }

        // 2. WorldKnowledgeEngine entries
        for (item in WorldKnowledgeEngine.Entries) {
            if (seenIds.add(item.id)) {
                entries.add(
                    IndexedEntry(
                        id = item.id,
                        field = item.field,
                        domain = mapFieldToDomain(item.field),
                        keywords = item.keywords,
                        semanticConcepts = emptyList(),
                        english = item.english,
                        hinglish = item.hinglish,
                        hindi = item.hindi
                    )
                )
            }
        }

        // 3. OfflineKnowledgeBase unique curated entries (no duplicated entries)
        for ((key, topic) in OfflineKnowledgeBase.getCuratedTopics()) {
            if (seenIds.add(key)) {
                val (kw, concepts) = curatedMetadata[key] ?: (listOf(key.replace('_', ' ')) to emptyList())
                entries.add(
                    IndexedEntry(
                        id = key,
                        field = inferFieldForCuratedKey(key),
                        domain = inferDomainForCuratedKey(key),
                        keywords = kw,
                        semanticConcepts = concepts,
                        english = topic.english,
                        hinglish = topic.hinglish,
                        hindi = topic.hindi
                    )
                )
            }
        }

        entries
    }

    fun getIndexedEntriesCount(): Int = unifiedIndex.size

    fun updateApprovedLibraryChunks(ownerId: String, chunks: List<LibraryIndexedChunk>) {
        val key = ownerId.ifBlank { "local_user" }
        val clean = chunks.filter { it.isApprovedAndPublished && it.ownerId == key && it.content.isNotBlank() }
        if (clean.isEmpty()) {
            libraryChunksByOwner.remove(key)
        } else {
            libraryChunksByOwner[key] = clean
        }
        com.example.domain.knowledge.rag.HybridRagEngine.clearCacheForOwner(key)
    }

    fun clearApprovedLibraryChunks(ownerId: String? = null) {
        if (ownerId == null) {
            libraryChunksByOwner.clear()
            com.example.domain.knowledge.rag.HybridRagEngine.clearAllCaches()
        } else {
            val key = ownerId.ifBlank { "local_user" }
            libraryChunksByOwner.remove(key)
            com.example.domain.knowledge.rag.HybridRagEngine.clearCacheForOwner(key)
        }
    }

    fun getApprovedLibraryChunksCount(ownerId: String = "local_user"): Int =
        libraryChunksByOwner[ownerId.ifBlank { "local_user" }]?.size ?: 0

    fun getApprovedLibraryChunksForOwner(ownerId: String = "local_user"): List<LibraryIndexedChunk> =
        libraryChunksByOwner[ownerId.ifBlank { "local_user" }].orEmpty()

    suspend fun searchLibraryHybrid(
        query: String,
        ownerId: String = "local_user",
        languageCode: String = "English",
        subQueries: List<String> = listOf(query),
        preferredDomain: KnowledgeDomain? = null,
        config: com.example.domain.knowledge.rag.RagRetrievalConfig = com.example.domain.knowledge.rag.HybridRagEngine.getConfig(),
        embeddingProvider: com.example.domain.knowledge.rag.EmbeddingProvider = com.example.domain.knowledge.rag.HybridRagEngine.getEmbeddingProvider()
    ): Pair<List<LibraryRetrievalMatch>, com.example.domain.knowledge.rag.RetrievalDiagnosticsSummary> {
        val key = ownerId.ifBlank { "local_user" }
        val chunks = libraryChunksByOwner[key].orEmpty()
        return com.example.domain.knowledge.rag.HybridRagEngine.searchHybrid(
            query = query,
            subQueries = subQueries,
            ownerId = key,
            chunks = chunks,
            languageCode = languageCode,
            preferredDomain = preferredDomain,
            config = config,
            embeddingProvider = embeddingProvider
        )
    }

    fun searchLibraryChunks(
        query: String,
        ownerId: String = "local_user",
        languageCode: String = "English",
        limit: Int = 3,
        preferredDomain: KnowledgeDomain? = null,
        collectionId: String? = null
    ): List<LibraryRetrievalMatch> {
        val key = ownerId.ifBlank { "local_user" }
        val baseChunks = libraryChunksByOwner[key].orEmpty()
        val chunks = if (!collectionId.isNullOrBlank() && collectionId != "All") {
            baseChunks.filter { it.collectionId.equals(collectionId, ignoreCase = true) }
        } else {
            baseChunks
        }
        if (chunks.isEmpty() || query.isBlank()) return emptyList()
        val cfg = com.example.domain.knowledge.rag.HybridRagEngine.getConfig().copy(topK = limit).normalized()
        return com.example.domain.knowledge.rag.HybridRagEngine.searchHybridSync(
            query = query,
            subQueries = RagSubQueryHelper.buildSubQueries(query),
            ownerId = key,
            chunks = chunks,
            languageCode = languageCode,
            preferredDomain = preferredDomain,
            config = cfg
        ).first
    }

    private object RagSubQueryHelper {
        fun buildSubQueries(query: String): List<String> =
            com.example.domain.knowledge.rag.RagQueryUnderstander.decomposeMultiSubjectQueries(query)
                .ifEmpty { listOf(query) }
    }

    // Legacy fallback scorer kept only for direct reference compatibility if ever inspected
    @Suppress("unused")
    private fun legacySearchLibraryChunks(
        query: String,
        ownerId: String = "local_user",
        languageCode: String = "English",
        limit: Int = 3,
        preferredDomain: KnowledgeDomain? = null
    ): List<LibraryRetrievalMatch> {
        val key = ownerId.ifBlank { "local_user" }
        val chunks = libraryChunksByOwner[key].orEmpty()
        if (chunks.isEmpty() || query.isBlank()) return emptyList()

        val lower = query.trim().lowercase(Locale.ROOT)
        val queryTokens = tokenizeNormalized(lower)
        if (queryTokens.isEmpty()) return emptyList()
        val queryTrigrams = buildTrigramVector(lower)
        val currentYear = Calendar.getInstance().get(Calendar.YEAR)

        val candidates = mutableListOf<LibraryRetrievalMatch>()
        for (chunk in chunks) {
            var keywordScore = 0f
            val matchedTerms = mutableListOf<String>()
            val contentLower = chunk.content.lowercase(Locale.ROOT)
            val titleLower = chunk.sectionTitle.lowercase(Locale.ROOT)

            if (titleLower.length >= 4 && lower.contains(titleLower)) {
                keywordScore += 4.5f
                matchedTerms.add(chunk.sectionTitle)
            }
            for (kw in chunk.keywords) {
                val kwLower = kw.lowercase(Locale.ROOT)
                val hit = if (kwLower.length <= 4 && kwLower.all { it.isLetterOrDigit() }) {
                    Regex("""\b${Regex.escape(kwLower)}\b""").containsMatchIn(lower)
                } else {
                    lower.contains(kwLower)
                }
                if (hit) {
                    keywordScore += 2.8f
                    matchedTerms.add(kw)
                }
            }

            var tokenHits = 0
            for (qt in queryTokens) {
                val syns = expandSynonyms(qt)
                if (qt in chunk.searchTokens || syns.any { it in chunk.searchTokens }) {
                    tokenHits++
                    matchedTerms.add(qt)
                } else if (contentLower.contains(qt)) {
                    tokenHits++
                    matchedTerms.add(qt)
                }
            }

            val trigramSim = cosineSimilarity(queryTrigrams, chunk.trigramVector)
            if (keywordScore == 0f && tokenHits < 2 && trigramSim < 0.35f) continue

            var total = keywordScore + (tokenHits * 1.65f) + (trigramSim * 3.0f)
            total += (chunk.reliabilityScore.coerceIn(0f, 1f) * 1.4f)
            total += (chunk.confidenceScore.coerceIn(0f, 1f) * 0.9f)
            if (preferredDomain != null && chunk.mappedDomain == preferredDomain) {
                total += 0.9f
            }
            if (chunk.language.equals(languageCode, ignoreCase = true)) {
                total += 0.5f
            }
            val pubYear = Regex("""\b(19\d{2}|20[0-3]\d)\b""").find(chunk.publicationDate.orEmpty())?.value?.toIntOrNull()
            if (pubYear != null) {
                val age = (currentYear - pubYear).coerceAtLeast(0)
                total += when {
                    age <= 1 -> 0.6f
                    age <= 3 -> 0.3f
                    age >= 6 -> -0.5f
                    else -> 0f
                }
            }

            if (total >= 2.8f) {
                val authorPart = chunk.authorOrPublisher?.let { " | $it" }.orEmpty()
                val datePart = chunk.publicationDate?.let { " ($it)" }.orEmpty()
                val attr = "${chunk.sectionTitle} — ${chunk.sourceLabel}$authorPart$datePart [${chunk.domainTitle}]"
                candidates.add(
                    LibraryRetrievalMatch(
                        chunk = chunk,
                        score = total,
                        matchedTerms = matchedTerms.distinct().take(6),
                        attributionLine = attr
                    )
                )
            }
        }

        // Deduplicate by normalized hash & high token overlap before returning top N
        val deduped = mutableListOf<LibraryRetrievalMatch>()
        val seenHashes = mutableSetOf<String>()
        for (item in candidates.sortedByDescending { it.score }) {
            if (!seenHashes.add(item.chunk.contentHashSha256)) continue
            val isNearDup = deduped.any { prev ->
                val a = prev.chunk.searchTokens
                val b = item.chunk.searchTokens
                if (a.isEmpty() || b.isEmpty()) false
                else (a.intersect(b).size.toFloat() / maxOf(a.size, b.size).toFloat()) >= 0.86f
            }
            if (!isNearDup) {
                deduped.add(item)
                if (deduped.size >= limit) break
            }
        }
        return deduped
    }

    fun findBestMatch(
        query: String,
        languageCode: String = "English",
        preferredDomain: KnowledgeDomain? = null
    ): String? {
        return searchRanked(query, languageCode, limit = 1, preferredDomain = preferredDomain)
            .firstOrNull()
            ?.answerText
    }

    fun searchRanked(
        query: String,
        languageCode: String = "English",
        limit: Int = 3,
        preferredDomain: KnowledgeDomain? = null
    ): List<RetrievalMatch> {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return emptyList()
        val lower = trimmed.lowercase(Locale.ROOT)

        // Do not hijack time-sensitive current affairs / breaking news queries with static encyclopedic notes
        if (timeSensitiveRejectMarkers.any { lower.contains(it) } &&
            !lower.contains("why is the sky") &&
            !lower.contains("what is")
        ) {
            return emptyList()
        }

        val isHindi = languageCode.equals("hindi", ignoreCase = true) || trimmed.any { it in '\u0900'..'\u097F' }
        val isHinglish = !isHindi && languageCode.equals("hinglish", ignoreCase = true)

        val queryTokens = tokenizeNormalized(lower)
        val expandedQueryTokens = queryTokens.flatMap { expandSynonyms(it) }.toSet()
        val queryTrigrams = buildTrigramVector(lower)

        val scored = mutableListOf<RetrievalMatch>()

        for (entry in unifiedIndex) {
            var keywordScore = 0f
            val matchedTerms = mutableListOf<String>()

            // 1. Direct keyword & bilingual phrase matching
            for (keyword in entry.keywords) {
                val kwLower = keyword.lowercase(Locale.ROOT)
                val directMatch = if (kwLower.length <= 4 && kwLower.all { it.isLetterOrDigit() }) {
                    Regex("""\b${Regex.escape(kwLower)}\b""").containsMatchIn(lower)
                } else {
                    lower.contains(kwLower)
                }
                if (directMatch) {
                    val wordCount = kwLower.split(' ').count { it.isNotBlank() }
                    val weight = wordCount * 3.0f + if (kwLower.length >= 8) 2.5f else 1.5f
                    keywordScore += weight
                    matchedTerms.add(keyword)
                } else {
                    val kwTokens = tokenizeNormalized(kwLower)
                    if (kwTokens.size in 2..3 && hasCompactBilingualTokenMatch(queryTokens, kwTokens)) {
                        keywordScore += kwTokens.size * 2.4f
                        matchedTerms.add(keyword)
                    }
                }
            }

            // 2. Semantic concept & bilingual synonym overlap
            var conceptHits = 0
            for (qt in queryTokens) {
                if (qt in entry.searchTokens) {
                    conceptHits++
                    matchedTerms.add(qt)
                } else {
                    val syns = expandSynonyms(qt)
                    if (syns.any { it in entry.searchTokens }) {
                        conceptHits++
                        matchedTerms.add(qt)
                    }
                }
            }
            // Extra check on raw expanded concepts against query tokens
            for (concept in entry.semanticConcepts) {
                val cLower = concept.lowercase(Locale.ROOT)
                if (cLower.contains(' ') && lower.contains(cLower)) {
                    conceptHits += 2
                    matchedTerms.add(concept)
                }
            }

            // 3. Character tri-gram cosine similarity (handles minor spelling/inflection variation)
            val trigramSim = cosineSimilarity(queryTrigrams, entry.trigramVector)

            // Guard against spurious single/generic-token matches when no direct keyword hit occurred
            if (keywordScore == 0f && conceptHits < 3 && trigramSim < 0.42f) {
                continue
            }

            var totalScore = keywordScore + (conceptHits * 1.45f) + (trigramSim * 3.0f)
            if (preferredDomain != null && entry.domain == preferredDomain) {
                totalScore += 0.8f
            }

            val requiredThreshold = if (keywordScore > 0f) 3.2f else 4.1f
            // Require clear semantic relevance confidence threshold
            if (totalScore >= requiredThreshold) {
                val text = when {
                    isHindi -> entry.hindi
                    isHinglish -> entry.hinglish
                    else -> entry.english
                }
                scored.add(
                    RetrievalMatch(
                        entry = entry,
                        score = totalScore,
                        matchedTerms = matchedTerms.distinct().take(6),
                        answerText = text
                    )
                )
            }
        }

        return scored.sortedByDescending { it.score }.take(limit)
    }

    internal fun tokenizeNormalized(text: String): List<String> {
        return text.lowercase(Locale.ROOT)
            .split(Regex("""[^a-z0-9\u0900-\u097F]+"""))
            .filter { it.length >= 2 && it !in STOP_WORDS }
            .map { stemToken(it) }
    }

    private fun stemToken(token: String): String {
        if (token in PRESERVED_SCIENTIFIC_TERMS || token.any { it in '\u0900'..'\u097F' } || token.length <= 4) {
            return token
        }
        return when {
            token.endsWith("ies") && token.length > 5 -> token.dropLast(3) + "y"
            token.endsWith("ing") && token.length > 6 -> token.dropLast(3)
            token.endsWith("tion") && token.length > 6 -> token.dropLast(3)
            token.endsWith("ment") && token.length > 6 -> token.dropLast(4)
            token.endsWith("es") && token.length > 5 -> token.dropLast(2)
            token.endsWith("s") && !token.endsWith("ss") && token.length > 4 -> token.dropLast(1)
            else -> token
        }
    }

    private fun hasCompactBilingualTokenMatch(
        queryTokens: List<String>,
        keywordTokens: List<String>
    ): Boolean {
        if (queryTokens.size < keywordTokens.size) return false
        val matchedPositions = mutableListOf<Int>()
        for (kt in keywordTokens) {
            val syns = expandSynonyms(kt)
            val pos = queryTokens.indexOfFirst { qt -> qt == kt || qt in syns }
            if (pos < 0) return false
            matchedPositions.add(pos)
        }
        val minPos = matchedPositions.minOrNull() ?: return false
        val maxPos = matchedPositions.maxOrNull() ?: return false
        return (maxPos - minPos) <= keywordTokens.size
    }

    internal fun expandSynonyms(token: String): Set<String> {
        val exact = CONCEPT_SYNONYMS[token]
        if (exact != null) return exact
        if (token in PRESERVED_SCIENTIFIC_TERMS) return setOf(token)
        // Also match if any synonym group shares a 5+ char prefix
        for ((k, group) in CONCEPT_SYNONYMS) {
            if (token.length >= 5 && k.length >= 5 && token.take(5) == k.take(5)) {
                return group + token
            }
        }
        return setOf(token)
    }

    internal fun buildTrigramVector(text: String): Map<String, Float> {
        val clean = text.lowercase(Locale.ROOT).replace(Regex("""\s+"""), " ").trim()
        if (clean.length < 3) return emptyMap()
        val counts = mutableMapOf<String, Float>()
        for (i in 0..clean.length - 3) {
            val tri = clean.substring(i, i + 3)
            if (tri.isNotBlank()) {
                counts[tri] = (counts[tri] ?: 0f) + 1f
            }
        }
        val norm = sqrt(counts.values.sumOf { (it * it).toDouble() }).toFloat()
        if (norm <= 0f) return emptyMap()
        return counts.mapValues { it.value / norm }
    }

    internal fun cosineSimilarity(a: Map<String, Float>, b: Map<String, Float>): Float {
        if (a.isEmpty() || b.isEmpty()) return 0f
        var sum = 0f
        val (smaller, larger) = if (a.size <= b.size) a to b else b to a
        for ((k, v) in smaller) {
            val ov = larger[k]
            if (ov != null) sum += v * ov
        }
        return sum
    }

    private fun mapFieldToDomain(field: KnowledgeField): KnowledgeDomain = when (field) {
        KnowledgeField.HISTORY_AND_CIVILISATIONS -> KnowledgeDomain.HISTORY_CIVILIZATIONS
        KnowledgeField.GEOGRAPHY_AND_EARTH -> KnowledgeDomain.GEOGRAPHY_WORLD_AFFAIRS
        KnowledgeField.SCIENCE_AND_NATURE -> KnowledgeDomain.SCIENCE_PHYSICS
        KnowledgeField.TECHNOLOGY_AND_ENGINEERING -> KnowledgeDomain.CS_PROGRAMMING
        KnowledgeField.POLITICS_ECONOMICS_SOCIETY -> KnowledgeDomain.POLITICS_GOVERNANCE
        KnowledgeField.CULTURE_RELIGION_HUMANITY -> KnowledgeDomain.LITERATURE_LANGUAGE_CULTURE
        KnowledgeField.MATHEMATICS_AND_EDUCATION -> KnowledgeDomain.MATHEMATICS_STATISTICS
        KnowledgeField.EVERYDAY_AND_PRACTICAL -> KnowledgeDomain.EVERYDAY_PRACTICAL
        KnowledgeField.MEDICINE_AND_HEALTH -> KnowledgeDomain.MEDICINE_HEALTH_EDUCATION
        KnowledgeField.SPACE_FUTURE_UNSOLVED -> KnowledgeDomain.SPACE_ASTRONOMY
    }

    private fun inferFieldForCuratedKey(key: String): KnowledgeField = when (key) {
        "world_war_1", "world_war_2", "world_war_3" -> KnowledgeField.HISTORY_AND_CIVILISATIONS
        "mrna_vaccine" -> KnowledgeField.MEDICINE_AND_HEALTH
        "black_holes", "speed_of_light" -> KnowledgeField.SPACE_FUTURE_UNSOLVED
        "photosynthesis", "crispr_technology", "thermodynamics", "relativity", "gravity_mechanics" -> KnowledgeField.SCIENCE_AND_NATURE
        "climate_change", "bermuda_triangle" -> KnowledgeField.GEOGRAPHY_AND_EARTH
        "quantum_computing", "artificial_intelligence", "binary_search", "dependency_injection",
        "rest_api", "android_architecture", "blockchain", "nuclear_fusion", "arc_reactor" -> KnowledgeField.TECHNOLOGY_AND_ENGINEERING
        "stoicism", "human_brain" -> KnowledgeField.CULTURE_RELIGION_HUMANITY
        else -> KnowledgeField.EVERYDAY_AND_PRACTICAL
    }

    private fun inferDomainForCuratedKey(key: String): KnowledgeDomain = when (key) {
        "world_war_1", "world_war_2", "world_war_3" -> KnowledgeDomain.HISTORY_CIVILIZATIONS
        "mrna_vaccine" -> KnowledgeDomain.MEDICINE_HEALTH_EDUCATION
        "black_holes" -> KnowledgeDomain.SPACE_ASTRONOMY
        "photosynthesis", "crispr_technology" -> KnowledgeDomain.CHEMISTRY_BIOLOGY
        "speed_of_light", "thermodynamics", "relativity", "gravity_mechanics" -> KnowledgeDomain.SCIENCE_PHYSICS
        "climate_change" -> KnowledgeDomain.ENVIRONMENT_CLIMATE
        "bermuda_triangle" -> KnowledgeDomain.GEOGRAPHY_WORLD_AFFAIRS
        "artificial_intelligence" -> KnowledgeDomain.AI_MACHINE_LEARNING
        "binary_search", "dependency_injection", "rest_api", "android_architecture", "blockchain" -> KnowledgeDomain.CS_PROGRAMMING
        "quantum_computing", "nuclear_fusion", "arc_reactor" -> KnowledgeDomain.ENGINEERING_TECHNOLOGY
        "stoicism" -> KnowledgeDomain.PHILOSOPHY_LOGIC
        "human_brain" -> KnowledgeDomain.PSYCHOLOGY_BEHAVIOR
        else -> KnowledgeDomain.EVERYDAY_PRACTICAL
    }
}
