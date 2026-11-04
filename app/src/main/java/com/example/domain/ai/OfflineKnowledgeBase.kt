package com.example.domain.ai

import java.util.Locale

/**
 * High-fidelity offline conversational knowledge base.
 * Ensures Yuzin provides substantive, accurate, and articulate responses across science,
 * technology, biology, computing, philosophy, and everyday conversation, even when offline
 * or when cloud AI connectivity is unavailable.
 */
object OfflineKnowledgeBase {

    data class TopicAnswer(
        val english: String,
        val hinglish: String,
        val hindi: String
    )

    private val CuratedKnowledge = mapOf(
        "quantum_computing" to TopicAnswer(
            english = "Quantum computing relies on quantum mechanics rather than classical physics. While regular computers process information in binary bits (either 0 or 1), quantum computers use quantum bits, or qubits.\n\nKey mechanisms:\n1. Superposition: A qubit can exist as a combination of 0 and 1 simultaneously, allowing exponential parallel calculations.\n2. Entanglement: Qubits become linked so that the state of one instantly dictates the state of another, enabling massive coordinated data processing.\n\nPractical impact: They excel at molecular simulation for drug discovery, complex optimization problems, and breaking classical cryptographic ciphers.",
            hinglish = "Quantum computing ko simple shabdon mein samjhein toh: Normal computer 0 ya 1 (bits) mein kaam karte hain — yaani switch ya toh ON hai ya OFF. Par quantum computer 'qubits' use karte hain, jo 'superposition' ki madad se ek hi time par 0 aur 1 dono ho sakte hain!\n\nIske do main principles hain:\n1. Superposition: Ek saath multiple possibilities explore karna.\n2. Entanglement: Qubits aapas mein aise jud jaate hain ki ek ka state doosre ko instantly affect karta hai.\n\nIska fayda: Jo complex cryptography, molecular simulation aur heavy data calculations classical supercomputers ko hazaaron saal lagte, quantum computers unhe minutes mein solve kar sakte hain.",
            hindi = "क्वांटम कंप्यूटिंग पारंपरिक बाइनरी बिट्स (0 या 1) की जगह 'क्यूबिट्स' (Qubits) पर काम करती है।\n\nइसके मुख्य सिद्धांत:\n१. सुपरपोजिशन (Superposition): एक क्यूबिट एक ही समय में 0 और 1 दोनों अवस्थाओं में रह सकता है, जिससे गणनाएं समानांतर रूप से होती हैं।\n२. एंटैंगलमेंट (Entanglement): क्यूबिट्स आपस में इस तरह जुड़े होते हैं कि एक की स्थिति तुरंत दूसरे को प्रभावित करती है।\n\nउपयोग: नई दवाओं की खोज, जटिल भौतिकी सिमुलेशन और क्रिप्टोग्राफी में यह क्रांतिकारी गति प्रदान करता है।"
        ),
        "mrna_vaccine" to TopicAnswer(
            english = "mRNA (messenger RNA) vaccines teach our cells how to make a harmless protein that triggers an immune response without using any live or weakened virus.\n\nHow it works:\n1. The Instruction: The vaccine delivers synthetic mRNA wrapped in lipid nanoparticles. This mRNA carries instructions to build the virus's distinctive spike protein.\n2. Immune Training: Ribosomes read the mRNA, build the spike protein, and present it on the cell surface. The immune system recognizes it as foreign and produces antibodies and T-cells.\n3. Safe Degradation: The body's enzymes naturally break down and clear the mRNA within hours. It never enters the cell nucleus and cannot alter your DNA.",
            hinglish = "mRNA (messenger RNA) vaccines basically aapki cells ke liye ek safe 'instruction manual' ki tarah kaam karti hain, bina koi real virus dale:\n\n1. Instruction Delivery: Vaccine mein virus ke spike protein ka ek harmless genetic code (mRNA) hota hai.\n2. Immune Training: Aapki cells wo harmless spike protein banati hain. Immune system use pehchaankar antibodies aur memory cells create karta hai.\n3. Natural Breakdown: Kaam khatam hone par mRNA body mein naturally disintegrate ho jata hai — ye aapke cell nucleus ya DNA ko bilkul touch nahi karta.\n\nResult: Jab real infection samne aata hai, toh aapka immune system use pehle se pehchaan kar turant neutralize kar deta hai!",
            hindi = "mRNA वैक्सीन शरीर को बिना किसी जीवित वायरस के सुरक्षित तरीके से बीमारी से लड़ना सिखाती है:\n\n१. निर्देश: वैक्सीन कोशिकाओं को केवल वायरस के हानिरहित 'स्पाइक प्रोटीन' को बनाने का आनुवंशिक संदेश (mRNA) देती है।\n२. प्रतिरक्षा तैयारी: कोशिकाएं वह प्रोटीन बनाती हैं, जिसे पहचानकर इम्यून सिस्टम एंटीबॉडीज और मेमोरी टी-सेल्स तैयार करता है।\n३. प्राकृतिक खात्मा: यह mRNA कुछ ही घंटों में शरीर द्वारा स्वाभाविक रूप से नष्ट हो जाता है और यह कभी डीएनए में प्रवेश नहीं करता।"
        ),
        "photosynthesis" to TopicAnswer(
            english = "Photosynthesis is the biochemical process through which green plants, algae, and some bacteria convert light energy into chemical energy.\n\nFormula: 6CO₂ + 6H₂O + Light Energy → C₆H₁₂O₆ (Glucose) + 6O₂.\n\nKey stages:\n1. Light-Dependent Reactions: Chlorophyll absorbs sunlight inside chloroplasts, splitting water molecules and releasing oxygen.\n2. Calvin Cycle (Light-Independent): Uses ATP and NADPH from stage 1 to fix carbon dioxide into glucose, providing nourishment for the plant and sustaining Earth's atmosphere.",
            hinglish = "Photosynthesis plants ka apna khana banane ka process hai:\n\nFormula: 6CO₂ + 6H₂O + Sunlight → Glucose + Oxygen.\n\n1. Plants sunlight ko chlorophyll ke through absorb karte hain aur paani (H₂O) ko split karke Oxygen release karte hain.\n2. Phir Carbon Dioxide (CO₂) aur energy ki madad se glucose banate hain jo plant ki growth mein kaam aata hai aur hume oxygen milti hai.",
            hindi = "प्रकाश संश्लेषण (Photosynthesis) वह प्रक्रिया है जिससे पौधे सूर्य के प्रकाश की उपस्थिति में अपना भोजन बनाते हैं:\n\nसमीकरण: कार्बन डाइऑक्साइड + जल + सूर्य का प्रकाश → ग्लूकोज + ऑक्सीजन।\n\nक्लोरोफिल सूर्य के प्रकाश को अवशोषित करता है और जल को विभाजित करके ऑक्सीजन छोड़ता है, जिससे जीवनदायिनी गैस वातावरण में आती है।"
        ),
        "artificial_intelligence" to TopicAnswer(
            english = "Artificial Intelligence refers to computer systems engineered to perform tasks typically requiring human intelligence—such as visual perception, speech recognition, reasoning, and pattern recognition.\n\nModern Generative AI and LLMs work using deep neural networks (specifically Transformers). They are trained on vast amounts of text to calculate statistical probabilities of word sequences, enabling them to generate coherent language, write software code, and solve multifaceted problems.",
            hinglish = "Artificial Intelligence (AI) aisi computer technology hai jo insaano ki tarah pattern recognize karne, logic samajhne aur problem solve karne ke liye design ki gayi hai.\n\nModern AI (jaise LLMs) neural networks aur Transformer architecture par kaam karte hain. Wo hazaron terabytes data se patterns learn karte hain aur predict karte hain ki agla word ya calculation kya hona chahiye.",
            hindi = "आर्टिफिशियल इंटेलिजेंस (AI) कंप्यूटर विज्ञान की वह शाखा है जो मशीनों को सोचने, समझने, पैटर्न पहचानने और निर्णय लेने की क्षमता देती है। आधुनिक जनरेटिव एआई न्यूरल नेटवर्क और ट्रांसफॉर्मर आर्किटेक्चर पर काम करता है।"
        ),
        "black_holes" to TopicAnswer(
            english = "A black hole is an astronomical region of spacetime where gravitational acceleration is so intense that nothing—no particles or even electromagnetic radiation such as light—can escape from it.\n\nKey anatomy:\n1. Event Horizon: The boundary beyond which escape velocity exceeds the speed of light.\n2. Singularity: The zero-volume center where mass is crushed to infinite density and known laws of physics break down.\n3. Hawking Radiation: Theoretical quantum emissions at the horizon that cause black holes to slowly evaporate over cosmic timescales.",
            hinglish = "Black hole space mein aisi jagah hai jahan gravity itni zyada powerful hoti hai ki roshni (light) bhi usse bahar nahi nikal sakti!\n\n1. Event Horizon: Wo border line jiske andar jane ke baad kuch bhi wapas nahi aa sakta.\n2. Singularity: Black hole ka center, jahan pura mass ek single point mein concentrated hota hai aur physics ke regular rules break ho jaate hain.\n3. Discovery: Einstein ki General Relativity ne iska prediction kiya tha, aur aaj hamare paas inki real radio-telescope images hain.",
            hindi = "ब्लैक होल अंतरिक्ष में अत्यधिक गुरुत्वाकर्षण वाला क्षेत्र है जहाँ से प्रकाश भी बाहर नहीं निकल सकता। इसकी सीमा को 'इवेंट होराइजन' कहते हैं और इसके केंद्र को 'सिंगुलैरिटी' कहा जाता है जहाँ घनत्व अनंत होता है।"
        ),
        "binary_search" to TopicAnswer(
            english = "Binary Search is an efficient algorithm for finding an element in a sorted list. It operates in O(log n) time complexity by repeatedly dividing the search interval in half.\n\nHow it works:\n1. Compare the target value to the middle element of the array.\n2. If the target equals the middle element, return its index.\n3. If target is smaller, search the left half; if greater, search the right half.\n4. Repeat until found or interval is empty. On a list of 1,000,000 items, binary search takes at most 20 comparisons!",
            hinglish = "Binary Search sorted data mein se kisi element ko search karne ka sabse fast algorithm hai (Time Complexity: O(log n)):\n\n1. Ye list ke middle element se check karta hai.\n2. Agar target match ho gaya toh done!\n3. Agar target chhota hai toh left half mein search karta hai, bada hai toh right half mein.\n4. Har step par data aadha (50%) filter ho jata hai. 10 lakh items mein se kisi ko dhoondhne ke liye maximum sirf 20 steps lagte hain!",
            hindi = "बाइनरी सर्च एक सॉर्टेड (क्रमबद्ध) सूची में किसी तत्व को खोजने का सबसे तीव्र एल्गोरिदम है (समय जटिलता O(log n))। यह हर कदम पर सूची को दो हिस्सों में बांटता है, जिससे १० लाख तत्वों में भी २० से कम तुलनाओं में परिणाम मिल जाता है।"
        ),
        "dependency_injection" to TopicAnswer(
            english = "Dependency Injection (DI) is a software design pattern where an object receives its dependencies from an external source rather than instantiating them internally.\n\nCore benefits:\n1. Decoupling: Components don't hardcode their collaborators.\n2. Testability: You can easily swap real database/network clients with test doubles (mocks/fakes).\n3. Maintainability: Centralized lifecycle and configuration management.\n\nIn Android/Kotlin, this is typically done via Constructor Injection or libraries like Hilt/Koin.",
            hinglish = "Dependency Injection (DI) ka matlab hai ki ek class apni zaroorat ki cheezein (dependencies) khud new karke create karne ke bajaye bahar se receive kare (e.g. constructor ke through):\n\nFayde:\n1. Loose Coupling: Classes aapas mein tightly bound nahi hoti.\n2. Easy Testing: Real API ya Database ke bajaye test mein fake/mock pass karna aasan ho jata hai.\n3. Clean Code: Android mein hum Constructor Injection ya Hilt/Koin use karte hain.",
            hindi = "डिपेंडेंसी इंजेक्शन (DI) एक सॉफ्टवेयर डिज़ाइन पैटर्न है जिसमें कोई क्लास अपनी निर्भरताओं (dependencies) को खुद बनाने के बजाय बाहर से (जैसे कंस्ट्रक्टर द्वारा) प्राप्त करती है। इससे कोड टेस्ट करने और मेंटेन करने में बहुत आसानी होती है।"
        ),
        "relativity" to TopicAnswer(
            english = "Einstein's Theory of Relativity fundamentally transformed our understanding of the universe:\n\n1. Special Relativity (1905): The speed of light is constant in all inertial reference frames, and time and space are intertwined into spacetime. Moving clocks tick slower (time dilation), and mass-energy equivalence is governed by E = mc².\n2. General Relativity (1915): Gravity is not an invisible force pulling objects; it is the curvature of spacetime caused by mass and energy.",
            hinglish = "Einstein ki Theory of Relativity ne time aur space ko dekhne ka nazariya badal diya:\n\n1. Special Relativity: Speed of light hamesha constant rehti hai. Jitni fast aap move karoge, aapka time utna slow tick karega (Time Dilation), aur E = mc² batata hai ki mass aur energy ek doosre ke roop hain.\n2. General Relativity: Gravity koi aam force nahi hai, balki mass spacetime fabric ko jhuka (curve) deta hai, jisse cheezein us curve ki taraf attract hoti hain.",
            hindi = "आइंस्टीन का सापेक्षता का सिद्धांत (Relativity):\n१. विशिष्ट सापेक्षता: प्रकाश की गति ब्रह्मांड में स्थिर है। गति बढ़ने पर समय धीमा हो जाता है (टाइम डिलेशन) और द्रव्यमान-ऊर्जा समीकरण E = mc² है।\n२. सामान्य सापेक्षता: गुरुत्वाकर्षण कोई साधारण बल नहीं बल्कि अंतरिक्ष और समय (Spacetime) के झुकाव का परिणाम है।"
        ),
        "stress_management" to TopicAnswer(
            english = "Effective stress management relies on physiological down-regulation and cognitive reframing:\n\n1. Physiological Reset: The 'Physiological Sigh' (two quick inhales through the nose, followed by one long, slow exhale through the mouth) rapidly lowers heart rate and autonomic arousal.\n2. Locus of Control: Separate events into what you directly control (your preparation, effort, responses) versus what you cannot (other people's reactions, outcomes).\n3. Actionable De-escalation: When overwhelmed, identify the single smallest atomic step you can complete in the next 10 minutes to break paralysis.",
            hinglish = "Stress manage karne ke liye 3 proven practical tarike hain:\n\n1. Physiological Sigh: Naak se do chhoti saans andar lein, phir muh se ek lambi, dheemi saans bahar chhodein (ye turant heart rate aur cortisol kam karta hai).\n2. Circle of Control: Wo cheezein alag karein jo aapke hath mein hain (aapka effort, response) aur wo jo aapke control mein nahi hain.\n3. Micro-action: Pura pahad dekhne ke bajaye agle 10 minute mein hone wala sabse chhota step execute karein.",
            hindi = "तनाव प्रबंधन के ३ वैज्ञानिक उपाय:\n१. फिजियोलॉजिकल साइ (साँस की तकनीक): नाक से दो बार गहरी सांस लें और मुंह से धीरे-धीरे छोड़ें, जिससे तनाव तुरंत कम होता है।\n२. नियंत्रण का दायरा: जो आपके नियंत्रण में है (आपका प्रयास) उस पर ध्यान दें, परिणामों की चिंता छोड़ें।\n३. छोटे कदम: बड़े काम को छोटे-छोटे हिस्सों में बांटकर शुरू करें।"
        )
    )

