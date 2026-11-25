package com.example.domain.knowledge.rag

import com.example.domain.knowledge.KnowledgeDomain
import com.example.domain.knowledge.SemanticKnowledgeRetriever
import com.example.domain.knowledge.SemanticKnowledgeRetriever.LibraryIndexedChunk
import com.example.domain.knowledge.SemanticKnowledgeRetriever.LibraryRetrievalMatch
import kotlinx.coroutines.ensureActive
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.coroutineContext
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Phase 26 Hybrid RAG & Reciprocal Rank Fusion (RRF) Retrieval Engine.
 * Operates directly over [SemanticKnowledgeRetriever]'s approved per-owner chunks:
 * - Lexical BM25-inspired ranker (IDF + length-normalized TF + exact phrase match)
 * - Metadata & Title ranker (document title, section title, author/publisher, date, keywords, domain)
 * - Multilingual Concept & Scientific Term ranker (English / Hindi / Hinglish + preserved acronyms/formulas)
 * - Character 3-gram cosine similarity ranker
 * - Optional real [EmbeddingProvider] dense vector cosine ranker (honestly skipped when EMBEDDING_PROVIDER_NOT_CONFIGURED)
 * - Reciprocal Rank Fusion (RRF) + parent-child sibling context reconstruction
 * - Owner-isolated LRU query cache with strict per-owner invalidation & coroutine cancellation support
 */
object HybridRagEngine {

    private const val MAX_CACHE_ENTRIES_PER_OWNER = 64

    private data class CachedSearchEntry(
        val matches: List<LibraryRetrievalMatch>,
        val diagnostics: RetrievalDiagnosticsSummary
    )

    private val currentConfig = AtomicReference(RagRetrievalConfig())
    private val currentEmbeddingProvider = AtomicReference<EmbeddingProvider>(UnconfiguredEmbeddingProvider)
    private val ownerCaches = ConcurrentHashMap<String, LinkedHashMap<String, CachedSearchEntry>>()

    fun getConfig(): RagRetrievalConfig = currentConfig.get()

    fun updateConfig(config: RagRetrievalConfig) {
        currentConfig.set(config.normalized())
        clearAllCaches()
    }

    fun getEmbeddingProvider(): EmbeddingProvider = currentEmbeddingProvider.get()

    fun setEmbeddingProvider(provider: EmbeddingProvider) {
        currentEmbeddingProvider.set(provider)
        clearAllCaches()
    }

    fun clearCacheForOwner(ownerId: String) {
        val key = ownerId.ifBlank { "local_user" }
        ownerCaches.remove(key)
    }

    fun clearAllCaches() {
        ownerCaches.clear()
    }

    fun getCacheEntryCountForOwner(ownerId: String): Int {
        val key = ownerId.ifBlank { "local_user" }
        val map = ownerCaches[key] ?: return 0
        synchronized(map) { return map.size }
    }

