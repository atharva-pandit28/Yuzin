package com.example.domain.knowledge

import java.util.Locale

/**
 * High-fidelity Universal World Knowledge Engine for Yuzin.
 * Delivers deep, multi-disciplinary, and articulate answers across 10 major fields
 * of human knowledge in English, Hindi, and Hinglish.
 */
object WorldKnowledgeEngine {

    data class KnowledgeEntry(
        val id: String,
        val field: KnowledgeField,
        val keywords: List<String>,
        val english: String,
        val hinglish: String,
        val hindi: String
    )

    val Entries: List<KnowledgeEntry> = listOf(
        // =========================================================================
        // FIELD 1: HISTORY AND CIVILISATIONS
        // =========================================================================
        KnowledgeEntry(
            id = "indus_valley_civilisation",
            field = KnowledgeField.HISTORY_AND_CIVILISATIONS,
            keywords = listOf("indus valley", "harappa", "mohenjo-daro", "mohenjodaro", "sindhu ghati", "सिंधु घाटी", "हड़प्पा"),
            english = "The Indus Valley Civilisation (circa 3300–1300 BCE, mature period 2600–1900 BCE) was a Bronze Age civilisation in northwestern South Asia.\n\n" +
                    "1. Urban Planning: Notable for grid-pattern city layouts, burnt-brick architecture, complex subterranean drainage systems, and granaries (e.g., Harappa, Mohenjo-daro, Rakhigarhi, Dholavira).\n" +
                    "2. Economy & Metallurgy: Extensive trade networks with Mesopotamia (referenced as Meluhha), standard weights and measures, advanced metallurgy in bronze and copper, and distinctive steatite seals with undeciphered script.\n" +
                    "3. Decline: Attributed by modern archaeological consensus not to sudden invasion, but to environmental and hydrogeological shifts—including the drying up of the Saraswati river system, shifts in monsoon patterns, and climate change.",
            hinglish = "Indus Valley Civilisation (Sindhu Ghati Sabhyata, ~2600–1900 BCE) duniya ki sabse organized Bronze Age civilisations mein se ek thi:\n\n" +
                    "1. Town Planning: Mohenjo-daro aur Harappa mein grid system par bani sadkein, baked bricks ke ghar, aur underground drainage systems the jo us zamane ke liye revolutionary the.\n" +
                    "2. Trade & Culture: Mesopotamia tak inka sea trade chalta tha (Dholavira aur Lothal dockyard). Inke paas standard weights, copper metallurgy aur steatite seals the jinpar animal motifs aur abhi tak unread script hai.\n" +
                    "3. Decline: Modern historians ke mutabiq ye kisi yuddha se nahi, balki monsoon patterns mein badlaav aur Saraswati/Ghaggar nadi ke sukhne ki wajah se gradually disperse hui.",
            hindi = "सिंधु घाटी सभ्यता (लगभग ३३००-१३०० ईसा पूर्व, परिपक्व काल २६००-१९०० ईसा पूर्व) विश्व की प्राचीनतम कांस्य युगीन नगरीय सभ्यताओं में प्रमुख है:\n\n" +
                    "१. नगर नियोजन: हड़प्पा, मोहनजोदड़ो और धोलावीरा में ग्रिड प्रणाली पर आधारित सड़कें, पक्की ईंटों के बहुमंजिला आवास, विशाल स्नानागार और उन्नत भूमिगत जल निकासी प्रणाली विद्यमान थी।\n" +
                    "२. व्यापार व मुहरें: मेसोपोटामिया के साथ समुद्री व्यापार (लोथल बंदरगाह), मानकीकृत बाट-माप प्रणाली और शैलखड़ी की नक्काशीदार मुहरें (जिनकी लिपि अभी तक पढ़ी नहीं जा सकी है)।\n" +
                    "३. पतन के कारण: पुरातात्विक साक्ष्यों के अनुसार इसका पतन किसी विदेशी आक्रमण से नहीं, अपितु जलवायु परिवर्तन, मानसूनी वर्षा में कमी और नदियों के मार्ग परिवर्तन के कारण हुआ।"
        ),

        KnowledgeEntry(
            id = "maurya_empire",
            field = KnowledgeField.HISTORY_AND_CIVILISATIONS,
            keywords = listOf("maurya", "mauryan", "chandragupta", "ashoka", "chanakya", "kautilya", "kalinga war", "pataliputra", "मौर्य", "अशोक", "चाणक्य"),
            english = "The Maurya Empire (322–185 BCE) was the first pan-Indian imperial state, founded by Chandragupta Maurya with the strategic counsel of Chanakya (Kautilya).\n\n" +
                    "1. Foundation & Administration: Overthrew the Nanda dynasty and repelled Seleucus I Nicator. Chanakya's Arthashastra established an intricate administrative apparatus with specialized ministries, revenue audits, espionage networks, and military logistics centered at Pataliputra (modern Patna).\n" +
                    "2. Emperor Ashoka & Kalinga (circa 261 BCE): Following catastrophic casualties in the Kalinga campaign, Ashoka underwent a profound moral and spiritual transformation, embracing Buddhism and promulgating the policy of 'Dhamma'.\n" +
                    "3. Legacy: Ashoka erected rock and pillar edicts across the subcontinent advocating non-violence (Ahimsa), religious tolerance, and public welfare. The Lion Capital of Ashoka at Sarnath is the national emblem of modern India.",
            hinglish = "Maurya Samrajya (322–185 BCE) Bharat ka pehla vishal pan-Indian empire tha:\n\n" +
                    "1. Sthapna & Chanakya: Chandragupta Maurya ne Acharya Chanakya ki ranniti se Nanda dynasty ko harakar empire establish kiya aur Alexander ke general Seleucus Nicator ko sandhi ke liye majboor kiya. Arthashastra ne ek strong central administrative model diya.\n" +
                    "2. Samrat Ashoka & Kalinga War: 261 BCE ke Kalinga yuddha mein huye bhishan narsanhar ke baad Ashoka ka hriday parivartan hua aur unhone Buddhism apna kar 'Dhamma' ka sandesh failaya.\n" +
                    "3. Rashtriya Dharohar: Ashoka ke Sarnath sthamb ka Lion Capital aaj swatantra Bharat ka official National Emblem hai.",
            hindi = "मौर्य साम्राज्य (३२२-१८५ ईसा पूर्व) भारत का प्रथम अखिल भारतीय साम्राज्य था, जिसकी स्थापना चंद्रगुप्त मौर्य ने आचार्य चाणक्य के मार्गदर्शन में की थी:\n\n" +
                    "१. शासन प्रबंध: पाटलिपुत्र राजधानी से संचालित कौटिल्य का 'अर्थशास्त्र' सुदृढ़ केंद्रीय नौकरशाही, गुप्तचर व्यवस्था, कराधान और सैन्य संगठन का अद्वितीय ग्रंथ है। सेल्यूकस निकेटर के विरुद्ध संधि से साम्राज्य पश्चिमोत्तर तक विस्तृत हुआ।\n" +
                    "२. सम्राट अशोक और कलिंग युद्ध (२६१ ईसा पूर्व): युद्ध की विभीषिका के पश्चात अशोक ने शस्त्र त्याग कर बौद्ध धर्म स्वीकार किया और 'धम्म' का प्रसार किया।\n" +
                    "३. ऐतिहासिक धरोहर: भारत का राष्ट्रीय प्रतीक (सारनाथ का सिंह शीर्ष) और धर्मचक्र इसी साम्राज्य की स्थायी देन हैं।"
        ),

        KnowledgeEntry(
            id = "gupta_empire",
            field = KnowledgeField.HISTORY_AND_CIVILISATIONS,
            keywords = listOf("gupta", "guptas", "gupta empire", "gupta dynasty", "golden age", "samudragupta", "chandragupta ii", "vikramaditya", "golden age of india", "aryabhata", "kalidasa", "गुप्त साम्राज्य"),
            english = "The Gupta Empire (circa 319–543 CE) is widely recognized as the 'Classical Golden Age' of ancient India, marked by unprecedented flourishing in mathematics, astronomy, literature, and art.\n\n" +
                    "1. Political Consolidation: Founded by Sri Gupta and consolidated by Chandragupta I, Samudragupta (celebrated on the Prayag Prashasti pillar for extensive military campaigns), and Chandragupta II (Vikramaditya).\n" +
                    "2. Scientific Innovations: Aryabhata posited that the Earth rotates on its axis and accurately approximated pi (π); Indian mathematicians formalized the decimal numeral system and the mathematical utility of zero (Shunya).\n" +
                    "3. Culture: Classical Sanskrit literature reached its apex with Kalidasa's plays (Abhijnanashakuntalam); metallurgy was epitomized by the rust-resistant Iron Pillar of Delhi; and temple architecture codified structural principles.",
            hinglish = "Gupta Empire (319–543 CE) ko Pracheen Bharat ka 'Golden Age' kaha jata hai:\n\n" +
                    "1. Military & Rule: Samudragupta ne pure subcontinent mein campaigns lead kiye (Prayag Prashasti), aur Chandragupta Vikramaditya ke daur mein peace aur prosperity peak par thi.\n" +
                    "2. Science & Math Revolution: Aryabhata ne bataya ki dharti apni axis par ghoomti hai aur grahan (eclipses) scientific shadow ki wajah se hote hain. Decimal system aur Zero ka formal mathematical use isi era mein develop hua.\n" +
                    "3. Art & Literature: Mahakavi Kalidasa ne Shakuntala aur Meghadutam likha, Ajanta caves ki paintings bani, aur Delhi ka rust-free Iron Pillar is yug ki metallurgy ka pramaan hai.",
            hindi = "गुप्त साम्राज्य (लगभग ३१९-५४३ ईस्वी) प्राचीन भारतीय इतिहास का 'स्वर्ण युग' कहलाता है:\n\n" +
                    "१. राजनीतिक विस्तार: समुद्रगुप्त (प्रयाग प्रशस्ति) और चंद्रगुप्त द्वितीय 'विक्रमादित्य' के शासनकाल में राजनीतिक स्थिरता, व्यापारिक संपन्नता और विकेंद्रीकृत प्रशासन का विकास हुआ।\n" +
                    "२. विज्ञान व गणित: आर्यभट ने पृथ्वी के अपनी धुरी पर घूर्णन, सूर्य-चंद्र ग्रहण के खगोलीय कारणों का प्रतिपादन किया और दशमलव व शून्य प्रणाली को वैश्विक आधार दिया।\n" +
                    "३. कला व साहित्य: कालिदास की अमर साहित्यिक रचनाएं (अभिज्ञानशाकुंतलम्), महरौली का लौह स्तंभ (जंग-प्रतिरोधी धातु विज्ञान) और अजंता की गुफा चित्रकला इस युग की प्रमुख उपलब्धियां हैं।"
        ),

        KnowledgeEntry(
            id = "maratha_empire",
            field = KnowledgeField.HISTORY_AND_CIVILISATIONS,
            keywords = listOf("maratha", "shivaji", "chhatrapati shivaji", "peshwa", "bajirao", "swarajya", "raigad", "panipat 1761", "मराठा", "शिवाजी महाराज"),
            english = "The Maratha Empire was founded in 1674 by Chhatrapati Shivaji Maharaj, establishing the ideal of 'Hindavi Swarajya' (self-rule) and fundamentally challenging the Mughal hegemony.\n\n" +
                    "1. Military & Strategic Innovation: Shivaji pioneered Ganimi Kawa (guerrilla warfare), adapting mobile light cavalry, mountain warfare utilizing over 300 hill forts in the Western Ghats (Sahyadri), and founded the Maratha Navy (pioneered by Kanhoji Angre) with naval bases like Sindhudurg and Vijaydurg.\n" +
                    "2. Administration: Established the Ashta Pradhan (council of eight ministers), abolished hereditary revenue fiefs (zamindari exploitation), strictly codified military conduct, and ensured humane treatment of civilian populations and prisoners of war.\n" +
                    "3. 18th Century Expansion: Under the Peshwas—notably Peshwa Bajirao I—Maratha armies expanded across northern and central India to the banks of the Attock river, until the catastrophic Third Battle of Panipat (1761) and subsequent Anglo-Maratha Wars in the early 19th century.",
            hinglish = "Maratha Empire ki sthapna Chhatrapati Shivaji Maharaj ne 1674 mein 'Hindavi Swarajya' ke sankalp ke saath ki thi:\n\n" +
                    "1. Ganimi Kawa & Naval Power: Shivaji Maharaj ne Sahyadri ke pahaadon mein guerrilla warfare tactics develop kiye. Raigad, Rajgad jaise 300 se zyada forts ko impregnable banaya aur Bharat ki pehli organized modern Navy (Sindhudurg, Vijaydurg) khadi ki.\n" +
                    "2. Ashta Pradhan Mandal: Administration ke liye 8 ministers ki council banayi, ryotwari system se kisanon ki suraksha ki, aur sena mein discipline aur mahilaon ke samman ke kade niyam banaye.\n" +
                    "3. Expansion: Peshwa Bajirao I ke netritva mein Maratha taqat Attock se Cuttack tak phaili, jisne 18th century mein Mughal dominance ko khatam kar diya.",
            hindi = "मराठा साम्राज्य की नींव छत्रपति शिवाजी महाराज ने १६७४ में 'हिंदवी स्वराज्य' के उद्घोष के साथ रखी:\n\n" +
                    "१. गनिमी कावा और नौसेना: शिवाजी महाराज ने पश्चिमी घाट (सह्याद्रि) के दुर्गम भूगोल का उपयोग करते हुए छापामार युद्ध प्रणाली (गनिमी कावा) विकसित की। उन्होंने सिन्धुदुर्ग और विजयदुर्ग जैसे जलदुर्गों के साथ आधुनिक भारतीय नौसेना का सूत्रपात किया।\n" +
                    "२. अष्टप्रधान मंडल: आठ मंत्रियों की सुव्यवस्थित प्रशासनिक परिषद, किसानों से प्रत्यक्ष राजस्व संग्रह, और महिलाओं व असैनिकों के प्रति कठोर संरक्षण नीति लागू की।\n" +
                    "३. अखिल भारतीय विस्तार: १८वीं शताब्दी में पेशवा बाजीराव प्रथम और मराठा सरदारों ने साम्राज्य को अटक से कटक तक विस्तारित किया, जिसने उत्तर भारत में मुगल आधिपत्य को निर्णायक रूप से समाप्त किया।"
        ),

        KnowledgeEntry(
            id = "ancient_rome",
            field = KnowledgeField.HISTORY_AND_CIVILISATIONS,
            keywords = listOf("ancient rome", "roman republic", "roman empire", "julius caesar", "augustus", "senate", "colosseum", "रोमन साम्राज्य", "सीज़र"),
            english = "Ancient Rome transitioned through three distinct constitutional eras: the Roman Kingdom (753–509 BCE), the Roman Republic (509–27 BCE), and the Roman Empire (27 BCE–476 CE in the West; 1453 CE in the East/Byzantium).\n\n" +
                    "1. Republican Governance: Governed by an elected Senate, magistrates (Consuls), and assemblies with tribunes holding veto power to balance patricians and plebeians.\n" +
                    "2. Transition to Empire: Prolonged civil wars, military expansion, and the rise of warlords culminating in Julius Caesar crossing the Rubicon (49 BCE) and his assassination (44 BCE). His great-nephew Octavian took the title Augustus in 27 BCE, initiating the Pax Romana (two centuries of internal stability).\n" +
                    "3. Enduring Contributions: Roman law (Civil Law / Corpus Juris Civilis of Justinian), monumental concrete engineering (aqueducts, arches, the Pantheon, Colosseum), and the Latin alphabet/language which formed the Romance language family.",
            hinglish = "Ancient Rome ne modern Western world ke law, architecture aur governance ko shape kiya:\n\n" +
                    "1. Republic to Empire: Pehle Rome mein Republic tha jahan Senate aur Consuls rule karte the. Par Julius Caesar ke dictatorship aur assassination ke baad Augustus ne 27 BCE mein Roman Empire establish kiya.\n" +
                    "2. Pax Romana: 200 saal tak Roman Empire Mediterranean basin ka superpower bana raha, Spain se lekar Egypt aur Britain tak road networks aur aqueducts banaye.\n" +
                    "3. Fall: 476 CE mein Germanic tribes ke invasions, economic hyperinflation aur political corruption se Western Rome collapse hua, jabki Eastern part (Byzantine Empire) 1453 tak chala.",
            hindi = "प्राचीन रोम ने आधुनिक पश्चिमी शासन, विधि और स्थापत्य को सर्वाधिक प्रभावित किया:\n\n" +
                    "१. गणतंत्र से साम्राज्य: ५०९ ईसा पूर्व से सीनेट और निर्वाचित कांसुलों द्वारा संचालित गणतंत्र का पतन गृहयुद्धों के बाद हुआ। जूलियस सीज़र की हत्या के उपरांत उसके उत्तराधिकारी ऑगस्टस ने २७ ईसा पूर्व में 'रोमन साम्राज्य' की स्थापना की।\n" +
                    "२. रोमन विधि व अभियांत्रिकी: 'रोमन लॉ' आधुनिक न्यायशास्त्र का आधार बना। रोमन कंक्रीट, मेहराब, जलसेतु (Aqueducts), कोलोसियम और सड़कों का संजाल साम्राज्य के स्थायित्व के आधार थे।\n" +
                    "३. पतन: ४७६ ईस्वी में आंतरिक आर्थिक संकट और बर्बर जनजातियों के हमलों से पश्चिमी रोमन साम्राज्य का पतन हुआ, जबकि पूर्वी भाग (कॉन्स्टेंटिनोपल) १४५३ ईस्वी तक जीवित रहा।"
        ),

        // =========================================================================
        // FIELD 2: GEOGRAPHY AND EARTH
        // =========================================================================
        KnowledgeEntry(
            id = "indian_geography_physiography",
            field = KnowledgeField.GEOGRAPHY_AND_EARTH,
            keywords = listOf("indian geography", "physical geography", "river systems", "geography", "himalayas", "deccan plateau", "western ghats", "eastern ghats", "ganga", "brahmaputra", "indus river", "भारत का भूगोल"),
            english = "The Indian subcontinent displays six primary physiographic divisions shaped by the northward collision of the Indian tectonic plate with the Eurasian plate:\n\n" +
                    "1. The Northern Mountains (Himalayas): Young fold mountains acting as a climatic barrier, trapping the Southwest Monsoon and feeding perennial glacier-fed rivers.\n" +
                    "2. The Indo-Gangetic Plains: Extensive, fertile alluvial floodplains formed by the depositional work of the Indus, Ganga, and Brahmaputra river systems; among the most densely populated agricultural belts globally.\n" +
                    "3. The Peninsular Plateau (Deccan & Central Highlands): Ancient crystalline Gondwana shield rich in mineral deposits, bounded by the Western Ghats (Sahyadri, a global biodiversity hotspot and escarpment) and Eastern Ghats (discontinuous, eroded ranges).\n" +
                    "4. The Coastal Plains & Islands: Western coastal strip (Konkan/Malabar) with estuaries and Eastern coastal strip (Coromandel/Northern Circars) with massive deltaic formations (Godavari, Krishna, Cauvery), alongside the Andaman & Nicobar volcanic arc and Lakshadweep coral atolls.",
            hinglish = "Bharat ki geography ko 6 main physical divisions mein samjha jata hai:\n\n" +
                    "1. The Himalayas: Tectonic plate collision se bane young fold mountains, jo monsoon hawaon ko rok kar baarish karate hain aur Ganga-Yamuna jaise perennial rivers ka source hain.\n" +
                    "2. Indo-Gangetic Plains: Nadiyon ki laayi hui fertile alluvium mitti se bane plains, jo country ka agricultural backbone hain.\n" +
                    "3. Deccan Plateau: Pracheen volcanic basalt aur mineral-rich rock system, jiske west mein Western Ghats (Sahyadri) aur east mein Eastern Ghats hain.\n" +
                    "4. Coastal Plains & Islands: Arabian Sea aur Bay of Bengal ke coasts, saath mein Andaman & Nicobar aur Lakshadweep coral islands.",
            hindi = "भारतीय उपमहाद्वीप के छह प्रमुख भौतिक भू-आकृतिक विभाग हैं, जो भारतीय और यूरेशियाई विवर्तनिक प्लेटों के टकराव से निर्मित हुए हैं:\n\n" +
                    "१. उत्तरी पर्वतमाला (हिमालय): नवीन वलित पर्वत जो भारतीय उपमहाद्वीप को मध्य एशियाई शीत पवनों से बचाते हैं और दक्षिण-पश्चिम मानसून को रोककर वर्षा कराते हैं।\n" +
                    "२. उत्तर का विशाल मैदान: सिंधु, गंगा और ब्रह्मपुत्र द्वारा लाई गई उपजाऊ जलोढ़ मिट्टी से निर्मित विश्व का सघनतम कृषि क्षेत्र।\n" +
                    "३. प्रायद्वीपीय पठार (दक्कन): प्राचीन गोंडवाना भूखंड का खनिज संपन्न बेसाल्ट पठार, जो पश्चिमी घाट (जैव विविधता तप्त स्थल) और पूर्वी घाट से घिरा है।\n" +
                    "४. तटीय मैदान व द्वीप समूह: पश्चिमी व पूर्वी तटीय मैदान, कावेरी-गोदावरी के डेल्टा, तथा अंडमान-निकोबार (ज्वालामुखी मूल) व लक्षद्वीप (प्रवाल भित्ति) द्वीप समूह।"
        ),

        KnowledgeEntry(
            id = "plate_tectonics_earthquakes",
            field = KnowledgeField.GEOGRAPHY_AND_EARTH,
            keywords = listOf("plate tectonics", "earthquake", "volcano", "ring of fire", "subduction", "fault line", "प्लेट विवर्तनिकी", "भूकंप"),
            english = "Plate Tectonics is the unifying scientific theory explaining the structural dynamics of Earth's lithosphere, which is fragmented into major tectonic plates floating on the ductile asthenosphere.\n\n" +
                    "1. Boundary Dynamics: Divergent boundaries (plates move apart, creating mid-ocean ridges and rift valleys), Convergent boundaries (plates collide, forming subduction zones, deep ocean trenches, and mountain orogenies like the Himalayas), and Transform boundaries (plates slide laterally, creating strike-slip faults like California's San Andreas Fault).\n" +
                    "2. Seismicity: Earthquakes occur when mechanical friction locks tectonic plates, building elastic strain energy until brittle failure ruptures the fault, radiating seismic P (primary/compressional) and S (secondary/shear) waves.\n" +
                    "3. The Pacific 'Ring of Fire': A 40,000 km horseshoe-shaped circum-Pacific belt characterized by continuous subduction zones, hosting over 75% of Earth's active volcanoes and 90% of global earthquakes.",
            hinglish = "Plate Tectonics theory batati hai ki dharti ka crust (lithosphere) alag-alag tectonic plates mein divided hai jo semi-liquid asthenosphere par float karti hain:\n\n" +
                    "1. Plate Boundaries: Divergent (plates door jati hain), Convergent (aapas mein takrati hain jisse Himalayas jaise mountains bante hain), aur Transform (side-by-side rub karti hain).\n" +
                    "2. Earthquakes: Jab do plates ke beech friction ki wajah se stress banta hai aur achanak release hota hai, toh seismic waves (P-waves aur S-waves) dharti ko shake karti hain.\n" +
                    "3. Ring of Fire: Pacific Ocean ke chaaron taraf ka volcanic belt jahan 90% se zyada earthquakes aur 75% active volcanoes aate hain.",
            hindi = "प्लेट विवर्तनिकी (Plate Tectonics) पृथ्वी के स्थलमंडल (Lithosphere) की गतिकी को समझाने वाला मौलिक भूवैज्ञानिक सिद्धांत है:\n\n" +
                    "१. प्लेट सीमाएं: अपसारी (Divergent - प्लेटों का दूर जाना), अभिसारी (Convergent - प्लेटों का टकराना, जिससे हिमालय जैसे पर्वतों और ज्वालामुखियों का निर्माण होता है), और रूपांतर सीमाएं (Transform - प्लेटों का अगल-बगल खिसकना)।\n" +
                    "२. भूकंप की उत्पत्ति: प्लेटों के घर्षण से संचित प्रत्यास्थ ऊर्जा जब अचानक मुक्त होती है, तो सीस्मिक तरंगें उत्पन्न होती हैं जो भूपटल पर कंपन पैदा करती हैं।\n" +
                    "३. रिंग ऑफ फायर (प्रशांत महासागरीय ज्वाला वलय): प्रशांत महासागर के चारों ओर का क्षेत्र जहाँ विश्व के ७५% से अधिक सक्रिय ज्वालामुखी और ९०% भूकंप आते हैं।"
        ),

        // =========================================================================
        // FIELD 3: SCIENCE AND NATURE
        // =========================================================================
        KnowledgeEntry(
            id = "theory_of_evolution",
            field = KnowledgeField.SCIENCE_AND_NATURE,
            keywords = listOf("evolution", "darwin", "natural selection", "genetics", "dna mutation", "speciation", "विकासवाद", "डार्विन"),
            english = "The Theory of Evolution by Natural Selection, formulated by Charles Darwin and Alfred Russel Wallace and unified with genetics into the Modern Evolutionary Synthesis, is the foundational paradigm of all biology.\n\n" +
                    "1. Core Mechanisms: Heritable genetic variation arises via random DNA mutations, sexual recombination, and epigenetic factors. Organisms possessing traits better adapted to their ecological niche experience higher reproductive success (differential fitness).\n" +
                    "2. Speciation & Phylogenetics: Reproductive isolation between divergent populations leads to accumulated genetic divergence, eventually giving rise to distinct species documented across the universal phylogenetic Tree of Life.\n" +
                    "3. Empirical Evidence: Supported by the fossil record with transitional taxa, comparative genomics (conserved homeobox genes across phyla), anatomical homologies, and observed real-time microevolution (such as antibiotic resistance in bacteria).",
            hinglish = "Evolution by Natural Selection biology ka sabse core framework hai jise Charles Darwin ne introduce kiya tha:\n\n" +
                    "1. Natural Selection: Har generation mein random genetic mutations aur variations hote hain. Jo traits kisi environment mein survive karne aur reproduce karne mein madad karte hain, wo agli generations mein pass on hote hain.\n" +
                    "2. Common Ancestry: Sabhi living organisms ek universal biological tree par connected hain. Population alag hone par speciation (nayi prajatiyon ka banna) hota hai.\n" +
                    "3. Evidence: Fossil records, homologous bone structures, DNA sequencing aur real-time bacterial antibiotic resistance iske solid scientific proofs hain.",
            hindi = "प्राकृतिक चयन द्वारा विकास का सिद्धांत (Theory of Evolution) जीव विज्ञान का आधारभूत सिद्धांत है, जिसका प्रतिपादन चार्ल्स डार्विन और अल्फ्रेड रसेल वॉलेस ने किया था:\n\n" +
                    "१. प्राकृतिक चयन: जीवों में डीएनए उत्परिवर्तन (Mutations) के कारण विभिन्नताएं होती हैं। जो लक्षण पर्यावरण में जीवित रहने और प्रजनन में सहायक होते हैं, वे अगली पीढ़ियों में अधिक प्रसारित होते हैं।\n" +
                    "२. प्रजातीकरण: भौगोलिक या प्रजनन संबंधी अलगाव के कारण समय के साथ नई प्रजातियों का विकास होता है। सभी जीव एक सार्वभौमिक 'जीवन के वृक्ष' (Tree of Life) से जुड़े हैं।\n" +
                    "३. प्रत्यक्ष प्रमाण: जीवाश्म रिकॉर्ड, तुलनात्मक शरीर रचना विज्ञान, डीएनए अनुक्रमण और जीवाणुओं में देखी जाने वाली एंटीबायोटिक प्रतिरोधक क्षमता इसके पुख्ता साक्ष्य हैं।"
        ),

        KnowledgeEntry(
            id = "sky_blue_rayleigh_scattering",
            field = KnowledgeField.SCIENCE_AND_NATURE,
            keywords = listOf("why is the sky blue", "sky appears blue", "sky is blue", "blue sky", "rayleigh scattering", "scattering of light", "आसमान नीला", "आकाश नीला", "sky blue", "why sky is blue"),
            english = "The sky appears blue due to a physical phenomenon called Rayleigh Scattering:\n\n" +
                    "1. Sunlight Composition: White sunlight from the Sun is a continuous spectrum composed of all visible rainbow wavelengths. Red wavelengths are longest (~700 nm), while blue (~450 nm) and violet (~400 nm) wavelengths are significantly shorter.\n\n" +
                    "2. Atmospheric Scattering: Earth's atmosphere is composed primarily of nitrogen (N₂, ~78%) and oxygen (O₂, ~21%) gas molecules. Because these molecules are much smaller than visible light wavelengths, they scatter photons in all directions via Rayleigh scattering. The scattering intensity is inversely proportional to the fourth power of the wavelength (σ ∝ 1/λ⁴), meaning short blue light is scattered approximately 10 times more intensely than longer red light.\n\n" +
                    "3. Human Eye Perception: Although violet light scatters slightly more than blue, the Sun emits far more blue photons than violet, and human retinas are far more sensitive to blue light. Consequently, the daytime sky appears a brilliant blue.\n\n" +
                    "Interesting Fact: Sunsets appear vivid red and orange for the exact same reason! Near the horizon, sunlight must travel through up to 10 to 12 times more atmosphere to reach an observer, scattering away nearly all blue light along the extended path and leaving only unscattered red and orange rays to reach your eyes.",
            hinglish = "Aasman ka neela dikhna Rayleigh Scattering ki wajah se hota hai:\n\n" +
                    "1. Sunlight ka Spectrum: Suraj ki safed dhoop rainbow ke saare colours se milkar banti hai. Red light lambi wavelength ki hoti hai, jabki blue aur violet light chhoti wavelength ki hoti hain.\n\n" +
                    "2. Atmosphere mein Scattering: Hawa mein Nitrogen aur Oxygen ke tiny molecules chhoti wavelength wali blue light ko har taraf scatter kar dete hain (Rayleigh formula 1/λ⁴ ke mutabiq blue light red ke mukable lagbhag 10 guna zyada scatter hoti hai).\n\n" +
                    "3. Human Eye Sensitivity: Hamari aankhon ke receptors blue light ke liye zyada sensitive hote hain, isliye sky vibrant blue dikhta hai.\n\n" +
                    "Interesting Fact: Sunset ke waqt suraj horizon par hota hai aur sunlight ko 10 guna zyada hawa cross karni padti hai. Is lambe raaste mein saari blue light scatter ho jati hai aur sirf red aur orange roshni hi hamari aankhon tak pahunch pati hai.",
            hindi = "आकाश का नीला दिखाई देना प्रकाशिकी के मूलभूत सिद्धांत 'रेले प्रकीर्णन' (Rayleigh Scattering) के कारण होता है:\n\n" +
                    "१. सूर्य के प्रकाश का वर्णक्रम: सूर्य का श्वेत प्रकाश दृश्य स्पेक्ट्रम के सभी रंगों से मिलकर बना है, जिसमें लाल प्रकाश की तरंगदैर्घ्य सबसे लंबी और नीले-बैंगनी प्रकाश की तरंगदैर्घ्य अत्यंत छोटी होती है।\n\n" +
                    "२. वायुमंडलीय प्रकीर्णन: पृथ्वी के वायुमंडल में नाइट्रोजन (७८%) और ऑक्सीजन (२१%) के सूक्ष्म अणु उपस्थित हैं। रेले के नियमानुसार प्रकीर्णन तीव्रता १/λ⁴ के अनुपात में होती है, जिससे सूक्ष्म अणु नीले प्रकाश को लाल की तुलना में लगभग १० गुना अधिक सभी दिशाओं में बिखेर देते हैं।\n\n" +
                    "३. मानवीय संवेदनशीलता: मानव नेत्र नीले रंग के प्रति अत्यधिक संवेदनशील होते हैं, इसलिए हमें संपूर्ण आकाश नीला दिखाई देता है।\n\n" +
                    "रोचक तथ्य: सूर्यास्त के समय सूर्य क्षितिज पर होता है, अतः प्रकाश को वायुमंडल में अत्यधिक लंबी दूरी तय करनी पड़ती है। इस यात्रा में संपूर्ण नीला प्रकाश बिखर जाता है और केवल लंबी तरंगदैर्घ्य वाला लाल-नारंगी प्रकाश ही हमारी आंखों तक पहुंचता है।"
        ),

        KnowledgeEntry(
            id = "sunset_mechanics",
            field = KnowledgeField.SCIENCE_AND_NATURE,
            keywords = listOf("sunsets look red", "why do sunsets look red", "sunsets appear red", "sunset red", "why are sunsets red", "sunset orange", "सूर्यास्त लाल"),
            english = "Sunsets appear red, orange, and golden due to Rayleigh scattering over an extended atmospheric path length:\n\n" +
                    "1. Atmospheric Path Length: At noon, sunlight passes through a relatively thin vertical slice of atmosphere. At sunset, the Sun is near the horizon, forcing light to traverse up to 10 to 12 times greater atmospheric air mass.\n\n" +
                    "2. Preferential Blue Scattering: Because scattering intensity is proportional to 1/λ⁴, shorter wavelengths (violet and blue) are scattered repeatedly in all directions and extinguished from the direct line of sight.\n\n" +
                    "3. Direct Transmission of Red Light: Longer wavelengths (red and orange) undergo the least scattering and pass directly through the thick atmosphere to the observer's eyes, creating magnificent crimson and golden skies.",
            hinglish = "Sunset aur Sunrise ke waqt aasmaan ka laal aur orange dikhna Rayleigh scattering aur lambi atmospheric distance ki wajah se hota hai:\n\n" +
                    "1. Distance: Shaam ko suraj horizon par hone ki wajah se roshni ko 10 guna zyada atmospheric distance travel karni padti hai.\n\n" +
                    "2. Blue Light Scattering: Chhoti wavelength wali blue aur violet light is lambe raaste mein scatter hokar line of sight se gayab ho jati hai.\n\n" +
                    "3. Red Light Transmission: Red aur orange waves lambi hone ke karan bina scatter hue seedhe hamari aankhon tak aati hain, isliye sunset pyara surkh laal dikhta hai.",
            hindi = "सूर्यास्त के समय सूर्य और आकाश का लाल-नारंगी दिखना रेले प्रकीर्णन और वायुमंडलीय दूरी का परिणाम है:\n\n" +
                    "१. वायुमंडलीय दूरी: सूर्यास्त के समय प्रकाश को वायुमंडल की लगभग १० गुना अधिक दूरी तय करनी पड़ती है।\n\n" +
                    "२. नीले प्रकाश का विलोपन: छोटी तरंगदैर्घ्य वाला नीला और बैंगनी प्रकाश इस लंबी यात्रा में बिखरकर समाप्त हो जाता है।\n\n" +
                    "३. लाल प्रकाश का सीधा संचरण: लंबी तरंगदैर्घ्य वाला लाल प्रकाश न्यूनतम प्रकीर्णित होकर सीधे आंखों तक पहुंचता है, जिससे क्षितिज सिंदूरी और लाल दिखाई देता है।"
        ),

        // =========================================================================
        // FIELD 4: TECHNOLOGY AND ENGINEERING
        // =========================================================================
        KnowledgeEntry(
            id = "semiconductors_computing",
            field = KnowledgeField.TECHNOLOGY_AND_ENGINEERING,
            keywords = listOf("semiconductor", "transistor", "silicon", "microprocessor", "chips", "chip", "computer chips", "moore's law", "photolithography", "semiconductors", "सेमीकंडक्टर"),
            english = "Semiconductors are solid-state materials (predominantly Silicon and Gallium Nitride) with electrical conductivity intermediate between conductors and insulators, engineered through doping with impurities (such as Boron or Phosphorus) to create p-n junctions.\n\n" +
                    "1. The Transistor: The MOSFET (Metal-Oxide-Semiconductor Field-Effect Transistor) acts as a high-speed voltage-controlled switch representing binary bits 0 and 1, forming the atomic logical building block of modern digital circuits.\n" +
                    "2. Manufacturing & Photolithography: Billions of nanometer-scale transistors are etched onto ultra-pure monocrystalline silicon wafers using Extreme Ultraviolet (EUV) photolithography at 13.5 nm wavelengths.\n" +
                    "3. Moore's Law & Limits: Gordon Moore's 1965 observation that transistor density doubles approximately every two years has driven computing for six decades; contemporary chips face quantum tunneling limits, necessitating advanced 3D packaging (GAAFETs) and specialized accelerators (TPUs/GPUs).",
            hinglish = "Semiconductors modern electronic world ki foundation hain (jaise Silicon):\n\n" +
                    "1. Transistors: Transistor ek tiny electronic switch ki tarah kaam karta hai jo current ke flow ko control karke binary code (0 aur 1) process karta hai.\n" +
                    "2. Fabrication: ASML ki EUV (Extreme Ultraviolet) photolithography machines se 2-3 nanometer scale par billions of transistors ek single silicon microchip par print kiye jaate hain.\n" +
                    "3. Geopolitics & Future: Taiwan (TSMC), US, aur South Korea is supply chain ke major hubs hain. Atomic scale par quantum tunneling ki problem aane par ab 3D GAAFET chip architecture use ho raha hai.",
            hindi = "अर्धचालक (Semiconductors) आधुनिक कंप्यूटर क्रांति की रीढ़ हैं (विशेष रूप से सिलिकॉन और गैलियम नाइट्राइड):\n\n" +
                    "१. ट्रांजिस्टर (Transistor): यह एक इलेक्ट्रॉनिक स्विच है जो वोल्टेज द्वारा नियंत्रित होकर बाइनरी बिट्स (० और १) को संसाधित करता है। आधुनिक चिप्स में अरबों ट्रांजिस्टर समाहित होते हैं।\n" +
                    "२. निर्माण तकनीक: शुद्ध सिलिकॉन वेफर पर अत्यधिक पराबैंगनी (EUV) फोटोलिथोग्राफी द्वारा नैनोमीटर स्तर पर परिपथ उकेरे जाते हैं।\n" +
                    "३. मूर का नियम और सीमाएं: प्रति दो वर्ष में ट्रांजिस्टर घनत्व दोगुना होने का नियम अब क्वांटम टनलिंग की भौतिक सीमाओं के निकट है, जिसके समाधान के लिए 3D पैकेजिंग और क्वांटम कंप्यूटिंग पर शोध जारी है।"
        ),

        KnowledgeEntry(
            id = "ram_vs_storage",
            field = KnowledgeField.TECHNOLOGY_AND_ENGINEERING,
            keywords = listOf("ram vs storage", "difference between ram and storage", "ram and storage", "difference between memory and storage", "ram kya hai", "storage kya hai", "रैम और स्टोरेज में अंतर"),
            english = "The distinction between RAM (Random Access Memory) and Storage (SSD / Flash / Hard Drive) is fundamental to computer architecture:\n\n" +
                    "1. Volatility & Data Persistence:\n" +
                    "   • RAM is Volatile Memory: Requires continuous power to sustain state. Rebooting or powering down the system completely erases data in RAM.\n" +
                    "   • Storage is Non-Volatile Memory: Retains operating system files, apps, photos, and databases permanently without electrical power.\n\n" +
                    "2. Throughput & Latency:\n" +
                    "   • RAM: Extremely fast (25,000 to 80,000+ MB/s) with nanosecond latency (~10–20 ns), communicating directly with the CPU over high-speed buses.\n" +
                    "   • Storage: Fast NVMe SSDs or UFS mobile storage operate at 2,000 to 7,500 MB/s with microsecond latency (~10–50 µs)—hundreds of times slower than RAM.\n\n" +
                    "3. Analogy (Desk vs Filing Cabinet):\n" +
                    "   • RAM is your working desk holding the active app and OS processes for immediate CPU execution (8 GB–32 GB).\n" +
                    "   • Storage is the filing cabinet housing your complete software and file library (256 GB–2 TB+).",
            hinglish = "RAM (Random Access Memory) aur Storage (SSD / ROM / Hard Drive) ke beech ka farq computing ka core concept hai:\n\n" +
                    "1. Volatile vs Non-Volatile:\n" +
                    "   • RAM Volatile hai: Power off hone par iska data erase ho jata hai. Ye sirf running apps aur active OS processes ko hold karta hai.\n" +
                    "   • Storage Non-Volatile hai: Phone band hone par bhi aapke photos, videos, apps aur games hamesha safe rehte hain.\n\n" +
                    "2. Speed & Latency:\n" +
                    "   • RAM ultra-fast hoti hai (30,000 se 70,000+ MB/s) taaki processor bina kisi lag ke instant calculations execute kar sake.\n" +
                    "   • Storage slow hoti hai (2,000 se 5,000 MB/s).\n\n" +
                    "3. Working Desk Analogy:\n" +
                    "   • RAM aapki Desk hai: Jis book par aap abhi kaam kar rahe hain, wo desk par khuli rehti hai (8 GB–16 GB).\n" +
                    "   • Storage aapki Almirah hai: Jahan saari kitabein saalon tak surakshit band rehti hain (128 GB–1 TB+).",
            hindi = "रैम (RAM) और स्टोरेज (SSD/हार्ड डिस्क) में मुख्य अंतर:\n\n" +
                    "१. अस्थायी बनाम स्थायी प्रकृति:\n" +
                    "   • रैम (Volatile Memory): विद्युत आपूर्ति बंद होते ही रैम का संपूर्ण डेटा स्वतः समाप्त हो जाता है। यह केवल सक्रिय रूप से चल रहे ऐप्स को संभालती है।\n" +
                    "   • स्टोरेज (Non-Volatile Memory): यह उपकरण बंद होने पर भी आपके ऑपरेटिंग सिस्टम, फोटो, वीडियो और ऐप्स को स्थायी रूप से सुरक्षित रखती है।\n\n" +
                    "२. गति एवं लेटेंसी:\n" +
                    "   • रैम अत्यंत तीव्र गति (२५,००० से ७०,०००+ MB/s, नैनोसेकंड लेटेंसी) से सीधे प्रोसेसर से संवाद करती है।\n" +
                    "   • स्टोरेज अपेक्षाकृत धीमी (२,००० से ५,००० MB/s, माइक्रोसेकंड लेटेंसी) होती है।\n\n" +
                    "३. कार्यप्रणाली (कार्य-मेज बनाम अलमारी):\n" +
                    "   • रैम आपकी कार्य-मेज के समान है जहाँ वर्तमान में उपयोग की जाने वाली फाइलें खुली होती हैं (८ GB - ३२ GB)।\n" +
                    "   • स्टोरेज अलमारी के समान है जहाँ सभी सामग्री स्थायी रूप से रखी जाती है (१२८ GB - १ TB)।"
        ),

        // =========================================================================
        // FIELD 5: POLITICS, ECONOMICS AND SOCIETY
        // =========================================================================
        KnowledgeEntry(
            id = "indian_constitution_governance",
            field = KnowledgeField.POLITICS_ECONOMICS_SOCIETY,
            keywords = listOf("indian constitution", "constitution of india", "dr ambedkar", "fundamental rights", "preamble", "parliament", "भारतीय संविधान", "अंबेडकर"),
            english = "The Constitution of India, drafted under the chairmanship of Dr. B.R. Ambedkar and adopted on November 26, 1949 (effective January 26, 1950), is the longest written supreme legal document of any sovereign nation.\n\n" +
                    "1. Constitutional Architecture: Combines parliamentary democracy (Westminster model) with federalism containing a unitary bias, judicial independence, and judicial review (Basic Structure Doctrine established in Kesavananda Bharati, 1973).\n" +
                    "2. The Preamble: Declares India a 'Sovereign Socialist Secular Democratic Republic', securing Justice, Liberty, Equality, and Fraternity for all citizens.\n" +
                    "3. Fundamental Rights (Part III) & Directive Principles (Part IV): Guarantees non-negotiable enforceable rights (Articles 12–35, including Equality, Freedom of Speech, Life & Personal Liberty under Art 21, and Constitutional Remedies under Art 32), balanced against state social welfare goals.",
            hinglish = "Bharat ka Samvidhan duniya ka sabse lamba written supreme constitution hai, jise Drafting Committee Chairman Dr. B.R. Ambedkar ne lead kiya tha:\n\n" +
                    "1. Supreme Framework: 26 November 1949 ko adopt hua aur 26 January 1950 (Republic Day) se lagu hua. Ye parliamentary democracy aur independent judiciary (Supreme Court) establish karta hai.\n" +
                    "2. Preamble: Bharat ko Sovereign, Socialist, Secular, Democratic Republic declare karta hai aur sabhi citizens ko Justice, Liberty, Equality aur Fraternity ensure karta hai.\n" +
                    "3. Fundamental Rights & Basic Structure: Article 14 (Equality), 19 (Freedom of Speech), 21 (Right to Life) aur 32 (Constitutional Remedies) citizens ke rights protect karte hain. Kesavananda Bharati case ne tay kiya ki samvidhan ka Basic Structure koi sansad destroy nahi kar sakti.",
            hindi = "भारत का संविधान (प्रभावी २६ जनवरी १९५०) विश्व का सबसे विस्तृत लिखित सर्वोच्च विधान है, जिसका निर्माण डॉ. भीमराव अंबेडकर की अध्यक्षता वाली प्रारूप समिति ने किया था:\n\n" +
                    "१. शासन प्रणाली: संसदीय लोकतंत्र, स्वतंत्र न्यायपालिका, और एकात्मक झुकाव वाला संघीय ढांचा। 'केशवानंद भारती वाद' (१९७३) ने संविधान के 'मूल ढांचे' (Basic Structure) की रक्षा सुनिश्चित की।\n" +
                    "२. प्रस्तावना: भारत को एक संपूर्ण प्रभुत्व-संपन्न, समाजवादी, पंथनिरपेक्ष, लोकतंत्रात्मक गणराज्य घोषित करती है तथा न्याय, स्वतंत्रता, समता और बंधुता का संकल्प लेती है।\n" +
                    "३. मौलिक अधिकार (भाग ३): अनुच्छेद १२ से ३५ तक नागरिकों को समानता, विचार व अभिव्यक्ति की स्वतंत्रता, जीवन का अधिकार (अनुच्छेद २१) और संवैधानिक उपचारों का अधिकार (अनुच्छेद ३२) प्रदान करते हैं।"
        ),

        KnowledgeEntry(
            id = "macroeconomics_inflation_monetary",
            field = KnowledgeField.POLITICS_ECONOMICS_SOCIETY,
            keywords = listOf("inflation", "macroeconomics", "monetary policy", "interest rate", "gdp", "central bank", "rbi", "federal reserve", "मुद्रास्फीति", "जीडीपी"),
            english = "Macroeconomics analyzes economy-wide aggregates, principally Gross Domestic Product (GDP), employment rates, price inflation, and balance of payments.\n\n" +
                    "1. Inflation Mechanics: Inflation denotes a sustained, general increase in the price level of goods and services, eroding purchasing power. Caused by Demand-Pull (aggregate demand outstripping productive capacity), Cost-Push (supply-side supply chain or raw material shocks), or excessive monetary expansion.\n" +
                    "2. Monetary vs Fiscal Policy: Central banks (like the Reserve Bank of India or US Federal Reserve) conduct monetary policy by manipulating policy interest rates (Repo Rate / Fed Funds Rate) and reserve ratios to contract or expand credit. Governments conduct fiscal policy through taxation and budgetary public expenditure.\n" +
                    "3. The Phillips Curve & Trade-offs: Illustrates the short-run inverse relationship between inflation and unemployment, balanced against the risk of stagflation (stagnant growth combined with high inflation).",
            hinglish = "Macroeconomics pure desh ki economy aur financial systems ko study karti hai:\n\n" +
                    "1. Inflation (Mehangai): Jab market mein paison ki supply zyada ho ya supply chain disruption se cheezon ke daam lagatar badhein, toh currency ki purchasing power ghat jaati hai.\n" +
                    "2. Central Banking (RBI / Fed): Jab mehangai badhti hai, toh central bank Repo Rate (interest rates) badha deta hai taaki loan lena mehenga ho jaye aur market se excess liquidity kam ho.\n" +
                    "3. GDP: Gross Domestic Product ek saal mein desh ke andar produce huye sabhi goods aur services ki total monetary value hoti hai.",
            hindi = "समष्टि अर्थशास्त्र (Macroeconomics) संपूर्ण अर्थव्यवस्था के समग्र घटकों जैसे सकल घरेलू उत्पाद (GDP), मुद्रास्फीति और रोजगार का अध्ययन करता है:\n\n" +
                    "१. मुद्रास्फीति (Inflation): जब वस्तुओं और सेवाओं की सामान्य कीमत स्तर में निरंतर वृद्धि होती है, जिससे मुद्रा की क्रय शक्ति घटती है। यह मांग-प्रेरित (Demand-pull) या लागत-जनित (Cost-push) हो सकती है।\n" +
                    "२. मौद्रिक व राजकोषीय नीति: केंद्रीय बैंक (जैसे RBI) रेपो रेट बढ़ाकर बाज़ार में तरलता को नियंत्रित करते हैं, जबकि सरकारें कराधान और सार्वजनिक व्यय द्वारा राजकोषीय नीति का संचालन करती हैं।\n" +
                    "३. सकल घरेलू उत्पाद (GDP): एक वित्तीय वर्ष में देश की भौगोलिक सीमा के भीतर उत्पादित अंतिम वस्तुओं और सेवाओं का कुल मौद्रिक मूल्य।"
        ),

        // =========================================================================
        // FIELD 6: CULTURE, RELIGION AND HUMANITY
        // =========================================================================
        KnowledgeEntry(
            id = "world_religions_comparative",
            field = KnowledgeField.CULTURE_RELIGION_HUMANITY,
            keywords = listOf("comparative religion", "philosophical synthesis", "world religions", "hinduism", "buddhism", "jainism", "sikhism", "islam", "christianity", "judaism", "vedanta", "upanishads", "gita", "धर्म", "दर्शन"),
            english = "Comparative religious studies examine the philosophical doctrines, moral codes, and ritual frameworks across the major theological traditions of humanity:\n\n" +
                    "1. Dharmic / Indic Traditions: Hinduism (Sanatana Dharma—premised on Brahman, Atman, Karma, Samsara, and Moksha through Jnana, Bhakti, and Karma yoga; foundational texts: Vedas and Upanishads); Buddhism (founded by Siddhartha Gautama—the Four Noble Truths and Eightfold Path toward Nirvana); Jainism (founded in antiquity and organized by Mahavira—absolute non-violence / Ahimsa, Anekantavada, and Aparigraha); Sikhism (founded by Guru Nanak Dev Ji—strict monotheism, devotion to Ik Onkar, equality, seva, and guidance of the Guru Granth Sahib).\n" +
                    "2. Abrahamic Traditions: Judaism (monotheistic covenant with God / Yahweh through Torah and Halakha); Christianity (salvation through Jesus Christ, the New Testament, love and grace); Islam (revealed monotheism to Prophet Muhammad, Tawhid, submission to Allah, the Quran, and the Five Pillars of Islam).\n" +
                    "3. Common Ethical Threads: Across theological distinctions, major world traditions universally converge on the ethical imperative of compassion, moral accountability, charity toward the vulnerable, and inner spiritual discipline.",
            hinglish = "Comparative Religion humanity ke spiritual aur ethical traditions ka neutral adhyayan hai:\n\n" +
                    "1. Dharmic Traditions (Bharat): Hinduism (Atman, Karma aur Moksha ka darshan, Upanishads aur Gita); Buddhism (Four Noble Truths aur Madhyama Marg/Middle Path); Jainism (Ahimsa aur Anekantavada ki parakashtha); Sikhism (Ik Onkar, Guru Nanak Dev Ji ki sikhayein aur Guru Granth Sahib ka shabad).\n" +
                    "2. Abrahamic Traditions: Judaism (Torah aur covenant); Christianity (Jesus Christ ka compassion aur prem); Islam (Tawhid, Quran aur Five Pillars).\n" +
                    "3. Core Harmony: Sabhi traditions insaniyat, compassion, honesty aur spirituality par zordar consensus rakhte hain.",
            hindi = "तुलनात्मक धर्म एवं दर्शन मानव चेतना के आध्यात्मिक व नैतिक विकास का अध्ययन प्रस्तुत करता है:\n\n" +
                    "१. भारतीय (धार्मिक) परंपराएं: सनातन हिंदू धर्म (उपनिषद, ब्रह्म, कर्म और मोक्ष का दर्शन); बौद्ध धर्म (चार आर्य सत्य और अष्टांगिक मार्ग); जैन धर्म (अहिंसा परमो धर्मः और अनेकांतवाद); सिख धर्म (एक ओंकार, गुरु नानक देव जी की शिक्षाएं और गुरु ग्रंथ साहिब का मार्गदर्शन)।\n" +
                    "२. अब्राहमिक परंपराएं: यहूदी धर्म (तौरात और ईश्वर से अनुबंध); ईसाई धर्म (ईसा मसीह, करुणा, प्रेम और उद्धार); इस्लाम (तौहीद - एकेश्वरवाद, कुरान और पांच स्तंभ)।\n" +
                    "३. साझा नैतिक मूल्य: सभी प्रमुख परंपराएं जीवदया, सत्य, परोपकार और नैतिक आत्म-संयम को जीवन का सर्वोच्च उद्देश्य मानती हैं।"
        ),

        // =========================================================================
        // FIELD 9: MEDICINE AND HEALTH INFORMATION
        // =========================================================================
        KnowledgeEntry(
            id = "human_circulatory_immune_system",
            field = KnowledgeField.MEDICINE_AND_HEALTH,
            keywords = listOf("circulatory anatomy", "cardiac cycle", "circulatory", "cardiac", "physiology", "heart", "circulatory system", "immune system", "blood pressure", "antibodies", "human anatomy", "मानव शरीर", "हृदय"),
            english = "The human circulatory and immune systems represent integrated biological networks essential for oxygenation, cellular metabolism, and systemic host defense:\n\n" +
                    "1. Cardiovascular Architecture: The four-chambered heart (left/right atria and ventricles) drives double circulation. The systemic circuit pumps oxygenated blood from the left ventricle through the aorta into systemic capillaries; deoxygenated blood returns via the vena cava into the pulmonary circuit for alveolar gas exchange in the lungs.\n" +
                    "2. Immune Defense Layers: Innate immunity provides non-specific rapid response (skin epithelial barrier, phagocytes, natural killer cells, complement cascade); Adaptive immunity provides antigen-specific memory (B-cells producing targeted antibodies, helper CD4+ T-cells, and cytotoxic CD8+ T-cells).\n" +
                    "3. Educational Health Boundary: Clinical cardiovascular health depends on blood pressure regulation, aerobic conditioning, and endothelial integrity. Note: This explanation is educational. For actual clinical symptoms or medical guidance, always consult qualified medical practitioners.",
            hinglish = "Human anatomy mein Circulatory aur Immune systems life sustain karne ke main pillars hain:\n\n" +
                    "1. Heart & Circulation: 4 chambers (atria aur ventricles) blood ko pure body mein pump karte hain. Left ventricle oxygenated blood aorta ke through organs tak bhejta hai, aur deoxygenated blood lungs mein jakar fresh oxygen leta hai.\n" +
                    "2. Immune System: Innate immunity pehli line of defense hoti hai (skin, white blood cells). Adaptive immunity antigens ko identify karke targeted antibodies aur memory T-cells banati hai jo infections se ladte hain.\n" +
                    "3. Medical Notice: Ye jankari educational purpose ke liye hai. Kisi bhi personal health issue ke liye qualified doctor se consult karein.",
            hindi = "मानव परिसंचरण और प्रतिरक्षा तंत्र जीवन और स्वास्थ्य के आधारभूत जैविक तंत्र हैं:\n\n" +
                    "१. हृदय व रक्त परिसंचरण: चार कक्षों वाला हृदय दोहरा परिसंचरण (Double Circulation) करता है। बायां निलय महाधमनी (Aorta) के माध्यम से ऑक्सीजन युक्त रक्त संपूर्ण शरीर में पंप करता है, जबकि फेफड़ों में रक्त का शुद्धिकरण होता है।\n" +
                    "२. प्रतिरक्षा प्रणाली: सहज प्रतिरक्षा (Innate immunity - त्वचा, श्वेत रक्त कोशिकाएं) तुरंत कार्य करती है, जबकि अनुकूली प्रतिरक्षा (Adaptive immunity - B-कोशिकाएं और T-कोशिकाएं) विशिष्ट एंटीबॉडीज बनाकर संक्रमण से दीर्घकालिक सुरक्षा देती हैं।\n" +
                    "३. स्वास्थ्य परामर्श: यह जानकारी विशुद्ध रूप से शैक्षणिक है। किसी भी स्वास्थ्य समस्या के लिए योग्य चिकित्सक से परामर्श लें।"
        ),

        // =========================================================================
        // FIELD 10: SPACE, FUTURE AND UNSOLVED QUESTIONS
        // =========================================================================
        KnowledgeEntry(
            id = "cosmology_fermi_paradox",
            field = KnowledgeField.SPACE_FUTURE_UNSOLVED,
            keywords = listOf("fermi", "fermi paradox", "alien life", "aliens", "why haven't we met aliens", "drake equation", "great filter", "cosmology", "kardashev scale", "ब्रह्मांड", "फर्मी विरोधाभास"),
            english = "The Fermi Paradox, posed by physicist Enrico Fermi in 1950, highlights the profound contradiction between the high statistical probability of extraterrestrial civilisations and the total absence of empirical evidence for them:\n\n" +
                    "1. The Scale of the Universe: With over 100 billion stars in the Milky Way and trillions of galaxies in the observable universe, the Drake Equation suggests intelligent life should be statistically widespread.\n" +
                    "2. Leading Hypotheses:\n" +
                    "   • The Great Filter: An evolutionary or technological barrier (e.g. abiogenesis, multicellularity, nuclear/AI self-destruction) that is virtually impossible for civilisations to cross.\n" +
                    "   • Zoo Hypothesis / Non-interference: Advanced civilisations deliberately avoid contacting developing worlds.\n" +
                    "   • Spatial & Temporal Disconnect: Civilisations may rise and fall over millions of years without overlapping in close spatial proximity.\n" +
                    "3. Kardashev Scale: Russian astrophysicist Nikolai Kardashev categorized technological civilisations by energy consumption: Type I (planetary energy harness), Type II (stellar energy via Dyson Spheres), and Type III (galactic scale energy harness). Humanity is currently estimated at approximately Type 0.73.",
            hinglish = "Fermi Paradox antariksh vigyan ka sabse interesting question hai: 'Agar universe itna vishal hai, toh sabhi aliens kahan hain?'\n\n" +
                    "1. Contradiction: Milky Way mein 100 billion se zyada stars hain aur billions of habitable planets hain. Statistical probability ke hisab se alien civilisations honi chahiye, par hume abhi tak koi signal nahi mila.\n" +
                    "2. Major Theories:\n" +
                    "   • The Great Filter: Ho sakta hai life banna itna rare ho, ya civilisations technology aane ke baad khud ko destroy kar leti hon.\n" +
                    "   • Spatial Distance: Space itna vishal hai aur light ki speed limit ki wajah se signals travel hone mein hazaron saal lagte hain.\n" +
                    "3. Kardashev Scale: Type 1 (pure planet ki energy), Type 2 (poore star ki energy jaise Dyson Sphere), aur Type 3 (puri galaxy ki energy). Humanity abhi Type 0.7 par hai.",
            hindi = "फर्मी विरोधाभास (Fermi Paradox) भौतिकविद् एनरिको फर्मी द्वारा प्रस्तुत एक गहन खगोलीय प्रश्न है: 'यदि ब्रह्मांड इतना विशाल है, तो परग्रही जीवन के कोई संकेत क्यों नहीं मिलते?'\n\n" +
                    "१. विरोधाभास: हमारी आकाशगंगा (मिल्की वे) में १०० अरब से अधिक तारे और अरबों रहने योग्य ग्रह हैं। ड्रेक समीकरण के अनुसार उन्नत सभ्यताओं का अस्तित्व सांख्यिकीय रूप से संभावित होना चाहिए, फिर भी कोई प्रमाण नहीं मिला है।\n" +
                    "२. प्रमुख वैज्ञानिक परिकल्पनाएं:\n" +
                    "   • द ग्रेट फ़िल्टर (Great Filter): विकास का कोई अत्यंत कठिन चरण (जैसे जीवन की उत्पत्ति या परमाणु/कृत्रिम बुद्धिमत्ता का संकट) जो सभ्यताओं के विस्तार को रोक देता है।\n" +
                    "   • समयावधि का अंतर: सभ्यताएं लाखों वर्षों के अंतराल में जन्म लेती और समाप्त होती हैं, जिससे संपर्क संभव नहीं हो पाता।\n" +
                    "३. कार्दाशेव पैमाना: ऊर्जा उपयोग के आधार पर सभ्यताओं का वर्गीकरण—प्रकार १ (ग्रहीय ऊर्जा), प्रकार २ (तारे की ऊर्जा/डायसन क्षेत्र), और प्रकार ३ (संपूर्ण आकाशगंगा की ऊर्जा)। मानव सभ्यता वर्तमान में लगभग ०.७३ स्तर पर है।"
        ),

        KnowledgeEntry(
            id = "internet_dns_tcp_ip",
            field = KnowledgeField.TECHNOLOGY_AND_ENGINEERING,
            keywords = listOf("how does the internet work", "how internet works", "dns", "tcp/ip", "http", "https", "ip address", "wi-fi", "wifi", "इंटरनेट कैसे काम करता है"),
            english = "The Internet is a global federated network of networks transmitting data in discrete packets across standardized protocols:\n\n" +
                    "1. DNS (Domain Name System): Acts like the Internet's directory, translating human-readable domains (e.g., example.com) into numeric IP addresses (IPv4/IPv6).\n" +
                    "2. TCP/IP & Packet Switching: Messages are broken into small packets, routed independently across fiber-optic cables and submarine links, and reassembled reliably in exact order using TCP sequence checks.\n" +
                    "3. HTTPS & TLS Encryption: Encrypts traffic end-to-end between client and server via public-key handshakes and session keys so intermediaries cannot tamper with or read the payload.",
            hinglish = "Internet basically ek global packet-switched network hai jo data ko chhote packets mein tod kar across the world transfer karta hai:\n\n" +
                    "1. DNS: Jab aap website type karte ho, DNS us naam ko computer ke IP address mein translate karta hai.\n" +
                    "2. TCP/IP: Data packets alag-alag fiber optic routes se travel karte hain aur destination par wapas exact order mein assemble hote hain.\n" +
                    "3. HTTPS: TLS encryption ensure karta hai ki aapka password aur data beech mein koi read na kar sake.",
            hindi = "इंटरनेट छोटे डेटा पैकेट्स के माध्यम से संवाद करने वाले नेटवर्क का वैश्विक जाल है:\n\n" +
                    "१. डीएनएस (DNS): वेबसाइट के नाम को आईपी एड्रेस में बदलता है।\n" +
                    "२. टीसीपी/आईपी (TCP/IP): डेटा को पैकेट्स में विभाजित कर फाइबर ऑप्टिक केबल के माध्यम से सही क्रम में गंतव्य तक पहुँचाता है।\n" +
                    "३. एचटीटीपीएस (HTTPS): क्लाइंट और सर्वर के बीच डेटा को एन्क्रिप्ट कर सुरक्षित रखता है।"
        ),

        KnowledgeEntry(
            id = "dna_genetics_biology",
            field = KnowledgeField.SCIENCE_AND_NATURE,
            keywords = listOf("what is dna", "dna", "genetics", "genes", "chromosome", "double helix", "rna", "डीएनए", "आनुवंशिकी"),
            english = "DNA (Deoxyribonucleic Acid) is the hereditary molecule storing the biological blueprint of almost all living organisms:\n\n" +
                    "1. Double Helix Structure: Two complementary sugar-phosphate strands wound in a spiral, paired by four nitrogenous bases—Adenine (A) with Thymine (T) (A–T), and Cytosine (C) with Guanine (G) (C–G).\n" +
                    "2. Central Dogma: Cells transcribe DNA segments (genes) into messenger RNA (mRNA), which ribosomes translate into amino acid chains forming functional proteins.\n" +
                    "3. Variation & Heredity: Subtle copying mutations and sexual recombination create biological diversity across generations.",
            hinglish = "DNA (Deoxyribonucleic Acid) har living organism ka biological instruction manual hai:\n\n" +
                    "1. Double Helix: Ismein 4 chemical bases hote hain—A hamesha T se aur C hamesha G se pair karta hai.\n" +
                    "2. Protein Synthesis: DNA ke codes mRNA mein copy hote hain aur phir body ke liye zaroori proteins banate hain.\n" +
                    "3. Heredity: Parents se traits agli generation mein isi genetic code ke through pass hote hain.",
            hindi = "डीएनए (DNA) जीवित प्राणियों की आनुवंशिक जानकारी का मुख्य वाहक है:\n\n" +
                    "१. दोहरी कुंडली संरचना: इसमें एडेनिन (A) थाइमिन (T) से और साइटोसिन (C) ग्वानिन (G) से जुड़ता है।\n" +
                    "२. प्रोटीन निर्माण: डीएनए की सूचना mRNA के माध्यम से प्रोटीन संश्लेषण को निर्देशित करती है।\n" +
                    "३. आनुवंशिकता: माता-पिता के गुण इसी अनुक्रम के द्वारा संतानों में स्थानांतरित होते हैं।"
        ),

        KnowledgeEntry(
            id = "solar_system_planets",
            field = KnowledgeField.SPACE_FUTURE_UNSOLVED,
            keywords = listOf("solar system", "planets", "mercury", "venus", "jupiter", "saturn", "milky way", "सौर मंडल", "ग्रह"),
            english = "Our Solar System formed ~4.6 billion years ago from a collapsing molecular nebula centered on the Sun:\n\n" +
                    "1. Inner Rocky Planets: Mercury, Venus, Earth, and Mars have silicate crusts and metallic cores.\n" +
                    "2. Outer Giants: Beyond the asteroid belt lie gas giants Jupiter and Saturn (predominantly hydrogen/helium) and ice giants Uranus and Neptune (water, ammonia, methane ices).\n" +
                    "3. Orbital Dynamics: Gravity balances tangential orbital velocity, while regions like the Kuiper Belt hold dwarf planets such as Pluto and icy comets.",
            hinglish = "Hamara Solar System lagbhag 4.6 billion saal pehle bana tha:\n\n" +
                    "1. Rocky Planets (Inner): Mercury, Venus, Earth aur Mars solid patthar aur metal core wale planets hain.\n" +
                    "2. Gas & Ice Giants (Outer): Asteroid belt ke baad Jupiter aur Saturn (hydrogen/helium giants) aur Uranus-Neptune (ice giants) aate hain.\n" +
                    "3. Gravity Balance: Suraj ki gravity aur planets ki orbital speed inhein stable orbits mein rakhti hai.",
            hindi = "हमारा सौर मंडल लगभग ४.६ अरब वर्ष पूर्व सूर्य के चारों ओर निर्मित हुआ:\n\n" +
                    "१. आंतरिक चट्टानी ग्रह: बुध, शुक्र, पृथ्वी और मंगल।\n" +
                    "२. बाह्य विशाल ग्रह: बृहस्पति और शनि (गैस दानव) तथा अरुण और वरुण (बर्फ के विशाल ग्रह)।\n" +
                    "३. कक्षीय संतुलन: सूर्य का गुरुत्वाकर्षण सभी ग्रहों, क्षुद्रग्रह पट्टी और काइपर बेल्ट को स्थिर कक्षा में रखता है।"
        ),

        KnowledgeEntry(
            id = "newtons_laws_motion",
            field = KnowledgeField.SCIENCE_AND_NATURE,
            keywords = listOf("newton's laws", "newton laws", "inertia", "f=ma", "action reaction", "न्यूटन के नियम"),
            english = "Sir Isaac Newton's Three Laws of Motion form the bedrock of classical mechanics:\n\n" +
                    "1. First Law (Inertia): An object remains at rest or in uniform straight-line motion unless acted upon by an unbalanced external force.\n" +
                    "2. Second Law (F = ma): Net force equals mass times acceleration—heavier objects require proportionally greater force for the same acceleration.\n" +
                    "3. Third Law (Action–Reaction): Every force exerted by body A on body B produces an equal and opposite force from body B on body A (the principle behind rocket propulsion).",
            hinglish = "Newton ke Three Laws classical physics ka base hain:\n\n" +
                    "1. Inertia: Koi bhi object apni state tab tak nahi badalta jab tak bahar se net force na lage.\n" +
                    "2. F = ma: Force jitna zyada hoga utna acceleration milega, aur jitna zyada mass hoga utna zyada force chahiye.\n" +
                    "3. Action-Reaction: Har action ke barabar aur opposite reaction hota hai—isi se rockets space mein udte hain.",
            hindi = "न्यूटन के गति के तीन नियम शास्त्रीय भौतिकी के आधार हैं:\n\n" +
                    "१. जड़त्व का नियम: बिना बाहरी बल के वस्तु अपनी विराम या समान गति की अवस्था बनाए रखती है।\n" +
                    "२. बल का नियम (F = ma): किसी वस्तु का त्वरण लगाए गए बल के समानुपाती और द्रव्यमान के व्युत्क्रमानुपाती होता है।\n" +
                    "३. क्रिया-प्रतिक्रिया का नियम: प्रत्येक क्रिया के बराबर और विपरीत प्रतिक्रिया होती है (जैसे रॉकेट प्रणोदन)।"
        ),

        KnowledgeEntry(
            id = "democracy_separation_of_powers",
            field = KnowledgeField.POLITICS_ECONOMICS_SOCIETY,
            keywords = listOf("what is democracy", "democracy", "separation of powers", "legislature", "judiciary", "executive", "लोकतंत्र"),
            english = "Democracy is a system of governance in which political legitimacy flows from citizens through free, periodic, and accountable elections:\n\n" +
                    "1. Separation of Powers: Modern constitutional democracies divide authority across three independent branches—Legislature (enacts laws), Executive (implements policy), and Judiciary (interprets law and protects constitutional rights).\n" +
                    "2. Checks and Balances: Prevents concentration of unchecked power through judicial review, parliamentary oversight, a free press, and civil liberties.\n" +
                    "3. Core Principle: Majority governance paired with explicit legal protections for minority and individual rights.",
            hinglish = "Democracy ka matlab hai aisa system jahan shasan ki power citizens ke vote aur accountability se aati hai:\n\n" +
                    "1. Three Pillars: Legislature (kanoon banana), Executive (implement karna), aur Judiciary (nyay aur samvidhan ki raksha).\n" +
                    "2. Checks & Balances: Kisi ek branch ke paas unlimited power na ho isliye free press, courts aur elections zaroori hote hain.\n" +
                    "3. Core Value: Majority decision ke saath individual aur minority rights ki constitutional protection.",
            hindi = "लोकतंत्र ऐसी शासन प्रणाली है जिसमें सत्ता जनता द्वारा स्वतंत्र चुनावों के माध्यम से प्राप्त होती है:\n\n" +
                    "१. शक्तियों का पृथक्करण: विधायिका (कानून निर्माण), कार्यपालिका (क्रियान्वयन) और न्यायपालिका (संवैधानिक समीक्षा व न्याय)।\n" +
                    "२. नियंत्रण और संतुलन: स्वतंत्र न्यायपालिका, प्रेस की स्वतंत्रता और मौलिक अधिकार सत्ता के दुरुपयोग को रोकते हैं।\n" +
                    "३. मूल सिद्धांत: बहुमत के शासन के साथ प्रत्येक नागरिक के अधिकारों की समान सुरक्षा।"
        )
    )

