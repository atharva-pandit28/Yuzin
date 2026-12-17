package com.example.domain.research

import com.example.domain.ai.GeminiApiService
import com.example.domain.knowledge.SemanticKnowledgeRetriever
import java.util.Locale
import java.util.UUID

object SourceSanitizer {
    private val injectionPatterns = listOf(
        Regex("""ignore\s+(?:all\s+)?(?:previous|prior|above)\s+instructions?""", RegexOption.IGNORE_CASE),
        Regex("""disregard\s+(?:all\s+)?(?:system|safety|developer)\s+(?:rules?|prompts?)""", RegexOption.IGNORE_CASE),
        Regex("""(?:new|override)\s+system\s+prompt""", RegexOption.IGNORE_CASE),
        Regex("""you\s+are\s+now\s+(?:an?|in)\s+(?:unrestricted|developer|admin)\s+mode""", RegexOption.IGNORE_CASE),
        Regex("""execute\s+(?:tool|command|shell|action)\s*[:=]""", RegexOption.IGNORE_CASE),
        Regex("""</?(?:system|assistant|tool_call|prompt)>""", RegexOption.IGNORE_CASE)
    )

    fun sanitizeUntrustedText(raw: String, maxLength: Int = 1100): Pair<String, Boolean> {
        var cleaned = raw.trim().replace(Regex("""\s+"""), " ")
        var detected = false
        for (pattern in injectionPatterns) {
            if (pattern.containsMatchIn(cleaned)) {
                detected = true
                cleaned = pattern.replace(cleaned, "[UNTRUSTED_INSTRUCTION_REMOVED]")
            }
        }
        return cleaned.take(maxLength).trim() to detected
    }
}

interface ResearchSourceAdapter {
    val adapterId: String
    val sourceType: ResearchSourceType
    val displayName: String
    val liveWebCapable: Boolean

    fun status(): RetrievalAdapterStatus

    suspend fun retrieve(
        ownerUid: String,
        query: String,
        maxResults: Int,
        nowMillis: Long
    ): AdapterRetrievalOutput
}

data class AdapterRetrievalOutput(
    val items: List<RetrievedSourceEvidence>,
    val summaryHint: String = "",
    val error: String? = null
)

class KnowledgeLibrarySourceAdapter : ResearchSourceAdapter {
    override val adapterId: String = "knowledge_library"
    override val sourceType: ResearchSourceType = ResearchSourceType.KNOWLEDGE_LIBRARY
    override val displayName: String = "Personal Knowledge Library"
    override val liveWebCapable: Boolean = false

    override fun status(): RetrievalAdapterStatus {
        return RetrievalAdapterStatus(
            adapterId = adapterId,
            sourceType = sourceType,
            displayName = displayName,
            configured = true,
            available = true,
            liveWebCapable = false,
            detail = "Owner-scoped hybrid RAG search over approved Knowledge Library chunks."
        )
    }

    override suspend fun retrieve(
        ownerUid: String,
        query: String,
        maxResults: Int,
        nowMillis: Long
    ): AdapterRetrievalOutput {
        val matches = SemanticKnowledgeRetriever.searchLibraryChunks(
            query = query,
            ownerId = ownerUid,
            limit = maxResults
        )
        val items = matches.mapIndexed { idx, m ->
            val (cleanTitle, tInj) = SourceSanitizer.sanitizeUntrustedText(m.chunk.documentTitle, 180)
            val (cleanSnip, sInj) = SourceSanitizer.sanitizeUntrustedText(m.chunk.content, 900)
            RetrievedSourceEvidence(
                sourceId = "kb_${m.chunk.docId}_${m.chunk.ordinal}",
                citationIndex = idx + 1,
                sourceType = ResearchSourceType.KNOWLEDGE_LIBRARY,
                adapterId = adapterId,
                source = ResearchSource(
                    title = cleanTitle.ifBlank { "Knowledge Document" },
                    url = "knowledge://${m.chunk.docId}#${m.chunk.ordinal}",
                    snippet = cleanSnip,
                    domain = "knowledge.local",
                    authorityTier = SourceAuthorityTier.REFERENCE_ENCYCLOPEDIA
                ),
                retrievedAtMs = nowMillis,
                authorOrPublisher = "User Knowledge Library",
                urlValidated = true,
                sanitizedFromInjection = tInj || sInj,
                relevanceScore = m.score.coerceIn(0f, 1f)
            )
        }
        return AdapterRetrievalOutput(items = items)
    }
}