    suspend fun searchHybrid(
        query: String,
        subQueries: List<String> = listOf(query),
        ownerId: String = "local_user",
        chunks: List<LibraryIndexedChunk>,
        languageCode: String = "English",
        preferredDomain: KnowledgeDomain? = null,
        config: RagRetrievalConfig = getConfig(),
        embeddingProvider: EmbeddingProvider = getEmbeddingProvider()
    ): Pair<List<LibraryRetrievalMatch>, RetrievalDiagnosticsSummary> {
        coroutineContext.ensureActive()
        val startedNs = System.nanoTime()
        val safeOwner = ownerId.ifBlank { "local_user" }
        val normalizedCfg = config.normalized()
        val ownerChunks = chunks.filter { it.isApprovedAndPublished && it.ownerId == safeOwner && it.content.isNotBlank() }

        if (ownerChunks.isEmpty() || query.isBlank()) {
            return emptyList<LibraryRetrievalMatch>() to RetrievalDiagnosticsSummary(
                embeddingStatus = embeddingProvider.status,
                embeddingProviderId = embeddingProvider.providerId,
                effectiveQuery = query,
                subQueriesUsed = subQueries,
                candidateChunksScanned = ownerChunks.size,
                usedCache = false,
                rrfUsed = normalizedCfg.useReciprocalRankFusion,
                parentChildExpandedCount = 0,
                latencyMs = ((System.nanoTime() - startedNs) / 1_000_000L).coerceAtLeast(0L)
            )
        }

        val activeSubQueries = subQueries.filter { it.isNotBlank() }.ifEmpty { listOf(query) }
        val cacheKey = buildCacheKey(safeOwner, query, activeSubQueries, languageCode, preferredDomain, normalizedCfg, embeddingProvider)
        if (normalizedCfg.enableQueryCache) {
            lookupCache(safeOwner, cacheKey)?.let { cached ->
                return cached.matches to cached.diagnostics.copy(
                    usedCache = true,
                    latencyMs = ((System.nanoTime() - startedNs) / 1_000_000L).coerceAtLeast(0L)
                )
            }
        }

        val denseQueryVec: FloatArray? = if (embeddingProvider.status == EmbeddingProviderStatus.AVAILABLE_VERIFIED) {
            coroutineContext.ensureActive()
            embeddingProvider.embedQuery(query)
        } else {
            null
        }

        val densePassageVectors: Map<String, FloatArray> = if (denseQueryVec != null) {
            val map = HashMap<String, FloatArray>(ownerChunks.size)
            for (chunk in ownerChunks) {
                coroutineContext.ensureActive()
                embeddingProvider.embedPassage("${chunk.documentTitle} ${chunk.sectionTitle} ${chunk.content.take(800)}")?.let { vec ->
                    map[chunk.chunkId] = vec
                }
            }
            map
        } else {
            emptyMap()
        }

        coroutineContext.ensureActive()
        val callerJob = coroutineContext[kotlinx.coroutines.Job]
        val merged = executeMultiQueryFusion(
            primaryQuery = query,
            subQueries = activeSubQueries,
            ownerChunks = ownerChunks,
            languageCode = languageCode,
            preferredDomain = preferredDomain,
            config = normalizedCfg,
            denseQueryVec = denseQueryVec,
            densePassageVectors = densePassageVectors,
            cancellationCheck = {
                if (callerJob != null && !callerJob.isActive) {
                    throw kotlinx.coroutines.CancellationException("RAG search cancelled")
                }
            }
        )

        coroutineContext.ensureActive()
        val latencyMs = ((System.nanoTime() - startedNs) / 1_000_000L).coerceAtLeast(1L)
        val diag = RetrievalDiagnosticsSummary(
            embeddingStatus = embeddingProvider.status,
            embeddingProviderId = embeddingProvider.providerId,
            effectiveQuery = query,
            subQueriesUsed = activeSubQueries,
            candidateChunksScanned = ownerChunks.size,
            usedCache = false,
            rrfUsed = normalizedCfg.useReciprocalRankFusion,
            parentChildExpandedCount = merged.count { it.parentContext != null },
            latencyMs = latencyMs
        )

        if (normalizedCfg.enableQueryCache) {
            storeCache(safeOwner, cacheKey, CachedSearchEntry(merged, diag))
        }
        return merged to diag
    }

