package com.example.domain.knowledge

data class ThematicLink(
    val primaryField: KnowledgeField,
    val connectedField: KnowledgeField,
    val narrativeLink: String
)

object CrossSubjectConnector {

    private val Links = listOf(
        ThematicLink(
            primaryField = KnowledgeField.HISTORY_AND_CIVILISATIONS,
            connectedField = KnowledgeField.GEOGRAPHY_AND_EARTH,
            narrativeLink = "Geographical determinism & river basins: The Indus, Nile, and Tigris-Euphrates alluvial floodplains provided fertile silt and seasonal irrigation that enabled the agricultural surpluses necessary for the earliest urban civilisations to emerge."
        ),
        ThematicLink(
            primaryField = KnowledgeField.HISTORY_AND_CIVILISATIONS,
            connectedField = KnowledgeField.TECHNOLOGY_AND_ENGINEERING,
            narrativeLink = "Technological catalysts in history: The advent of metallurgy (bronze and iron), seafaring navigational compasses, and Gutenberg's movable type printing press fundamentally dismantled feudal structures and sparked the European Renaissance and global exploration."
        ),
        ThematicLink(
            primaryField = KnowledgeField.SCIENCE_AND_NATURE,
            connectedField = KnowledgeField.TECHNOLOGY_AND_ENGINEERING,
            narrativeLink = "Quantum mechanics to modern computing: The discovery of discrete quantum energy states and semiconductor bandgap theory in the 1920s-1940s directly enabled the invention of the silicon transistor, spawning microprocessors and the entire modern digital era."
        ),
        ThematicLink(
            primaryField = KnowledgeField.SCIENCE_AND_NATURE,
            connectedField = KnowledgeField.POLITICS_ECONOMICS_SOCIETY,
            narrativeLink = "Thermodynamics and the Industrial Revolution: The conversion of heat energy into mechanical work through steam engines reshaped labor markets, spurred urbanization, and created modern industrial capitalism."
        ),
        ThematicLink(
            primaryField = KnowledgeField.GEOGRAPHY_AND_EARTH,
            connectedField = KnowledgeField.POLITICS_ECONOMICS_SOCIETY,
            narrativeLink = "Geopolitics of chokepoints: Strategic maritime straits (such as the Strait of Malacca, Strait of Hormuz, and Suez Canal) control over 60% of international petroleum and container trade, shaping modern naval doctrines and alliance politics."
        ),
        ThematicLink(
            primaryField = KnowledgeField.CULTURE_RELIGION_HUMANITY,
            connectedField = KnowledgeField.HISTORY_AND_CIVILISATIONS,
            narrativeLink = "Philosophical and religious evolution: The Axial Age (circa 800–200 BCE) concurrently witnessed the rise of Upanishadic thought, Jainism, Buddhism in India, Confucianism and Daoism in China, and Socratic philosophy in Greece, laying the ethical bedrock of human civilisation."
        ),
        ThematicLink(
            primaryField = KnowledgeField.GEOGRAPHY_AND_EARTH,
            connectedField = KnowledgeField.HISTORY_AND_CIVILISATIONS,
            narrativeLink = "Himalayan barrier & Indian history: The Himalayan orogeny served as an impenetrable northern climatic and military barrier, focusing historical invasions through the Khyber and Bolan passes while trapping monsoon moisture to sustain the northern plains."
        ),
        ThematicLink(
            primaryField = KnowledgeField.MEDICINE_AND_HEALTH,
            connectedField = KnowledgeField.SCIENCE_AND_NATURE,
            narrativeLink = "Germ theory & microbiology: The transition from the miasma theory of disease to Pasteur and Koch's germ theory of microorganisms revolutionized global public sanitation, safe water, and doubled human life expectancy in the 20th century."
        )
    )

    fun findRelevantLinks(query: String, primaryField: KnowledgeField): List<ThematicLink> {
        val lower = query.lowercase()
        return Links.filter { link ->
            link.primaryField == primaryField ||
            link.connectedField == primaryField ||
            lower.contains("geography") && link.connectedField == KnowledgeField.GEOGRAPHY_AND_EARTH ||
            lower.contains("history") && link.connectedField == KnowledgeField.HISTORY_AND_CIVILISATIONS ||
            lower.contains("technology") && link.connectedField == KnowledgeField.TECHNOLOGY_AND_ENGINEERING ||
            lower.contains("economy") && link.connectedField == KnowledgeField.POLITICS_ECONOMICS_SOCIETY
        }
    }
}
