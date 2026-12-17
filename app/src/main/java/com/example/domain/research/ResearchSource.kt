package com.example.domain.research

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.Locale

enum class SourceAuthorityTier(val label: String, val baseScore: Int) {
    PRIMARY_OFFICIAL("Official / Primary", 95),
    PEER_REVIEWED_ACADEMIC("Peer-Reviewed / Academic", 88),
    ESTABLISHED_INSTITUTION_NEWS("Established Wire / Institution", 75),
    REFERENCE_ENCYCLOPEDIA("Reference / Technical Docs", 68),
    GENERAL_WEB("General Web", 45),
    LOW_CONFIDENCE("Low Confidence", 15);

    companion object {
        fun classify(domain: String, url: String = ""): SourceAuthorityTier {
            val d = domain.lowercase(Locale.ROOT).trim()
            val u = url.lowercase(Locale.ROOT).trim()
            if (d.isBlank()) return LOW_CONFIDENCE

            return when {
                d.endsWith(".gov") || d.endsWith(".gov.in") || d.endsWith(".nic.in") ||
                    d.endsWith(".gov.uk") || d.endsWith(".gov.au") || d.endsWith(".mil") ||
                    d.contains("supremecourt") || d.contains("parliament") ||
                    d.contains("who.int") || d.contains("un.org") || d.contains("worldbank.org") ||
                    d.contains("imf.org") || d.contains("europa.eu") || d.contains("rbi.org.in") ||
                    d.contains("sebi.gov") || d.contains("isro.gov") || d.contains("nasa.gov") ||
                    d.contains("cdc.gov") || d.contains("nih.gov") || d.contains("icmr.gov") -> PRIMARY_OFFICIAL

                d.endsWith(".edu") || d.endsWith(".ac.in") || d.endsWith(".ac.uk") ||
                    d.contains("nature.com") || d.contains("science.org") ||
                    d.contains("thelancet.com") || d.contains("nejm.org") ||
                    d.contains("arxiv.org") || d.contains("pubmed") || d.contains("ieee.org") ||
                    d.contains("acm.org") || d.contains("sciencedirect.com") ||
                    d.contains("springer.com") || d.contains("plos.org") -> PEER_REVIEWED_ACADEMIC

                d.contains("reuters.com") || d.contains("apnews.com") || d.contains("bbc.com") ||
                    d.contains("bbc.co.uk") || d.contains("thehindu.com") || d.contains("indianexpress.com") ||
                    d.contains("livemint.com") || d.contains("bloomberg.com") || d.contains("ft.com") ||
                    d.contains("economist.com") || d.contains("pbs.org") || d.contains("npr.org") ||
                    d.contains("aljazeera.com") || d.contains("dawn.com") ||
                    d.endsWith(".org") -> ESTABLISHED_INSTITUTION_NEWS

                d.contains("wikipedia.org") || d.contains("britannica.com") ||
                    d.contains("developer.android.com") || d.contains("kotlinlang.org") ||
                    d.contains("docs.python.org") || d.contains("ietf.org") || d.contains("w3.org") ||
                    d.contains("firebase.google.com") || d.contains("cloud.google.com") ||
                    d.contains("developer.mozilla.org") || d.contains("fastapi.tiangolo.com") ||
                    d.contains("mayoclinic.org") || d.contains("clevelandclinic.org") -> REFERENCE_ENCYCLOPEDIA

                d.contains("blogspot.") || d.contains("wordpress.com") || d.contains("medium.com") ||
                    d.contains("reddit.com") || d.contains("quora.com") ||
                    d == "vertexaisearch.cloud.google.com" && u.contains("grounding-api-redirect") -> {
                    if (d == "vertexaisearch.cloud.google.com") GENERAL_WEB else LOW_CONFIDENCE
                }

                else -> GENERAL_WEB
            }
        }
    }
}

enum class RecencyStatus(val label: String) {
    CURRENT("Current"),
    RECENT("Recent"),
    DATED("Dated"),
    UNDATED("Undated")
}

enum class VerificationConfidence(val label: String) {
    HIGH("High Confidence (Corroborated)"),
    MODERATE("Moderate Confidence"),
    LIMITED("Limited Verification"),
    UNVERIFIED("Unverified")
}