    fun searchHybridSync(
        query: String,
        subQueries: List<String> = listOf(query),
        ownerId: String = "local_user",
        chunks: List<LibraryIndexedChunk>,
        languageCode: String = "English",
        preferredDomain: KnowledgeDomain? = null,
        config: RagRetrievalConfig = getConfig()
    ): Pair<List<LibraryRetrievalMatch>, RetrievalDiagnosticsSummary> {
        val startedNs = System.nanoTime()
        val safeOwner = ownerId.ifBlank { "local_user" }
        val normalizedCfg = config.normalized()
        val ownerChunks = chunks.filter { it.isApprovedAndPublished && it.ownerId == safeOwner && it.content.isNotBlank() }
        val provider = getEmbeddingProvider()

        if (ownerChunks.isEmpty() || query.isBlank()) {
            return emptyList<LibraryRetrievalMatch>() to RetrievalDiagnosticsSummary(
                embeddingStatus = provider.status,
                embeddingProviderId = provider.providerId,
                effectiveQuery = query,
                subQueriesUsed = subQueries,
                candidateChunksScanned = ownerChunks.size,
                usedCache = false,
                rrfUsed = normalizedCfg.useReciprocalRankFusion,
                latencyMs = 0L
            )
        }

        val activeSubQueries = subQueries.filter { it.isNotBlank() }.ifEmpty { listOf(query) }
        val cacheKey = buildCacheKey(safeOwner, query, activeSubQueries, languageCode, preferredDomain, normalizedCfg, provider)
        if (normalizedCfg.enableQueryCache) {
            lookupCache(safeOwner, cacheKey)?.let { cached ->
                return cached.matches to cached.diagnostics.copy(usedCache = true)
            }
        }

        val merged = executeMultiQueryFusion(
            primaryQuery = query,
            subQueries = activeSubQueries,
            ownerChunks = ownerChunks,
            languageCode = languageCode,
            preferredDomain = preferredDomain,
            config = normalizedCfg,
            denseQueryVec = null,
            densePassageVectors = emptyMap(),
            cancellationCheck = {}
        )
        val latencyMs = ((System.nanoTime() - startedNs) / 1_000_000L).coerceAtLeast(1L)
        val diag = RetrievalDiagnosticsSummary(
            embeddingStatus = provider.status,
            embeddingProviderId = provider.providerId,
            effectiveQuery = query,
            subQueriesUsed = activeSubQueries,
            candidateChunksScanned = ownerChunks.size,
            usedCache = false,
            rrfUsed = normalizedCfg.useReciprocalRankFusion,
            parentChildExpandedCount = merged.count { it.parentContext != null },
            latencyMs = latencyMs
        )
        if (normalizedCfg.enableQueryCache) {
            storeCache(safeOwner, cacheKey, CachedSearchEntry(merged, diag))
        }
        return merged to diag
    }