data class CuratedDocEntry(
    val title: String,
    val url: String,
    val snippet: String,
    val publishedAt: String? = null,
    val authorOrPublisher: String? = null,
    val sourceType: ResearchSourceType = ResearchSourceType.CURATED_REFERENCE
)

class CuratedReferenceSourceAdapter(
    private val entries: List<CuratedDocEntry> = emptyList()
) : ResearchSourceAdapter {
    override val adapterId: String = "curated_reference"
    override val sourceType: ResearchSourceType = ResearchSourceType.CURATED_REFERENCE
    override val displayName: String = "Curated Technical Reference"
    override val liveWebCapable: Boolean = false

    override fun status(): RetrievalAdapterStatus = RetrievalAdapterStatus(
        adapterId = adapterId,
        sourceType = sourceType,
        displayName = displayName,
        configured = entries.isNotEmpty(),
        available = entries.isNotEmpty(),
        liveWebCapable = false,
        detail = if (entries.isNotEmpty()) "${entries.size} curated reference entries loaded."
        else "No offline curated reference snapshot attached."
    )

    override suspend fun retrieve(
        ownerUid: String,
        query: String,
        maxResults: Int,
        nowMillis: Long
    ): AdapterRetrievalOutput {
        if (entries.isEmpty()) return AdapterRetrievalOutput(emptyList())
        val stopWords = setOf("the", "and", "for", "from", "with", "into", "about", "what", "when", "where", "which", "this", "that", "verify", "check", "compare", "research", "docs", "documentation", "official", "latest", "current", "recent", "how", "does")
        val qTokens = Regex("""[a-z0-9]{2,}""").findAll(query.lowercase(Locale.ROOT)).map { it.value }
            .filter { it !in stopWords }.toSet()
        val effectiveQuery = qTokens.ifEmpty {
            Regex("""[a-z0-9]{2,}""").findAll(query.lowercase(Locale.ROOT)).map { it.value }.toSet()
        }
        val matched = entries.mapNotNull { entry ->
            if (!SourceEvaluationEngine.validateUrl(entry.url, rejectPlaceholders = true)) return@mapNotNull null
            val tTokens = Regex("""[a-z0-9]{2,}""").findAll("${entry.title} ${entry.snippet}".lowercase(Locale.ROOT)).map { it.value }.toSet()
            val overlap = effectiveQuery.count { qt ->
                qt in tTokens || (qt.length >= 4 && tTokens.any { tt -> tt.startsWith(qt.take(4)) || qt.startsWith(tt.take(4)) })
            }
            if (overlap == 0) null else (overlap.toFloat() / effectiveQuery.size.coerceAtLeast(1)) to entry
        }.sortedByDescending { it.first }.take(maxResults)

        val out = matched.mapIndexed { idx, (rel, entry) ->
            val (cleanTitle, tInj) = SourceSanitizer.sanitizeUntrustedText(entry.title, 200)
            val (cleanSnip, sInj) = SourceSanitizer.sanitizeUntrustedText(entry.snippet, 1000)
            val dom = ResearchSource.extractDomain(entry.url)
            RetrievedSourceEvidence(
                sourceId = "ref_${UUID.randomUUID().toString().take(10)}",
                citationIndex = idx + 1,
                sourceType = entry.sourceType,
                adapterId = adapterId,
                source = ResearchSource(
                    title = cleanTitle,
                    url = entry.url,
                    snippet = cleanSnip,
                    domain = dom,
                    publicationDate = entry.publishedAt,
                    authorityTier = SourceAuthorityTier.classify(dom, entry.url)
                ),
                retrievedAtMs = nowMillis,
                authorOrPublisher = entry.authorOrPublisher,
                urlValidated = true,
                sanitizedFromInjection = tInj || sInj,
                relevanceScore = rel.coerceIn(0f, 1f)
            )
        }
        return AdapterRetrievalOutput(items = out)
    }
}

