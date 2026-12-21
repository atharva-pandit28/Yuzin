"""Lightweight, explainable, owner-scoped knowledge relationship graph (pure stdlib)."""

from __future__ import annotations

import re
from collections import Counter
from typing import Dict, List, Set, Tuple

from .models import KnowledgeEdge, KnowledgeGraphSnapshot, KnowledgeNode

_STOP_WORDS = {
    "the", "and", "for", "with", "that", "this", "from", "into", "about", "what",
    "are", "was", "were", "have", "has", "been", "being", "their", "there", "which",
    "also", "more", "than", "when", "then", "they", "will", "would", "could", "should",
    "using", "used", "such", "only", "over", "after", "before", "between",
}


def _extract_concepts(text: str, limit: int = 6) -> List[Tuple[str, int]]:
    tokens = [
        t for t in re.split(r"[^a-z0-9]+", (text or "").lower())
        if len(t) >= 4 and t not in _STOP_WORDS and not t.isdigit()
    ]
    return Counter(tokens).most_common(limit)


def build_knowledge_graph(
    owner_id: str,
    documents: List[Dict],
    chunks_by_doc: Dict[str, List[Dict]] | None = None,
    approved_memories: List[Dict] | None = None,
    research_sessions: List[Dict] | None = None,
    contradictions: List[Dict] | None = None,
) -> KnowledgeGraphSnapshot:
    safe_owner = (owner_id or "local_user").strip() or "local_user"
    chunks_map = chunks_by_doc or {}
    memories = approved_memories or []
    sessions = research_sessions or []
    conflicts = contradictions or []

    nodes: Dict[str, KnowledgeNode] = {}
    edges: Dict[str, KnowledgeEdge] = {}

    def add_node(node: KnowledgeNode) -> None:
        nodes.setdefault(node.node_id, node)

    def add_edge(edge: KnowledgeEdge) -> None:
        edges.setdefault(edge.edge_id, edge)

    owner_docs = [d for d in documents if d.get("owner_id") == safe_owner]
    concept_to_docs: Dict[str, Set[str]] = {}
    topic_to_docs: Dict[str, Set[str]] = {}

    for doc in owner_docs:
        doc_id = str(doc.get("doc_id", ""))
        if not doc_id:
            continue
        title = str(doc.get("title", doc_id))
        source = str(doc.get("source", "")).strip() or "local"
        topic = str(doc.get("topic", "") or doc.get("domain", "General")).strip()
        provenance = str(doc.get("provenance", "")).strip() or f"Document '{title}'"
        doc_nid = f"doc:{doc_id}"

        add_node(
            KnowledgeNode(
                node_id=doc_nid,
                node_type="DOCUMENT",
                label=title,
                owner_id=safe_owner,
                provenance=provenance,
                source_ref_id=doc_id,
                metadata={"domain": str(doc.get("domain", "")), "source": source},
            )
        )

        # Source node
        src_nid = f"source:{re.sub(r'[^a-z0-9]+', '_', source.lower()).strip('_')}"
        add_node(
            KnowledgeNode(
                node_id=src_nid,
                node_type="SOURCE",
                label=source,
                owner_id=safe_owner,
                provenance=f"Attributed on '{title}'",
            )
        )
        add_edge(
            KnowledgeEdge(
                edge_id=f"{doc_nid}->{src_nid}",
                from_node_id=doc_nid,
                to_node_id=src_nid,
                edge_type="EXTRACTED_FROM",
                weight=1.0,
                provenance=provenance,
                explanation=f"'{title}' originated from '{source}'.",
            )
        )

        # Topic node
        topic_nid = f"topic:{re.sub(r'[^a-z0-9]+', '_', topic.lower()).strip('_')}"
        add_node(
            KnowledgeNode(
                node_id=topic_nid,
                node_type="TOPIC",
                label=topic,
                owner_id=safe_owner,
                provenance=f"Topic tag on '{title}'",
            )
        )
        add_edge(
            KnowledgeEdge(
                edge_id=f"{doc_nid}->{topic_nid}",
                from_node_id=doc_nid,
                to_node_id=topic_nid,
                edge_type="COVERS_TOPIC",
                weight=0.9,
                provenance=provenance,
                explanation=f"'{title}' covers topic '{topic}'.",
            )
        )
        topic_to_docs.setdefault(topic, set()).add(doc_id)

        # Concept nodes from title + chunks
        doc_chunks = [c for c in chunks_map.get(doc_id, []) if c.get("owner_id", safe_owner) == safe_owner]
        text_blob = f"{title} {topic} " + " ".join(str(c.get("content", "")) for c in doc_chunks[:6])
        for concept, freq in _extract_concepts(text_blob, limit=6):
            cid = f"concept:{concept}"
            add_node(
                KnowledgeNode(
                    node_id=cid,
                    node_type="CONCEPT",
                    label=concept,
                    owner_id=safe_owner,
                    provenance=f"Extracted from '{title}'",
                )
            )
            add_edge(
                KnowledgeEdge(
                    edge_id=f"{doc_nid}->{cid}",
                    from_node_id=doc_nid,
                    to_node_id=cid,
                    edge_type="MENTIONS_CONCEPT",
                    weight=min(1.0, max(0.2, freq / 5.0)),
                    provenance=provenance,
                    explanation=f"Concept '{concept}' appears {freq} time(s) in '{title}'.",
                )
            )
            concept_to_docs.setdefault(concept, set()).add(doc_id)

    # Cross-document shared concept links
    for concept, doc_ids in concept_to_docs.items():
        if len(doc_ids) < 2:
            continue
        sorted_ids = sorted(doc_ids)
        for i in range(len(sorted_ids)):
            for j in range(i + 1, len(sorted_ids)):
                add_edge(
                    KnowledgeEdge(
                        edge_id=f"shared:{sorted_ids[i]}|{sorted_ids[j]}|{concept}",
                        from_node_id=f"doc:{sorted_ids[i]}",
                        to_node_id=f"doc:{sorted_ids[j]}",
                        edge_type="SUPPORTS",
                        weight=0.6,
                        provenance=f"Shared concept: {concept}",
                        explanation=f"Both documents discuss '{concept}'.",
                    )
                )

    # Owner-scoped approved memories
    for mem in memories:
        if mem.get("owner_id") != safe_owner:
            continue
        mem_text = str(mem.get("content", "")).lower()
        mem_id = str(mem.get("id", ""))
        if not mem_text or not mem_id:
            continue
        for doc in owner_docs:
            doc_id = str(doc.get("doc_id", ""))
            doc_tokens = [k for k, _ in _extract_concepts(f"{doc.get('title', '')} {doc.get('topic', '')}", limit=4)]
            if any(t in mem_text for t in doc_tokens):
                mnid = f"mem:{mem_id}"
                add_node(
                    KnowledgeNode(
                        node_id=mnid,
                        node_type="MEMORY",
                        label=str(mem.get("category", "Memory")),
                        owner_id=safe_owner,
                        provenance=f"Approved memory {mem_id}",
                        source_ref_id=mem_id,
                    )
                )
                add_edge(
                    KnowledgeEdge(
                        edge_id=f"{mnid}->doc:{doc_id}",
                        from_node_id=mnid,
                        to_node_id=f"doc:{doc_id}",
                        edge_type="RELATES_TO_MEMORY",
                        weight=0.55,
                        provenance=f"Approved memory {mem_id}",
                        explanation=f"Approved memory overlaps with topic of '{doc.get('title', doc_id)}'.",
                    )
                )

    # Owner-scoped research sessions
    for sess in sessions:
        if sess.get("owner_id") != safe_owner:
            continue
        tid = str(sess.get("task_id", ""))
        if not tid:
            continue
        add_node(
            KnowledgeNode(
                node_id=f"research:{tid}",
                node_type="RESEARCH_RESULT",
                label=str(sess.get("query", tid))[:64],
                owner_id=safe_owner,
                provenance=f"Research task {tid}",
                source_ref_id=tid,
            )
        )

    # Contradiction edges
    contradiction_edges = 0
    for idx, c in enumerate(conflicts):
        from_id = f"doc:{c.get('doc_id_a', '')}"
        to_id = f"doc:{c.get('doc_id_b', '')}"
        if from_id in nodes and to_id in nodes:
            contradiction_edges += 1
            add_edge(
                KnowledgeEdge(
                    edge_id=f"contradict:{idx}:{from_id}:{to_id}",
                    from_node_id=from_id,
                    to_node_id=to_id,
                    edge_type="CONTRADICTS",
                    weight=0.95,
                    provenance=str(c.get("type", "contradiction_detector")),
                    explanation=str(c.get("explanation", "Conflicting statements detected.")),
                )
            )

    gap_topics = sorted([topic for topic, dset in topic_to_docs.items() if len(dset) == 1])
    return KnowledgeGraphSnapshot(
        owner_id=safe_owner,
        nodes=list(nodes.values()),
        edges=list(edges.values()),
        contradiction_edges=contradiction_edges,
        knowledge_gap_topics=gap_topics,
    )


def find_related_documents(snapshot: KnowledgeGraphSnapshot, doc_id: str) -> List[str]:
    target = f"doc:{doc_id}"
    related: Set[str] = set()
    for e in snapshot.edges:
        if e.from_node_id == target and e.to_node_id.startswith("doc:"):
            related.add(e.to_node_id.removeprefix("doc:"))
        elif e.to_node_id == target and e.from_node_id.startswith("doc:"):
            related.add(e.from_node_id.removeprefix("doc:"))
    return sorted(related)
