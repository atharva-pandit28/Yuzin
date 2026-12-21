package com.example.domain.knowledge.intel

import com.example.data.model.MemoryItem
import com.example.domain.knowledge.rag.SourceContradiction
import com.example.domain.knowledge.studio.KnowledgeApprovalStatus
import com.example.domain.knowledge.studio.KnowledgeChunkRecord
import com.example.domain.knowledge.studio.KnowledgeDocumentRecord
import com.example.domain.research.ClaimVerificationStatus
import com.example.domain.research.ResearchTaskSession
import java.util.Locale

/**
 * Lightweight, explainable, provenance-backed Knowledge Relationship Graph.
 * Operates strictly in-memory over existing Room/Studio records (zero graph database,
 * zero duplicate Room tables, strict ownerId scoping).
 */
object KnowledgeGraphBuilder {

    private val STOP_WORDS = setOf(
        "the", "and", "for", "with", "that", "this", "from", "into", "about", "what",
        "when", "where", "which", "while", "have", "has", "had", "are", "was", "were",
        "will", "would", "could", "should", "can", "may", "might", "also", "more",
        "than", "then", "they", "their", "there", "these", "those", "such", "some",
        "notes", "document", "section", "page", "summary", "guide", "overview", "using"
    )

    fun buildSnapshot(
        ownerId: String,
        documents: List<KnowledgeDocumentRecord>,
        chunksByDocId: Map<String, List<KnowledgeChunkRecord>>,
        approvedMemories: List<MemoryItem> = emptyList(),
        researchSessions: List<ResearchTaskSession> = emptyList(),
        contradictions: List<SourceContradiction> = emptyList(),
        nowMillis: Long = System.currentTimeMillis()
    ): KnowledgeGraphSnapshot {
        val safeOwner = ownerId.ifBlank { "local_user" }
        val ownerDocs = documents.filter { it.ownerId == safeOwner }
        val nodes = linkedMapOf<String, KnowledgeGraphNode>()
        val edges = linkedMapOf<String, KnowledgeGraphEdge>()
        val conceptToDocs = linkedMapOf<String, MutableSet<String>>()
        val topicToDocs = linkedMapOf<String, MutableList<KnowledgeDocumentRecord>>()

        fun addNode(node: KnowledgeGraphNode) {
            nodes.putIfAbsent(node.id, node)
        }

        fun addEdge(edge: KnowledgeGraphEdge) {
            edges.putIfAbsent(edge.id, edge)
        }

        for (doc in ownerDocs) {
            val docNodeId = "doc:${doc.docId}"
            val provenanceLabel = doc.source.ifBlank { doc.fileName }
            addNode(
                KnowledgeGraphNode(
                    id = docNodeId,
                    type = KnowledgeNodeType.DOCUMENT,
                    label = doc.title,
                    ownerId = safeOwner,
                    provenance = provenanceLabel,
                    sourceRefId = doc.docId,
                    metadata = mapOf(
                        "domain" to doc.domainTitle,
                        "status" to doc.approvalStatus.name,
                        "version" to doc.datasetVersion
                    )
                )
            )

            val topicName = doc.topic.ifBlank { doc.domainTitle }.trim()
            val topicId = "topic:${normalizeKey(topicName)}"
            addNode(
                KnowledgeGraphNode(
                    id = topicId,
                    type = KnowledgeNodeType.TOPIC,
                    label = topicName,
                    ownerId = safeOwner,
                    provenance = "Derived from document '${doc.title}'",
                    sourceRefId = doc.docId
                )
            )
            addEdge(
                KnowledgeGraphEdge(
                    id = "$docNodeId->topic:$topicId",
                    fromNodeId = docNodeId,
                    toNodeId = topicId,
                    type = KnowledgeEdgeType.COVERS_TOPIC,
                    weight = 1.0f,
                    provenance = provenanceLabel,
                    explanation = "Document '${doc.title}' is categorized under topic '$topicName'."
                )
            )
            topicToDocs.getOrPut(topicName) { mutableListOf() }.add(doc)

            // Source node
            val srcId = "source:${normalizeKey(provenanceLabel)}"
            addNode(
                KnowledgeGraphNode(
                    id = srcId,
                    type = KnowledgeNodeType.SOURCE,
                    label = provenanceLabel.take(80),
                    ownerId = safeOwner,
                    provenance = doc.provenance.ifBlank { provenanceLabel },
                    sourceRefId = doc.docId
                )
            )
            addEdge(
                KnowledgeGraphEdge(
                    id = "$docNodeId->src:$srcId",
                    fromNodeId = docNodeId,
                    toNodeId = srcId,
                    type = KnowledgeEdgeType.EXTRACTED_FROM,
                    weight = 1.0f,
                    provenance = provenanceLabel,
                    explanation = "Source provenance recorded at ingestion."
                )
            )

            // Extract top recurring concepts/entities from doc + chunks
            val chunksText = chunksByDocId[doc.docId]
                .orEmpty()
                .filter { it.ownerId == safeOwner }
                .joinToString(" ") { "${it.sectionTitle} ${it.content.take(400)}" }
            val topConcepts = extractTopConcepts("${doc.title} $topicName $chunksText", limit = 6)
            for ((concept, freq) in topConcepts) {
                val cId = "concept:${normalizeKey(concept)}"
                addNode(
                    KnowledgeGraphNode(
                        id = cId,
                        type = if (concept.firstOrNull()?.isUpperCase() == true) KnowledgeNodeType.ENTITY else KnowledgeNodeType.CONCEPT,
                        label = concept,
                        ownerId = safeOwner,
                        provenance = "Extracted from '${doc.title}'",
                        sourceRefId = doc.docId
                    )
                )
                addEdge(
                    KnowledgeGraphEdge(
                        id = "$docNodeId->concept:$cId",
                        fromNodeId = docNodeId,
                        toNodeId = cId,
                        type = KnowledgeEdgeType.MENTIONS_CONCEPT,
                        weight = (freq / 5f).coerceIn(0.2f, 1.0f),
                        provenance = provenanceLabel,
                        explanation = "Concept '$concept' appears $freq time(s) in '${doc.title}'."
                    )
                )
                conceptToDocs.getOrPut(concept) { mutableSetOf() }.add(doc.docId)
            }
        }

        // Cross-document concept links (explainable shared concepts)
        val connectedPairs = mutableSetOf<String>()
        for ((concept, docIds) in conceptToDocs) {
            if (docIds.size < 2) continue
            val sorted = docIds.sorted()
            for (i in sorted.indices) {
                for (j in i + 1 until sorted.size) {
                    val pairKey = "${sorted[i]}|${sorted[j]}|$concept"
                    if (connectedPairs.add(pairKey)) {
                        addEdge(
                            KnowledgeGraphEdge(
                                id = "shared:$pairKey",
                                fromNodeId = "doc:${sorted[i]}",
                                toNodeId = "doc:${sorted[j]}",
                                type = KnowledgeEdgeType.SUPPORTS,
                                weight = 0.6f,
                                provenance = "Shared concept: $concept",
                                explanation = "Both documents discuss '$concept'."
                            )
                        )
                    }
                }
            }
        }

        // Owner-scoped approved memories linked ONLY by exact concept overlap
        val ownerMemories = approvedMemories.filter { it.ownerId == safeOwner && it.content.isNotBlank() }
        val topicMemoryCounts = mutableMapOf<String, Int>()
        for (mem in ownerMemories) {
            val memLower = mem.content.lowercase(Locale.ROOT)
            val matchedDocs = ownerDocs.filter { doc ->
                val topicTokens = extractTopConcepts("${doc.title} ${doc.topic}", limit = 4).map { it.first.lowercase(Locale.ROOT) }
                topicTokens.any { tok -> tok.length >= 4 && memLower.contains(tok) }
            }
            if (matchedDocs.isEmpty()) continue
            val memNodeId = "mem:${mem.id}"
            addNode(
                KnowledgeGraphNode(
                    id = memNodeId,
                    type = KnowledgeNodeType.MEMORY,
                    label = mem.category.ifBlank { "Memory" },
                    ownerId = safeOwner,
                    provenance = "User-approved memory #${mem.id}",
                    sourceRefId = mem.id.toString()
                )
            )
            matchedDocs.forEach { doc ->
                addEdge(
                    KnowledgeGraphEdge(
                        id = "$memNodeId->doc:${doc.docId}",
                        fromNodeId = memNodeId,
                        toNodeId = "doc:${doc.docId}",
                        type = KnowledgeEdgeType.RELATES_TO_MEMORY,
                        weight = 0.55f,
                        provenance = "Memory #${mem.id}",
                        explanation = "Approved memory shares topic keywords with '${doc.title}'."
                    )
                )
                val t = doc.topic.ifBlank { doc.domainTitle }.trim()
                topicMemoryCounts[t] = (topicMemoryCounts[t] ?: 0) + 1
            }
        }

        // Owner-scoped research sessions & claim nodes
        val ownerResearch = researchSessions.filter { it.ownerUid == safeOwner }
        for (session in ownerResearch) {
            val rNodeId = "research:${session.taskId}"
            addNode(
                KnowledgeGraphNode(
                    id = rNodeId,
                    type = KnowledgeNodeType.RESEARCH_RESULT,
                    label = session.query.take(64),
                    ownerId = safeOwner,
                    provenance = "Research task ${session.taskId}",
                    sourceRefId = session.taskId,
                    metadata = mapOf("status" to session.overallStatus.name)
                )
            )
            session.claims.take(4).forEach { claim ->
                val clmNodeId = "claim:${session.taskId}:${claim.claimId}"
                addNode(
                    KnowledgeGraphNode(
                        id = clmNodeId,
                        type = KnowledgeNodeType.CLAIM,
                        label = claim.claimText.take(72),
                        ownerId = safeOwner,
                        provenance = "Claim from research '${session.taskId}'",
                        sourceRefId = session.taskId,
                        metadata = mapOf("verification" to claim.status.name)
                    )
                )
                val edgeType = if (claim.status == ClaimVerificationStatus.CONFLICTING) {
                    KnowledgeEdgeType.CONTRADICTS
                } else {
                    KnowledgeEdgeType.DERIVED_FROM_RESEARCH
                }
                addEdge(
                    KnowledgeGraphEdge(
                        id = "$clmNodeId->$rNodeId",
                        fromNodeId = clmNodeId,
                        toNodeId = rNodeId,
                        type = edgeType,
                        weight = claim.confidence.coerceIn(0.1f, 1.0f),
                        provenance = "Research task ${session.taskId}",
                        explanation = "Claim status: ${claim.status.displayLabel}."
                    )
                )
            }
        }

        // Explicit cross-document contradictions
        var contradictionEdgeCount = 0
        for ((idx, c) in contradictions.withIndex()) {
            val fromId = "doc:${c.docIdA}"
            val toId = "doc:${c.docIdB}"
            if (nodes.containsKey(fromId) && nodes.containsKey(toId)) {
                contradictionEdgeCount++
                addEdge(
                    KnowledgeGraphEdge(
                        id = "contradict:$idx:${c.docIdA}:${c.docIdB}",
                        fromNodeId = fromId,
                        toNodeId = toId,
                        type = KnowledgeEdgeType.CONTRADICTS,
                        weight = 0.95f,
                        provenance = "Contradiction detector (${c.contradictionType})",
                        explanation = "${c.sourceA} vs ${c.sourceB}: ${c.topicHint}"
                    )
                )
            }
        }
        contradictionEdgeCount += edges.values.count {
            it.type == KnowledgeEdgeType.CONTRADICTS && !it.id.startsWith("contradict:")
        }

        // Build explainable topic summaries & detect knowledge gaps
        val gapTopics = mutableListOf<String>()
        val summaries = topicToDocs.map { (topic, docsInTopic) ->
            val docIds = docsInTopic.map { it.docId }
            val relatedConcepts = conceptToDocs
                .filter { (_, ids) -> ids.any { it in docIds } }
                .keys
                .take(5)
                .toList()
            val cCount = contradictions.count { it.docIdA in docIds || it.docIdB in docIds }
            val approvedCount = docsInTopic.count { it.approvalStatus == KnowledgeApprovalStatus.APPROVED }
            val isGap = approvedCount <= 1 || cCount > 0
            if (isGap) gapTopics.add(topic)
            KnowledgeTopicSummary(
                topic = topic,
                documentIds = docIds,
                documentTitles = docsInTopic.map { it.title },
                relatedConcepts = relatedConcepts,
                relatedMemoryCount = topicMemoryCounts[topic] ?: 0,
                contradictionCount = cCount,
                isSingleSourceGap = approvedCount <= 1
            )
        }.sortedByDescending { it.documentIds.size }

        return KnowledgeGraphSnapshot(
            ownerId = safeOwner,
            nodes = nodes.values.toList(),
            edges = edges.values.toList(),
            topicSummaries = summaries,
            contradictionEdgesCount = contradictionEdgeCount,
            knowledgeGapTopics = gapTopics.distinct(),
            generatedAtMillis = nowMillis
        )
    }