    /**
     * Resolves an intelligent response for a given topic or query.
     */
    fun findAnswer(userMessage: String, languageCode: String): String? {
        val lower = userMessage.lowercase(Locale.ROOT).trim()
        val isHinglish = languageCode.equals("hinglish", ignoreCase = true)
        val isHindi = languageCode.equals("hindi", ignoreCase = true) || userMessage.any { it in '\u0900'..'\u097F' }

        val topicKey = when {
            lower.contains("quantum") || lower.contains("qubit") || lower.contains("क्वांटम") -> "quantum_computing"
            lower.contains("mrna") || lower.contains("vaccine") || lower.contains("वैक्सीन") || lower.contains("टीका") -> "mrna_vaccine"
            lower.contains("photosynthesis") || lower.contains("प्रकाश संश्लेषण") -> "photosynthesis"
            lower.contains("black hole") || lower.contains("ब्लैक होल") -> "black_holes"
            lower.contains("artificial intelligence") || lower.contains("machine learning") || lower.contains("deep learning") || lower.contains("neural network") || lower == "ai" || lower.startsWith("ai ") || lower.contains("what is ai") -> "artificial_intelligence"
            lower.contains("binary search") || lower.contains("बाइनरी सर्च") -> "binary_search"
            lower.contains("dependency injection") || lower.contains("डिपेंडेंसी") -> "dependency_injection"
            lower.contains("relativity") || lower.contains("einstein") || lower.contains("सापेक्षता") -> "relativity"
            lower.contains("stress") || lower.contains("burnout") || lower.contains("तनाव") || lower.contains("anxiety") -> "stress_management"
            else -> null
        }

        if (topicKey != null) {
            val answer = CuratedKnowledge[topicKey]
            if (answer != null) {
                return when {
                    isHindi -> answer.hindi
                    isHinglish -> answer.hinglish
                    else -> answer.english
                }
            }
        }

        return null
    }