    private fun executeMultiQueryFusion(
        primaryQuery: String,
        subQueries: List<String>,
        ownerChunks: List<LibraryIndexedChunk>,
        languageCode: String,
        preferredDomain: KnowledgeDomain?,
        config: RagRetrievalConfig,
        denseQueryVec: FloatArray?,
        densePassageVectors: Map<String, FloatArray>,
        cancellationCheck: () -> Unit
    ): List<LibraryRetrievalMatch> {
        val docFreq = buildCorpusDocumentFrequencies(ownerChunks)
        val avgLen = ownerChunks.map { it.rawTerms.size.coerceAtLeast(1) }.average().toFloat().coerceAtLeast(1f)
        val currentYear = Calendar.getInstance().get(Calendar.YEAR)

        // Score primary query + any distinct sub-queries (e.g., "Compare mitosis and meiosis")
        val subResults = subQueries.map { sq ->
            cancellationCheck()
            scoreSingleQuery(
                query = sq,
                ownerChunks = ownerChunks,
                docFreq = docFreq,
                avgLen = avgLen,
                currentYear = currentYear,
                languageCode = languageCode,
                preferredDomain = preferredDomain,
                config = config,
                denseQueryVec = if (sq == primaryQuery) denseQueryVec else null,
                densePassageVectors = densePassageVectors
            )
        }

        val combinedByChunkId = LinkedHashMap<String, ScoredChunkAggregate>()
        for ((sqIdx, list) in subResults.withIndex()) {
            val sqWeight = if (subResults.size > 1 && sqIdx < subResults.size - 1) 1.0f else 0.92f
            for (item in list) {
                val prev = combinedByChunkId[item.chunk.chunkId]
                if (prev == null) {
                    combinedByChunkId[item.chunk.chunkId] = item.copy(
                        finalScore = item.finalScore * sqWeight,
                        bestSubQueryOrder = sqIdx
                    )
                } else {
                    val boosted = maxOf(prev.finalScore, item.finalScore * sqWeight) +
                        minOf(prev.finalScore, item.finalScore * sqWeight) * 0.25f
                    combinedByChunkId[item.chunk.chunkId] = prev.copy(
                        finalScore = boosted,
                        matchedTerms = (prev.matchedTerms + item.matchedTerms).distinct().take(8)
                    )
                }
            }
        }

        val ranked = combinedByChunkId.values
            .filter { it.finalScore >= config.minRelevanceScore }
            .sortedByDescending { it.finalScore }

        // Deduplicate identical hashes or near-duplicate chunks while preserving distinct documents
        val selected = mutableListOf<ScoredChunkAggregate>()
        val seenHashes = mutableSetOf<String>()
        for (cand in ranked) {
            if (!seenHashes.add(cand.chunk.contentHashSha256)) continue
            val isNearDup = selected.any { prev ->
                prev.chunk.docId == cand.chunk.docId &&
                    prev.chunk.chunkId == cand.chunk.chunkId
            } || selected.any { prev ->
                val a = prev.chunk.searchTokens
                val b = cand.chunk.searchTokens
                if (a.isEmpty() || b.isEmpty()) false
                else (a.intersect(b).size.toFloat() / maxOf(a.size, b.size).toFloat()) >= 0.88f
            }
            if (!isNearDup) {
                selected.add(cand)
                if (selected.size >= config.topK) break
            }
        }

        val byDocAndOrdinal = ownerChunks.groupBy { it.docId }
            .mapValues { (_, docChunks) -> docChunks.sortedBy { it.ordinal } }

        return selected.map { agg ->
            val chunk = agg.chunk
            val authorPart = chunk.authorOrPublisher?.let { " | $it" }.orEmpty()
            val datePart = chunk.publicationDate?.let { " ($it)" }.orEmpty()
            val attr = "${chunk.sectionTitle} — ${chunk.sourceLabel}$authorPart$datePart [${chunk.domainTitle}]"
            val parentCtx = if (config.includeParentChildContext) {
                buildParentContext(chunk, byDocAndOrdinal[chunk.docId].orEmpty())
            } else null

            LibraryRetrievalMatch(
                chunk = chunk,
                score = agg.finalScore,
                matchedTerms = agg.matchedTerms,
                attributionLine = attr,
                parentContext = parentCtx,
                rrfUsed = config.useReciprocalRankFusion
            )
        }
    }

    private data class ScoredChunkAggregate(
        val chunk: LibraryIndexedChunk,
        val lexicalScore: Float,
        val metadataScore: Float,
        val synonymScore: Float,
        val trigramScore: Float,
        val denseScore: Float,
        val finalScore: Float,
        val matchedTerms: List<String>,
        val bestSubQueryOrder: Int = 0
    )

