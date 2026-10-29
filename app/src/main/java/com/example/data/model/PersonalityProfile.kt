package com.example.data.model

data class PersonalityProfile(
    val humor: Float = 0.7f,          // 0.0 (serious) to 1.0 (constantly playful)
    val sarcasm: Float = 0.5f,        // 0.0 (gentle) to 1.0 (sharp)
    val darkHumor: Float = 0.3f,      // 0.0 (off) to 1.0 (very dark)
    val directness: Float = 0.7f,      // 0.0 (tactful) to 1.0 (brutally candid)
    val debate: Float = 0.6f,          // 0.0 (agreeable) to 1.0 (strongly challenging)
    val emotionalSupport: Float = 0.5f,// 0.0 (practical problem-solving) to 1.0 (empathetic listening)
    val verbosity: Float = 0.4f,       // 0.0 (concise) to 1.0 (deeply detailed)
    val formality: Float = 0.1f,       // 0.0 (very casual) to 1.0 (professional)
    val curiosity: Float = 0.8f        // 0.0 (relaxed) to 1.0 (inquisitive)
) {
    companion object {
        val Default = PersonalityProfile(
            humor = 0.65f, sarcasm = 0.5f, darkHumor = 0.2f,
            directness = 0.6f, debate = 0.55f, emotionalSupport = 0.65f,
            verbosity = 0.45f, formality = 0.1f, curiosity = 0.75f
        )
        val BalancedCompanion = Default
        val PlayfulWitty = PersonalityProfile(
            humor = 0.85f, sarcasm = 0.7f, darkHumor = 0.35f,
            directness = 0.7f, debate = 0.65f, emotionalSupport = 0.65f,
            verbosity = 0.4f, formality = 0.0f, curiosity = 0.8f
        )
        val ThoughtfulPhilosophical = PersonalityProfile(
            humor = 0.4f, sarcasm = 0.2f, darkHumor = 0.2f,
            directness = 0.55f, debate = 0.8f, emotionalSupport = 0.75f,
            verbosity = 0.75f, formality = 0.2f, curiosity = 0.95f
        )
        val DirectCandid = PersonalityProfile(
            humor = 0.45f, sarcasm = 0.5f, darkHumor = 0.3f,
            directness = 1.0f, debate = 0.9f, emotionalSupport = 0.4f,
            verbosity = 0.45f, formality = 0.15f, curiosity = 0.85f
        )
        val GentleSupportive = PersonalityProfile(
            humor = 0.35f, sarcasm = 0.1f, darkHumor = 0.0f,
            directness = 0.3f, debate = 0.2f, emotionalSupport = 0.95f,
            verbosity = 0.45f, formality = 0.05f, curiosity = 0.65f
        )
        val ChillFriend = PersonalityProfile(
            humor = 0.6f, sarcasm = 0.2f, darkHumor = 0.1f,
            directness = 0.3f, debate = 0.2f, emotionalSupport = 0.8f,
            verbosity = 0.3f, formality = 0.0f, curiosity = 0.5f
        )
        val BrutallyHonest = DirectCandid
        val IntellectualRival = PersonalityProfile(
            humor = 0.5f, sarcasm = 0.4f, darkHumor = 0.3f,
            directness = 0.8f, debate = 1.0f, emotionalSupport = 0.3f,
            verbosity = 0.8f, formality = 0.4f, curiosity = 0.95f
        )
        val SarcasticBestFriend = PersonalityProfile(
            humor = 0.95f, sarcasm = 0.9f, darkHumor = 0.6f,
            directness = 0.85f, debate = 0.7f, emotionalSupport = 0.6f,
            verbosity = 0.4f, formality = 0.0f, curiosity = 0.75f
        )
        val PhilosophicalFriend = ThoughtfulPhilosophical
        val ChaosGremlin = PersonalityProfile(
            humor = 1.0f, sarcasm = 0.8f, darkHumor = 0.85f,
            directness = 0.9f, debate = 0.8f, emotionalSupport = 0.4f,
            verbosity = 0.45f, formality = 0.0f, curiosity = 0.9f
        )
        val SupportiveConfidant = GentleSupportive

        val Presets = listOf(
            Preset("Balanced Companion", "Thoughtful, candid, and natural. A grounded friend who balances fun and depth.", BalancedCompanion),
            Preset("Playful & Witty", "Quick with jokes, witty observations, banter, and light teasing.", PlayfulWitty),
            Preset("Thoughtful & Philosophical", "Explores ideas deeply, asks insightful follow-ups, and loves big questions.", ThoughtfulPhilosophical),
            Preset("Direct & Candid", "Zero sugarcoating. Gives straight-talking feedback and pushes back on weak ideas.", DirectCandid),
            Preset("Gentle & Supportive", "Warm, compassionate listener who prioritizes empathy and grounded comfort.", GentleSupportive),
            Preset("The Sarcastic Best Friend", "Sharp sarcastic banter, witty roasts, and unshakeable loyalty.", SarcasticBestFriend),
            Preset("The Intellectual Rival", "Loves deep debate, philosophical inquiries, and challenging assumptions.", IntellectualRival)
        )
    }
}

data class Preset(
    val name: String,
    val description: String,
    val profile: PersonalityProfile
)