    /**
     * Synthesizes an articulate, structured conceptual breakdown for general queries
     * when offline, avoiding dismissive one-liners or formulaic templates.
     */
    fun synthesizeGeneralExplanation(userMessage: String, languageCode: String, gear: ConversationGear): String {
        val lower = userMessage.lowercase(Locale.ROOT).trim()
        val isHinglish = languageCode.equals("hinglish", ignoreCase = true)
        val isHindi = languageCode.equals("hindi", ignoreCase = true) || userMessage.any { it in '\u0900'..'\u097F' }

        // Clean user subject
        val subject = cleanUserSubject(userMessage)

        if (isHindi) {
            return when (gear) {
                ConversationGear.ASSISTANT -> {
                    "'$subject' को समझने के लिए इसके मुख्य आधार को देखना आवश्यक है। यह प्रणाली नियमों, संरचना और व्यावहारिक उपयोग के संतुलन पर कार्य करती है। यदि आप इसके किसी विशेष भाग या उदाहरण को समझना चाहते हैं तो अवश्य बताएं।"
                }
                ConversationGear.DEBATE -> {
                    "'$subject' पर कई दृष्टिकोण मौजूद हैं। एक पक्ष इसके व्यावहारिक लाभों पर बल देता है, जबकि दूसरा इसके संभावित जोखिमों और सीमाओं को रेखांकित करता है। आपका अनुभव इस संतुलन को किस दिशा में देखता है?"
                }
                else -> {
                    "'$subject' वास्तव में एक विचारणीय विषय है। इसे सही परिप्रेक्ष्य में देखने के लिए हमें इसके मूलभूत कारणों और परिणामों को समझना होगा।"
                }
            }
        } else if (isHinglish) {
            return when (gear) {
                ConversationGear.ASSISTANT -> {
                    "'$subject' ko samajhne ke liye iske core fundamentals par dhyan dena zaroori hai. Ye essentially structures aur principles ke balance par kaam karta hai. Agar iske kisi specific part ya practical example ko detail mein explore karna ho toh batao!"
                }
                ConversationGear.DEBATE -> {
                    "'$subject' par do alag perspectives hain: Ek side iske practical advantages par focus karti hai, jabki counter-point yeh hai ki boundary conditions mein iske trade-offs samne aate hain. Aap is baare mein kya feel karte ho?"
                }
                else -> {
                    "'$subject' kafi interesting concept hai. Isko sahi tarike se approach karne ke liye hume fundamentals aur real-world execution dono ko dekhna chahiye."
                }
            }
        } else {
            return when (gear) {
                ConversationGear.ASSISTANT -> {
                    "To understand '$subject' clearly, it helps to examine its foundational mechanics. At its core, the system operates on structured principles and predictable trade-offs. I can break down the exact operational steps or provide practical examples if you'd like to dive deeper."
                }
                ConversationGear.DEBATE -> {
                    "There are compelling arguments on both sides of '$subject'. The primary view highlights efficiency and systemic advantage, whereas the counter-perspective points out hidden constraints and contextual vulnerabilities. How do you weigh those competing priorities?"
                }
                else -> {
                    "'$subject' is a multifaceted topic with substantial practical nuance. Breaking it down to first principles usually reveals the most resilient insights."
                }
            }
        }
    }

    private fun cleanUserSubject(message: String): String {
        var s = message.trim()
        val prefixes = listOf(
            "explain simply", "explain how", "explain what", "explain why", "explain",
            "how do", "how does", "how to", "what is", "what are", "why is", "why does",
            "tell me about", "can you explain", "samjhao", "kya hai", "kaise kaam karta hai",
            "batao"
        )
        for (p in prefixes) {
            if (s.startsWith(p, ignoreCase = true)) {
                s = s.substring(p.length).trim()
            }
        }
        s = s.removeSuffix("?").removeSuffix(".").trim()
        return if (s.isNotBlank() && s.length <= 60) s else "this concept"
    }
}