    private fun scoreSingleQuery(
        query: String,
        ownerChunks: List<LibraryIndexedChunk>,
        docFreq: Map<String, Int>,
        avgLen: Float,
        currentYear: Int,
        languageCode: String,
        preferredDomain: KnowledgeDomain?,
        config: RagRetrievalConfig,
        denseQueryVec: FloatArray?,
        densePassageVectors: Map<String, FloatArray>
    ): List<ScoredChunkAggregate> {
        val lower = query.trim().lowercase(Locale.ROOT)
        val queryTokens = SemanticKnowledgeRetriever.tokenizeNormalized(lower)
        if (queryTokens.isEmpty()) return emptyList()
        val queryTrigrams = SemanticKnowledgeRetriever.buildTrigramVector(lower)
        val corpusSize = ownerChunks.size.toFloat().coerceAtLeast(1f)

        val lexicalMap = HashMap<String, Float>()
        val metadataMap = HashMap<String, Float>()
        val synonymMap = HashMap<String, Float>()
        val trigramMap = HashMap<String, Float>()
        val denseMap = HashMap<String, Float>()
        val matchedTermsByChunk = HashMap<String, MutableList<String>>()

        for (chunk in ownerChunks) {
            val matched = mutableListOf<String>()
            val contentLower = chunk.content.lowercase(Locale.ROOT)
            val titleLower = "${chunk.documentTitle} ${chunk.sectionTitle}".lowercase(Locale.ROOT)

            // 1. Lexical BM25-inspired ranker
            var bm25 = 0f
            val termCounts = chunk.rawTerms.groupingBy { it }.eachCount()
            val docLen = chunk.rawTerms.size.coerceAtLeast(1).toFloat()
            val k1 = 1.4f
            val b = 0.75f
            for (qt in queryTokens.distinct()) {
                val tf = (termCounts[qt] ?: 0).toFloat()
                val rawHit = if (tf == 0f && contentLower.contains(qt)) 0.6f else tf
                if (rawHit > 0f) {
                    val df = (docFreq[qt] ?: 0).toFloat()
                    val idf = ln(((corpusSize - df + 0.5f) / (df + 0.5f)) + 1f).coerceAtLeast(0.15f)
                    val denom = rawHit + k1 * (1f - b + b * (docLen / avgLen))
                    bm25 += idf * ((rawHit * (k1 + 1f)) / denom)
                    matched.add(qt)
                }
            }
            if (queryTokens.size >= 2) {
                val phraseCandidate = queryTokens.take(4).joinToString(" ")
                if (phraseCandidate.length >= 6 && contentLower.contains(phraseCandidate)) {
                    bm25 += 2.2f
                }
            }
            if (bm25 > 0f) lexicalMap[chunk.chunkId] = bm25

            // 2. Metadata & Title ranker
            var meta = 0f
            if (chunk.documentTitle.length >= 3 && lower.contains(chunk.documentTitle.lowercase(Locale.ROOT))) {
                meta += 3.5f
                matched.add(chunk.documentTitle)
            }
            if (chunk.sectionTitle.length >= 3 && lower.contains(chunk.sectionTitle.lowercase(Locale.ROOT))) {
                meta += 2.8f
                matched.add(chunk.sectionTitle)
            }
            if (!chunk.authorOrPublisher.isNullOrBlank() && lower.contains(chunk.authorOrPublisher.lowercase(Locale.ROOT))) {
                meta += 2.5f
                matched.add(chunk.authorOrPublisher)
            }
            if (!chunk.publicationDate.isNullOrBlank() && lower.contains(chunk.publicationDate.lowercase(Locale.ROOT))) {
                meta += 1.8f
                matched.add(chunk.publicationDate)
            }
            for (kw in chunk.keywords) {
                val kwLower = kw.lowercase(Locale.ROOT)
                val hit = if (kwLower.length <= 4 && kwLower.all { it.isLetterOrDigit() }) {
                    Regex("""\b${Regex.escape(kwLower)}\b""").containsMatchIn(lower)
                } else {
                    lower.contains(kwLower)
                }
                if (hit) {
                    meta += 2.2f
                    matched.add(kw)
                }
            }
            for (qt in queryTokens) {
                if (titleLower.contains(qt)) {
                    meta += 1.4f
                }
            }
            if (preferredDomain != null && chunk.mappedDomain == preferredDomain) {
                meta += 0.7f
            }
            if (meta > 0f) metadataMap[chunk.chunkId] = meta

            // 3. Multilingual Concept Synonym & Scientific Term ranker
            var syn = 0f
            if (config.enableMultilingualExpansion) {
                for (qt in queryTokens.distinct()) {
                    val syns = SemanticKnowledgeRetriever.expandSynonyms(qt)
                    if (qt in chunk.searchTokens || syns.any { it in chunk.searchTokens }) {
                        val isExactPreserved = qt in SemanticKnowledgeRetriever.PRESERVED_SCIENTIFIC_TERMS
                        syn += if (isExactPreserved && contentLower.contains(qt)) 1.8f else 1.25f
                        matched.add(qt)
                    }
                }
                if (chunk.language.equals(languageCode, ignoreCase = true) && syn > 0f) {
                    syn += 0.35f
                }
            }
            if (syn > 0f) synonymMap[chunk.chunkId] = syn

            // 4. Character trigram similarity ranker
            val tri = SemanticKnowledgeRetriever.cosineSimilarity(queryTrigrams, chunk.trigramVector)
            if (tri >= 0.08f) trigramMap[chunk.chunkId] = tri

            // 5. Optional real dense embedding ranker (never uses fake vectors)
            if (denseQueryVec != null) {
                val pVec = densePassageVectors[chunk.chunkId]
                if (pVec != null) {
                    val dSim = denseCosine(denseQueryVec, pVec)
                    if (dSim > 0.1f) denseMap[chunk.chunkId] = dSim
                }
            }

            if (matched.isNotEmpty()) {
                matchedTermsByChunk[chunk.chunkId] = matched.distinct().take(8).toMutableList()
            }
        }

        val lexicalRanks = toRankMap(lexicalMap)
        val metadataRanks = toRankMap(metadataMap)
        val synonymRanks = toRankMap(synonymMap)
        val trigramRanks = toRankMap(trigramMap)
        val denseRanks = toRankMap(denseMap)

        val candidates = mutableListOf<ScoredChunkAggregate>()
        for (chunk in ownerChunks) {
            val id = chunk.chunkId
            val lex = lexicalMap[id] ?: 0f
            val meta = metadataMap[id] ?: 0f
            val syn = synonymMap[id] ?: 0f
            val tri = trigramMap[id] ?: 0f
            val dense = denseMap[id] ?: 0f

            // Evidence gate: ignore chunks with zero meaningful overlap
            val hasStrongLexOrMeta = lex > 0f || meta >= 1.4f
            val hasMultiConceptOrDense = syn >= 1.25f || dense >= 0.35f || tri >= 0.34f
            if (!hasStrongLexOrMeta && !hasMultiConceptOrDense) continue

            val fusedCore = if (config.useReciprocalRankFusion) {
                val k = config.rrfK.toFloat()
                var rrf = 0f
                lexicalRanks[id]?.let { rrf += config.lexicalWeight / (k + it) }
                metadataRanks[id]?.let { rrf += config.metadataWeight / (k + it) }
                synonymRanks[id]?.let { rrf += config.synonymWeight / (k + it) }
                trigramRanks[id]?.let { rrf += config.trigramWeight / (k + it) }
                denseRanks[id]?.let { rrf += config.denseWeight / (k + it) }
                // Scale slightly by normalized lexical/meta strength to distinguish strong exact hits from single-token hits
                val strengthMultiplier = 1f + (minOf(lex, 6f) * 0.08f) + (minOf(meta, 6f) * 0.06f) + (syn * 0.04f)
                rrf * strengthMultiplier
            } else {
                // Direct normalized weighted score when RRF is toggled off
                (lex * config.lexicalWeight * 0.04f) +
                    (meta * config.metadataWeight * 0.04f) +
                    (syn * config.synonymWeight * 0.04f) +
                    (tri * config.trigramWeight * 0.08f) +
                    (dense * config.denseWeight * 0.12f)
            }

            // Quality, reliability, and recency tie-breaker (bounded so weak relevance never wins)
            val reliabilityBoost = 1f + (chunk.reliabilityScore.coerceIn(0f, 1f) * 0.10f) + (chunk.confidenceScore.coerceIn(0f, 1f) * 0.05f)
            val pubYear = Regex("""\b(19\d{2}|20[0-3]\d)\b""").find(chunk.publicationDate.orEmpty())?.value?.toIntOrNull()
            val recencyMultiplier = if (pubYear != null) {
                val age = (currentYear - pubYear).coerceAtLeast(0)
                when {
                    age <= 2 -> 1.05f
                    age >= 8 -> 0.94f
                    else -> 1.0f
                }
            } else 1.0f

            val total = fusedCore * reliabilityBoost * recencyMultiplier
            candidates.add(
                ScoredChunkAggregate(
                    chunk = chunk,
                    lexicalScore = lex,
                    metadataScore = meta,
                    synonymScore = syn,
                    trigramScore = tri,
                    denseScore = dense,
                    finalScore = total,
                    matchedTerms = matchedTermsByChunk[id]?.toList().orEmpty()
                )
            )
        }

        return candidates.sortedByDescending { it.finalScore }
    }

