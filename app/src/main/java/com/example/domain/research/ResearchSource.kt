package com.example.domain.research

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

data class ResearchSource(
    val title: String,
    val url: String,
    val snippet: String = "",
    val domain: String = extractDomain(url),
    val publicationDate: String? = null
) {
    companion object {
        fun extractDomain(url: String): String {
            return try {
                val uri = URI(url)
                val host = uri.host ?: ""
                host.removePrefix("www.")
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
                    list.add(
                        ResearchSource(
                            title = obj.optString("title", "Source"),
                            url = obj.optString("url", ""),
                            snippet = obj.optString("snippet", ""),
                            domain = obj.optString("domain", ""),
                            publicationDate = if (obj.has("publicationDate")) obj.getString("publicationDate") else null
                        )
                    )
                }
            } catch (_: Exception) {
                // Return whatever could be parsed
            }
            return list
        }
    }
}

enum class ResearchStatus {
    NOT_ATTEMPTED,
    VERIFIED,           // Live search executed and sources verified
    NO_RESULTS,         // Search ran, but zero reliable sources found
    UNAVAILABLE,        // Search tool or provider not configured (honestly reported)
    ERROR               // Provider or network error
}

enum class ResearchMode {
    AUTO,               // Automatically search when the question needs live or external verification
    ALWAYS,             // Force research retrieval for every query
    OFF                 // Use only internal model reasoning
}

data class ResearchResult(
    val query: String,
    val status: ResearchStatus,
    val sources: List<ResearchSource> = emptyList(),
    val searchQueries: List<String> = emptyList(),
    val rawSummary: String = "",
    val errorMessage: String? = null,
    val isLiveSearch: Boolean = false
) {
    companion object {
        fun unavailable(query: String, reason: String): ResearchResult {
            return ResearchResult(
                query = query,
                status = ResearchStatus.UNAVAILABLE,
                sources = emptyList(),
                errorMessage = reason,
                isLiveSearch = false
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
