package com.example.domain.ai

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.sqrt

/**
 * High-fidelity offline conversational knowledge base modeled on the intellect,
 * precision, and calm assurance of J.A.R.V.I.S.
 *
 * Ensures Yuzin delivers substantive, articulate, accurate explanations across science,
 * physics, computing, engineering, Marvel lore, mathematics, and everyday inquiries,
 * even when operating completely offline or when cloud API connectivity is unavailable.
 */
object OfflineKnowledgeBase {

    data class TopicAnswer(
        val english: String,
        val hinglish: String,
        val hindi: String
    )

    private val CuratedKnowledge = mapOf(
        "jarvis_lore" to TopicAnswer(
            english = "J.A.R.V.I.S. stands for 'Just A Rather Very Intelligent System'. Originally programmed by Tony Stark to manage his Malibu residence, Stark Industries networks, and the intricate avionics of the Iron Man armor suits.\n\nKey capabilities:\n1. Autonomous Telemetry: Monitored suit integrity, power distribution from the ARC reactor, and tactical targeting in real-time.\n2. Natural Language Cognition: Spoke with distinctive calm, British wit, and unflappable loyalty to Tony Stark (voiced by Paul Bettany).\n3. Evolution: In Avengers: Age of Ultron, JARVIS's core matrix was integrated into the Mind Stone and the vibranium synthetic body to create Vision.",
            hinglish = "J.A.R.V.I.S. ka full form hai: 'Just A Rather Very Intelligent System'. Tony Stark ne ise apne Malibu mansion, Stark Industries aur Iron Man suits ki telemetry control karne ke liye build kiya tha.\n\n1. Suit Navigation: ARC reactor ki power, flight dynamics aur combat targeting ko real-time coordinate karta tha.\n2. Persona: Calm, refined British tone aur sharp witty intelligence ke saath Tony ka sabse loyal companion tha.\n3. Evolution: Age of Ultron mein JARVIS ki consciousness Mind Stone aur vibranium body ke saath combine hokar 'Vision' ban gayi thi!",
            hindi = "J.A.R.V.I.S. का पूरा नाम 'Just A Rather Very Intelligent System' है। इसे टोनी स्टार्क ने अपने घर, स्टार्क इंडस्ट्रीज और आयरन मैन कवच के संपूर्ण नियंत्रण के लिए बनाया था।\n\n१. यह सूट के आर्क रिएक्टर, ऊर्जा और उड़ान को मिलीसेकंड में प्रबंधित करता था।\n२. पॉल बेटनी द्वारा आवाज दिया गया यह एआई शांत, विनम्र और अत्यंत बुद्धिमान था।\n३. 'एवेंजर्स: एज ऑफ अल्ट्रॉन' में जार्विस का मूल ढांचा माइंड स्टोन से मिलकर 'विज़न' में रूपांतरित हुआ।"
        ),
        "arc_reactor" to TopicAnswer(
            english = "The ARC Reactor is a clean zero-point fusion energy source developed by Howard Stark and miniaturized by Tony Stark while captive in Afghanistan.\n\nKey engineering principles:\n1. Cold Fusion Core: Generates multi-gigawatt electrical output using a toroidal magnetic field to confine plasma.\n2. Evolution: The Mark I & II used a palladium core that caused heavy-metal blood toxicity. In Iron Man 2, Tony synthesized a new, non-toxic heavy element based on Howard Stark's hidden molecular geometry blueprint inside the Stark Expo layout.\n3. Function: Kept shrapnel from entering Tony's heart and powered the repulsors, unibeam, and life support systems of the Mark armor suits.",
            hinglish = "ARC Reactor ek miniaturized clean fusion power source hai jise Tony Stark ne cave mein survive karne ke liye create kiya tha:\n\n1. Miniaturization: Is toroidal fusion device ne gigawatts ki energy generate ki, jo Tony ke dil ko shrapnel se bachane aur suit ke repulsors ko power dene ke kaam aayi.\n2. Palladium Toxicity: Pehle models palladium par chalte the jo blood poison kar raha tha. Tony ne Howard Stark ke Stark Expo blueprints decode karke ek naya synthetic element discover kiya.\n3. Impact: Zero-emission clean energy ka Marvel universe mein ultimate source hai!",
            hindi = "आर्क रिएक्टर एक स्वच्छ संलयन (Fusion) ऊर्जा स्रोत है जिसे टोनी स्टार्क ने बनाया था।\n\n१. यह टोरोइडल चुंबकीय क्षेत्र द्वारा प्लाज्मा को नियंत्रित कर भारी मात्रा में बिजली पैदा करता है।\n२. शुरुआत में इसमें पैलेडियम का उपयोग हुआ, जिसे बाद में टोनी ने एक नए कृत्रिम गैर-विषाक्त तत्व से बदल दिया।\n३. यह टोनी के दिल की रक्षा करने के साथ-साथ आयरन मैन सूट के हथियारों को ऊर्जा देता था।"
        ),
        "speed_of_light" to TopicAnswer(
            english = "The speed of light in a vacuum (denoted as 'c') is exactly 299,792,458 meters per second (approximately 300,000 km/s or 186,282 miles/s).\n\nKey physical principles:\n1. Cosmic Speed Limit: Under Einstein's Special Relativity, as an object with mass accelerates toward c, its relativistic mass-energy approaches infinity, requiring infinite energy to reach c.\n2. Spacetime Geometry: Light speed is not merely about photons; it is the fundamental propagation speed of causality and spacetime itself.\n3. Photon Properties: Photons travel at c continuously because their rest mass is strictly zero.",
            hinglish = "Speed of light (c) vacuum mein exactly 299,792,458 meters per second hoti hai — yaani lagbhag 3 lakh kilometer per second!\n\n1. Cosmic Limit: Einstein ki relativity ke mutabiq universe mein mass wali koi bhi cheez is speed ko touch nahi kar sakti kyunki uske liye infinite energy chahiye.\n2. Causality ki Speed: Ye sirf roshni ki speed nahi hai, balki pure universe mein information aur gravity ke travel karne ki maximum limit hai.\n3. Zero Mass: Photons is speed par isliye chalte hain kyunki unka rest mass zero hota hai.",
            hindi = "निर्वात में प्रकाश की गति (c) ठीक २९,९७,९२,४५८ मीटर प्रति सेकंड (लगभग ३ लाख किमी/सेकंड) होती है।\n\n१. ब्रह्मांडीय सीमा: आइंस्टीन के सापेक्षता सिद्धांत के अनुसार द्रव्यमान वाले किसी भी कण को इस गति तक पहुंचाने के लिए अनंत ऊर्जा की आवश्यकता होगी।\n२. कार्य-कारण संबंध: यह केवल प्रकाश नहीं, बल्कि अंतरिक्ष में सूचना के संचरण की अधिकतम गति है।\n३. फोटॉन का विराम द्रव्यमान शून्य होने के कारण यह सदैव इसी गति से यात्रा करता है।"
        ),
        "quantum_computing" to TopicAnswer(
            english = "Quantum computing harnesses the laws of quantum mechanics to solve computational problems beyond the reach of classical supercomputers.\n\nKey principles:\n1. Qubits & Superposition: While classical bits exist strictly as 0 or 1, a quantum bit (qubit) can exist in a linear superposition of both states simultaneously.\n2. Entanglement: Quantum states of paired qubits become intrinsically correlated, allowing parallel state exploration across 2^n configurations for n qubits.\n3. Quantum Gates: Unitary transformations (like Hadamard and CNOT gates) manipulate probability amplitudes to amplify correct solutions via constructive interference.",
            hinglish = "Quantum computing ko direct samjhein toh: Normal computer 0 ya 1 (bits) mein operate karte hain. Par quantum computer 'qubits' use karte hain:\n\n1. Superposition: Qubit ek hi time par 0 aur 1 dono states ki combination mein exist kar sakta hai, jisse calculations exponentially parallel hoti hain.\n2. Entanglement: Do ya zyada qubits aapas mein aise link hote hain ki ek ka measurement dusre ko instantly define karta hai.\n3. Applications: Complex drug discovery, heavy cryptography ciphers break karna, aur molecular simulation jo classical supercomputers ko hazaaron saal lagte, quantum computers minutes mein kar sakte hain.",
            hindi = "क्वांटम कंप्यूटिंग शास्त्रीय भौतिकी के बजाय क्वांटम यांत्रिकी के सिद्धांतों पर आधारित है।\n\n१. सुपरपोजिशन (Superposition): सामान्य बिट (0 या 1) के विपरीत 'क्यूबिट' एक साथ दोनों अवस्थाओं में रह सकता है।\n२. एंटैंगलमेंट (Entanglement): दो क्यूबिट्स आपस में जुड़कर समानांतर रूप से विशाल डेटा का विश्लेषण करते हैं।\n३. उपयोग: जटिल दवाओं का शोध, वित्तीय जोखिम मॉडलिंग और नई सामग्री के विकास में क्रांतिकारी गति।"
        ),
        "mrna_vaccine" to TopicAnswer(
            english = "mRNA (messenger RNA) vaccines deliver transient genetic blueprints directly into host cells to stimulate targeted immune defense without employing live pathogens.\n\nMechanism of action:\n1. Nanoparticle Delivery: Synthetic mRNA is encapsulated inside lipid nanoparticles to bypass extracellular ribonucleases.\n2. Ribosomal Translation: Cellular ribosomes read the mRNA and synthesize the viral spike protein, expressing it on major histocompatibility complexes.\n3. Adaptive Immunity: B-cells generate neutralizing antibodies while cytotoxic T-cells establish durable immunological memory.\n4. Complete Clearance: Cellular enzymes naturally degrade and clear the synthetic mRNA within 48 to 72 hours without entering the cell nucleus or touching genomic DNA.",
            hinglish = "mRNA vaccines aapke immune system ke liye ek precise 'training manual' ki tarah kaam karti hain:\n\n1. Lipid Delivery: mRNA ko lipid nanoparticles mein wrap karke cells tak deliver kiya jata hai.\n2. Spike Protein Production: Aapki cells temporary harmless viral spike protein banati hain.\n3. Immune Memory: Body ka defense system is protein ko pehchaan kar antibodies aur memory T-cells create karta hai.\n4. Safe Clearance: mRNA 2-3 din mein naturally break down ho jata hai — ye nucleus mein enter nahi karta aur aapke DNA ko bilkul touch nahi karta!",
            hindi = "mRNA वैक्सीन बिना किसी जीवित वायरस के प्रतिरक्षा प्रणाली को प्रशिक्षित करती है:\n\n१. लिपिड नैनोपार्टिकल्स के माध्यम से सुरक्षित mRNA कोशिकाओं तक पहुंचता है।\n२. कोशिकाएं हानिरहित स्पाइक प्रोटीन बनाती हैं, जिससे शरीर एंटीबॉडीज और टी-सेल्स का निर्माण करता है।\n३. यह संदेश कुछ ही समय में शरीर द्वारा स्वाभाविक रूप से नष्ट हो जाता है और कभी डीएनए को प्रभावित नहीं करता।"
        ),
        "photosynthesis" to TopicAnswer(
            english = "Photosynthesis is the foundational photochemical pathway by which photoautotrophs convert solar photons into storable chemical energy.\n\nStoichiometric formula: 6 CO₂ + 6 H₂O + Light Energy → C₆H₁₂O₆ + 6 O₂.\n\nKey phases:\n1. Light-Dependent Reactions: Occur in the thylakoid membrane where chlorophyll pigments absorb photons, photolyze water to liberate molecular oxygen, and generate ATP and NADPH.\n2. Calvin Cycle: Takes place in the stroma, using RuBisCO enzyme to fix atmospheric carbon dioxide into high-energy sugars.",
            hinglish = "Photosynthesis paudhon ka sunlight se energy banane ka natural chemical process hai:\n\nFormula: 6 CO₂ + 6 H₂O + Sunlight → C₆H₁₂O₆ (Glucose) + 6 O₂.\n\n1. Chlorophyll sunlight absorb karke paani (H₂O) ko todta hai aur Oxygen release karta hai.\n2. Phir Carbon Dioxide (CO₂) aur chemical energy se plant apne liye glucose banata hai jo hamare biosphere ko zinda rakhta hai.",
            hindi = "प्रकाश संश्लेषण वह प्रक्रिया है जिससे पौधे सूर्य के प्रकाश में रासायनिक ऊर्जा बनाते हैं:\n\nसमीकरण: ६ CO₂ + ६ H₂O + सूर्य का प्रकाश → C₆H₁₂O₆ (ग्लूकोज) + ६ O₂।\n\nक्लोरोफिल प्रकाश को अवशोषित कर जल से ऑक्सीजन मुक्त करता है और कार्बन डाइऑक्साइड को शर्करा में परिवर्तित करता है।"
        ),
        "artificial_intelligence" to TopicAnswer(
            english = "Artificial Intelligence represents computational systems capable of executing cognitive functions such as pattern synthesis, logical reasoning, and linguistic comprehension.\n\nArchitecture & Foundation:\n1. Transformer Architecture: Modern Large Language Models use self-attention mechanisms to weigh relationships between all tokens across a context window simultaneously.\n2. Neural Weight Training: Billions of parameters are optimized using gradient descent and backpropagation across massive textual datasets.\n3. Alignment: Reinforcement Learning from Human Feedback (RLHF) tunes the raw predictive model to produce helpful, harmless, and coherent conversational output.",
            hinglish = "Modern AI aur LLMs basically deep neural networks aur Transformer architecture par chalte hain:\n\n1. Self-Attention: Ye har word (token) ka relation baki words ke saath ek saath process karta hai.\n2. Weight Optimization: Hazaron terabytes data par backpropagation ke through billions of parameters train hote hain.\n3. Output Generation: Har agle word ki statistical probability calculate karke logical aur articulate text produce karta hai.",
            hindi = "आर्टिफिशियल इंटेलिजेंस मशीनों में सोचने और समझने की क्षमता का विकास है। आधुनिक जनरेटिव एआई ट्रांसफॉर्मर और न्यूरल नेटवर्क पर आधारित है जो संदर्भ और पैटर्न को समझकर सटीक उत्तर उत्पन्न करता है।"
        ),
        "black_holes" to TopicAnswer(
            english = "A black hole is a gravitational singularity formed when massive stars undergo complete gravitational collapse after exhausting nuclear fuel.\n\nKey anatomy:\n1. Event Horizon: The mathematical boundary where escape velocity equals and exceeds the speed of light (Schwarzschild radius).\n2. Singularity: The central point of infinite gravitational density where classical general relativity predicts a breakdown of spacetime curvature.\n3. Hawking Radiation: Virtual particle pair production at the event horizon causing black holes to gradually lose mass and evaporate over cosmic time.",
            hinglish = "Black hole antariksh mein aisi jagah hai jahan gravity itni extreme hoti hai ki roshni (light) bhi escape nahi kar sakti:\n\n1. Event Horizon: Wo border line jiske paar jane par koi return possible nahi hai.\n2. Singularity: Center point jahan pura mass zero volume mein concentrate hota hai.\n3. Hawking Radiation: Quantum fluctuations ki wajah se black holes slowly radiation emit karke evaporate hote hain.",
            hindi = "ब्लैक होल अत्यधिक घनत्व वाला खगोलीय क्षेत्र है जिसका गुरुत्वाकर्षण इतना तीव्र होता है कि प्रकाश भी बाहर नहीं आ सकता। इसकी सीमा को 'इवेंट होराइजन' और केंद्र को 'सिंगुलैरिटी' कहा जाता है।"
        ),
        "binary_search" to TopicAnswer(
            english = "Binary Search is a classic divide-and-conquer algorithm designed to locate a target element in a monotonically sorted dataset in logarithmic time O(log n).\n\nExecution steps:\n1. Calculate middle index: mid = low + (high - low) / 2.\n2. If array[mid] == target, return index.\n3. If target < array[mid], constrain high boundary to mid - 1; otherwise low boundary to mid + 1.\n4. Efficiency: In a list of 1,000,000 items, binary search arrives at the answer in at most 20 iterations.",
            hinglish = "Binary Search sorted array mein kisi element ko find karne ka sabse efficient algorithm hai (Time Complexity: O(log n)):\n\n1. Har step par array ke middle element se comparison hota hai.\n2. Agar match ho gaya toh done; chhota hai toh left half filter hota hai, bada hai toh right half.\n3. Har comparison mein search space 50% reduce ho jata hai!",
            hindi = "बाइनरी सर्च एक सॉर्टेड सूची में तत्व खोजने का अत्यंत तीव्र एल्गोरिदम है (O(log n))। यह प्रत्येक कदम पर सूची को आधा कर देता है, जिससे लाखों तत्वों में भी कुछ ही चरणों में परिणाम मिल जाता है।"
        ),
        "dependency_injection" to TopicAnswer(
            english = "Dependency Injection (DI) is an inversion-of-control software pattern where classes receive their dependencies from an external assembler rather than instantiating them directly.\n\nCore advantages:\n1. Decoupling: Code modules remain independent of concrete implementations.\n2. Testability: Production network clients and databases can be trivially substituted with test doubles.\n3. Lifecycle Management: Prevents memory leaks by centralizing component scope.",
            hinglish = "Dependency Injection (DI) ka matlab hai classes apni zaroorat ki objects khud create karne ke bajaye bahar se receive karein (jaise constructor ke through):\n\n1. Loose Coupling: Components ek doosre par tightly depend nahi karte.\n2. Easy Testing: Real database ki jagah testing ke time test doubles pass karna aasan ho jata hai.\n3. Clean Architecture: Code scalable aur modular banta hai.",
            hindi = "डिपेंडेंसी इंजेक्शन सॉफ्टवेयर का एक डिज़ाइन पैटर्न है जिसमें कोई क्लास अपनी आवश्यक वस्तुओं (dependencies) को स्वयं बनाने के बजाय बाहर से प्राप्त करती है, जिससे कोड का परीक्षण और रखरखाव सरल हो जाता है।"
        ),
        "relativity" to TopicAnswer(
            english = "Einstein's Theory of Relativity redefined our geometric understanding of the universe:\n\n1. Special Relativity (1905): The speed of light is invariant across all inertial frames. Clocks in relative motion run slower (time dilation) and lengths contract. Governed by mass-energy equivalence E = mc².\n2. General Relativity (1915): Gravity is not a Newtonian mechanical force, but the dynamic curvature of 4D spacetime fabric induced by mass and energy distribution.",
            hinglish = "Einstein ki Relativity ne universe ke rules ko revolutionize kar diya:\n\n1. Special Relativity: Speed of light hamesha constant rehti hai. Motion ki wajah se time slow ho jata hai (time dilation) aur E = mc² mass aur energy ka connection batata hai.\n2. General Relativity: Gravity koi aam khinchaav nahi hai, balki mass spacetime ke fabric ko bend kar deta hai!",
            hindi = "आइंस्टीन का सापेक्षता सिद्धांत:\n१. विशिष्ट सापेक्षता: प्रकाश की गति स्थिर रहती है और गति बढ़ने पर समय धीमा हो जाता है (E = mc²)।\n२. सामान्य सापेक्षता: गुरुत्वाकर्षण कोई पारंपरिक बल नहीं, बल्कि द्रव्यमान द्वारा अंतरिक्ष-समय (Spacetime) में उत्पन्न झुकाव है।"
        ),
        "crispr_technology" to TopicAnswer(
            english = "CRISPR-Cas9 is a precision molecular genome editing system derived from an adaptive bacterial immune defense mechanism.\n\nOperational mechanism:\n1. Guide RNA: A synthetic single-guide RNA sequence targets a matching 20-nucleotide genomic sequence.\n2. Cas9 Cleavage: The Cas9 endonuclease induces a double-strand break adjacent to a protospacer adjacent motif (PAM).\n3. Repair Pathways: Cellular repair mechanisms (NHEJ or HDR) repair the lesion, enabling targeted gene knockouts or specific base insertions for therapeutic gene correction.",
            hinglish = "CRISPR-Cas9 basically biological gene editing ki molecular scissor hai:\n\n1. Guide RNA specific DNA sequence ko accurately identify karta hai.\n2. Cas9 enzyme wahan jakar DNA strand ko precisely cut karta hai.\n3. Cells us cut ko repair karte waqt genetic mutations ko correct kar sakti hain, jisse genetic diseases cure ki ja sakti hain.",
            hindi = "CRISPR-Cas9 जीनोम एडिटिंग की एक क्रांतिकारी आणविक तकनीक है। यह बैक्टीरिया की प्रतिरक्षा प्रणाली पर आधारित है और गाइड आरएनए की मदद से डीएनए के सटीक हिस्से को काटकर आनुवंशिक रोगों के सुधार में सक्षम बनाती है।"
        ),
        "thermodynamics" to TopicAnswer(
            english = "The Laws of Thermodynamics govern energy transfer and universal physical limits:\n\n1. First Law (Conservation): Energy can neither be created nor destroyed; it merely transforms from one configuration to another (ΔU = Q - W).\n2. Second Law (Entropy): In any isolated macroscopic system, thermodynamic entropy always increases over time, dictating the thermodynamic arrow of time.\n3. Third Law (Absolute Zero): As temperature asymptotically approaches absolute zero (0 Kelvin), the entropy of a pure crystalline substance approaches a constant minimum.",
            hinglish = "Thermodynamics ke core laws universe mein energy ke rules govern karte hain:\n\n1. First Law: Energy na banti hai na mit ti hai, sirf ek form se doosre form mein badalti hai.\n2. Second Law: Kisi bhi isolated system mein entropy (disorder) hamesha badhti hai, jo time ke forward flow ko define karti hai.\n3. Third Law: Absolute Zero (0 Kelvin ya -273.15°C) par kisi crystalline substance ki entropy minimum baseline par hoti hai.",
            hindi = "ऊष्मागतिकी (Thermodynamics) के नियम:\n१. प्रथम नियम: ऊर्जा का न निर्माण हो सकता है न विनाश, केवल रूप परिवर्तन होता है।\n२. द्वितीय नियम: ब्रह्मांड में एंट्रॉपी (अव्यवस्था) निरंतर बढ़ती रहती है।\n३. तृतीय नियम: परम शून्य तापमान पर एंट्रॉपी न्यूनतम सीमा पर पहुंच जाती है।"
        ),
        "nuclear_fusion" to TopicAnswer(
            english = "Nuclear Fusion is the nuclear reaction that powers stars, wherein light atomic nuclei fuse to form a heavier nucleus, releasing colossal binding energy.\n\nMechanism & Engineering:\n1. Mass Defect: Fusing isotopes of hydrogen (Deuterium and Tritium) produces Helium-4 and a high-energy neutron. The missing mass converts into kinetic energy according to E = mc².\n2. Coulomb Barrier: Positively charged nuclei strongly repel each other, requiring core temperatures exceeding 100 million Kelvin to overcome electrostatic repulsion.\n3. Confinement: Magnetic confinement fusion devices (Tokamaks and Stellarators) use powerful superconducting magnetic fields to stabilize high-temperature plasma without wall contact.",
            hinglish = "Nuclear Fusion suraj aur taaron ki power ka source hai:\n\n1. Process: Hydrogen ke isotopes (Deuterium aur Tritium) milkar Helium banate hain aur mass defect ki wajah se massive energy release hoti hai.\n2. Clean Energy: Isme coal ya nuclear fission jaisa radioactive waste ya greenhouse emissions nahi hote.\n3. Challenge: 100 million degree Celsius ka plasma sustain karne ke liye magnetic Tokamaks use kiye jaate hain.",
            hindi = "परमाणु संलयन (Nuclear Fusion) में हल्के परमाणु नाभिक (जैसे हाइड्रोजन) मिलकर भारी नाभिक (हीलियम) बनाते हैं। यह सूर्य की ऊर्जा का स्रोत है और शून्य प्रदूषण के साथ असीम ऊर्जा प्रदान करने की क्षमता रखता है।"
        ),
        "rest_api" to TopicAnswer(
            english = "A REST (Representational State Transfer) API is an architectural pattern for networked software communication based on stateless client-server interactions.\n\nCore conventions:\n1. Statelessness: Each HTTP request contains all context necessary to process it; the server retains no client session state.\n2. Standard Methods: Uses HTTP verbs strictly—GET (retrieve), POST (create), PUT (replace), PATCH (modify), and DELETE (remove).\n3. Uniform Resource Identifiers (URIs): Resources are identified by clear, noun-based path hierarchies returning standard formats like JSON.",
            hinglish = "REST API software systems ke aapas mein communicate karne ka standard tarika hai:\n\n1. Stateless: Server har request ko independently process karta hai bina client ki pichli state yaad rakhe.\n2. HTTP Verbs: Data lene ke liye GET, naya data bhejne ke liye POST, update ke liye PUT/PATCH, aur delete ke liye DELETE use hota hai.\n3. Data Format: Sabhi devices aapas mein JSON format mein data exchange karti hain.",
            hindi = "REST API नेटवर्क पर विभिन्न सॉफ्टवेयर के बीच संवाद का एक मानक स्थापत्य है। यह क्लाइंट-सर्वर मॉडल पर कार्य करता है और डेटा आदान-प्रदान के लिए HTTP विधियों (GET, POST आदि) और JSON प्रारूप का उपयोग करता है।"
        ),
        "android_architecture" to TopicAnswer(
            english = "Android is an open-source, Linux-based mobile operating system structured into clear layered abstractions:\n\n1. Linux Kernel & HAL: Provides hardware device drivers, memory management, process isolation, and power telemetry.\n2. Android Runtime (ART): Executes DEX bytecode using Ahead-of-Time (AOT) and Just-in-Time (JIT) compilation with generational garbage collection.\n3. Inter-Process Communication (IPC): High-performance Binder IPC mechanism enables isolated processes to communicate securely.\n4. Jetpack & Compose: Modern declarative UI toolkit with reactive state orchestration and lifecycle management.",
            hinglish = "Android architecture ke main 4 layers hain:\n\n1. Linux Kernel: Hardware drivers, memory aur device power manage karta hai.\n2. ART (Android Runtime): Apps ke code ko AOT/JIT compilation se high performance par run karta hai.\n3. Binder IPC: Security aur fast inter-process communication sambhalta hai.\n4. Jetpack Compose: Modern reactive UI layer jo fast rendering provide karti hai.",
            hindi = "एंड्रॉयड आर्किटेक्चर मुख्य रूप से लिनक्स कर्नेल, हार्डवेयर एब्स्ट्रैक्शन लेयर, एंड्रॉयड रनटाइम (ART) और जेटपैक कंपोज़ जैसे आधुनिक रिएक्टिव फ्रेमवर्क पर आधारित है।"
        ),
        "blockchain" to TopicAnswer(
            english = "A Blockchain is a decentralized, cryptographically linked distributed ledger that records transactions across an immutable peer-to-peer network.\n\nCore mechanics:\n1. Cryptographic Hashing: Each block stores data, its own SHA-256 hash, and the hash of the preceding block, creating a tamper-evident chain.\n2. Asymmetric Cryptography: Public/private key pairs verify transaction origin and ownership.\n3. Consensus Mechanisms: Distributed protocols (such as Proof of Work or Proof of Stake) ensure agreement across untrusted network nodes without centralized authority.",
            hinglish = "Blockchain ek decentralized aur cryptographically secure digital ledger hai:\n\n1. Chained Blocks: Har block mein data aur pichle block ka SHA-256 cryptographic hash hota hai. Agar koi ek record bhi modify kare, toh pura chain invalid ho jata hai.\n2. Consensus: Nodes aapas mein Proof of Work ya Proof of Stake ke through agree karte hain bina kisi central bank ya authority ke.",
            hindi = "ब्लॉकचेन एक विकेंद्रीकृत, अपरिवर्तनीय डिजिटल बहीखाता है। प्रत्येक ब्लॉक पिछले ब्लॉक से क्रिप्टोग्राफ़िक हैश द्वारा जुड़ा होता है, जिससे इसमें किसी भी प्रकार की धोखाधड़ी संभव नहीं होती।"
        ),
        "human_brain" to TopicAnswer(
            english = "The human brain contains approximately 86 billion neurons connected by over 100 trillion synaptic junctions, forming the most complex computational organ in the known universe.\n\nCore physiological systems:\n1. Action Potentials: Electrochemical signals travel along myelinated axons via sodium and potassium ion flux.\n2. Neurotransmitters: Chemical messengers regulate state—dopamine governs motivation and reward prediction, serotonin modulates affective mood, and GABA provides primary inhibitory regulation.\n3. Neuroplasticity: Synaptic pathways strengthen (LTP) or prune based on deliberate practice, cognitive load, and experience.",
            hinglish = "Human brain mein lagbhag 86 billion neurons aur trillions of synapses hote hain:\n\n1. Synaptic Signals: Neurons electrochemical signals ke through communicate karte hain.\n2. Neurotransmitters: Dopamine motivation control karta hai, Serotonin mood sambhalta hai, aur GABA stress down-regulate karta hai.\n3. Neuroplasticity: Brain seekhne ke saath physical pathways restructure kar sakta hai!",
            hindi = "मानव मस्तिष्क में लगभग ८६ अरब न्यूरॉन्स होते हैं। न्यूरोट्रांसमीटर (जैसे डोपामाइन और सेरोटोनिन) रासायनिक संदेशवाहक के रूप में कार्य करते हैं, और मस्तिष्क निरंतर नए अनुभव से अपनी संरचना को ढाल सकता है।"
        ),
        "stoicism" to TopicAnswer(
            english = "Stoicism is an ancient Hellenistic philosophy founded by Zeno and practiced by Marcus Aurelius, Seneca, and Epictetus, built on logic, virtue, and cognitive fortitude.\n\nFoundational pillars:\n1. Dichotomy of Control: Categorize all life events into what is within your volition (your opinions, desires, deliberate efforts) versus what is not (external events, outcomes, opinions of others).\n2. Amor Fati: Embracing necessity and adversity as fuel for character rather than grievance.\n3. Premeditatio Malorum: Mentally rehearsing potential obstacles in advance to neutralize emotional shock and preserve rational composure.",
            hinglish = "Stoicism Marcus Aurelius aur Epictetus ki practical mental philosophy hai:\n\n1. Dichotomy of Control: Sirf un cheezon par focus karo jo aapke control mein hain (aapka action aur reaction). External events ko shanti se accept karo.\n2. Amor Fati: Jo bhi situation samne aaye, use grow karne ka opportunity maano.\n3. Calm Under Pressure: Har mushkil mein emotional panic ke bajaye rational clarity banaye rakho.",
            hindi = "स्टोइक दर्शन (Stoicism) आत्म-नियंत्रण और बौद्धिक शांति का मार्ग है। इसका मुख्य सिद्धांत यह है कि हमें केवल उन्हीं बातों पर ध्यान केंद्रित करना चाहिए जो हमारे नियंत्रण में हैं, और विपरीत परिस्थितियों को अवसर के रूप में स्वीकार करना चाहिए।"
        ),
        "stress_management" to TopicAnswer(
            english = "Effective stress management relies on physiological down-regulation and cognitive reframing:\n\n1. Physiological Reset: The 'Physiological Sigh' (two quick inhales through the nose, followed by one long, slow exhale through the mouth) rapidly lowers heart rate and autonomic arousal.\n2. Locus of Control: Separate events into what you directly control (your preparation, effort, responses) versus what you cannot (other people's reactions, outcomes).\n3. Actionable De-escalation: When overwhelmed, identify the single smallest atomic step you can complete in the next 10 minutes to break paralysis.",
            hinglish = "Stress manage karne ke liye 3 proven practical tarike hain:\n\n1. Physiological Sigh: Naak se do chhoti saans andar lein, phir muh se ek lambi, dheemi saans bahar chhodein (ye turant heart rate aur cortisol kam karta hai).\n2. Circle of Control: Wo cheezein alag karein jo aapke hath mein hain (aapka effort, response) aur wo jo aapke control mein nahi hain.\n3. Micro-action: Pura pahad dekhne ke bajaye agle 10 minute mein hone wala sabse chhota step execute karein.",
            hindi = "तनाव प्रबंधन के ३ वैज्ञानिक उपाय:\n१. फिजियोलॉजिकल साइ (साँस की तकनीक): नाक से दो बार गहरी सांस लें और मुंह से धीरे-धीरे छोड़ें, जिससे तनाव तुरंत कम होता है।\n२. नियंत्रण का दायरा: जो आपके नियंत्रण में है (आपका प्रयास) उस पर ध्यान दें, परिणामों की चिंता छोड़ें।\n३. छोटे कदम: बड़े काम को छोटे-छोटे हिस्सों में बांटकर शुरू करें।"
        ),
        "world_war_3" to TopicAnswer(
            english = "World War III refers to a hypothetical global conflict comparable to or surpassing the world wars of the 20th century. In modern geopolitics and military strategy:\n\n1. Strategic Context: Most scenarios center on direct escalation between nuclear-armed superpowers (such as the United States/NATO, Russia, and China) over flashpoints including Eastern Europe, Taiwan, or the Middle East.\n2. Nuclear Deterrence: The doctrine of Mutually Assured Destruction (MAD) and strategic triad systems (land ICBMs, ballistic submarines, and strategic bombers) serve as the primary restraint against direct war between great powers.\n3. Modern Warfare Domains: An actual global conflict today would extend beyond conventional land and naval combat into hypersonic missiles, orbital anti-satellite warfare, automated cyber warfare against power grids, and autonomous drone swarms.\n4. Diplomatic Restraints: Global economic supply chain interdependencies and international treaties continue to provide vital diplomatic channels to prevent escalation.",
            hinglish = "World War 3 (WW3) ek hypothetical global military conflict ko refer karta hai jo agar hua toh WWI aur WWII se bhi zyada catastrophic hoga:\n\n1. Core Flashpoints: Geopolitical experts ke mutabiq ye conflict nuclear superpowers (US/NATO, Russia, aur China) ke beech Eastern Europe, Taiwan Strait ya Middle East jaise sensitive regions se trigger ho sakta hai.\n2. Nuclear Deterrence: 'Mutually Assured Destruction' (MAD) doctrine ki wajah se direct superpower war abhi tak ruki hui hai, kyunki nuclear warhead exchange mein koi bhi side jeet nahi sakti.\n3. Modern Warfare: Aaj ki ladai sirf tanks aur jets tak simit nahi hogi — isme hypersonic missiles, orbital satellite disruptions, critical power grid cyberattacks aur AI drone swarms ka use hoga.\n4. Restraints: Global economy ki interconnected supply chains aur diplomatic treaties escalation ko rokne ka main pillar hain.",
            hindi = "तृतीय विश्व युद्ध (World War III) एक काल्पनिक वैश्विक परमाणु टकराव को संदर्भित करता है:\n\n१. भू-राजनीतिक परिदृश्य: यह मुख्य रूप से परमाणु संपन्न महाशक्तियों (अमेरिका/नाटो, रूस और चीन) के बीच पूर्वी यूरोप, ताइवान या मध्य पूर्व जैसे विवादित क्षेत्रों में सीधे टकराव से जुड़ा है।\n२. परमाणु प्रतिरोध (MAD): 'म्युचुअली एश्योर्ड डिस्ट्रक्शन' का सिद्धांत यह सुनिश्चित करता है कि परमाणु युद्ध में कोई भी विजेता नहीं होगा, जो महाशक्तियों को सीधे युद्ध से रोकता है।\n३. आधुनिक युद्ध के आयाम: आधुनिक वैश्विक संघर्ष में हाइपरसोनिक मिसाइलें, उपग्रह-रोधी अंतरिक्ष युद्ध, साइबर हमले और स्वायत्त ड्रोन तकनीक मुख्य भूमिका निभाएंगे।"
        ),
        "world_war_2" to TopicAnswer(
            english = "World War II (1939–1945) was the deadliest conflict in human history, involving over 30 countries divided between the Allied Powers (USA, USSR, UK, China, France) and Axis Powers (Germany, Japan, Italy).\n\nKey milestones:\n1. Outbreak: Began on September 1, 1939, with Nazi Germany's invasion of Poland.\n2. Turning Points: The Battle of Stalingrad (1942–1943) and D-Day Normandy Landings (June 6, 1944) broke the Axis momentum in Europe.\n3. Conclusion: Germany surrendered in May 1945; Japan surrendered in August 1945 following atomic bombings of Hiroshima and Nagasaki.\n4. Legacy: Led to the creation of the United Nations, the Nuremberg Trials, and ushered in the Cold War era.",
            hinglish = "World War II (1939–1945) insani itihas ki sabse badi aur lethal ladai thi, jisme Allied powers (US, USSR, UK) aur Axis powers (Germany, Japan, Italy) aamne-saamne the:\n\n1. Shuruat: 1 September 1939 ko Hitler ke Poland par attack ke saath start hui.\n2. Turning Points: Battle of Stalingrad aur D-Day landings ne German forces ki reedh tod di.\n3. Ant: August 1945 mein Hiroshima aur Nagasaki par atomic bomb giraye jaane ke baad Japan ne surrender kiya.\n4. Asar: Iske baad United Nations ki sthapna hui aur America aur Soviet Union ke beech Cold War shuru hua.",
            hindi = "द्वितीय विश्व युद्ध (१९३९–१९४५) मानव इतिहास का सबसे विनाशकारी युद्ध था:\n\n१. यह मित्र राष्ट्रों (अमेरिका, सोवियत संघ, ब्रिटेन आदि) और धुरी राष्ट्रों (जर्मनी, जापान, इटली) के बीच लड़ा गया।\n२. १ सितंबर १९३९ को पोलैंड पर जर्मन हमले से इसकी शुरुआत हुई।\n३. हिरोशिमा और नागासाकी पर परमाणु हमलों के बाद अगस्त १९४५ में युद्ध समाप्त हुआ।\n४. इसके परिणामस्वरूप संयुक्त राष्ट्र (UN) की स्थापना हुई।"
        ),
        "world_war_1" to TopicAnswer(
            english = "World War I (1914–1918), known as the Great War, reshaped global borders and ushered in industrial-era mechanized warfare.\n\nKey aspects:\n1. Catalyst: The assassination of Archduke Franz Ferdinand of Austria in Sarajevo on June 28, 1914, triggered interlocking alliance treaties.\n2. Combat: Defined by trench warfare on the Western Front, the introduction of poison gas, tanks, aviation combat, and machine guns.\n3. Resolution: Armistice signed on November 11, 1918; formalized by the Treaty of Versailles in 1919, which dissolved the Austro-Hungarian, Ottoman, German, and Russian empires.",
            hinglish = "World War 1 (1914–1918) pehla industrial aur mechanized global conflict tha:\n\n1. Spark: Archduke Franz Ferdinand ke Sarajevo mein assassination ke baad interconnected alliances ki wajah se war declare hui.\n2. Trench Warfare: Barbed wire, machine guns, poisonous mustard gas aur tanks ka pehli baar broad scale par use hua.\n3. Outcome: 11 November 1918 ko ceasefire hua aur Treaty of Versailles sign hui, jisse 4 bade empires collapse ho gaye.",
            hindi = "प्रथम विश्व युद्ध (१९१४–१९१८) औद्योगिक युग का पहला वैश्विक संघर्ष था। ऑस्ट्रिया के आर्चड्यूक की हत्या से शुरू होकर यह ट्रेंच युद्ध, टैंकों और रासायनिक हथियारों के प्रयोग के लिए जाना जाता है। १९१९ की वर्साय की संधि ने चार बड़े साम्राज्यों का अंत किया।"
        ),
        "gravity_mechanics" to TopicAnswer(
            english = "Gravity is the fundamental interaction causing mutual attraction between all entities with mass or energy:\n\n1. Newtonian Gravity: Described as an inverse-square force (F = G * m1 * m2 / r²), governing planetary orbits and projectile trajectories at macroscopic, non-relativistic scales.\n2. Einstein's General Relativity: Gravity is not an invisible pulling force, but the curvature of 4D spacetime caused by mass and energy distribution. Objects simply follow straight paths (geodesics) through curved spacetime.\n3. Gravitational Waves: Ripples in spacetime produced by violent cosmic acceleration, such as colliding black holes or neutron stars, directly confirmed by LIGO in 2015.",
            hinglish = "Gravity basically universe mein mass aur energy ke beech ka gravitational attraction hai:\n\n1. Newton ka view: Do masses ek doosre ko unke mass ke proportional aur distance ke square ke inverse kheenchti hain (F = G*m1*m2/r²).\n2. Einstein ka breakthrough: Gravity koi invisible dor nahi hai, balki heavy mass spacetime ke chaadar ko curve kar deta hai, jisme doosri cheezein roll karti hain.\n3. Gravitational Waves: Jab do massive black holes collide hote hain, toh spacetime mein waves generate hoti hain jise LIGO ne detect kiya.",
            hindi = "गुरुत्वाकर्षण द्रव्यमान युक्त वस्तुओं के बीच आकर्षण का मौलिक बल है:\n\n१. न्यूटन के अनुसार यह एक पारस्परिक बल है जो द्रव्यमान के गुणनफल के समानुपाती और दूरी के वर्ग के व्युत्क्रमानुपाती होता है।\n२. आइंस्टीन के अनुसार यह कोई खिंचाव नहीं, बल्कि द्रव्यमान द्वारा दिक्-काल (Spacetime) में उत्पन्न वक्रता है।"
        ),
        "climate_change" to TopicAnswer(
            english = "Climate change describes long-term shifts in global temperatures and weather patterns, largely driven by anthropogenic greenhouse gas emissions since the industrial era.\n\nMechanisms & Impacts:\n1. Greenhouse Effect: Atmospheric accumulation of carbon dioxide (CO₂), methane (CH₄), and nitrous oxide traps infrared radiation re-emitted by Earth's surface.\n2. Planetary Impacts: Ocean acidification, retreating polar ice sheets, rising sea levels, and increased frequency of extreme meteorological events.\n3. Mitigation Pathways: Transition to renewable energy (solar, wind, nuclear), grid-scale energy storage, industrial electrification, and carbon capture technologies.",
            hinglish = "Climate change basically Earth ke global temperature aur weather patterns mein long-term changes ko kehte hain:\n\n1. Greenhouse Effect: Industrial emission se CO₂ aur methane atmosphere mein heat trap kar leti hain, bilkul ek greenhouse ki tarah.\n2. Real-World Impact: Polar glaciers melt ho rahe hain, sea levels badh rahe hain, aur unseasonal heatwaves aur floods frequent ho gayi hain.\n3. Solutions: Clean renewable solar/wind energy adopt karna, electric vehicles aur sustainable industrial technology implement karna.",
            hindi = "जलवायु परिवर्तन पृथ्वी के तापमान और मौसम प्रणालियों में दीर्घकालिक बदलाव है। ग्रीनहाउस गैसों (CO₂, मीथेन) के उत्सर्जन से पृथ्वी का तापमान बढ़ रहा है, जिसके समाधान के लिए सौर ऊर्जा और हरित प्रौद्योगिकी आवश्यक है।"
        ),
        "sky_blue_rayleigh_scattering" to TopicAnswer(
            english = "The sky appears blue due to a physical phenomenon called Rayleigh Scattering:\n\n" +
                    "1. Sunlight Composition: White light from the Sun is a continuous spectrum comprising all rainbow wavelengths. Red light possesses the longest visible wavelength (~700 nm), while blue (~450 nm) and violet (~400 nm) have much shorter wavelengths.\n\n" +
                    "2. Atmospheric Scattering: Earth's atmosphere is rich in gas molecules—predominantly diatomic nitrogen (N₂, ~78%) and oxygen (O₂, ~21%). Because these molecules are far smaller than the wavelengths of visible light, they scatter photons via Rayleigh scattering. The scattering cross-section is inversely proportional to the fourth power of the wavelength (σ ∝ 1/λ⁴). Consequently, short blue wavelengths are scattered roughly 10 times more intensely in every direction than long red wavelengths.\n\n" +
                    "3. Human Photoreceptor Perception: Although violet light has an even shorter wavelength and scatters slightly more than blue, the Sun emits considerably more blue photons than violet, and the human retina's cone photoreceptors (specifically S and M cones) are vastly more sensitive to blue wavelengths. Hence, our visual cortex perceives the daytime sky as vibrant blue.\n\n" +
                    "Interesting Fact: Sunsets appear deep red and fiery orange because when the Sun dips toward the horizon, sunlight must traverse an atmospheric path up to 10 to 12 times longer before reaching your eyes. Nearly all the blue wavelengths are scattered away along that path, leaving only the unscattered red and orange wavelengths to reach your eyes directly.",
            hinglish = "Aasman ka neela dikhna ek scientific process ki wajah se hota hai jise Rayleigh Scattering kehte hain:\n\n" +
                    "1. Sunlight ka Spectrum: Suraj ki dhoop safed dikhti hai par wo rainbow ke sabhi rangon se milkar bani hai. Red light ki wavelength lambi hoti hai, jabki blue aur violet light ki wavelength kaafi chhoti hoti hai.\n\n" +
                    "2. Atmosphere mein Scattering: Dharti ke atmosphere mein nitrogen (78%) aur oxygen (21%) ke gas molecules hote hain. Jab dhoop atmosphere mein enter karti hai, toh ye tiny molecules chhoti wavelength wali blue light ko har taraf scatter (phaila) dete hain (Rayleigh formula 1/λ⁴ ke mutabiq blue light red ke mukable lagbhag 10 guna zyada scatter hoti hai).\n\n" +
                    "3. Human Eyes ka Response: Violet light blue se bhi zyada scatter hoti hai, par suraj mein blue roshni violet se zyada hoti hai aur hamari aankhon ke photoreceptors blue colour ke liye zyada sensitive hote hain — isliye aasmaan hume neela dikhta hai.\n\n" +
                    "Interesting Fact: Shaam ko Sunset laal aur narangi isi wajah se dikhta hai! Horizon par suraj ki roshni ko hamari aankhon tak aane ke liye 10 guna zyada hawa se guzarna padta hai. Tab tak saari blue light raste mein scatter ho chuki hoti hai, aur sirf lambi red/orange waves hi hamari aankhon tak seedhi pahunchti hain.",
            hindi = "आकाश का नीला दिखाई देना प्रकाशिकी के एक मूलभूत सिद्धांत 'रेले प्रकीर्णन' (Rayleigh Scattering) के कारण होता है:\n\n" +
                    "१. सूर्य के प्रकाश का वर्णक्रम: सूर्य का श्वेत प्रकाश सभी दृश्य रंगों से मिलकर बना है। लाल प्रकाश की तरंगदैर्घ्य (Wavelength) सबसे लंबी होती है, जबकि नीले और बैंगनी प्रकाश की तरंगदैर्घ्य अत्यंत छोटी होती है।\n\n" +
                    "२. वायुमंडलीय प्रकीर्णन: पृथ्वी के वायुमंडल में नाइट्रोजन (७८%) और ऑक्सीजन (२१%) के सूक्ष्म गैसीय अणु उपस्थित हैं। रेले के नियमानुसार प्रकीर्णन की तीव्रता तरंगदैर्घ्य के चतुर्थ घात के व्युत्क्रमानुपाती होती है (१/λ⁴)। इसके कारण सूक्ष्म अणु छोटी तरंगदैर्घ्य वाले नीले प्रकाश को लाल की तुलना में लगभग १० गुना अधिक सभी दिशाओं में बिखेर देते हैं।\n\n" +
                    "३. मानवीय दृष्टि: यद्यपि बैंगनी प्रकाश का प्रकीर्णन सर्वाधिक होता है, परंतु सौर विकिरण में नीले प्रकाश का अनुपात अधिक होता है और मानव नेत्र नीले रंग के प्रति अधिक संवेदनशील होते हैं, जिसके कारण हमें आकाश नीला दिखाई देता है।\n\n" +
                    "रोचक तथ्य: सूर्यास्त और सूर्योदय के समय क्षितिज पर स्थित सूर्य की किरणों को वायुमंडल में अत्यधिक लंबी दूरी तय करनी पड़ती है। इस यात्रा में संपूर्ण नीला प्रकाश मार्ग में ही बिखर जाता है और केवल लंबी तरंगदैर्घ्य वाला लाल-नारंगी प्रकाश ही हमारी आंखों तक पहुंच पाता है।"
        ),
        "sunset_mechanics" to TopicAnswer(
            english = "Sunsets appear red, orange, and fiery gold due to Rayleigh scattering over an extended atmospheric path length:\n\n" +
                    "1. Extended Air Mass: At solar noon, sunlight travels perpendicularly through a relatively thin atmospheric cross-section. At dawn and dusk, the Sun is positioned near the horizon, forcing sunlight to traverse up to 10 to 12 times greater atmospheric air mass before reaching an observer on the ground.\n\n" +
                    "2. Complete Blue Scattering: Because Rayleigh scattering efficiency is inversely proportional to the fourth power of the wavelength (1/λ⁴), short wavelengths (violet, blue, and green) undergo repeated scattering in all directions and are effectively scattered out of the direct line of sight.\n\n" +
                    "3. Survival of Long Wavelengths: Long wavelengths (red: ~700 nm, orange: ~620 nm) undergo minimal scattering and pass directly through the dense atmosphere to your retinas, illuminating the horizon in striking crimson and amber tones.",
            hinglish = "Sunset aur Sunrise ke waqt aasmaan ka laal aur orange dikhna Rayleigh scattering aur atmospheric distance par depend karta hai:\n\n" +
                    "1. Lambi Distance: Dopahar mein dhoop seedhe upar se aati hai toh kam hawa cross karni padti hai. Lekin shaam ko suraj horizon par hota hai, jisse sunlight ko lagbhag 10 guna zyada atmospheric distance travel karke hamari aankhon tak aana padta hai.\n\n" +
                    "2. Blue Light ka Filter Hona: Chhoti wavelength wali blue aur violet light is lambe raaste mein chaaron taraf scatter hokar direct path se bahar nikal jati hai.\n\n" +
                    "3. Red Waves ka Direct Pahunchna: Red aur orange light ki wavelength lambi hone ke karan ye bina scatter hue seedhe hamari aankhon tak pahunchti hai, isliye sunset pyara surkh laal dikhta hai.",
            hindi = "सूर्यास्त के समय सूर्य और आकाश का लाल-नारंगी दिखना रेले प्रकीर्णन और वायुमंडलीय दूरी का परिणाम है:\n\n" +
                    "१. वायुमंडलीय दूरी: दोपहर में सूर्य सिर के ऊपर होता है, अतः प्रकाश को वायुमंडल की कम दूरी तय करनी पड़ती है। सूर्यास्त के समय सूर्य क्षितिज पर होता है, जिससे प्रकाश को आंखों तक पहुंचने के लिए लगभग १० गुना अधिक वायुमंडल से होकर गुजरना पड़ता है।\n\n" +
                    "२. नीले प्रकाश का निष्कासन: लंबी दूरी के कारण छोटी तरंगदैर्घ्य वाला नीला और बैंगनी प्रकाश मार्ग में ही चारों ओर बिखरकर दृष्टि रेखा से ओझल हो जाता है।\n\n" +
                    "३. लाल प्रकाश का सीधा संचरण: लंबी तरंगदैर्घ्य वाला लाल और नारंगी प्रकाश न्यूनतम प्रकीर्णित होकर सीधे आंखों तक पहुंचता है, जिससे क्षितिज सिंदूरी और लाल दिखाई देता है।"
        ),
        "ram_vs_storage" to TopicAnswer(
            english = "The distinction between RAM (Random Access Memory) and Storage (SSD / Flash / Hard Drive) is fundamental to computer architecture:\n\n" +
                    "1. Volatility & Data Persistence:\n" +
                    "   • RAM is Volatile Memory: It requires continuous electrical power to sustain its memory state. When the computer or phone is powered down or restarted, all data in RAM is instantly cleared.\n" +
                    "   • Storage is Non-Volatile Memory: It retains operating system files, apps, photos, documents, and media permanently, regardless of whether power is on or off.\n\n" +
                    "2. Throughput & Latency:\n" +
                    "   • RAM Speed: Operates at extreme speeds (typically 25,000 to 80,000+ MB/s) with nanosecond-level latency (~10–20 ns), communicating directly with the CPU over high-speed memory buses.\n" +
                    "   • Storage Speed: Modern NVMe SSDs or UFS mobile storage operate at 2,000 to 7,500 MB/s with microsecond-level latency (~10–50 µs)—fast for storage, but hundreds of times slower than RAM.\n\n" +
                    "3. Architectural Role (Desk vs Filing Cabinet):\n" +
                    "   • RAM (Working Desk): Holds the active operating system kernel, open browser tabs, and currently running apps so the processor can execute instructions with zero delay (typically 8 GB to 32 GB).\n" +
                    "   • Storage (Filing Cabinet): Houses your complete library of installed software, databases, and saved files until you explicitly launch or open them (typically 256 GB to 2 TB+).",
            hinglish = "RAM (Random Access Memory) aur Storage (SSD / ROM / Hard Drive) ke beech ka farq computing ka sabse fundamental concept hai:\n\n" +
                    "1. Temporary vs Permanent (Volatility):\n" +
                    "   • RAM Volatile hai: Ise chalte rehne ke liye current chahiye. Phone ya PC switch off hote hi RAM ka data turant erase ho jata hai. Ye sirf running apps aur active OS processes ko hold karta hai.\n" +
                    "   • Storage Non-Volatile hai: Phone band hone par bhi aapke photos, videos, apps aur games hamesha safe aur save rehte hain.\n\n" +
                    "2. Speed aur Latency:\n" +
                    "   • RAM ultra-fast hoti hai: Iski speed 30,000 se 70,000+ MB/s hoti hai taaki processor bina kisi lag ke instant calculations execute kar sake.\n" +
                    "   • Storage slow hoti hai: Fastest SSD ya UFS mobile storage bhi 2,000 se 5,000 MB/s ke aas-paas operate karti hai.\n\n" +
                    "3. Working Desk Analogy:\n" +
                    "   • RAM aapki Desk hai: Jis kitaab ya copy par aap abhi kaam kar rahe hain, wo desk par khuli rehti hai (typically 8 GB se 16 GB).\n" +
                    "   • Storage aapki Almirah hai: Jahan saari kitabein aur files saalon tak surakshit band rehti hain (typically 128 GB se 1 TB+).",
            hindi = "रैम (RAM) और स्टोरेज (SSD/हार्ड डिस्क) में मुख्य तकनीकी अंतर:\n\n" +
                    "१. अस्थायी बनाम स्थायी प्रकृति:\n" +
                    "   • रैम (Volatile Memory): विद्युत आपूर्ति बंद होते ही रैम का संपूर्ण डेटा स्वतः समाप्त हो जाता है। यह केवल सक्रिय रूप से चल रहे ऐप्स और प्रक्रियाओं को संभालती है।\n" +
                    "   • स्टोरेज (Non-Volatile Memory): यह उपकरण बंद होने पर भी आपके ऑपरेटिंग सिस्टम, फोटो, वीडियो और ऐप्स को स्थायी रूप से सुरक्षित रखती है।\n\n" +
                    "२. गति एवं लेटेंसी:\n" +
                    "   • रैम अत्यंत तीव्र गति (२५,००० से ७०,०००+ MB/s, नैनोसेकंड लेटेंसी) से सीधे प्रोसेसर से संवाद करती है।\n" +
                    "   • स्टोरेज अपेक्षाकृत धीमी (२,००० से ५,००० MB/s, माइक्रोसेकंड लेटेंसी) होती है।\n\n" +
                    "३. कार्यप्रणाली (कार्य-मेज बनाम अलमारी):\n" +
                    "   • रैम आपकी कार्य-मेज के समान है जहाँ वर्तमान में उपयोग की जाने वाली फाइलें खुली होती हैं (आमतौर पर ८ GB - ३२ GB)।\n" +
                    "   • स्टोरेज अलमारी के समान है जहाँ सभी सामग्री स्थायी रूप से रखी जाती है (आमतौर पर १२८ GB - १ TB)।"
        )
    )