    private fun buildParentContext(
        chunk: LibraryIndexedChunk,
        docChunks: List<LibraryIndexedChunk>
    ): ParentContextExpansion? {
        if (docChunks.isEmpty()) {
            return chunk.parentSummaryExcerpt?.let {
                ParentContextExpansion(documentTitle = chunk.documentTitle, parentSummaryExcerpt = it)
            }
        }
        val idx = docChunks.indexOfFirst { it.chunkId == chunk.chunkId }
        val prev = if (idx > 0) docChunks[idx - 1].content else null
        val next = if (idx >= 0 && idx + 1 < docChunks.size) docChunks[idx + 1].content else null
        if (prev == null && next == null && chunk.parentSummaryExcerpt.isNullOrBlank()) return null
        return ParentContextExpansion(
            documentTitle = chunk.documentTitle,
            previousSiblingExcerpt = prev?.take(220),
            nextSiblingExcerpt = next?.take(220),
            parentSummaryExcerpt = chunk.parentSummaryExcerpt?.take(240)
        )
    }

    private fun buildCorpusDocumentFrequencies(chunks: List<LibraryIndexedChunk>): Map<String, Int> {
        val df = HashMap<String, Int>(256)
        for (chunk in chunks) {
            for (term in chunk.rawTerms.toSet()) {
                df[term] = (df[term] ?: 0) + 1
            }
        }
        return df
    }