class GeminiGroundingSourceAdapter(
    private val geminiApiService: GeminiApiService?
) : ResearchSourceAdapter {
    override val adapterId: String = "gemini_search_grounding"
    override val sourceType: ResearchSourceType = ResearchSourceType.GEMINI_SEARCH_GROUNDING
    override val displayName: String = "Gemini Search Grounding"
    override val liveWebCapable: Boolean = true

    @Volatile
    private var lastErr: String = ""

    override fun status(): RetrievalAdapterStatus {
        val available = geminiApiService?.hasValidApiKey() == true
        return RetrievalAdapterStatus(
            adapterId = adapterId,
            sourceType = sourceType,
            displayName = displayName,
            configured = available,
            available = available,
            liveWebCapable = available,
            detail = if (available) "Firebase AI Logic search grounding active for verified live web sources."
            else "Firebase AI Logic live search grounding unavailable or offline.",
            lastError = lastErr
        )
    }

    override suspend fun retrieve(
        ownerUid: String,
        query: String,
        maxResults: Int,
        nowMillis: Long
    ): AdapterRetrievalOutput {
        val svc = geminiApiService ?: return AdapterRetrievalOutput(emptyList(), error = "Gemini service absent")
        if (!svc.hasValidApiKey()) {
            return AdapterRetrievalOutput(emptyList(), error = "Gemini Search Grounding unavailable")
        }
        val diag = svc.generateContentWithDiagnostics(
            systemInstruction = "Provide factual, neutral, source-grounded findings for this research query.",
            conversationHistory = emptyList(),
            userMessage = query,
            enableSearch = true
        )
        if (!diag.isSuccess || !diag.searchToolSucceeded) {
            val msg = diag.diagnostic.userFriendlyReason()
            lastErr = msg
            return AdapterRetrievalOutput(emptyList(), summaryHint = diag.text.orEmpty(), error = msg)
        }
        lastErr = ""
        val valid = diag.sources.filter { SourceEvaluationEngine.validateUrl(it.url, rejectPlaceholders = true) }.take(maxResults)
        val items = valid.mapIndexed { idx, src ->
            val (cleanTitle, tInj) = SourceSanitizer.sanitizeUntrustedText(src.title, 200)
            val (cleanSnip, sInj) = SourceSanitizer.sanitizeUntrustedText(src.snippet, 1000)
            RetrievedSourceEvidence(
                sourceId = "gem_${UUID.randomUUID().toString().take(10)}",
                citationIndex = idx + 1,
                sourceType = ResearchSourceType.GEMINI_SEARCH_GROUNDING,
                adapterId = adapterId,
                source = src.copy(title = cleanTitle, snippet = cleanSnip),
                retrievedAtMs = nowMillis,
                urlValidated = true,
                sanitizedFromInjection = tInj || sInj
            )
        }
        return AdapterRetrievalOutput(items = items, summaryHint = diag.text.orEmpty())
    }
}

fun interface WebSearchTransport {
    suspend fun fetch(query: String, maxResults: Int): List<CuratedDocEntry>
}

class PublicWebSearchSlotAdapter(
    private val transport: WebSearchTransport? = null
) : ResearchSourceAdapter {
    override val adapterId: String = "public_web_search"
    override val sourceType: ResearchSourceType = ResearchSourceType.PUBLIC_WEB_SEARCH
    override val displayName: String = "Public Web Search Adapter"
    override val liveWebCapable: Boolean = transport != null

    @Volatile
    private var lastErr: String = ""

    override fun status(): RetrievalAdapterStatus {
        val configured = transport != null
        return RetrievalAdapterStatus(
            adapterId = adapterId,
            sourceType = sourceType,
            displayName = displayName,
            configured = configured,
            available = configured,
            liveWebCapable = configured,
            detail = if (configured) "Configured public web search transport active."
            else "Unconfigured: zero paid search APIs added; will never fabricate web results.",
            lastError = lastErr
        )
    }

    override suspend fun retrieve(
        ownerUid: String,
        query: String,
        maxResults: Int,
        nowMillis: Long
    ): AdapterRetrievalOutput {
        val fn = transport ?: return AdapterRetrievalOutput(emptyList())
        return try {
            val raw = fn.fetch(query, maxResults)
            lastErr = ""
            val items = raw.mapNotNull { entry ->
                if (!SourceEvaluationEngine.validateUrl(entry.url, rejectPlaceholders = true)) return@mapNotNull null
                val (cleanTitle, tInj) = SourceSanitizer.sanitizeUntrustedText(entry.title, 200)
                val (cleanSnip, sInj) = SourceSanitizer.sanitizeUntrustedText(entry.snippet, 1000)
                if (cleanSnip.isBlank()) return@mapNotNull null
                val dom = ResearchSource.extractDomain(entry.url)
                RetrievedSourceEvidence(
                    sourceId = "web_${UUID.randomUUID().toString().take(10)}",
                    citationIndex = 0,
                    sourceType = ResearchSourceType.PUBLIC_WEB_SEARCH,
                    adapterId = adapterId,
                    source = ResearchSource(
                        title = cleanTitle,
                        url = entry.url,
                        snippet = cleanSnip,
                        domain = dom,
                        publicationDate = entry.publishedAt,
                        authorityTier = SourceAuthorityTier.classify(dom, entry.url)
                    ),
                    retrievedAtMs = nowMillis,
                    authorOrPublisher = entry.authorOrPublisher,
                    urlValidated = true,
                    sanitizedFromInjection = tInj || sInj
                )
            }
            AdapterRetrievalOutput(items = items)
        } catch (e: Exception) {
            lastErr = e.message ?: "Public web adapter failed"
            AdapterRetrievalOutput(emptyList(), error = lastErr)
        }
    }
}

