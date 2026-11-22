package com.example.domain.knowledge

/**
 * Universal Knowledge Taxonomy covering all major fields of human inquiry.
 */
enum class KnowledgeField(
    val title: String,
    val description: String
) {
    HISTORY_AND_CIVILISATIONS(
        title = "History & Civilisations",
        description = "Ancient, medieval, modern & contemporary world and Indian history, dynasties, wars, revolutions, and historiography."
    ),
    GEOGRAPHY_AND_EARTH(
        title = "Geography & Earth",
        description = "Physical and human geography, continents, nations, borders, Indian geography, mountains, rivers, biomes, and geopolitics."
    ),
    SCIENCE_AND_NATURE(
        title = "Science & Nature",
        description = "Physics, chemistry, biology, mathematics, cosmology, genetics, ecology, scientific discoveries, and the scientific method."
    ),
    TECHNOLOGY_AND_ENGINEERING(
        title = "Technology & Engineering",
        description = "Computer science, AI, programming, semiconductors, networking, robotics, aerospace, cybersecurity, and engineering disciplines."
    ),
    POLITICS_ECONOMICS_SOCIETY(
        title = "Politics, Economics & Society",
        description = "Governments, constitutions, macroeconomics, international relations, trade, diplomacy, law, philosophy, and sociology."
    ),
    CULTURE_RELIGION_HUMANITY(
        title = "Culture, Religion & Humanity",
        description = "World religions, mythology, linguistics, literature, arts, philosophy, music, and comparative cultural studies."
    ),
    MATHEMATICS_AND_EDUCATION(
        title = "Mathematics & Education",
        description = "Arithmetic, algebra, calculus, geometry, probability, statistics, logic, and step-by-step problem solving."
    ),
    EVERYDAY_AND_PRACTICAL(
        title = "Everyday & Practical Knowledge",
        description = "Everyday science, cooking, nutrition, productivity, life skills, sports, travel, and household mechanics."
    ),
    MEDICINE_AND_HEALTH(
        title = "Medicine & Health Information",
        description = "Human anatomy, physiology, evidence-based medical education, health science, and safe informational boundaries."
    ),
    SPACE_FUTURE_UNSOLVED(
        title = "Space, Future & Unsolved Questions",
        description = "Cosmology, black holes, space exploration, human origins, consciousness, future of civilisation, and open scientific problems."
    );

    companion object {
        fun detectField(query: String): KnowledgeField {
            val lower = query.lowercase().trim()

            // 1. Medicine & Health
            if (lower.contains("disease") || lower.contains("symptom") || lower.contains("anatomy") ||
                lower.contains("heart") || lower.contains("brain") || lower.contains("immune") ||
                lower.contains("vaccine") || lower.contains("blood pressure") || lower.contains("diabetes") ||
                lower.contains("infection") || lower.contains("pathogen") || lower.contains("circulatory") ||
                lower.contains("cardiac") || lower.contains("दवा") || lower.contains("रोग") || lower.contains("रक्त") ||
                lower.contains("शरीर") || lower.contains("परिसंचरण")
            ) {
                return MEDICINE_AND_HEALTH
            }

            // 2. Space, Future & Cosmology
            if (lower.contains("black hole") || lower.contains("universe") || lower.contains("galaxy") ||
                lower.contains("solar system") || lower.contains("mars mission") || lower.contains("isro") ||
                lower.contains("nasa") || lower.contains("chandrayaan") || lower.contains("fermi") ||
                lower.contains("kardashev") || lower.contains("exoplanet") || lower.contains("deep space") ||
                lower.contains("outer space") || lower.contains("space mission") || lower.contains("space exploration") ||
                lower.contains("spaceflight") || lower.contains("gaganyaan") || lower.contains("अंतरिक्ष") ||
                lower.contains("ब्रह्मांड") || lower.contains("चंद्रयान") || lower.contains("गगनयान")
            ) {
                return SPACE_FUTURE_UNSOLVED
            }

            // 3. Mathematics & Education
            if (lower.contains("calculate") || lower.contains("solve") || lower.contains("equation") ||
                lower.contains("integral") || lower.contains("derivative") || lower.contains("calculus") ||
                lower.contains("algebra") || lower.contains("geometry") || lower.contains("probability") ||
                lower.contains("theorem") || lower.contains("bayes") || lower.contains("math") ||
                lower.contains("statistics") || lower.contains("standard deviation") || lower.contains("quadratic") ||
                lower.contains("गणित") || lower.contains("समीकरण") || lower.contains("कैलकुलस")
            ) {
                return MATHEMATICS_AND_EDUCATION
            }

            // 4. Technology & Engineering
            if (lower.contains("programming") || lower.contains("python") || lower.contains("kotlin") ||
                lower.contains("algorithm") || lower.contains("software") || lower.contains("semiconductor") ||
                lower.contains("cpu") || lower.contains("artificial intelligence") || lower.contains("machine learning") ||
                lower.contains("neural network") || lower.contains("cybersecurity") || lower.contains("robotics") ||
                lower.contains("internet") || lower.contains("blockchain") || lower.contains("chips") ||
                lower.contains("transistor") || lower.contains("moore's law") || lower.contains("quantum computing") ||
                lower.contains("large language model") || lower.contains("transformer") ||
                lower.contains("कंप्यूटर") || lower.contains("आर्टिफिशियल") || lower.contains("न्यूरल")
            ) {
                return TECHNOLOGY_AND_ENGINEERING
            }

            // 5. History & Civilisations
            if (lower.contains("world war") || lower.contains("empire") || lower.contains("dynasty") ||
                lower.contains("maurya") || lower.contains("gupta") || lower.contains("mughal") ||
                lower.contains("maratha") || lower.contains("chola") || lower.contains("indus valley") ||
                lower.contains("ancient rome") || lower.contains("roman") || lower.contains("ancient greece") ||
                lower.contains("egypt") || lower.contains("revolution") || lower.contains("history") ||
                lower.contains("ashoka") || lower.contains("shivaji") || lower.contains("harappa") ||
                lower.contains("mohenjo") || lower.contains("civilisation") || lower.contains("civilization") ||
                lower.contains("इतिहास") || lower.contains("साम्राज्य") || lower.contains("सिंधु") ||
                lower.contains("सभ्यता") || lower.contains("हड़प्पा")
            ) {
                return HISTORY_AND_CIVILISATIONS
            }

            // 6. Geography & Earth
            if (lower.contains("capital of") || lower.contains("continent") || lower.contains("river") ||
                lower.contains("mountain") || lower.contains("himalaya") || lower.contains("himalayas") ||
                lower.contains("ganga") || lower.contains("border") || lower.contains("ocean") ||
                lower.contains("desert") || lower.contains("plate tectonics") || lower.contains("earthquake") ||
                lower.contains("geography") || lower.contains("ghats") || lower.contains("biodiversity") ||
                lower.contains("climate change") || lower.contains("monsoon") ||
                lower.contains("भूगोल") || lower.contains("राजधानी") || lower.contains("नदी") ||
                lower.contains("नदियाँ")
            ) {
                return GEOGRAPHY_AND_EARTH
            }

            // 7. Politics, Economics & Society
            if (lower.contains("constitution") || lower.contains("inflation") || lower.contains("gdp") ||
                lower.contains("central bank") || lower.contains("treaty") || lower.contains("united nations") ||
                lower.contains("democracy") || lower.contains("monarchy") || lower.contains("economics") ||
                lower.contains("taxation") || lower.contains("preamble") || lower.contains("fundamental rights") ||
                lower.contains("purchasing power") || lower.contains("repo rate") || lower.contains("entrepreneurship") ||
                lower.contains("supply and demand") || lower.contains("jurisdiction") || lower.contains("statute") ||
                lower.contains("अर्थव्यवस्था") || lower.contains("संविधान") || lower.contains("मौद्रिक")
            ) {
                return POLITICS_ECONOMICS_SOCIETY
            }

            // 8. Culture, Religion & Humanity
            if (lower.contains("religion") || lower.contains("buddhism") || lower.contains("hinduism") ||
                lower.contains("islam") || lower.contains("christianity") || lower.contains("jainism") ||
                lower.contains("sikhism") || lower.contains("philosophy") || lower.contains("stoicism") ||
                lower.contains("mythology") || lower.contains("literature") || lower.contains("gita") ||
                lower.contains("upanishad") || lower.contains("vedas") || lower.contains("vedanta") ||
                lower.contains("psychology") || lower.contains("cognitive bias") || lower.contains("linguistics") ||
                lower.contains("धर्म") || lower.contains("दर्शन") || lower.contains("धर्मों")
            ) {
                return CULTURE_RELIGION_HUMANITY
            }

            // 9. Everyday & Practical
            if (lower.contains("recipe") || lower.contains("cooking") || lower.contains("how to cook") ||
                lower.contains("productivity") || lower.contains("habit") || lower.contains("routine") ||
                lower.contains("exercise") || lower.contains("daily life") || lower.contains("nutrition") ||
                lower.contains("macronutrient") || lower.contains("macronutrients") || lower.contains("maillard")
            ) {
                return EVERYDAY_AND_PRACTICAL
            }

            // Default fallback to Science & Nature for scientific or uncategorized factual queries
            return SCIENCE_AND_NATURE
        }
    }
}