    private fun toRankMap(scores: Map<String, Float>): Map<String, Int> {
        if (scores.isEmpty()) return emptyMap()
        val sorted = scores.entries.sortedByDescending { it.value }
        val ranks = HashMap<String, Int>(sorted.size)
        sorted.forEachIndexed { idx, entry -> ranks[entry.key] = idx + 1 }
        return ranks
    }

    private fun denseCosine(a: FloatArray, b: FloatArray): Float {
        if (a.isEmpty() || a.size != b.size) return 0f
        var dot = 0.0
        var normA = 0.0
        var normB = 0.0
        for (i in a.indices) {
            val av = a[i].toDouble()
            val bv = b[i].toDouble()
            dot += av * bv
            normA += av * av
            normB += bv * bv
        }
        val denom = sqrt(normA) * sqrt(normB)
        return if (denom <= 1e-9) 0f else (dot / denom).toFloat()
    }

    private fun buildCacheKey(
        ownerId: String,
        query: String,
        subQueries: List<String>,
        languageCode: String,
        preferredDomain: KnowledgeDomain?,
        config: RagRetrievalConfig,
        provider: EmbeddingProvider
    ): String {
        return "$ownerId|${query.trim().lowercase(Locale.ROOT)}|${subQueries.joinToString(";").lowercase(Locale.ROOT)}|" +
            "$languageCode|${preferredDomain?.name ?: "ALL"}|k=${config.topK}|min=${config.minRelevanceScore}|" +
            "rrf=${config.useReciprocalRankFusion}|pc=${config.includeParentChildContext}|ml=${config.enableMultilingualExpansion}|" +
            "emb=${provider.providerId}:${provider.status.name}"
    }

    private fun lookupCache(ownerId: String, key: String): CachedSearchEntry? {
        val map = ownerCaches[ownerId] ?: return null
        synchronized(map) { return map[key] }
    }

    private fun storeCache(ownerId: String, key: String, value: CachedSearchEntry) {
        val map = ownerCaches.computeIfAbsent(ownerId) {
            object : LinkedHashMap<String, CachedSearchEntry>(16, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedSearchEntry>?): Boolean {
                    return size > MAX_CACHE_ENTRIES_PER_OWNER
                }
            }
        }
        synchronized(map) {
            map[key] = value
        }
    }
}