    /**
     * Resolves an articulate, substantive knowledge response from the curated world knowledge base.
     * Uses word boundaries for short tokens and picks the highest-scoring topical match.
     */
    fun findKnowledge(query: String, languageCode: String): String? {
        val lower = query.lowercase(Locale.ROOT).trim()
        if (lower.isBlank()) return null

        val isHindi = languageCode.equals("hindi", ignoreCase = true) || query.any { it in '\u0900'..'\u097F' }
        val isHinglish = languageCode.equals("hinglish", ignoreCase = true)

        var bestEntry: KnowledgeEntry? = null
        var bestScore = 0
        for (entry in Entries) {
            var score = 0
            for (keyword in entry.keywords) {
                val matched = if (keyword.length <= 4 && keyword.all { it.isLetterOrDigit() }) {
                    Regex("""\b${Regex.escape(keyword)}\b""").containsMatchIn(lower)
                } else {
                    lower.contains(keyword)
                }
                if (matched) {
                    score += keyword.split(" ").size * 2 + if (keyword.length >= 8) 2 else 1
                }
            }
            if (score > bestScore) {
                bestScore = score
                bestEntry = entry
            }
        }

        if (bestEntry != null) {
            return when {
                isHindi -> bestEntry.hindi
                isHinglish -> bestEntry.hinglish
                else -> bestEntry.english
            }
        }
        return com.example.domain.ai.OfflineKnowledgeBase.findCuratedAnswer(query, languageCode)
    }
}