    /**
     * Attempts to evaluate real-time mathematical arithmetic or scientific calculations.
     */
    fun evaluateMathQuery(userMessage: String, userName: String): String? {
        val clean = userMessage.lowercase(Locale.ROOT)
            .replace("calculate", "")
            .replace("what is", "")
            .replace("evaluate", "")
            .replace("solve", "")
            .replace("find", "")
            .replace("convert", "")
            .replace("equals", "")
            .replace("equal", "")
            .trim()
            .removeSuffix("?")
            .removeSuffix(".")
            .trim()

        val name = if (userName.isNotBlank()) userName else "sir"

        // Delegate quadratic, inequality, stats, geometry, trig, expanded conversions & physics formulas
        com.example.domain.knowledge.ScientificMathEngine.evaluate(userMessage, name)?.let {
            return it
        }

        // 0. Unit Conversions: km <-> miles, c <-> f, kg <-> lbs
        val unitRegex = Regex("""^(-?\d+(?:\.\d+)?)\s*(km|kilometers?|miles?|mi|c|celsius|f|fahrenheit|kg|kilograms?|lbs?|pounds?)\s+(?:to|in|into)\s+(km|kilometers?|miles?|mi|c|celsius|f|fahrenheit|kg|kilograms?|lbs?|pounds?)$""")
        unitRegex.find(clean)?.let { m ->
            val v = m.groupValues[1].toDoubleOrNull()
            val from = m.groupValues[2]
            val to = m.groupValues[3]
            if (v != null) {
                val converted: Pair<Double, String>? = when {
                    (from.startsWith("km") || from.startsWith("kilometer")) && (to.startsWith("mi")) ->
                        (v * 0.621371) to "miles"
                    from.startsWith("mi") && (to.startsWith("km") || to.startsWith("kilometer")) ->
                        (v / 0.621371) to "km"
                    (from == "c" || from == "celsius") && (to == "f" || to == "fahrenheit") ->
                        ((v * 9.0 / 5.0) + 32.0) to "°F"
                    (from == "f" || from == "fahrenheit") && (to == "c" || to == "celsius") ->
                        ((v - 32.0) * 5.0 / 9.0) to "°C"
                    (from.startsWith("kg") || from.startsWith("kilogram")) && (to.startsWith("lb") || to.startsWith("pound")) ->
                        (v * 2.20462) to "lbs"
                    (from.startsWith("lb") || from.startsWith("pound")) && (to.startsWith("kg") || to.startsWith("kilogram")) ->
                        (v / 2.20462) to "kg"
                    else -> null
                }
                if (converted != null) {
                    return "${formatNumber(v)} $from equals ${formatNumber(converted.first)} ${converted.second}."
                }
            }
        }

        // 1. Percentage: "15% of 850" or "20 percent of 500"
        val percentRegex = Regex("""(\d+(?:\.\d+)?)\s*(?:%|percent)\s*(?:of)\s*(\d+(?:\.\d+)?)""")
        percentRegex.find(clean)?.let { match ->
            val p = match.groupValues[1].toDoubleOrNull()
            val total = match.groupValues[2].toDoubleOrNull()
            if (p != null && total != null) {
                val res = (p / 100.0) * total
                return "${formatNumber(p)}% of ${formatNumber(total)} is ${formatNumber(res)}, $name."
            }
        }

        // 2. Simple linear equation: "2x + 6 = 14" or "3x - 5 = 16"
        val linearRegex = Regex("""^\s*(-?\d*(?:\.\d+)?)\s*x\s*([+-])\s*(\d+(?:\.\d+)?)\s*=\s*(-?\d+(?:\.\d+)?)\s*$""")
        linearRegex.find(clean)?.let { match ->
            val aStr = match.groupValues[1]
            val a = when (aStr) {
                "", "+" -> 1.0
                "-" -> -1.0
                else -> aStr.toDoubleOrNull()
            }
            val op = match.groupValues[2]
            val bVal = match.groupValues[3].toDoubleOrNull()
            val cVal = match.groupValues[4].toDoubleOrNull()
            if (a != null && a != 0.0 && bVal != null && cVal != null) {
                val signedB = if (op == "-") -bVal else bVal
                val x = (cVal - signedB) / a
                return "Solving ${match.value.trim()}: x equals ${formatNumber(x)}."
            }
        }

        // 3. Factorial: "5!" or "factorial of 5"
        val factRegex = Regex("""^(?:factorial\s+of\s+(\d+)|(\d+)\s*!)$""")
        factRegex.find(clean)?.let { match ->
            val n = (match.groupValues[1].ifBlank { match.groupValues[2] }).toIntOrNull()
            if (n != null && n in 0..20) {
                var acc = 1L
                for (i in 2..n) acc *= i
                return "$n! equals $acc."
            }
        }

        // 4. Standalone square root: "sqrt(144)" or "square root of 81"
        val sqrtRegex = Regex("""^(?:sqrt|square root of)\s*\(?(\d+(?:\.\d+)?)\)?$""")
        sqrtRegex.find(clean)?.let { match ->
            val n = match.groupValues[1].toDoubleOrNull()
            if (n != null && n >= 0) {
                val res = sqrt(n)
                val formatted = if (res % 1.0 == 0.0) res.toLong().toString() else String.format(Locale.US, "%.4f", res)
                return "The square root of $n is $formatted, $name."
            }
        }

        // 5. Full PEMDAS Arithmetic Expression Evaluator (supports +, -, *, ×, /, ÷, ^, (), sqrt(...))
        val exprCandidate = clean
            .replace("divided by", "/")
            .replace("times", "*")
            .replace("into", "*")
            .replace("plus", "+")
            .replace("minus", "-")
            .replace("×", "*")
            .replace("÷", "/")
            .replace(Regex("""(\d)\s*x\s*(\d)"""), "$1 * $2")
            .trim()

        val hasOperatorOrFunc = exprCandidate.any { it in charArrayOf('+', '-', '*', '/', '^') } ||
            exprCandidate.contains("sqrt(")
        val validCharsOnly = exprCandidate.isNotBlank() &&
            exprCandidate.matches(Regex("""^[0-9.\s+\-*/^()a-z]+$""")) &&
            exprCandidate.replace("sqrt", "").none { it in 'a'..'z' }

        if (hasOperatorOrFunc && validCharsOnly) {
            try {
                val result = evaluateArithmeticExpression(exprCandidate)
                if (result.isInfinite() || result.isNaN()) {
                    return "Division by zero or undefined mathematical operation, $name."
                }
                return "$exprCandidate equals ${formatNumber(result)}, $name."
            } catch (_: ArithmeticException) {
                return "Division by zero is undefined, $name."
            } catch (_: Exception) {
                // Fall through if not a clean mathematical expression
            }
        }

        return null
    }