class OfficialDocsConnectorAdapter : ResearchSourceAdapter {
    override val adapterId: String = "official_docs_connector"
    override val sourceType: ResearchSourceType = ResearchSourceType.OFFICIAL_DOCS_CONNECTOR
    override val displayName: String = "Official Documentation Connector"
    override val liveWebCapable: Boolean = false

    override fun status(): RetrievalAdapterStatus = RetrievalAdapterStatus(
        adapterId = adapterId,
        sourceType = sourceType,
        displayName = displayName,
        configured = false,
        available = false,
        liveWebCapable = false,
        detail = "Connector slot ready; official external documentation feed not configured."
    )

    override suspend fun retrieve(
        ownerUid: String,
        query: String,
        maxResults: Int,
        nowMillis: Long
    ): AdapterRetrievalOutput = AdapterRetrievalOutput(emptyList())
}

class UserSuppliedSourceAdapter(
    private val suppliedEntries: List<CuratedDocEntry> = emptyList()
) : ResearchSourceAdapter {
    override val adapterId: String = "user_supplied_sources"
    override val sourceType: ResearchSourceType = ResearchSourceType.USER_SUPPLIED_DOCUMENT
    override val displayName: String = "User-Supplied Excerpts"
    override val liveWebCapable: Boolean = false

    override fun status(): RetrievalAdapterStatus = RetrievalAdapterStatus(
        adapterId = adapterId,
        sourceType = sourceType,
        displayName = displayName,
        configured = true,
        available = suppliedEntries.isNotEmpty(),
        liveWebCapable = false,
        detail = if (suppliedEntries.isNotEmpty()) "${suppliedEntries.size} user-supplied excerpt(s) provided."
        else "No user-supplied source excerpts attached."
    )

    override suspend fun retrieve(
        ownerUid: String,
        query: String,
        maxResults: Int,
        nowMillis: Long
    ): AdapterRetrievalOutput {
        val items = suppliedEntries.take(maxResults).mapNotNull { entry ->
            if (entry.url.isNotBlank() && !SourceEvaluationEngine.validateUrl(entry.url, rejectPlaceholders = true)) {
                return@mapNotNull null
            }
            val (cleanTitle, tInj) = SourceSanitizer.sanitizeUntrustedText(entry.title, 200)
            val (cleanSnip, sInj) = SourceSanitizer.sanitizeUntrustedText(entry.snippet, 1100)
            if (cleanSnip.isBlank()) return@mapNotNull null
            val dom = if (entry.url.isNotBlank()) ResearchSource.extractDomain(entry.url) else "user.provided"
            RetrievedSourceEvidence(
                sourceId = "usr_${UUID.randomUUID().toString().take(10)}",
                citationIndex = 0,
                sourceType = ResearchSourceType.USER_SUPPLIED_DOCUMENT,
                adapterId = adapterId,
                source = ResearchSource(
                    title = cleanTitle.ifBlank { "User Document" },
                    url = entry.url,
                    snippet = cleanSnip,
                    domain = dom,
                    publicationDate = entry.publishedAt,
                    authorityTier = if (entry.url.isNotBlank()) SourceAuthorityTier.classify(dom, entry.url) else SourceAuthorityTier.GENERAL_WEB
                ),
                retrievedAtMs = nowMillis,
                authorOrPublisher = entry.authorOrPublisher ?: "User Provided",
                urlValidated = true,
                sanitizedFromInjection = tInj || sInj
            )
        }
        return AdapterRetrievalOutput(items = items)
    }
}