data class ResearchSource(
    val title: String,
    val url: String,
    val snippet: String = "",
    val domain: String = extractDomain(url),
    val publicationDate: String? = null,
    val authorityTier: SourceAuthorityTier = SourceAuthorityTier.classify(domain, url),
    val supportedClaims: List<String> = emptyList()
) {
    companion object {
        fun extractDomain(url: String): String {
            return try {
                val clean = url.trim()
                if (clean.isBlank()) return ""
                val uri = URI(clean)
                val host = uri.host ?: return ""
                host.removePrefix("www.").lowercase(Locale.ROOT)
            } catch (_: Exception) {
                ""
            }
        }

        fun toJsonArray(sources: List<ResearchSource>): String {
            val array = JSONArray()
            sources.forEach { source ->
                val obj = JSONObject()
                obj.put("title", source.title)
                obj.put("url", source.url)
                obj.put("snippet", source.snippet)
                obj.put("domain", source.domain)
                if (source.publicationDate != null) {
                    obj.put("publicationDate", source.publicationDate)
                }
                obj.put("authorityTier", source.authorityTier.name)
                if (source.supportedClaims.isNotEmpty()) {
                    val claimsArr = JSONArray()
                    source.supportedClaims.forEach { claimsArr.put(it) }
                    obj.put("supportedClaims", claimsArr)
                }
                array.put(obj)
            }
            return array.toString()
        }

        fun fromJsonArray(jsonString: String): List<ResearchSource> {
            if (jsonString.isBlank()) return emptyList()
            val list = mutableListOf<ResearchSource>()
            try {
                val array = JSONArray(jsonString)
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val url = obj.optString("url", "")
                    val domain = obj.optString("domain", "").ifBlank { extractDomain(url) }
                    val tierName = obj.optString("authorityTier", "")
                    val tier = try {
                        if (tierName.isNotBlank()) SourceAuthorityTier.valueOf(tierName)
                        else SourceAuthorityTier.classify(domain, url)
                    } catch (_: Exception) {
                        SourceAuthorityTier.classify(domain, url)
                    }
                    val claims = mutableListOf<String>()
                    val claimsArr = obj.optJSONArray("supportedClaims")
                    if (claimsArr != null) {
                        for (j in 0 until claimsArr.length()) {
                            val claim = claimsArr.optString(j)
                            if (claim.isNotBlank()) claims.add(claim)
                        }
                    }
                    list.add(
                        ResearchSource(
                            title = obj.optString("title", "Source"),
                            url = url,
                            snippet = obj.optString("snippet", ""),
                            domain = domain,
                            publicationDate = if (obj.has("publicationDate")) obj.optString("publicationDate").takeIf { it.isNotBlank() && it != "null" } else null,
                            authorityTier = tier,
                            supportedClaims = claims
                        )
                    )
                }
            } catch (_: Exception) {
                // Return whatever could be parsed safely
            }
            return list
        }
    }
}

enum class ResearchStatus {
    NOT_ATTEMPTED,
    VERIFIED,           // Live search executed and valid sources verified
    NO_RESULTS,         // Search ran, but zero verifiable sources found
    UNAVAILABLE,        // Search tool/provider unavailable or fell back unsearched (honestly reported)
    ERROR               // Provider or network error
}

enum class ResearchMode {
    AUTO,               // Automatically search when the question needs live or external verification
    ALWAYS,             // Force research retrieval for every query
    OFF                 // Use only internal model reasoning
}

data class ResearchVerificationReport(
    val verified: Boolean = false,
    val confidence: VerificationConfidence = VerificationConfidence.UNVERIFIED,
    val vettedSources: List<ResearchSource> = emptyList(),
    val rejectedUrlsCount: Int = 0,
    val uniqueDomainCount: Int = 0,
    val highestAuthorityTier: SourceAuthorityTier = SourceAuthorityTier.LOW_CONFIDENCE,
    val recencyStatus: RecencyStatus = RecencyStatus.UNDATED,
    val hasConflictingReports: Boolean = false,
    val containsAllegationsOrUnconfirmed: Boolean = false,
    val hasOutdatedSourceWarning: Boolean = false,
    val singleSourceCaveat: Boolean = false,
    val caveats: List<String> = emptyList()
)

data class ResearchResult(
    val query: String,
    val status: ResearchStatus,
    val sources: List<ResearchSource> = emptyList(),
    val searchQueries: List<String> = emptyList(),
    val rawSummary: String = "",
    val errorMessage: String? = null,
    val isLiveSearch: Boolean = false,
    val verificationReport: ResearchVerificationReport? = null
) {
    companion object {
        fun unavailable(query: String, reason: String): ResearchResult {
            return ResearchResult(
                query = query,
                status = ResearchStatus.UNAVAILABLE,
                sources = emptyList(),
                errorMessage = reason,
                isLiveSearch = false,
                verificationReport = ResearchVerificationReport(verified = false)
            )
        }

        fun empty(query: String): ResearchResult {
            return ResearchResult(
                query = query,
                status = ResearchStatus.NOT_ATTEMPTED,
                sources = emptyList(),
                isLiveSearch = false
            )
        }
    }
}