    private fun formatNumber(value: Double): String {
        if (kotlin.math.abs(value - value.toLong()) < 1e-9 && kotlin.math.abs(value) <= 1e14) {
            return value.toLong().toString()
        }
        return String.format(Locale.US, "%.4f", value).trimEnd('0').trimEnd('.')
    }

    private fun evaluateArithmeticExpression(expr: String): Double {
        var pos = -1
        var ch = -1

        fun nextChar() {
            pos++
            ch = if (pos < expr.length) expr[pos].code else -1
        }

        fun eat(charToEat: Int): Boolean {
            while (ch == ' '.code) nextChar()
            if (ch == charToEat) {
                nextChar()
                return true
            }
            return false
        }

        lateinit var parseExpression: () -> Double
        lateinit var parseFactor: () -> Double

        fun parsePower(): Double {
            var x = parseFactor()
            if (eat('^'.code)) {
                val exp = parsePower()
                x = Math.pow(x, exp)
            }
            return x
        }

        fun parseTerm(): Double {
            var x = parsePower()
            while (true) {
                when {
                    eat('*'.code) -> x *= parsePower()
                    eat('/'.code) -> {
                        val denom = parsePower()
                        if (denom == 0.0) throw ArithmeticException("Division by zero")
                        x /= denom
                    }
                    else -> return x
                }
            }
        }

        parseExpression = {
            var x = parseTerm()
            var done = false
            while (!done) {
                when {
                    eat('+'.code) -> x += parseTerm()
                    eat('-'.code) -> x -= parseTerm()
                    else -> done = true
                }
            }
            x
        }

        parseFactor = {
            while (ch == ' '.code) nextChar()
            when {
                eat('+'.code) -> parseFactor()
                eat('-'.code) -> -parseFactor()
                eat('('.code) -> {
                    val v = parseExpression()
                    if (!eat(')'.code)) throw IllegalArgumentException("Missing closing parenthesis")
                    v
                }
                ch in '0'.code..'9'.code || ch == '.'.code -> {
                    val start = pos
                    while (ch in '0'.code..'9'.code || ch == '.'.code) nextChar()
                    expr.substring(start, pos).toDouble()
                }
                ch in 'a'.code..'z'.code -> {
                    val start = pos
                    while (ch in 'a'.code..'z'.code) nextChar()
                    val func = expr.substring(start, pos)
                    if (!eat('('.code)) throw IllegalArgumentException("Expected '(' after function $func")
                    val arg = parseExpression()
                    if (!eat(')'.code)) throw IllegalArgumentException("Expected ')' after function argument")
                    when (func) {
                        "sqrt" -> {
                            if (arg < 0.0) throw IllegalArgumentException("Negative sqrt")
                            sqrt(arg)
                        }
                        else -> throw IllegalArgumentException("Unknown function: $func")
                    }
                }
                else -> throw IllegalArgumentException("Unexpected char: ${ch.toChar()}")
            }
        }

        nextChar()
        val result = parseExpression()
        while (ch == ' '.code) nextChar()
        if (pos < expr.length) throw IllegalArgumentException("Unexpected trailing tokens")
        return result
    }

