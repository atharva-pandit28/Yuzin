package com.example.domain.knowledge

/**
 * Modular, domain-complete Phase 23 extension to [WorldKnowledgeEngine] providing verified,
 * structured, multilingual (English, Hinglish, Hindi) educational knowledge across all 20
 * knowledge domains including Cybersecurity, Calculus, Statistics/Bayes, Quantum Mechanics,
 * Astrophysics, Chemistry, Health Physiology, AI/Transformers, Law, Philosophy, Psychology,
 * Economics, Politics, Environment, Literature, Business, Education, and Everyday Science.
 */
object ExtendedDomainKnowledgeCatalog {

    data class DomainCatalogEntry(
        val id: String,
        val domain: KnowledgeDomain,
        val field: KnowledgeField,
        val keywords: List<String>,
        val semanticConcepts: List<String>,
        val english: String,
        val hinglish: String,
        val hindi: String
    )

    val Entries: List<DomainCatalogEntry> = listOf(
        // 1. CYBERSECURITY EDUCATION (CS & Technology)
        DomainCatalogEntry(
            id = "cybersecurity_encryption_phishing_zerotrust",
            domain = KnowledgeDomain.CS_PROGRAMMING,
            field = KnowledgeField.TECHNOLOGY_AND_ENGINEERING,
            keywords = listOf(
                "cybersecurity", "cyber security", "phishing", "zero trust", "zero-trust",
                "encryption", "aes", "rsa", "ransomware", "multi-factor authentication", "mfa",
                "two-factor", "sql injection", "password security", "साइबर सुरक्षा", "एन्क्रिप्शन", "फ़िशिंग"
            ),
            semanticConcepts = listOf(
                "security", "cryptography", "tls", "https", "malware", "social engineering",
                "authentication", "least privilege", "defense in depth", "breach", "firewall"
            ),
            english = "Cybersecurity protects systems, networks, and data through layered defense rather than any single tool:\n\n" +
                "1. Encryption (Confidentiality & Integrity): Symmetric ciphers like AES-256 encrypt stored or streamed data at high speed, while asymmetric cryptography (RSA/ECC) and TLS handshakes establish secure keys over untrusted networks.\n" +
                "2. Identity & Zero Trust: Zero Trust follows 'never trust, always verify'—combining Phishing-Resistant Multi-Factor Authentication (MFA/passkeys) with least-privilege access so a single stolen password cannot compromise an entire system.\n" +
                "3. Common Attack Vectors & Defense: Phishing exploits human urgency to steal credentials; SQL injection exploits unsanitized inputs (prevented via parameterized queries); ransomware locks files via malware (mitigated via immutable offline backups and timely patching).",
            hinglish = "Cybersecurity ka core rule hai 'Defense in Depth'—sirf ek antivirus par depend rehne ke bajaye multiple security layers rakhna:\n\n" +
                "1. Encryption (AES & Asymmetric/TLS): AES-256 data ko fast encrypt karta hai, aur public/private keys (RSA/ECC) secure HTTPS connection banati hain taaki beech mein koi data read na kar sake.\n" +
                "2. Zero Trust & MFA: Zero Trust ka matlab hai 'Never trust, always verify'. Strong passkeys ya hardware MFA aur least-privilege access se ek password leak hone par bhi system safe rehta hai.\n" +
                "3. Common Attacks: Phishing fake links se login churaata hai; SQL injection unsanitized database inputs se hota hai (parameterized queries se rukta hai); ransomware se bachne ke liye updates aur offline backups zaroori hain.",
            hindi = "साइबर सुरक्षा (Cybersecurity) प्रणालियों और डेटा की रक्षा के लिए बहु-स्तरीय सुरक्षा सिद्धांतों पर कार्य करती है:\n\n" +
                "१. एन्क्रिप्शन (Encryption): सममित एन्क्रिप्शन (जैसे AES-256) डेटा को सुरक्षित रखता है, जबकि असममित क्रिप्टोग्राफी (RSA/ECC) और TLS असुरक्षित नेटवर्क पर सुरक्षित संवाद स्थापित करते हैं।\n" +
                "२. ज़ीरो ट्रस्ट और एमएफए (Zero Trust & MFA): बिना सत्यापन किसी भी उपयोगकर्ता या डिवाइस पर भरोसा न करना, न्यूनतम विशेषाधिकार (Least Privilege) और बहु-कारक प्रमाणीकरण (MFA) लागू करना।\n" +
                "३. प्रमुख खतरे व बचाव: फ़िशिंग से सतर्क रहना, SQL इंजेक्शन रोकने हेतु पैरामीटराइज्ड क्वेरी का उपयोग करना, और रैनसमवेयर से बचाव के लिए नियमित अपडेट तथा ऑफलाइन बैकअप रखना।"
        ),

        // 2. MATHEMATICS & STATISTICS: CALCULUS
        DomainCatalogEntry(
            id = "calculus_derivatives_integrals",
            domain = KnowledgeDomain.MATHEMATICS_STATISTICS,
            field = KnowledgeField.MATHEMATICS_AND_EDUCATION,
            keywords = listOf(
                "calculus", "derivative", "derivatives", "integral", "integration",
                "differentiation", "fundamental theorem of calculus", "rate of change",
                "कैलकुलस", "अवकलन", "समाकलन"
            ),
            semanticConcepts = listOf(
                "slope", "tangent", "area under curve", "limit", "dx", "gradient", "optimization"
            ),
            english = "Calculus provides the mathematical language of continuous change and accumulation:\n\n" +
                "1. Derivatives (Instantaneous Rate of Change): The derivative f'(x) measures the slope of a curve at a single point—for instance, velocity is the derivative of position with respect to time.\n" +
                "2. Integrals (Accumulation & Area): The definite integral ∫ f(x) dx sums infinitely thin slices to compute total area, distance traveled, or accumulated volume.\n" +
                "3. Fundamental Theorem of Calculus: Differentiation and integration are inverse operations—integrating a rate of change recovers total net change over an interval.",
            hinglish = "Calculus lagatar badalti cheezon (continuous change) aur total accumulation ko samajhne ka math framework hai:\n\n" +
                "1. Derivative (Rate of Change): Kisi exact instant par badlaav ki speed ya curve ka slope batata hai—jaise position ka derivative velocity hoti hai.\n" +
                "2. Integral (Accumulation): Chhote-chhote infinitely thin parts ko jod kar total area, distance ya volume nikalta hai.\n" +
                "3. Core Connection: Fundamental Theorem of Calculus dikhata hai ki differentiation aur integration ek doosre ke exact inverse processes hain.",
            hindi = "कैलकुलस (कलन) सतत परिवर्तन और संचय का गणितीय विज्ञान है:\n\n" +
                "१. अवकलन (Derivative): किसी विशेष क्षण पर परिवर्तन की तात्कालिक दर या वक्र की ढाल (Slope) दर्शाता है—जैसे दूरी का अवकलन वेग होता है।\n" +
                "२. समाकलन (Integral): सूक्ष्म भागों को जोड़कर वक्र के नीचे का कुल क्षेत्रफल, तय दूरी या आयतन ज्ञात करता है।\n" +
                "३. मूल प्रमेय: अवकलन और समाकलन एक-दूसरे की विपरीत (Inverse) प्रक्रियाएं हैं।"
        ),

        // 3. MATHEMATICS & STATISTICS: BAYES & PROBABILITY
        DomainCatalogEntry(
            id = "bayes_theorem_probability",
            domain = KnowledgeDomain.MATHEMATICS_STATISTICS,
            field = KnowledgeField.MATHEMATICS_AND_EDUCATION,
            keywords = listOf(
                "bayes theorem", "bayes' theorem", "conditional probability", "prior probability",
                "posterior probability", "base rate fallacy", "बेयस प्रमेय", "संभाव्यता"
            ),
            semanticConcepts = listOf(
                "bayesian", "likelihood", "evidence update", "false positive", "statistics", "probability"
            ),
            english = "Bayes' Theorem quantifies how rational beliefs or probabilities should update when new evidence arrives:\n\n" +
                "Formula: P(A | B) = [P(B | A) × P(A)] / P(B)\n" +
                "1. Components: P(A) is your prior baseline probability before seeing evidence; P(B | A) is the likelihood of observing evidence B if A is true; P(A | B) is the updated posterior probability.\n" +
                "2. Base Rate Lesson: Even a 99% accurate medical test produces many false positives if the condition itself is very rare (low prior P(A))—ignoring this causes the Base Rate Fallacy.",
            hinglish = "Bayes' Theorem batata hai ki naya evidence milne par kisi event ki probability kaise update karni chahiye:\n\n" +
                "Formula: P(A | B) = [P(B | A) × P(A)] / P(B)\n" +
                "1. Prior vs Posterior: P(A) aapka shuruati baseline chance (prior) hai, aur naye test ya clue B ke baad updated probability P(A | B) milti hai.\n" +
                "2. Real Insight: Agar koi disease bahut rare hai, toh 99% accurate test mein bhi false positives aana normal hai—isliye base rate dekhna zaroori hota hai.",
            hindi = "बेयस प्रमेय (Bayes' Theorem) बताता है कि नए साक्ष्य मिलने पर किसी घटना की संभाव्यता को कैसे अद्यतन किया जाए:\n\n" +
                "सूत्र: P(A | B) = [P(B | A) × P(A)] / P(B)\n" +
                "१. यह पूर्व संभावना (Prior) को नए प्रमाण (Likelihood) के साथ जोड़कर अद्यतन संभावना (Posterior) देता है।\n" +
                "२. चिकित्सा परीक्षणों, स्पैम फ़िल्टरिंग और मशीन लर्निंग में आधार दर (Base Rate) की अनदेखी से बचने के लिए इसका व्यापक उपयोग होता है।"
        ),

        // 4. PHYSICS & ASTRONOMY: QUANTUM MECHANICS
        DomainCatalogEntry(
            id = "quantum_mechanics_wave_particle",
            domain = KnowledgeDomain.SCIENCE_PHYSICS,
            field = KnowledgeField.SCIENCE_AND_NATURE,
            keywords = listOf(
                "quantum mechanics", "wave-particle duality", "heisenberg", "uncertainty principle",
                "schrodinger", "double slit", "wave function", "क्वांटम यांत्रिकी", "अनिश्चितता सिद्धांत"
            ),
            semanticConcepts = listOf(
                "quantum physics", "planck", "discrete energy", "probability amplitude", "electron orbital"
            ),
            english = "Quantum mechanics governs nature at atomic and subatomic scales where classical intuition breaks down:\n\n" +
                "1. Discrete Quanta & Wave-Particle Duality: Energy is exchanged in discrete packets (quanta, E = hν), and electrons/photons exhibit both localized particle detections and wave interference (double-slit experiment).\n" +
                "2. Wavefunction & Probability: Rather than definite trajectories, a system is described by a wavefunction ψ whose squared amplitude gives the probability density of outcomes.\n" +
                "3. Heisenberg Uncertainty Principle: Conjugate properties like position and momentum cannot both be measured with arbitrary precision simultaneously (Δx·Δp ≥ ħ/2)—a fundamental property of nature, not merely instrument error.",
            hinglish = "Quantum Mechanics atomic scale par nature ke rules samjhati hai jahan normal classical physics fail ho jati hai:\n\n" +
                "1. Wave-Particle Duality: Photons aur electrons wave ki tarah interfere bhi karte hain aur particle ki tarah detect bhi hote hain (Double-slit experiment).\n" +
                "2. Probability Wavefunction: Electron ki exact location ke bajaye probability cloud hota hai.\n" +
                "3. Uncertainty Principle: Heisenberg ke mutabiq kisi quantum particle ki exact position aur exact momentum ek saath infinitely accurately measure nahi kiye ja sakte.",
            hindi = "क्वांटम यांत्रिकी परमाणु और उप-परमाणु स्तर पर प्रकृति के नियमों का वर्णन करती है:\n\n" +
                "१. तरंग-कण द्वैत (Wave-Particle Duality): इलेक्ट्रॉन और फोटॉन तरंग तथा कण दोनों के गुण प्रदर्शित करते हैं।\n" +
                "२. तरंग फलन व संभाव्यता: कणों की निश्चित कक्षा के बजाय उनकी स्थिति संभाव्यता वितरण (Wavefunction) से व्यक्त होती है।\n" +
                "३. हाइजेनबर्ग अनिश्चितता सिद्धांत: किसी कण की सटीक स्थिति और संवेग को एक साथ पूर्ण शुद्धता से मापना भौतिक रूप से असंभव है।"
        ),

        // 5. ASTRONOMY & SPACE: DARK MATTER, EXOPLANETS & COSMOLOGY
        DomainCatalogEntry(
            id = "dark_matter_exoplanets_big_bang",
            domain = KnowledgeDomain.SPACE_ASTRONOMY,
            field = KnowledgeField.SPACE_FUTURE_UNSOLVED,
            keywords = listOf(
                "dark matter", "dark energy", "big bang", "exoplanet", "exoplanets",
                "cosmic microwave background", "redshift", "expansion of the universe",
                "डार्क मैटर", "बिग बैंग", "बहिर्ग्रह"
            ),
            semanticConcepts = listOf(
                "cosmology", "astrophysics", "galaxy rotation curve", "gravitational lensing", "habitable zone"
            ),
            english = "Modern astrophysics reveals a dynamic, expanding cosmos dominated by unseen components:\n\n" +
                "1. The Big Bang & Expansion: Galactic redshifts and the uniform Cosmic Microwave Background (CMB) show spacetime has been expanding and cooling from a hot, dense early state ~13.8 billion years ago.\n" +
                "2. Dark Matter (~27% of universe): Non-luminous matter inferred from flat galaxy rotation curves and gravitational lensing—binding galaxies together without emitting light.\n" +
                "3. Dark Energy (~68% of universe) & Exoplanets: Dark energy drives the accelerating expansion of space, while thousands of confirmed exoplanets (often found via transit dimming) include rocky worlds inside habitable zones where liquid water could exist.",
            hinglish = "Modern Astrophysics dikhati hai ki hamara universe ~13.8 billion saal se expand ho raha hai aur uska zyada hissa invisible hai:\n\n" +
                "1. Big Bang & CMB: Galaxies ka redshift aur Cosmic Microwave Background radiation early hot universe ka strongest proof hain.\n" +
                "2. Dark Matter (~27%): Ye light emit nahi karta par iski gravity galaxies ko toote bina hold karke rakhti hai.\n" +
                "3. Dark Energy (~68%) & Exoplanets: Dark energy universe ke expansion ko accelerate kar rahi hai, aur space telescopes ne hazaron exoplanets discover kiye hain.",
            hindi = "आधुनिक खगोल भौतिकी ब्रह्मांड की संरचना और विस्तार को स्पष्ट करती है:\n\n" +
                "१. बिग बैंग व विस्तार: आकाशगंगाओं का रेडशिफ्ट और कॉस्मिक माइक्रोवेव बैकग्राउंड (CMB) प्रमाणित करते हैं कि ब्रह्मांड लगभग १३.८ अरब वर्षों से विस्तार कर रहा है।\n" +
                "२. डार्क मैटर (~२७%): यह प्रकाश उत्सर्जित नहीं करता, पर इसके गुरुत्वाकर्षण के कारण आकाशगंगाएं बंधी रहती हैं।\n" +
                "३. डार्क एनर्जी (~६८%) व एक्सोप्लैनेट: डार्क एनर्जी ब्रह्मांड के त्वरित विस्तार का कारण है, और अन्य तारों की परिक्रमा करने वाले हजारों बहिर्ग्रह (Exoplanets) खोजे जा चुके हैं।"
        ),

        // 6. CHEMISTRY & BIOLOGY: CHEMICAL BONDING & ACIDS/BASES
        DomainCatalogEntry(
            id = "chemical_bonding_acids_bases",
            domain = KnowledgeDomain.CHEMISTRY_BIOLOGY,
            field = KnowledgeField.SCIENCE_AND_NATURE,
            keywords = listOf(
                "covalent bond", "ionic bond", "chemical bonding", "acids and bases", "ph scale",
                "stoichiometry", "catalyst", "activation energy", "सहसंयोजक बंध", "अम्ल क्षार"
            ),
            semanticConcepts = listOf(
                "valence electron", "hydrogen ion", "molecule", "chemical reaction", "equilibrium"
            ),
            english = "Chemical reactivity arises from how atoms stabilize their outer valence electron shells:\n\n" +
                "1. Ionic vs Covalent Bonds: Ionic bonds transfer electrons completely between metals and non-metals (creating charged ions like Na⁺Cl⁻), whereas covalent bonds share electron pairs between atoms (like H₂O or organic carbon chains).\n" +
                "2. Acids, Bases & pH: Acids donate protons (H⁺ ions; pH < 7), while bases accept protons or release OH⁻ (pH > 7); the pH scale is logarithmic, so each step of 1 represents a 10× change in H⁺ concentration.\n" +
                "3. Catalysts: Lower the activation energy barrier of a reaction so it proceeds rapidly without the catalyst itself being consumed.",
            hinglish = "Chemistry mein atoms apna outer electron shell stable karne ke liye bonds banate hain:\n\n" +
                "1. Ionic vs Covalent: Ionic bond mein ek atom electron donate karta hai aur doosra leta hai (jaise NaCl salt), jabki covalent bond mein atoms electrons share karte hain (jaise paani H₂O).\n" +
                "2. Acids, Bases & pH: Acid H⁺ ions dete hain (pH < 7) aur bases accept karte hain (pH > 7). pH logarithmic scale hai—har 1 unit ka farq 10x acidity badalta hai.\n" +
                "3. Catalysts: Reaction ki activation energy kam karke speed badhate hain bina khud consume hue.",
            hindi = "रासायनिक अभिक्रियाएं परमाणुओं के बाह्य इलेक्ट्रॉनों के स्थायित्व पर आधारित होती हैं:\n\n" +
                "१. आयनिक बनाम सहसंयोजक बंध: आयनिक बंध में इलेक्ट्रॉन का स्थानांतरण होता है (जैसे NaCl), जबकि सहसंयोजक बंध में इलेक्ट्रॉनों की साझेदारी होती है (जैसे जल H₂O)।\n" +
                "२. अम्ल, क्षार व pH पैमाना: अम्ल H⁺ आयन देते हैं (pH < 7) और क्षार ग्रहण करते हैं (pH > 7)। प्रत्येक pH इकाई १० गुना सांद्रता का अंतर दर्शाती है।\n" +
                "३. उत्प्रेरक (Catalyst): सक्रियण ऊर्जा को कम करके अभिक्रिया की गति बढ़ाते हैं।"
        ),

        // 7. MEDICINE & HEALTH EDUCATION: DIABETES & METABOLIC PHYSIOLOGY
        DomainCatalogEntry(
            id = "diabetes_hypertension_physiology",
            domain = KnowledgeDomain.MEDICINE_HEALTH_EDUCATION,
            field = KnowledgeField.MEDICINE_AND_HEALTH,
            keywords = listOf(
                "type 2 diabetes", "diabetes", "insulin resistance", "blood sugar", "hypertension",
                "high blood pressure", "glucose metabolism", "मधुमेह", "उच्च रक्तचाप"
            ),
            semanticConcepts = listOf(
                "pancreas", "beta cells", "metabolic", "cardiovascular risk", "endocrine"
            ),
            english = "From an educational physiology standpoint, diabetes and hypertension reflect dysregulation of metabolic and vascular homeostasis:\n\n" +
                "1. Glucose & Insulin Regulation: Normally, pancreatic beta cells release insulin so muscle, fat, and liver cells absorb blood glucose. In Type 1 diabetes, autoimmune destruction halts insulin production; in Type 2 diabetes, peripheral cells develop insulin resistance.\n" +
                "2. Hypertension Mechanics: Persistent elevation of arterial blood pressure forces the heart to pump against higher vascular resistance, straining arterial walls, kidneys, and microvasculature.\n" +
                "3. Educational Boundary: This overview is strictly educational and non-diagnostic. Symptoms, lab thresholds (such as HbA1c), or treatment choices should always be evaluated by a qualified physician.",
            hinglish = "Educational physiology ke nazariye se Diabetes aur Hypertension metabolic aur vascular balance se jude hain:\n\n" +
                "1. Insulin & Glucose: Pancreas insulin banata hai jo blood sugar ko cells mein energy ke liye le jata hai. Type 2 diabetes mein cells insulin ke liye resistant ho jati hain.\n" +
                "2. Hypertension (High BP): Arteries mein lagatar high pressure rehne se heart aur kidneys par extra load padta hai.\n" +
                "3. Medical Notice: Ye sirf educational jankari hai—diagnosis ya treatment ke liye hamesha qualified doctor se consult karein.",
            hindi = "शैक्षणिक शरीर क्रिया विज्ञान की दृष्टि से मधुमेह और उच्च रक्तचाप उपापचय और रक्त वाहिका संतुलन से जुड़े हैं:\n\n" +
                "१. इंसुलिन व ग्लूकोज़: अग्न्याशय से निकलने वाला इंसुलिन रक्त शर्करा को कोशिकाओं में पहुंचाता है। टाइप-२ मधुमेह में कोशिकाएं इंसुलिन के प्रति प्रतिरोधी (Insulin Resistant) हो जाती हैं।\n" +
                "२. उच्च रक्तचाप: धमनियों में निरंतर अधिक दबाव हृदय और गुर्दों पर अतिरिक्त भार डालता है।\n" +
                "३. स्वास्थ्य परामर्श: यह विवरण केवल शैक्षणिक है; किसी भी चिकित्सीय निर्णय या जांच के लिए योग्य चिकित्सक से परामर्श लें।"
        ),

        // 8. MEDICINE & HEALTH: ANTIBIOTIC RESISTANCE
        DomainCatalogEntry(
            id = "antibiotic_resistance_pathogens",
            domain = KnowledgeDomain.MEDICINE_HEALTH_EDUCATION,
            field = KnowledgeField.MEDICINE_AND_HEALTH,
            keywords = listOf(
                "antibiotic resistance", "antimicrobial resistance", "superbug", "bacteria vs virus",
                "antibiotics work", "एंटीबायोटिक प्रतिरोध", "जीवाणु और वायरस"
            ),
            semanticConcepts = listOf(
                "natural selection", "microbiology", "pathogen", "peptidoglycan", "prescription compliance"
            ),
            english = "Antibiotic resistance is a direct real-world example of natural selection in microorganisms:\n\n" +
                "1. Bacteria vs Viruses: Antibiotics disrupt bacterial structures (such as peptidoglycan cell walls or 70S bacterial ribosomes); they have zero effect on viruses, which hijack host cellular machinery.\n" +
                "2. How Resistance Spreads: Overusing or halting antibiotics early kills susceptible bacteria while leaving mutant resistant strains to survive, multiply, and share resistance plasmids.\n" +
                "3. Educational Notice: Always follow licensed clinicians' guidance on whether an infection is bacterial or viral rather than self-medicating.",
            hinglish = "Antibiotic resistance microbiology mein natural selection ka direct example hai:\n\n" +
                "1. Bacteria vs Virus: Antibiotics sirf bacteria par kaam karti hain, viruses (jaise common cold/flu) par bilkul kaam nahi karti.\n" +
                "2. Resistance Kaise Banta Hai: Bina zaroorat ya adhoora course lene se kamzor bacteria mar jaate hain aur resistant bacteria survive karke multiply ho jaate hain.\n" +
                "3. Medical Notice: Antibiotics hamesha qualified doctor ki salah se hi leni chahiye.",
            hindi = "एंटीबायोटिक प्रतिरोध सूक्ष्मजीवों में प्राकृतिक चयन का प्रत्यक्ष उदाहरण है:\n\n" +
                "१. जीवाणु बनाम वायरस: एंटीबायोटिक केवल जीवाणुओं पर कार्य करते हैं; जुकाम या फ्लू जैसे वायरस पर इनका कोई प्रभाव नहीं होता।\n" +
                "२. प्रतिरोध का विकास: अनावश्यक उपयोग या अधूरा कोर्स करने से प्रतिरोधी जीवाणु जीवित रहकर फैलते जाते हैं।\n" +
                "३. स्वास्थ्य परामर्श: बिना चिकित्सकीय सलाह के एंटीबायोटिक्स का सेवन न करें।"
        ),

        // 9. AI & MACHINE LEARNING: TRANSFORMERS, ATTENTION & HALLUCINATION
        DomainCatalogEntry(
            id = "transformers_llm_hallucinations",
            domain = KnowledgeDomain.AI_MACHINE_LEARNING,
            field = KnowledgeField.TECHNOLOGY_AND_ENGINEERING,
            keywords = listOf(
                "transformer", "transformers", "self-attention", "attention mechanism",
                "llm hallucination", "hallucination", "large language model", "rag",
                "ट्रांसफॉर्मर मॉडल", "लार्ज लैंग्वेज मॉडल"
            ),
            semanticConcepts = listOf(
                "token prediction", "context window", "softmax", "grounding", "probabilistic model"
            ),
            english = "Transformer-based Large Language Models (LLMs) generate text by predicting contextually probable next tokens rather than querying a deterministic fact table:\n\n" +
                "1. Self-Attention: Each token computes relevance weights (Query–Key–Value) against all other tokens in the context window simultaneously, capturing long-range dependencies in syntax and meaning.\n" +
                "2. Why Hallucinations Happen: Because training optimizes statistical likelihood over text patterns, a model can produce fluent, confident prose even when facts are absent from its weights or ambiguous.\n" +
                "3. Mitigation: Retrieval-Augmented Generation (RAG), live search grounding, and verifying mathematical calculations externally markedly reduce factual drift.",
            hinglish = "Transformer LLMs kisi fixed database se copy-paste karne ke bajaye context dekh kar next token ki probability predict karte hain:\n\n" +
                "1. Self-Attention: Har word poore sentence ke baki words se apna connection (Query-Key-Value) ek saath compute karta hai.\n" +
                "2. Hallucinations Kyun Hoti Hain: Model fluent text predict karne par trained hota hai—isliye jab exact fact missing ho toh wo confident par galat baat bana sakta hai.\n" +
                "3. Solution: Live search grounding, RAG aur external verification reliability kaafi badhate hain.",
            hindi = "ट्रांसफॉर्मर आधारित लार्ज लैंग्वेज मॉडल (LLM) संदर्भ के अनुसार अगले शब्द की संभाव्यता का अनुमान लगाते हैं:\n\n" +
                "१. सेल्फ-अटेंशन: प्रत्येक टोकन पूरे संदर्भ में अन्य शब्दों से अपना संबंध एक साथ गणना करता है।\n" +
                "२. मतिभ्रम (Hallucination): चूंकि मॉडल सांख्यिकीय प्रवाह पर आधारित होते हैं, सटीक जानकारी न होने पर वे आत्मविश्वास से गलत तथ्य गढ़ सकते हैं।\n" +
                "३. समाधान: लाइव खोज ग्राउंडिंग (RAG) और बाहरी सत्यापन सटीकता बढ़ाते हैं।"
        ),

        // 10. AI & MACHINE LEARNING: GRADIENT DESCENT & BACKPROPAGATION
        DomainCatalogEntry(
            id = "neural_networks_gradient_descent",
            domain = KnowledgeDomain.AI_MACHINE_LEARNING,
            field = KnowledgeField.TECHNOLOGY_AND_ENGINEERING,
            keywords = listOf(
                "gradient descent", "backpropagation", "neural network training", "loss function",
                "overfitting", "underfitting", "बैकप्रोपेगेशन", "ग्रेडिएंट डिसेंट"
            ),
            semanticConcepts = listOf(
                "weights", "learning rate", "chain rule", "generalization", "validation set"
            ),
            english = "Neural networks learn patterns from data by iteratively minimizing prediction error:\n\n" +
                "1. Forward Pass & Loss: Inputs pass through weighted layers and non-linear activations to produce a prediction; a loss function quantifies how far that prediction is from the ground truth.\n" +
                "2. Backpropagation (Chain Rule): Calculus propagates the error gradient backward through each layer to measure how every weight contributed to the error.\n" +
                "3. Gradient Descent & Overfitting: Weights step opposite the gradient scaled by a learning rate; regularization and validation splits guard against overfitting (memorizing training noise instead of generalizing).",
            hinglish = "Neural networks data se seekhne ke liye apni galti (loss) step-by-step kam karti hain:\n\n" +
                "1. Forward Pass & Loss: Input weights se guzarkar output deta hai aur loss function batata hai ki prediction sach se kitna door hai.\n" +
                "2. Backpropagation: Calculus ka chain rule har weight ki galti mein hissedari calculate karta hai.\n" +
                "3. Gradient Descent: Learning rate ke hisaab se weights update hote hain, aur validation data check karta hai ki model ratta (overfit) toh nahi maar raha.",
            hindi = "न्यूरल नेटवर्क त्रुटि को कम करके डेटा से पैटर्न सीखते हैं:\n\n" +
                "१. फॉरवर्ड पास व लॉस: मॉडल अनुमान लगाता है और लॉस फलन वास्तविक उत्तर से अंतर मापता है।\n" +
                "२. बैकप्रोपेगेशन: कैलकुलस के चेन रूल से प्रत्येक भार (Weight) के योगदान का ग्रेडिएंट निकाला जाता है।\n" +
                "३. ग्रेडिएंट डिसेंट व ओवरफिटिंग: भारों को धीरे-धीरे सुधारा जाता है ताकि मॉडल रटने के बजाय सामान्यीकरण कर सके।"
        ),

        // 11. HISTORY & CIVILIZATIONS: RENAISSANCE & INDUSTRIAL REVOLUTION
        DomainCatalogEntry(
            id = "renaissance_industrial_revolution",
            domain = KnowledgeDomain.HISTORY_CIVILIZATIONS,
            field = KnowledgeField.HISTORY_AND_CIVILISATIONS,
            keywords = listOf(
                "renaissance", "industrial revolution", "printing press", "steam engine",
                "scientific revolution", "पुनर्जागरण", "औद्योगिक क्रांति"
            ),
            semanticConcepts = listOf(
                "gutenberg", "humanism", "mechanization", "urbanization", "enlightenment"
            ),
            english = "The European Renaissance and the Industrial Revolution transformed human literacy, scientific inquiry, and material production:\n\n" +
                "1. The Renaissance (14th–17th Century): Rediscovery of classical scholarship, humanism, and Gutenberg's movable-type printing press accelerated knowledge diffusion across Europe, catalyzing the Scientific Revolution.\n" +
                "2. Industrial Revolution (1760–1840): Starting in Britain, coal-fired steam engines, mechanized textile looms, and precision metallurgy shifted economies from agrarian craft labor to factory mass production—driving urbanization alongside harsh early labor conditions that sparked modern labor and economic reforms.",
            hinglish = "Renaissance aur Industrial Revolution ne duniya ka gyan aur economy hamesha ke liye badal diya:\n\n" +
                "1. Renaissance: Printing press aur scientific reasoning ne gyan ko aam logon tak pahunchaya aur superstition ko challenge kiya.\n" +
                "2. Industrial Revolution: Steam engine, coal power aur mechanized factories ne agricultural society ko urban industrial cities mein badal diya.",
            hindi = "पुनर्जागरण और औद्योगिक क्रांति ने मानव सभ्यता की दिशा बदल दी:\n\n" +
                "१. पुनर्जागरण (१४वीं-१७वीं सदी): प्रिंटिंग प्रेस, मानवतावाद और वैज्ञानिक जिज्ञासा ने आधुनिक विज्ञान की नींव रखी।\n" +
                "२. औद्योगिक क्रांति (१८वीं-१९वीं सदी): भाप के इंजन और मशीनीकरण ने कृषि-आधारित अर्थव्यवस्था को कारखानों और शहरीकरण में परिवर्तित किया।"
        ),

        // 12. GEOGRAPHY & WORLD AFFAIRS: MONSOON & OCEAN CURRENTS
        DomainCatalogEntry(
            id = "monsoon_currents_geopolitics",
            domain = KnowledgeDomain.GEOGRAPHY_WORLD_AFFAIRS,
            field = KnowledgeField.GEOGRAPHY_AND_EARTH,
            keywords = listOf(
                "indian monsoon", "monsoon", "el nino", "ocean currents", "rain shadow",
                "coriolis", "मानसून", "एल नीनो", "समुद्री धाराएं"
            ),
            semanticConcepts = listOf(
                "differential heating", "itcz", "southwest monsoon", "western ghats", "climate pattern"
            ),
            english = "Global wind belts, ocean currents, and seasonal monsoons distribute solar heat and moisture across Earth:\n\n" +
                "1. Indian Monsoon Mechanics: During summer, rapid land heating over the Tibetan Plateau and northern India creates intense low pressure relative to the cooler Indian Ocean, drawing moisture-laden Southwest Monsoon winds deflected by the Coriolis effect.\n" +
                "2. Orographic & Rain Shadow Effects: Mountains like the Western Ghats and Himalayas force moist air upward to cool and condense, dumping heavy windward rain while leaving leeward interiors drier.\n" +
                "3. El Niño–Southern Oscillation (ENSO): Periodic warming of central/eastern Pacific surface waters alters atmospheric circulation globally, often weakening Indian summer monsoon rainfall.",
            hinglish = "Monsoon aur ocean currents Earth par heat aur baarish ko distribute karne ke main engines hain:\n\n" +
                "1. Monsoon Mechanics: Garmiyon mein landmass Indian Ocean se tez garam hokar low pressure banata hai, jo sea se moisture-bhari hawaon ko Bharat ki taraf kheenchtahai.\n" +
                "2. Mountains & Rain Shadow: Western Ghats aur Himalayas hawaon ko upar utha kar baarish karate hain.\n" +
                "3. El Niño: Pacific Ocean ke warm hone par global wind patterns shift hote hain, jisse aksar monsoon kamzor pad sakta hai.",
            hindi = "मानसून और समुद्री धाराएं पृथ्वी पर ऊष्मा और वर्षा के वितरण को नियंत्रित करती हैं:\n\n" +
                "१. भारतीय मानसून: ग्रीष्मकाल में स्थलीय निम्न दाब के कारण हिंद महासागर से आर्द्र दक्षिण-पश्चिमी पवनें भारत की ओर आती हैं।\n" +
                "२. पर्वतीय वर्षा: पश्चिमी घाट और हिमालय पवनों को रोककर भारी वर्षा कराते हैं।\n" +
                "३. एल नीनो: प्रशांत महासागर के तापमान में बदलाव वैश्विक वर्षा और मानसून को प्रभावित करता है।"
        ),

        // 13. ECONOMICS & FINANCE EDUCATION: PERSONAL FINANCE & COMPOUNDING
        DomainCatalogEntry(
            id = "personal_finance_compounding_risk",
            domain = KnowledgeDomain.ECONOMICS_FINANCE,
            field = KnowledgeField.POLITICS_ECONOMICS_SOCIETY,
            keywords = listOf(
                "compound interest", "compounding", "index fund", "mutual fund", "expense ratio",
                "diversification", "emergency fund", "real return", "चक्रवृद्धि ब्याज", "निवेश शिक्षा"
            ),
            semanticConcepts = listOf(
                "purchasing power", "inflation adjustment", "risk versus return", "asset allocation", "wealth"
            ),
            english = "Foundational financial literacy rests on compounding, inflation-adjusted (real) returns, diversification, and cost control:\n\n" +
                "1. Power of Compounding & Expense Ratios: Compounding earns returns on both principal and prior gains over time, whereas high recurring fees/expense ratios compound negatively against long-term savings.\n" +
                "2. Real vs Nominal Return: If an investment earns 8% while inflation runs at 5%, your real purchasing-power growth is roughly 3%—making inflation protection essential.\n" +
                "3. Risk & Diversification: Holding an emergency cash buffer avoids forced asset sales, and diversifying across uncorrelated asset classes reduces idiosyncratic risk. (Educational information only; investments carry market risk and no return is guaranteed.)",
            hinglish = "Financial education ke 3 sabse practical pillars hain compounding, inflation adjustment, aur diversification:\n\n" +
                "1. Compounding & Fees: Long-term mein returns par returns milna wealth badhata hai, jabki high fees/expense ratio us compounding ko slow karti hai.\n" +
                "2. Real Return: Agar return 8% hai aur inflation 5%, toh aapki actual purchasing power sirf ~3% badhi.\n" +
                "3. Risk Management: Emergency fund aur broad diversification risk kam rakhte hain. (Ye educational jankari hai; kisi market investment mein guaranteed return nahi hota.)",
            hindi = "वित्तीय साक्षरता के मुख्य सिद्धांत चक्रवृद्धि, मुद्रास्फीति समायोजन और विविधीकरण हैं:\n\n" +
                "१. चक्रवृद्धि और लागत: दीर्घकाल में ब्याज पर ब्याज संपत्ति बढ़ाता है, जबकि उच्च शुल्क (Expense Ratio) प्रतिफल घटाते हैं।\n" +
                "२. वास्तविक प्रतिफल: नाममात्र प्रतिफल से मुद्रास्फीति घटाकर वास्तविक क्रय शक्ति का आकलन किया जाता है।\n" +
                "३. जोखिम प्रबंधन: आपातकालीन निधि और विविधीकरण जोखिम कम करते हैं। (यह केवल शैक्षणिक जानकारी है; किसी भी निवेश में निश्चित प्रतिफल की गारंटी नहीं होती।)"
        ),

        // 14. POLITICS & GOVERNANCE: FEDERALISM & ELECTORAL SYSTEMS
        DomainCatalogEntry(
            id = "federalism_electoral_systems",
            domain = KnowledgeDomain.POLITICS_GOVERNANCE,
            field = KnowledgeField.POLITICS_ECONOMICS_SOCIETY,
            keywords = listOf(
                "federalism", "parliamentary system", "presidential system", "first past the post",
                "proportional representation", "coalition government", "संघवाद", "संसदीय प्रणाली"
            ),
            semanticConcepts = listOf(
                "devolution", "bicameral", "electoral system", "executive accountability", "federation"
            ),
            english = "Democratic constitutions organize power differently across national tiers and voting rules:\n\n" +
                "1. Parliamentary vs Presidential Systems: Parliamentary democracies (e.g., India, UK) fuse executive leadership with legislative majority—allowing rapid accountability via no-confidence votes—while presidential systems (e.g., USA) separate executive and legislative elections for fixed terms and sharper checks.\n" +
                "2. Federalism: Divides sovereignty constitutionally between a central/union government and state/provincial governments.\n" +
                "3. Electoral Trade-offs: First-Past-the-Post (winner-take-all constituencies) favors decisive majorities, whereas Proportional Representation aligns legislative seats more closely with national vote share.",
            hinglish = "Democratic countries power aur elections ko alag-alag models se organize karti hain:\n\n" +
                "1. Parliamentary vs Presidential: Parliamentary system (India/UK) mein Prime Minister aur cabinet parliament ko accountable rehte hain, jabki Presidential model (US) mein President aur Congress alag elections se fixed terms par aate hain.\n" +
                "2. Federalism: Union (Centre) aur States ke beech constitutional power sharing.\n" +
                "3. Voting Systems: First-Past-the-Post stable majorities deta hai, jabki Proportional Representation vote share ke hisaab se seats reflect karta hai.",
            hindi = "लोकतांत्रिक प्रणालियां शक्ति विभाजन और चुनाव नियमों के आधार पर भिन्न होती हैं:\n\n" +
                "१. संसदीय बनाम अध्यक्षात्मक: संसदीय प्रणाली में कार्यपालिका विधायिका के प्रति उत्तरदायी होती है, जबकि अध्यक्षात्मक प्रणाली में दोनों स्वतंत्र रूप से निर्वाचित होते हैं।\n" +
                "२. संघवाद (Federalism): केंद्र और राज्यों के बीच संवैधानिक शक्ति विभाजन।\n" +
                "३. चुनाव प्रणाली: बहुमत प्रणाली (FPTP) स्थिर सरकार देती है, जबकि आनुपातिक प्रतिनिधित्व मत प्रतिशत का सटीक प्रतिनिधित्व करता है।"
        ),

        // 15. LAW & CONSTITUTIONAL CONCEPTS
        DomainCatalogEntry(
            id = "rule_of_law_writs_due_process",
            domain = KnowledgeDomain.LAW_CONSTITUTIONAL,
            field = KnowledgeField.POLITICS_ECONOMICS_SOCIETY,
            keywords = listOf(
                "rule of law", "due process", "habeas corpus", "judicial review", "writ petition",
                "natural justice", "civil vs criminal law", "कानून का शासन", "बंदी प्रत्यक्षीकरण"
            ),
            semanticConcepts = listOf(
                "mandamus", "certiorari", "burden of proof", "jurisdiction", "constitutional remedy"
            ),
            english = "Constitutional law safeguards individual liberty against arbitrary authority through enforceable procedural doctrines:\n\n" +
                "1. Rule of Law & Judicial Review: No official stands above enacted law, and independent courts can strike down statutes or executive orders that violate constitutional guarantees.\n" +
                "2. Constitutional Writs (e.g., Article 32/226): Habeas Corpus challenges unlawful detention by requiring a detainee to be brought before a court; Mandamus compels public officials to perform legal duties.\n" +
                "3. Natural Justice & Civil vs Criminal Law: Natural justice guarantees an unbiased hearing; criminal law prosecutes offenses against public order ('beyond reasonable doubt'), whereas civil law resolves private disputes ('preponderance of probabilities'). (General civic/legal education only—not formal legal counsel.)",
            hinglish = "Constitutional law citizens ke rights ko arbitrary state power se protect karta hai:\n\n" +
                "1. Rule of Law & Judicial Review: Koi bhi authority law se upar nahi hai; courts unconstitutional kanoon ko strike down kar sakti hain.\n" +
                "2. Writs (Habeas Corpus): Agar kisi ko illegally detain kiya gaya ho, toh court Habeas Corpus writ se unhe judge ke samne present karne ka order deti hai.\n" +
                "3. Note: Ye general civic education hai, formal legal advice nahi.",
            hindi = "संवैधानिक विधि नागरिकों के अधिकारों की मनमाने शासन से रक्षा करती है:\n\n" +
                "१. विधि का शासन व न्यायिक समीक्षा: सभी नागरिक व संस्थाएं कानून के अधीन हैं; न्यायालय असंवैधानिक कानूनों को रद्द कर सकते हैं।\n" +
                "२. रिट अधिकारिता: 'बंदी प्रत्यक्षीकरण' (Habeas Corpus) अवैध हिरासत से सुरक्षा देता है, और 'परमादेश' (Mandamus) सार्वजनिक कर्तव्य के पालन का निर्देश देता है।\n" +
                "३. सूचना: यह केवल सामान्य विधिक शिक्षा है, औपचारिक कानूनी सलाह नहीं।"
        ),

        // 16. PHILOSOPHY & LOGIC
        DomainCatalogEntry(
            id = "logical_fallacies_critical_thinking",
            domain = KnowledgeDomain.PHILOSOPHY_LOGIC,
            field = KnowledgeField.CULTURE_RELIGION_HUMANITY,
            keywords = listOf(
                "logical fallacy", "logical fallacies", "straw man", "ad hominem", "deductive",
                "inductive", "utilitarianism", "epistemology", "तर्कशास्त्र", "तर्क दोष"
            ),
            semanticConcepts = listOf(
                "syllogism", "soundness", "validity", "false dilemma", "deontology", "critical thinking"
            ),
            english = "Formal logic and critical philosophy evaluate whether conclusions genuinely follow from true premises:\n\n" +
                "1. Deductive vs Inductive Reasoning: Deductive arguments guarantee their conclusion if the premises are true and the form is valid; inductive reasoning infers probable generalizations from observed evidence.\n" +
                "2. Common Logical Fallacies: Straw Man (distorting an opponent's position to attack it easily), Ad Hominem (attacking the speaker rather than the claim), False Dilemma (claiming only two options exist when alternatives remain), and Post Hoc (confusing sequence with causation).\n" +
                "3. Normative Ethics: Utilitarianism judges acts by net consequences/well-being, Deontology (Kant) by universal moral duties, and Virtue Ethics by cultivated character.",
            hinglish = "Logic aur Philosophy arguments ko check karne ke tools dete hain:\n\n" +
                "1. Deductive vs Inductive: Deductive logic mein agar premises sach hain toh conclusion guaranteed sach hota hai; inductive logic observations se pattern infer karta hai.\n" +
                "2. Common Fallacies: Straw Man (kisi ki baat tod-marod kar attack karna), Ad Hominem (argument ke bajaye insaan par attack), False Dilemma (sirf 2 extremes dikhana).\n" +
                "3. Ethics Models: Utilitarianism consequences dekhta hai, Deontology rules/duty par focus karta hai.",
            hindi = "तर्कशास्त्र और दर्शनशास्त्र तर्क की वैधता और नैतिक सिद्धांतों का विश्लेषण करते हैं:\n\n" +
                "१. निगमनात्मक बनाम आगमनात्मक तर्क: निगमनात्मक तर्क सत्य आधारों से निश्चित निष्कर्ष देता है, जबकि आगमनात्मक तर्क प्रेक्षणों से संभाव्य सामान्यीकरण करता है।\n" +
                "२. प्रमुख तर्क दोष (Fallacies): स्ट्रॉ मैन (तर्क को विकृत करना), एड होमिनम (तर्क के बजाय व्यक्ति पर हमला) और झूठा द्विभाजन।\n" +
                "३. नीतिशास्त्र: उपयोगितावाद परिणामों पर, कर्तव्यवाद (कांट) नैतिक नियमों पर आधारित है।"
        ),

        // 17. PSYCHOLOGY & HUMAN BEHAVIOR
        DomainCatalogEntry(
            id = "cognitive_biases_habit_neurobiology",
            domain = KnowledgeDomain.PSYCHOLOGY_BEHAVIOR,
            field = KnowledgeField.CULTURE_RELIGION_HUMANITY,
            keywords = listOf(
                "cognitive bias", "confirmation bias", "cognitive dissonance", "habit loop",
                "dunning kruger", "loss aversion", "placebo effect", "संज्ञानात्मक पूर्वाग्रह", "आदत चक्र"
            ),
            semanticConcepts = listOf(
                "heuristics", "behavioral psychology", "reinforcement", "attention", "decision making"
            ),
            english = "Cognitive psychology reveals how mental shortcuts (heuristics) speed up daily decisions while introducing systematic biases:\n\n" +
                "1. Confirmation Bias & Cognitive Dissonance: Humans preferentially seek and remember evidence confirming existing beliefs, and feel psychological discomfort when actions clash with self-image.\n" +
                "2. Loss Aversion & Anchoring: People weight potential losses roughly twice as strongly as equivalent gains, and rely disproportionately on the first number heard.\n" +
                "3. Habit Loop (Cue → Craving → Response → Reward): Durable behavior change works better by reshaping environmental cues and friction rather than relying purely on fleeting willpower.",
            hinglish = "Psychology batati hai ki hamara brain fast decisions lene ke liye shortcuts (heuristics) use karta hai jo kabhi-kabhi biases create karte hain:\n\n" +
                "1. Confirmation Bias: Hum aksar wahi evidence dhoondhte hain jo hamari pehle se bani soch ko sahi sabit kare.\n" +
                "2. Loss Aversion: Insan ko nuksan ka dard barabar ke fayde ki khushi se lagbhag dugna feel hota hai.\n" +
                "3. Habit Loop: Cue → Craving → Response → Reward—habits badalne ke liye sirf willpower ke bajaye environment design zyada kaam aata hai.",
            hindi = "मनोविज्ञान बताता है कि मानसिक शॉर्टकट (Heuristics) हमारे निर्णयों को कैसे प्रभावित करते हैं:\n\n" +
                "१. पुष्टिकरण पूर्वाग्रह (Confirmation Bias): व्यक्ति अपनी मौजूदा मान्यताओं की पुष्टि करने वाले साक्ष्यों को प्राथमिकता देता है।\n" +
                "२. हानि से बचाव (Loss Aversion): समान लाभ की खुशी की तुलना में हानि का कष्ट अधिक गहरा अनुभव होता है।\n" +
                "३. आदत चक्र: संकेत → इच्छा → प्रतिक्रिया → पुरस्कार; आदतें बदलने में परिवेश का ढांचा इच्छाशक्ति से अधिक प्रभावी होता है।"
        ),

        // 18. ENGINEERING & TECHNOLOGY: BATTERIES & RENEWABLE GRIDS
        DomainCatalogEntry(
            id = "renewable_grids_batteries_ev",
            domain = KnowledgeDomain.ENGINEERING_TECHNOLOGY,
            field = KnowledgeField.TECHNOLOGY_AND_ENGINEERING,
            keywords = listOf(
                "solid-state battery", "lithium-ion", "solar panel", "photovoltaic",
                "electric motor", "grid storage", "बैटरी तकनीक", "सौर पैनल"
            ),
            semanticConcepts = listOf(
                "electrochemistry", "energy density", "inverter", "electrolyte", "power grid"
            ),
            english = "Modern energy engineering centers on converting, storing, and dispatching electricity reliably with minimal thermal loss:\n\n" +
                "1. Lithium-Ion vs Solid-State Batteries: Conventional Li-ion cells shuttle lithium ions through a liquid organic electrolyte between graphite and metal-oxide electrodes. Solid-state designs replace flammable liquid electrolytes with ceramic or polymer solids for higher energy density and thermal safety—though manufacturing dendrites/interface resistance remains a scaling challenge.\n" +
                "2. Solar Photovoltaics & Grids: Silicon solar cells convert photons into electron-hole pairs (direct current); inverters synchronize power to AC grids, requiring battery/pumped-hydro storage to balance solar intermittency.",
            hinglish = "Modern energy engineering clean electricity generate aur store karne par focused hai:\n\n" +
                "1. Li-Ion vs Solid-State Batteries: Normal batteries liquid electrolyte use karti hain; solid-state batteries solid ceramic/polymer use karke higher safety aur range target karti hain.\n" +
                "2. Solar & Grids: Photovoltaic cells sunlight ko DC electricity banati hain aur inverters use grid ke liye AC mein convert karte hain.",
            hindi = "आधुनिक ऊर्जा अभियांत्रिकी स्वच्छ विद्युत उत्पादन और भंडारण पर केंद्रित है:\n\n" +
                "१. लिथियम-आयन बनाम सॉलिड-स्टेट बैटरी: सॉलिड-स्टेट बैटरी में द्रव के स्थान पर ठोस इलेक्ट्रोलाइट का उपयोग होता है, जिससे ऊर्जा घनत्व और तापीय सुरक्षा बढ़ती है।\n" +
                "२. सौर ऊर्जा व ग्रिड: फोटोवोल्टिक सेल सूर्य के प्रकाश से विद्युत उत्पन्न करते हैं, और ग्रिड संतुलन हेतु भंडारण आवश्यक होता है।"
        ),

        // 19. ENVIRONMENT & CLIMATE: CARBON CYCLE & BIODIVERSITY
        DomainCatalogEntry(
            id = "carbon_cycle_biodiversity_conservation",
            domain = KnowledgeDomain.ENVIRONMENT_CLIMATE,
            field = KnowledgeField.GEOGRAPHY_AND_EARTH,
            keywords = listOf(
                "carbon cycle", "biodiversity", "ecosystem", "deforestation", "ocean acidification",
                "ozone layer", "sustainability", "कार्बन चक्र", "जैव विविधता", "पारिस्थितिकी तंत्र"
            ),
            semanticConcepts = listOf(
                "trophic level", "carbon sink", "ph balance", "habitat fragmentation", "ecology"
            ),
            english = "Earth's biosphere sustains life through tightly coupled biogeochemical cycles and diverse ecological webs:\n\n" +
                "1. Carbon Cycle & Ocean Acidification: Forests, soils, and oceans act as major carbon sinks. When oceans absorb excess atmospheric CO₂, carbonic acid forms, lowering seawater pH and stressing shell-building marine organisms and coral reefs.\n" +
                "2. Biodiversity & Ecosystem Resilience: Diverse food webs preserve pollination, soil fertility, and disease buffering; habitat fragmentation reduces genetic resilience faster than single-species counts alone suggest.",
            hinglish = "Earth ke ecosystems biogeochemical cycles aur biodiversity par tike hote hain:\n\n" +
                "1. Carbon Cycle & Oceans: Ped aur samundar CO₂ absorb karte hain, par excess CO₂ se ocean water zyada acidic (Ocean Acidification) ho jata hai jo coral reefs ko nuksan pahunchata hai.\n" +
                "2. Biodiversity: Diverse species food chains, pollination aur soil health ko resilient rakhti hain.",
            hindi = "पृथ्वी का जैवमंडल कार्बन चक्र और जैव विविधता के संतुलन पर निर्भर है:\n\n" +
                "१. कार्बन चक्र व महासागर अम्लीकरण: अतिरिक्त CO₂ अवशोषित होने से समुद्री जल का pH गिरता है, जिससे प्रवाल भित्तियां प्रभावित होती हैं।\n" +
                "२. जैव विविधता: विविध प्रजातियां परागण, मृदा उर्वरता और पारिस्थितिक स्थिरता बनाए रखती हैं।"
        ),

        // 20. LITERATURE, LANGUAGE & CULTURE
        DomainCatalogEntry(
            id = "literary_devices_linguistic_roots",
            domain = KnowledgeDomain.LITERATURE_LANGUAGE_CULTURE,
            field = KnowledgeField.CULTURE_RELIGION_HUMANITY,
            keywords = listOf(
                "shakespeare", "kalidasa", "metaphor", "etymology", "linguistics",
                "literary devices", "tragedy structure", "संस्कृत साहित्य", "अलंकार", "भाषाविज्ञान"
            ),
            semanticConcepts = listOf(
                "syntax", "semantics", "rasa theory", "irony", "allegory", "poetics"
            ),
            english = "Literature and linguistics examine how human societies encode meaning, emotion, and structural beauty in language:\n\n" +
                "1. Comparative Poetics: Classical Sanskrit aesthetics (Navarasa / Bharata's Natyashastra, refined in Kalidasa's dramas) emphasizes evoking refined emotional essence (Rasa), while Aristotelian and Shakespearean tragedy traces character flaws (hamartia), turning points, and catharsis.\n" +
                "2. Figurative Language & Linguistics: Metaphor maps conceptual domains onto unfamiliar ideas, irony contrasts surface meaning with reality, and etymology traces shared Indo-European roots across Sanskrit, Greek, Latin, Hindi, and English.",
            hinglish = "Literature aur linguistics dikhate hain ki insani bhasha aur kahaniyan meaning aur emotion kaise express karti hain:\n\n" +
                "1. Sanskrit vs Shakespearean Aesthetics: Kalidasa aur Natyashastra mein 'Rasa' (bhav aur emotion ka anubhav) main hota hai, jabki Shakespearean tragedy character ke inner flaw aur conflict par focus karti hai.\n" +
                "2. Etymology & Metaphor: Linguistics dikhati hai ki Sanskrit, Hindi, Latin aur English mein kai shared Indo-European roots milti hain.",
            hindi = "साहित्य और भाषाविज्ञान अर्थ, सौंदर्य और भाषा के विकास का अध्ययन करते हैं:\n\n" +
                "१. तुलनात्मक काव्यशास्त्र: भारतीय परंपरा (कालिदास व नाट्यशास्त्र) में 'रस' निष्पत्ति प्रमुख है, जबकि पाश्चात्य त्रासदी चरित्र के द्वंद्व व करुण विरेचन पर केंद्रित होती है।\n" +
                "२. भाषाविज्ञान व व्युत्पत्ति: संस्कृत, हिंदी और कई यूरोपीय भाषाओं की साझा भारोपीय जड़ें शब्दों के ऐतिहासिक विकास को दर्शाती हैं।"
        ),

        // 21. BUSINESS & ENTREPRENEURSHIP
        DomainCatalogEntry(
            id = "unit_economics_cac_ltv_moats",
            domain = KnowledgeDomain.BUSINESS_ENTREPRENEURSHIP,
            field = KnowledgeField.POLITICS_ECONOMICS_SOCIETY,
            keywords = listOf(
                "unit economics", "cac", "ltv", "product-market fit", "competitive moat",
                "startup business model", "gross margin", "यूनिट इकोनॉमिक्स", "स्टार्टअप"
            ),
            semanticConcepts = listOf(
                "churn", "payback period", "network effects", "switching costs", "cash burn"
            ),
            english = "Sustainable businesses rely on sound unit economics and defensible advantages rather than top-line revenue vanity:\n\n" +
                "1. Unit Economics (LTV vs CAC): Customer Lifetime Value (gross profit generated per customer over their retention lifespan) must comfortably exceed Customer Acquisition Cost (typically LTV:CAC ≥ 3:1 with reasonable payback period).\n" +
                "2. Product-Market Fit & Gross Margin: Retaining customers organically shows real problem-solution fit; healthy gross margins fund R&D and operations.\n" +
                "3. Durable Moats: Network effects, high switching costs, proprietary distribution, or scale cost advantages protect margins against competitors.",
            hinglish = "Koi bhi startup ya business long-term tabhi tikta hai jab uski unit economics solid ho:\n\n" +
                "1. LTV vs CAC: Ek customer se aane wala lifetime gross profit (LTV) usko acquire karne ke kharch (CAC) se kaafi zyada hona chahiye (generally 3:1 ratio healthy maana jata hai).\n" +
                "2. Product-Market Fit: Jab users bina heavy discounts ke wapas aayein, tab asli PMF hota hai.\n" +
                "3. Moats: Network effects aur high switching costs competition se margin bachate hain.",
            hindi = "किसी भी व्यवसाय की दीर्घकालिक स्थिरता मजबूत यूनिट इकोनॉमिक्स पर निर्भर करती है:\n\n" +
                "१. LTV बनाम CAC: ग्राहक के जीवनकाल से प्राप्त शुद्ध लाभ (LTV) उसकी अधिग्रहण लागत (CAC) से पर्याप्त अधिक होना चाहिए।\n" +
                "२. उत्पाद-बाज़ार उपयुक्तता: ग्राहकों का स्वतः लौटकर आना वास्तविक मूल्य प्रमाणित करता है।\n" +
                "३. प्रतिस्पर्धात्मक बढ़त (Moat): नेटवर्क प्रभाव, ब्रांड विश्वास और स्विचिंग लागत लाभ की रक्षा करते हैं।"
        ),

        // 22. EDUCATION & STUDY METHODS
        DomainCatalogEntry(
            id = "spaced_repetition_active_recall",
            domain = KnowledgeDomain.EDUCATION_ACADEMIC,
            field = KnowledgeField.MATHEMATICS_AND_EDUCATION,
            keywords = listOf(
                "spaced repetition", "active recall", "feynman technique", "memory retention",
                "study technique", "forgetting curve", "स्पेस्ड रिपीटिशन", "एक्टिव रिकॉल"
            ),
            semanticConcepts = listOf(
                "ebbinghaus", "retrieval practice", "interleaving", "exam preparation", "flashcard"
            ),
            english = "Cognitive learning research consistently shows that effortful retrieval beats passive rereading:\n\n" +
                "1. Active Recall: Testing yourself from a blank page strengthens neural retrieval pathways far more effectively than highlighting or passively re-reading notes.\n" +
                "2. Spaced Repetition: Reviewing material at expanding intervals (e.g., Day 1, 3, 7, 21) directly counters the Ebbinghaus forgetting curve.\n" +
                "3. Feynman Technique & Interleaving: Explaining a topic in plain words exposes hidden gaps in understanding immediately, while mixing related problem types trains flexible exam judgment.",
            hinglish = "Learning science prove karti hai ki active test lena passive reading se bahut zyada effective hai:\n\n" +
                "1. Active Recall: Notes baar-baar padhne ke bajaye bina dekhe khud ko test karne se memory strong hoti hai.\n" +
                "2. Spaced Repetition: Badhte gaps (Day 1, 3, 7, 21) par revise karne se forgetting curve break hota hai.\n" +
                "3. Feynman Technique: Kisi topic ko ekdum simple bhasha mein samjhana turant dikha deta hai ki kaunsa hissa weak hai.",
            hindi = "संज्ञानात्मक शोध सिद्ध करता है कि सक्रिय अभ्यास निष्क्रिय पठन से कहीं अधिक प्रभावी है:\n\n" +
                "१. एक्टिव रिकॉल: बिना देखे स्वयं का परीक्षण करना स्मृति पथों को सुदृढ़ करता है।\n" +
                "२. स्पेस्ड रिपीटिशन: बढ़ते अंतराल (जैसे १, ३, ७ दिन) पर पुनरावृत्ति भूलने की दर को कम करती है।\n" +
                "३. फाइनमैन तकनीक: किसी विषय को सरल शब्दों में समझाना समझ की कमियों को तुरंत उजागर कर देता है।"
        ),

        // 23. EVERYDAY PRACTICAL KNOWLEDGE: COOKING CHEMISTRY, NUTRITION & SLEEP
        DomainCatalogEntry(
            id = "nutrition_sleep_maillard_science",
            domain = KnowledgeDomain.EVERYDAY_PRACTICAL,
            field = KnowledgeField.EVERYDAY_AND_PRACTICAL,
            keywords = listOf(
                "maillard reaction", "macronutrients", "sleep hygiene", "circadian rhythm",
                "cooking science", "nutrition basics", "मेयार अभिक्रिया", "पोषण", "नींद विज्ञान"
            ),
            semanticConcepts = listOf(
                "protein", "carbohydrate", "fat", "caramelization", "melatonin", "hydration"
            ),
            english = "Everyday cooking, energy, and recovery rely on straightforward chemistry and biology:\n\n" +
                "1. The Maillard Reaction (Cooking): Above ~140°C (280°F), amino acids react with reducing sugars on dry food surfaces, creating hundreds of savory roasted flavor and golden-brown aroma compounds (distinct from simple sugar caramelization).\n" +
                "2. Macronutrients: Carbohydrates supply fast accessible energy, proteins supply amino acids for tissue repair, and dietary fats support cell membranes and fat-soluble vitamins (A, D, E, K).\n" +
                "3. Sleep & Circadian Hygiene: Morning sunlight, consistent wake times, cool dark rooms, and tapering caffeine 8+ hours before bed reinforce natural melatonin timing.",
            hinglish = "Rozana cooking, nutrition aur energy ke peeche simple science kaam karti hai:\n\n" +
                "1. Maillard Reaction: ~140°C se upar dry surface par proteins (amino acids) aur sugars react karke roasted aroma aur golden-brown flavour banate hain.\n" +
                "2. Macronutrients: Carbs quick energy dete hain, Proteins muscle/tissue repair karte hain, aur healthy Fats hormones aur vitamins ke liye zaroori hain.\n" +
                "3. Sleep Science: Subah sunlight, fixed sleep schedule aur raat ko dim light circadian rhythm ko steady rakhte hain.",
            hindi = "दैनिक खान-पान, पोषण और नींद के पीछे सरल वैज्ञानिक सिद्धांत हैं:\n\n" +
                "१. मेयार अभिक्रिया (Maillard Reaction): लगभग १४०°C से अधिक तापमान पर भोजन के अमीनो अम्ल और शर्करा मिलकर भूरा रंग व सुगंधित स्वाद बनाते हैं।\n" +
                "२. वृहद् पोषक तत्व: कार्बोहाइड्रेट ऊर्जा, प्रोटीन ऊतक मरम्मत और स्वस्थ वसा कोशिकीय कार्यों के लिए आवश्यक हैं।\n" +
                "३. सर्कैडियन लय: नियमित जागने का समय, सुबह की धूप और रात में कम रोशनी गहरी नींद में सहायक हैं।"
        )
    )
}