    fun findRelatedDocuments(
        snapshot: KnowledgeGraphSnapshot,
        docId: String
    ): List<KnowledgeGraphNode> {
        val targetId = "doc:$docId"
        val neighborIds = snapshot.edges
            .filter {
                (it.fromNodeId == targetId || it.toNodeId == targetId) &&
                    (it.type == KnowledgeEdgeType.SUPPORTS || it.type == KnowledgeEdgeType.CONTRADICTS)
            }
            .map { if (it.fromNodeId == targetId) it.toNodeId else it.fromNodeId }
            .filter { it.startsWith("doc:") }
            .toSet()
        return snapshot.nodes.filter { it.id in neighborIds }
    }

    private fun extractTopConcepts(text: String, limit: Int): List<Pair<String, Int>> {
        val counts = linkedMapOf<String, Int>()
        val tokens = text.split(Regex("""[^a-zA-Z0-9\u0900-\u097F]+"""))
        for (raw in tokens) {
            if (raw.length < 4) continue
            val lower = raw.lowercase(Locale.ROOT)
            if (lower in STOP_WORDS) continue
            if (lower.all { it.isDigit() }) continue
            val display = counts.keys.firstOrNull { it.equals(raw, ignoreCase = true) } ?: raw
            counts[display] = (counts[display] ?: 0) + 1
        }
        return counts.entries
            .sortedByDescending { it.value }
            .take(limit)
            .map { it.key to it.value }
    }

    private fun normalizeKey(raw: String): String =
        raw.trim().lowercase(Locale.ROOT).replace(Regex("""[^a-z0-9\u0900-\u097F]+"""), "_").trim('_').ifBlank { "item" }
}