    /**
     * Resolves real-time clock and calendar status.
     */
    fun resolveTimeOrDateQuery(userMessage: String, userName: String): String? {
        val lower = userMessage.lowercase(Locale.ROOT).trim()
        val name = if (userName.isNotBlank()) userName else "sir"

        if (lower.contains("what time") || lower.contains("current time") || lower == "time" || lower.contains("kitna baje")) {
            val timeFmt = SimpleDateFormat("h:mm a", Locale.getDefault())
            val formatted = timeFmt.format(Date())
            return "It is currently $formatted, $name."
        }

        if (lower.contains("what is the date") || lower.contains("today's date") || lower.contains("current date") || lower == "date" || lower.contains("aaj ka date")) {
            val dateFmt = SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.getDefault())
            val formatted = dateFmt.format(Date())
            return "Today is $formatted, $name."
        }

        return null
    }

    /**
     * Resolves an intelligent response for a given topic or query from the curated library.
     */
    fun findAnswer(userMessage: String, languageCode: String): String? {
        val worldAnswer = com.example.domain.knowledge.WorldKnowledgeEngine.findKnowledge(userMessage, languageCode)
        if (worldAnswer != null) {
            return worldAnswer
        }
        return findCuratedAnswer(userMessage, languageCode)
    }

    fun findCuratedAnswer(userMessage: String, languageCode: String): String? {
        val lower = userMessage.lowercase(Locale.ROOT).trim()
        val isHinglish = languageCode.equals("hinglish", ignoreCase = true)
        val isHindi = languageCode.equals("hindi", ignoreCase = true) || userMessage.any { it in '\u0900'..'\u097F' }

        val topicKey = when {
            lower.contains("jarvis") || lower.contains("iron man") || lower.contains("tony stark") || lower.contains("stark") || lower.contains("avengers") || lower.contains("जार्विस") -> "jarvis_lore"
            lower.contains("arc reactor") || lower.contains("आर्क रिएक्टर") -> "arc_reactor"
            lower.contains("speed of light") || lower.contains("प्रकाश की गति") || lower.contains("light speed") -> "speed_of_light"
            lower.contains("quantum") || lower.contains("qubit") || lower.contains("क्वांटम") -> "quantum_computing"
            lower.contains("mrna") || lower.contains("vaccine") || lower.contains("वैक्सीन") || lower.contains("टीका") -> "mrna_vaccine"
            lower.contains("photosynthesis") || lower.contains("प्रकाश संश्लेषण") -> "photosynthesis"
            lower.contains("black hole") || lower.contains("ब्लैक होल") -> "black_holes"
            lower.contains("artificial intelligence") || lower.contains("machine learning") || lower.contains("deep learning") || lower.contains("neural network") || lower == "ai" || lower.startsWith("ai ") || lower.contains("what is ai") -> "artificial_intelligence"
            lower.contains("binary search") || lower.contains("बाइनरी सर्च") -> "binary_search"
            lower.contains("dependency injection") || lower.contains("डिपेंडेंसी") -> "dependency_injection"
            lower.contains("relativity") || lower.contains("einstein") || lower.contains("सापेक्षता") -> "relativity"
            lower.contains("crispr") || lower.contains("gene editing") || lower.contains("cas9") -> "crispr_technology"
            lower.contains("thermodynamics") || lower.contains("entropy") || lower.contains("ऊष्मागतिकी") -> "thermodynamics"
            lower.contains("nuclear fusion") || lower.contains("tokamak") || lower.contains("परमाणु संलयन") -> "nuclear_fusion"
            lower.contains("rest api") || lower.contains("api") || lower.contains("http method") -> "rest_api"
            lower.contains("android architecture") || lower.contains("how android works") || lower.contains("operating system") -> "android_architecture"
            lower.contains("blockchain") || lower.contains("bitcoin") || lower.contains("cryptography") -> "blockchain"
            lower.contains("human brain") || lower.contains("neuron") || lower.contains("neuroscience") || lower.contains("dopamine") -> "human_brain"
            lower.contains("stoicism") || lower.contains("marcus aurelius") || lower.contains("stoic") -> "stoicism"
            lower.contains("stress") || lower.contains("burnout") || lower.contains("तनाव") || lower.contains("anxiety") -> "stress_management"
            lower.contains("world war 3") || lower.contains("world war iii") || lower.contains("ww3") || lower.contains("wwiii") || lower.contains("तीसरा विश्व युद्ध") -> "world_war_3"
            lower.contains("world war 2") || lower.contains("world war ii") || lower.contains("ww2") || lower.contains("wwii") || lower.contains("दूसरा विश्व युद्ध") -> "world_war_2"
            lower.contains("world war 1") || lower.contains("world war i") || lower.contains("ww1") || lower.contains("wwi") || lower.contains("पहला विश्व युद्ध") -> "world_war_1"
            lower.contains("gravity") || lower.contains("गुरुत्वाकर्षण") -> "gravity_mechanics"
            lower.contains("climate change") || lower.contains("global warming") || lower.contains("जलवायु परिवर्तन") -> "climate_change"
            (lower.contains("sky") && (lower.contains("blue") || lower.contains("color") || lower.contains("colour") || lower.contains("appear"))) ||
            ((lower.contains("aasman") || lower.contains("aasmaan") || lower.contains("aakash")) && (lower.contains("neela") || lower.contains("blue") || lower.contains("rang"))) ||
            lower.contains("rayleigh") || lower.contains("scattering of light") ||
            lower.contains("आसमान नीला") || lower.contains("आकाश नीला") -> "sky_blue_rayleigh_scattering"
            ((lower.contains("sunset") || lower.contains("sunrise")) && (lower.contains("red") || lower.contains("orange") || lower.contains("color") || lower.contains("colour"))) ||
            lower.contains("sunsets look red") || lower.contains("sunsets appear red") || lower.contains("sunset red") ||
            lower.contains("सूर्यास्त लाल") -> "sunset_mechanics"
            (lower.contains("ram") && (lower.contains("storage") || lower.contains("rom") || lower.contains("memory") || lower.contains("ssd") || lower.contains("hard drive") || lower.contains("hdd"))) ||
            lower.contains("ram vs storage") || lower.contains("difference between ram and storage") ||
            (lower.contains("रैम") && lower.contains("स्टोरेज")) -> "ram_vs_storage"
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
     * Provides an honest, helpful explanation when an informational or current-events query
     * cannot be answered locally and live Gemini/Search failed. Never invents facts or dumps
     * an unrelated science topic menu.
     */
    fun buildHonestUnavailableResponse(
        userMessage: String,
        languageCode: String,
        gear: ConversationGear,
        diagnostic: AiDiagnostic = AiDiagnostic.offlineLocalMode()
    ): String {
        val isHinglish = languageCode.equals("hinglish", ignoreCase = true)
        val isHindi = languageCode.equals("hindi", ignoreCase = true) || userMessage.any { it in '\u0900'..'\u097F' }

        val rawSubject = cleanUserSubject(userMessage)
        val subject = rawSubject.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
        val reason = diagnostic.userFriendlyReason()

        val guidance = diagnostic.actionableGuidance.takeIf { it.isNotBlank() } ?: "Please check your connection or retry."

        if (isHindi) {
            return when (gear) {
                ConversationGear.DEBATE -> {
                    "मैं '$subject' पर एकतरफ़ा तथ्य गढ़ना नहीं चाहता। अभी लाइव शोध उपलब्ध नहीं है ($reason) और स्थानीय डेटाबेस में इसका सत्यापित विवरण नहीं है।\n\n" +
                    "यदि आप मुख्य बिंदु या संदर्भ यहाँ साझा करें, तो हम तुरंत दोनों दृष्टिकोणों और तर्कों पर चर्चा कर सकते हैं।"
                }
                ConversationGear.ASSISTANT -> {
                    "विषय: '$subject' — स्थानीय डेटाबेस में सत्यापित विवरण उपलब्ध नहीं है और लाइव एआई कनेक्शन विफल रहा ($reason)।\n\n" +
                    "$guidance या यदि आपके पास कोई टेक्स्ट है तो यहाँ पेस्ट करें ताकि मैं उसका सारांश बना सकूँ।"
                }
                else -> {
                    "यार, मेरे पास अभी '$subject' पर स्थानीय जानकारी नहीं है, और लाइव एआई कनेक्शन अभी जुड़ नहीं पा रहा ($reason)।\n\n" +
                    "कनेक्शन ठीक होने पर 'Retry with Live Gemini' दबा देना, या चाहो तो मुख्य बिंदु बताओ—हम यहीं साथ मिलकर बात कर लेंगे।"
                }
            }
        }

        if (isHinglish) {
            return when (gear) {
                ConversationGear.DEBATE -> {
                    "'$subject' par bina verified facts ke main andaza nahi lagana chahta. Live Gemini lookup abhi fail hua hai ($reason).\n\n" +
                    "Aap is topic ke key points ya apna view yahan share kar sakte hain, toh hum seedhe us par solid debate aur analysis kar sakte hain."
                }
                ConversationGear.ASSISTANT -> {
                    "'$subject' par local records mein verified summary nahi hai, aur live Gemini abhi connect nahi ho paaya ($reason).\n\n" +
                    "Next steps: $guidance Ya phir relevant article text paste karein toh main use structure karke explain kar dunga."
                }
                else -> {
                    "Yaar, '$subject' ke baare mein verified details mere offline notes mein nahi hain, aur live Gemini abhi connect nahi ho raha ($reason).\n\n" +
                    "Network ya App Check dekh kar 'Retry with Live Gemini' tap karo, ya chaho toh context share karo—hum yahin discuss kar lenge."
                }
            }
        }

        return when (gear) {
            ConversationGear.DEBATE -> {
                "I don't have verified offline details on '$subject' right now, and live Gemini lookup couldn't complete ($reason).\n\n" +
                "Rather than guessing at the facts, share the core claim or article details you're looking at and we can stress-test the arguments together—or tap Retry once live connectivity is active."
            }
            ConversationGear.ASSISTANT -> {
                "Status: Verified offline information on '$subject' is not stored locally, and live Gemini is currently unavailable ($reason).\n\n" +
                "Recommended action: $guidance Alternatively, paste any source text or key points here and I will break them down."
            }
            else -> {
                "I'd love to dig into '$subject' with you, though I don't have verified offline info on it stored locally and live Gemini couldn't connect right now ($reason).\n\n" +
                "$guidance Or feel free to drop whatever you're reading here and we'll talk through it together."
            }
        }
    }

    /**
     * Synthesizes a clean fallback response for general queries without irrelevant topic menus.
     */
    fun synthesizeGeneralExplanation(userMessage: String, languageCode: String, gear: ConversationGear): String {
        return buildHonestUnavailableResponse(
            userMessage = userMessage,
            languageCode = languageCode,
            gear = gear,
            diagnostic = AiDiagnostic.offlineLocalMode()
        )
    }

    private fun cleanUserSubject(message: String): String {
        var s = message.trim()
        val prefixes = listOf(
            "what is the difference between", "what is the difference of", "difference between",
            "what do you know about", "what do you think about", "what do you think of",
            "tell me regarding", "tell me about", "tell me why", "tell me how",
            "can you explain why", "can you explain how", "can you explain what", "can you explain",
            "could you explain why", "could you explain how", "could you explain",
            "explain why", "explain how", "explain what", "explain who", "explain",
            "how do", "how does", "how to", "how is",
            "why do", "why does", "why is", "why are",
            "what do", "what does", "what is", "what are", "what was", "what were",
            "who developed", "who created", "who discovered", "who invented", "who won", "who is", "who was",
            "samjhao", "kya hai", "kaise kaam karta hai", "kise kehte hain",
            "batao", "kya hota hai", "aap kya jaante ho", "tum kya jaante ho"
        )
        for (p in prefixes) {
            if (s.startsWith(p, ignoreCase = true)) {
                s = s.substring(p.length).trim()
            }
        }

        val suffixPhrases = listOf(
            ", in simple language, with one interesting fact",
            ", with one interesting fact",
            "in simple language, with one interesting fact",
            "in simple language", "in simple words", "in simple terms",
            "simply", "in detail", "with one interesting fact", "with an interesting fact",
            "with interesting facts", "with facts", "with examples",
            "please", "saral bhasha mein", "aasan shabdon mein", "detail mein",
            "aasan bhasha mein", "bataiye", "batao"
        )
        for (sfx in suffixPhrases) {
            if (s.endsWith(sfx, ignoreCase = true)) {
                s = s.substring(0, s.length - sfx.length).trim()
            }
        }

        s = s.removeSuffix("?").removeSuffix(".").removeSuffix("!").trim()
        if (s.startsWith("the ", ignoreCase = true)) {
            s = s.substring(4).trim()
        }

        return if (s.isNotBlank()) s.take(70).trim() else "this inquiry"
    }
}
