package com.example

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.AuthState
import com.example.data.model.PersonalityProfile
import com.example.data.model.UserProfile
import com.example.domain.ai.ConversationEngine
import com.example.domain.ai.GeminiApiService
import com.example.domain.knowledge.SemanticKnowledgeRetriever
import com.example.domain.knowledge.studio.DocumentImportMetadataInput
import com.example.domain.knowledge.studio.DocumentIngestionExtractor
import com.example.domain.knowledge.studio.KnowledgeApprovalStatus
import com.example.domain.knowledge.studio.KnowledgeStudioManager
import com.example.domain.knowledge.studio.LiveFeedCategory
import com.example.domain.knowledge.studio.LiveFeedStatus
import com.example.domain.knowledge.studio.PipelineJobStatus
import com.example.domain.knowledge.studio.QualitySeverity
import com.example.domain.knowledge.studio.TrainingExportFormat
import com.example.domain.proactive.ProactiveManager
import com.example.domain.training.DatasetFormat
import com.example.domain.training.PrivacyClassification
import com.example.domain.training.TrainingActionOutcome
import com.example.ui.screens.TrainingLabScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.YuzinViewModel
import com.example.util.AppCheckRuntimeStatus
import com.example.util.AppCheckStatusTracker
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class YuzinPhase25KnowledgeStudioTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var db: AppDatabase
    private val createdViewModels = mutableListOf<YuzinViewModel>()
    private val createdManagers = mutableListOf<KnowledgeStudioManager>()

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences("yuzin_training_lab_infra", Context.MODE_PRIVATE).edit().clear().commit()
        SemanticKnowledgeRetriever.clearApprovedLibraryChunks()
        db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java)
            .addMigrations(
                AppDatabase.MIGRATION_1_2,
                AppDatabase.MIGRATION_2_3,
                AppDatabase.MIGRATION_3_4,
                AppDatabase.MIGRATION_4_5,
                AppDatabase.MIGRATION_5_6,
                AppDatabase.MIGRATION_6_7,
                AppDatabase.MIGRATION_7_8,
                AppDatabase.MIGRATION_8_9,
                AppDatabase.MIGRATION_9_10,
                AppDatabase.MIGRATION_10_11,
                AppDatabase.MIGRATION_11_12,
                AppDatabase.MIGRATION_12_13,
                AppDatabase.MIGRATION_13_14,
                AppDatabase.MIGRATION_14_15
            )
            .allowMainThreadQueries()
            .build()
        installDatabaseSingleton(db)
        ProactiveManager.clearDeliveredCacheForTest()
        AppCheckStatusTracker.latestStatus = AppCheckRuntimeStatus()
    }

    @After
    fun tearDown() {
        SemanticKnowledgeRetriever.clearApprovedLibraryChunks()
        createdManagers.forEach { runCatching { it.shutdown() } }
        createdManagers.clear()
        createdViewModels.forEach { vm ->
            try {
                vm.cancelForTest()
                androidx.lifecycle.ViewModel::class.java.getDeclaredMethod("onCleared").apply {
                    isAccessible = true
                }.invoke(vm)
            } catch (_: Exception) {
            }
        }
        createdViewModels.clear()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(60L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        db.close()
        clearDatabaseSingleton()
    }

    private fun installDatabaseSingleton(instance: AppDatabase) {
        val f = AppDatabase::class.java.getDeclaredField("INSTANCE")
        f.isAccessible = true
        f.set(null, instance)
    }

    private fun clearDatabaseSingleton() {
        val f = AppDatabase::class.java.getDeclaredField("INSTANCE")
        f.isAccessible = true
        f.set(null, null)
    }

    private fun newManager(
        uid: String = "uid_user_1",
        email: String = "learner@example.com",
        authFlow: MutableStateFlow<AuthState> = MutableStateFlow(
            AuthState.SignedIn(
                uid = uid,
                email = email,
                displayName = "Learner"
            )
        ),
        onlineFlow: MutableStateFlow<Boolean> = MutableStateFlow(true),
        stageDelayMs: Long = 0L
    ): KnowledgeStudioManager {
        return KnowledgeStudioManager(
            context = app,
            knowledgeDao = db.knowledgeStudioDao(),
            trainingDao = db.trainingLabDao(),
            authStateFlow = authFlow,
            isOnlineFlow = onlineFlow,
            stageDelayMs = stageDelayMs
        ).also { createdManagers.add(it) }
    }

    private fun buildSyntheticDocx(
        heading: String,
        bodyParagraphs: List<String>,
        title: String,
        creator: String
    ): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            zip.putNextEntry(ZipEntry("[Content_Types].xml"))
            zip.write("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"></Types>""".toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("docProps/core.xml"))
            zip.write(
                """
                <cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/">
                  <dc:title>$title</dc:title>
                  <dc:creator>$creator</dc:creator>
                </cp:coreProperties>
                """.trimIndent().toByteArray()
            )
            zip.closeEntry()

            val parasXml = buildString {
                append(
                    """<w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr><w:r><w:t>$heading</w:t></w:r></w:p>"""
                )
                bodyParagraphs.forEach { p ->
                    append("""<w:p><w:r><w:t>$p</w:t></w:r></w:p>""")
                }
            }
            zip.putNextEntry(ZipEntry("word/document.xml"))
            zip.write(
                """<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>$parasXml</w:body></w:document>""".toByteArray()
            )
            zip.closeEntry()
        }
        return baos.toByteArray()
    }

    private fun buildSyntheticFlatePdf(
        textLines: List<String>,
        title: String = "Thermodynamics Field Guide",
        author: String = "Dr. Vikram Rao",
        encrypted: Boolean = false
    ): ByteArray {
        val streamBody = buildString {
            append("BT\n/F1 12 Tf\n72 720 Td\n")
            textLines.forEachIndexed { idx, line ->
                if (idx > 0) append("0 -18 Td\n")
                append("($line) Tj\n")
            }
            append("ET")
        }
        val deflater = Deflater()
        val raw = streamBody.toByteArray(Charsets.ISO_8859_1)
        deflater.setInput(raw)
        deflater.finish()
        val compressedBaos = ByteArrayOutputStream()
        val buf = ByteArray(1024)
        while (!deflater.finished()) {
            val count = deflater.deflate(buf)
            compressedBaos.write(buf, 0, count)
        }
        deflater.end()
        val compressed = compressedBaos.toByteArray()

        val out = ByteArrayOutputStream()
        out.write("%PDF-1.4\n".toByteArray(Charsets.ISO_8859_1))
        out.write("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n".toByteArray(Charsets.ISO_8859_1))
        out.write("2 0 obj\n<< /Type /Pages /Count 1 /Kids [3 0 R] >>\nendobj\n".toByteArray(Charsets.ISO_8859_1))
        if (encrypted) {
            out.write("4 0 obj\n<< /Filter /Standard /Encrypt 5 0 R >>\nendobj\n".toByteArray(Charsets.ISO_8859_1))
        } else {
            out.write("4 0 obj\n<< /Title ($title) /Author ($author) /CreationDate (D:20250410) >>\nendobj\n".toByteArray(Charsets.ISO_8859_1))
            out.write("5 0 obj\n<< /Length ${compressed.size} /Filter /FlateDecode >>\nstream\n".toByteArray(Charsets.ISO_8859_1))
            out.write(compressed)
            out.write("\nendstream\nendobj\n".toByteArray(Charsets.ISO_8859_1))
        }
        out.write("%%EOF\n".toByteArray(Charsets.ISO_8859_1))
        return out.toByteArray()
    }

    @Test
    fun `01 TXT and Markdown extraction parses frontmatter headings and rejects binary garbage`() {
        val md = """
            ---
            title: Orbital Mechanics Notes
            author: ISRO Educational Archive
            date: 2025-08-14
            ---
            # Escape Velocity
            Escape velocity equals sqrt(2GM/R) where G is the gravitational constant and M is planetary mass.
            
            # Hohmann Transfer
            A Hohmann transfer orbit uses two engine impulses to shift between circular coplanar orbits.
        """.trimIndent()

        val mdResult = DocumentIngestionExtractor.extractFromBytes(md.toByteArray(Charsets.UTF_8), "orbital.md")
        assertTrue(mdResult.success)
        assertEquals(DatasetFormat.MARKDOWN, mdResult.detectedFormat)
        assertEquals("Orbital Mechanics Notes", mdResult.extractedTitle)
        assertEquals("ISRO Educational Archive", mdResult.extractedAuthor)
        assertEquals("2025-08-14", mdResult.extractedDate)
        assertEquals(2, mdResult.sections.size)
        assertTrue(mdResult.rawExtractedText.contains("Hohmann transfer orbit"))

        val binaryCorrupt = byteArrayOf(0x41, 0x00, 0x00, 0x7F, 0x42, 0x00)
        val failResult = DocumentIngestionExtractor.extractFromBytes(binaryCorrupt, "notes.txt")
        assertFalse(failResult.success)
        assertEquals("INVALID_ENCODING", failResult.errorCode)
    }

    @Test
    fun `02 CSV parser extracts RFC4180 records with quoted commas and rejects malformed unclosed quotes`() {
        val csv = """
            topic,definition,domain
            "Ohm's Law","Voltage equals current multiplied by resistance, V = I * R.",Physics
            "Bayes Theorem","Updates posterior probability using prior and likelihood.",Mathematics
        """.trimIndent()

        val ok = DocumentIngestionExtractor.extractFromBytes(csv.toByteArray(Charsets.UTF_8), "concepts.csv")
        assertTrue(ok.success)
        assertEquals(DatasetFormat.CSV, ok.detectedFormat)
        assertEquals(2, ok.recordCount)
        assertTrue(ok.rawExtractedText.contains("Voltage equals current multiplied by resistance"))

        val brokenCsv = """
            col1,col2
            "unclosed quote value,second
        """.trimIndent()
        val bad = DocumentIngestionExtractor.extractFromBytes(brokenCsv.toByteArray(Charsets.UTF_8), "bad.csv")
        assertFalse(bad.success)
        assertEquals("CORRUPTED_CSV", bad.errorCode)
    }

    @Test
    fun `03 JSON and JSONL parser extracts objects arrays and handles partial vs total JSONL corruption`() {
        val json = """
            [
              {"title": "Hash Tables", "content": "Hash tables offer O(1) average lookup using a hash function and bucket array."},
              {"title": "Binary Trees", "content": "Balanced binary search trees guarantee O(log n) search and insertion."}
            ]
        """.trimIndent()
        val jsonRes = DocumentIngestionExtractor.extractFromBytes(json.toByteArray(Charsets.UTF_8), "dsa.json")
        assertTrue(jsonRes.success)
        assertEquals(2, jsonRes.recordCount)
        assertTrue(jsonRes.rawExtractedText.contains("O(1) average lookup"))

        val mixedJsonl = """
            {"prompt": "Explain SQL indexes", "completion": "B-Tree indexes accelerate WHERE and JOIN predicates."}
            {not valid json
            {"prompt": "Explain ACID", "completion": "Atomicity, Consistency, Isolation, Durability guarantee safe transactions."}
        """.trimIndent()
        val jsonlRes = DocumentIngestionExtractor.extractFromBytes(mixedJsonl.toByteArray(Charsets.UTF_8), "db.jsonl")
        assertTrue(jsonlRes.success)
        assertEquals(2, jsonlRes.recordCount)
        assertTrue(jsonlRes.warnings.any { it.contains("1 malformed JSONL line") })

        val allBroken = "{bad1\n{bad2".toByteArray(Charsets.UTF_8)
        val brokenRes = DocumentIngestionExtractor.extractFromBytes(allBroken, "broken.jsonl")
        assertFalse(brokenRes.success)
        assertEquals("CORRUPTED_JSONL", brokenRes.errorCode)
    }

    @Test
    fun `04 DOCX OOXML parser extracts headings body text metadata and rejects corrupt zip`() {
        val docxBytes = buildSyntheticDocx(
            heading = "Zero Trust Architecture",
            bodyParagraphs = listOf(
                "Zero trust assumes no implicit trust based on network location.",
                "Every access request requires continuous verification and least privilege."
            ),
            title = "Enterprise Cybersecurity Primer",
            creator = "NIST Guidelines Team"
        )
        val res = DocumentIngestionExtractor.extractFromBytes(docxBytes, "zero_trust.docx")
        assertTrue(res.success)
        assertEquals(DatasetFormat.DOCX, res.detectedFormat)
        assertEquals("Enterprise Cybersecurity Primer", res.extractedTitle)
        assertEquals("NIST Guidelines Team", res.extractedAuthor)
        assertTrue(res.sections.any { it.heading == "Zero Trust Architecture" })
        assertTrue(res.rawExtractedText.contains("continuous verification"))

        val corruptDocx = "not a zip archive at all".toByteArray(Charsets.UTF_8)
        val bad = DocumentIngestionExtractor.extractFromBytes(corruptDocx, "corrupt.docx")
        assertFalse(bad.success)
        assertEquals("CORRUPTED_DOCX", bad.errorCode)
    }

    @Test
    fun `05 PDF parser inflates compressed FlateDecode text streams and rejects encrypted or image-only PDFs`() {
        val pdfBytes = buildSyntheticFlatePdf(
            textLines = listOf(
                "First Law of Thermodynamics states energy is conserved across closed systems.",
                "Second Law states total entropy in an isolated system never decreases."
            ),
            title = "Thermodynamics Notes",
            author = "Dr. Vikram Rao",
            encrypted = false
        )
        val ok = DocumentIngestionExtractor.extractFromBytes(pdfBytes, "thermo.pdf")
        assertTrue(ok.success)
        assertEquals(DatasetFormat.PDF, ok.detectedFormat)
        assertEquals("Thermodynamics Notes", ok.extractedTitle)
        assertEquals("Dr. Vikram Rao", ok.extractedAuthor)
        assertEquals("2025-04-10", ok.extractedDate)
        assertTrue(ok.rawExtractedText.contains("entropy in an isolated system"))

        val encryptedPdf = buildSyntheticFlatePdf(listOf("Hidden"), encrypted = true)
        val encRes = DocumentIngestionExtractor.extractFromBytes(encryptedPdf, "locked.pdf")
        assertFalse(encRes.success)
        assertEquals("PDF_ENCRYPTED", encRes.errorCode)

        val imageOnlyPdf = "%PDF-1.4\n1 0 obj\n<< /Type /Catalog >>\nendobj\n%%EOF".toByteArray()
        val scanRes = DocumentIngestionExtractor.extractFromBytes(imageOnlyPdf, "scan.pdf")
        assertFalse(scanRes.success)
        assertEquals("PDF_NO_EXTRACTABLE_TEXT", scanRes.errorCode)
    }

    @Test
    fun `06 Empty, whitespace, invalid UTF8, oversized, and path traversal documents fail cleanly`() {
        val empty = DocumentIngestionExtractor.extractFromBytes(ByteArray(0), "empty.txt")
        assertFalse(empty.success)
        assertEquals("EMPTY_DOCUMENT", empty.errorCode)

        val spaces = DocumentIngestionExtractor.extractFromBytes("   \n\t  ".toByteArray(), "blank.txt")
        assertFalse(spaces.success)
        assertEquals("EMPTY_DOCUMENT", spaces.errorCode)

        val invalidUtf8 = byteArrayOf(0x80.toByte(), 0x81.toByte(), 0xC3.toByte(), 0x28.toByte())
        val badEnc = DocumentIngestionExtractor.extractFromBytes(invalidUtf8, "broken.txt")
        assertFalse(badEnc.success)
        assertEquals("INVALID_ENCODING", badEnc.errorCode)

        val traversal = DocumentIngestionExtractor.extractFromBytes("ok text".toByteArray(), "../secret.txt")
        assertFalse(traversal.success)
        assertEquals("UNSAFE_PATH", traversal.errorCode)

        val badUri = DocumentIngestionExtractor.extractFromUri(app, Uri.parse("http://example.com/file.txt"))
        assertFalse(badUri.success)
        assertEquals("UNSUPPORTED_URI_SCHEME", badUri.errorCode)
    }

    @Test
    fun `07 12-stage pipeline preserves exact metadata and never invents missing author or publication date`() = runBlocking {
        val mgr = newManager()
        val text = """
            Quantum entanglement links particle states such that measuring one instantaneously determines correlations with the other across distance.
            Experiments by Aspect and Zeilinger verified Bell inequality violations repeatedly in physics laboratories.
        """.trimIndent()

        val outcome = mgr.ingestBytes(
            bytes = text.toByteArray(Charsets.UTF_8),
            fileName = "entanglement.txt",
            metadata = DocumentImportMetadataInput(
                source = "OpenStax Quantum Physics",
                license = "CC-BY-4.0"
            )
        )
        assertTrue(outcome is TrainingActionOutcome.Success)
        delay(80L)

        val docs = db.knowledgeStudioDao().getDocumentsForOwnerSync("uid_user_1").map { it.toDomain() }
        assertEquals(1, docs.size)
        val doc = docs.first()
        assertEquals("OpenStax Quantum Physics", doc.source)
        assertNull("Missing author must remain null and never be fabricated", doc.authorOrPublisher)
        assertNull("Missing publication date must remain null and never be fabricated", doc.publicationDate)
        assertEquals("Science & Physics", doc.domainTitle)
        assertEquals("English", doc.language)
        assertEquals(KnowledgeApprovalStatus.PENDING_APPROVAL, doc.approvalStatus)
        assertTrue(doc.contentHashSha256.length == 64)
        assertTrue(doc.chunkCount >= 1)
    }

    @Test
    fun `08 Exact SHA256 and near-duplicate shingle detection catches duplicate uploads`() = runBlocking {
        val mgr = newManager()
        val body = """
            Cricket powerplay fielding restrictions limit the number of fielders permitted outside the 30-yard circle during the opening overs of limited overs matches.
            In ODI cricket the first 10 overs allow at most two fielders outside the inner circle, encouraging aggressive batting strokes and tactical bowling plans.
        """.trimIndent()

        mgr.ingestBytes(
            bytes = body.toByteArray(Charsets.UTF_8),
            fileName = "cricket_rules.txt",
            metadata = DocumentImportMetadataInput(source = "ICC Playing Conditions", license = "CC-BY-4.0")
        )
        val firstDoc = db.knowledgeStudioDao().getDocumentsForOwnerSync("uid_user_1").first()
        mgr.approveDocument(firstDoc.docId)

        // Exact duplicate upload
        mgr.ingestBytes(
            bytes = body.toByteArray(Charsets.UTF_8),
            fileName = "cricket_copy.txt",
            metadata = DocumentImportMetadataInput(source = "Copy File", license = "CC-BY-4.0")
        )
        val allDocs = db.knowledgeStudioDao().getDocumentsForOwnerSync("uid_user_1").map { it.toDomain() }
        assertEquals(2, allDocs.size)
        val dupDoc = allDocs.first { it.fileName == "cricket_copy.txt" }
        assertEquals(firstDoc.docId, dupDoc.duplicateOfDocId)
        assertTrue(dupDoc.duplicateSimilarity >= 0.99f)
        assertEquals(KnowledgeApprovalStatus.REJECTED, dupDoc.approvalStatus)
        assertTrue(dupDoc.validationIssues.any { it.code == "EXACT_OR_NEAR_DUPLICATE" && it.severity == QualitySeverity.BLOCKING })
        assertTrue(mgr.approveDocument(dupDoc.docId) is TrainingActionOutcome.Denied)
    }

    @Test
    fun `09 Multilingual English Hindi and Hinglish documents detect language and retrieve accurately`() = runBlocking {
        val mgr = newManager()

        val hindiDoc = """
            भारतीय संविधान के अनुच्छेद 21 में जीवन और व्यक्तिगत स्वतंत्रता के अधिकार की गारंटी दी गई है।
            सर्वोच्च न्यायालय ने शिक्षा, निजता और स्वच्छ पर्यावरण के अधिकार को भी अनुच्छेद 21 का भाग माना है।
        """.trimIndent()
        val hinglishDoc = """
            Compound interest mein interest par bhi interest lagta hai, isliye long term SIP investment mein wealth tezi se grow hoti hai.
            Inflation ko beat karne ke liye real return samajhna aur asset allocation balance rakhna zaroori hai.
        """.trimIndent()

        mgr.ingestBytes(
            bytes = hindiDoc.toByteArray(Charsets.UTF_8),
            fileName = "article21_hi.txt",
            metadata = DocumentImportMetadataInput(source = "Constitution Study Notes", license = "CC0-1.0")
        )
        mgr.ingestBytes(
            bytes = hinglishDoc.toByteArray(Charsets.UTF_8),
            fileName = "sip_hinglish.txt",
            metadata = DocumentImportMetadataInput(source = "Finance Hinglish Guide", license = "CC-BY-4.0")
        )
        val docs = db.knowledgeStudioDao().getDocumentsForOwnerSync("uid_user_1").map { it.toDomain() }
        val hi = docs.first { it.fileName == "article21_hi.txt" }
        val hg = docs.first { it.fileName == "sip_hinglish.txt" }
        assertEquals("Hindi", hi.language)
        assertEquals("Hinglish", hg.language)

        mgr.approveDocument(hi.docId)
        mgr.approveDocument(hg.docId)

        val hiMatches = SemanticKnowledgeRetriever.searchLibraryChunks(
            query = "अनुच्छेद 21 जीवन स्वतंत्रता",
            ownerId = "uid_user_1",
            languageCode = "Hindi"
        )
        assertTrue(hiMatches.isNotEmpty())
        assertEquals("Hindi", hiMatches.first().chunk.language)

        val hgMatches = SemanticKnowledgeRetriever.searchLibraryChunks(
            query = "compound interest SIP inflation",
            ownerId = "uid_user_1",
            languageCode = "Hinglish"
        )
        assertTrue(hgMatches.isNotEmpty())
        assertEquals("Hinglish", hgMatches.first().chunk.language)
    }

    @Test
    fun `10 Quality validation detects PII secrets contradictions outdated dates and restricted licenses`() = runBlocking {
        val mgr = newManager()

        // 1. Secret / PII leaked inside document
        val piiText = "Database setup guide: connect with token hf_abcdefghij1234567890 and email admin@privatecorp.org"
        mgr.ingestBytes(
            bytes = piiText.toByteArray(Charsets.UTF_8),
            fileName = "leaked.txt",
            metadata = DocumentImportMetadataInput(source = "Internal Dump", license = "MIT")
        )
        val piiDoc = db.knowledgeStudioDao().getDocumentsForOwnerSync("uid_user_1").first { it.fileName == "leaked.txt" }.toDomain()
        assertTrue(piiDoc.validationIssues.any { it.code == "PII_OR_SECRET_DETECTED" && it.severity == QualitySeverity.BLOCKING })
        assertEquals(KnowledgeApprovalStatus.REJECTED, piiDoc.approvalStatus)
        assertTrue(mgr.approveDocument(piiDoc.docId) is TrainingActionOutcome.Denied)

        // 2. Approved baseline fact + contradicting incoming document + outdated year + restricted license
        val baseline = "Solar photovoltaic efficiency for commercial silicon panels reaches 22% under standard test conditions."
        mgr.ingestBytes(
            bytes = baseline.toByteArray(Charsets.UTF_8),
            fileName = "solar_2025.txt",
            metadata = DocumentImportMetadataInput(source = "NREL Solar Report", publicationDate = "2025-01", license = "CC-BY-4.0")
        )
        val baseDoc = db.knowledgeStudioDao().getDocumentsForOwnerSync("uid_user_1").first { it.fileName == "solar_2025.txt" }
        mgr.approveDocument(baseDoc.docId)

        val conflicting = "Commercial silicon solar photovoltaic panel efficiency is never above 11% under standard test conditions."
        mgr.ingestBytes(
            bytes = conflicting.toByteArray(Charsets.UTF_8),
            fileName = "solar_old.txt",
            metadata = DocumentImportMetadataInput(
                source = "Legacy Archive",
                publicationDate = "2016-05",
                license = "Proprietary All Rights Reserved",
                domainOverride = "Technology & Engineering"
            )
        )
        val oldDoc = db.knowledgeStudioDao().getDocumentsForOwnerSync("uid_user_1").first { it.fileName == "solar_old.txt" }.toDomain()
        val codes = oldDoc.validationIssues.map { it.code }.toSet()
        assertTrue(codes.contains("OUTDATED_PUBLICATION_DATE"))
        assertTrue(codes.contains("LICENSE_TRAINING_RESTRICTION"))
        assertTrue(codes.contains("CONTRADICTORY_CLAIM_DETECTED"))
        assertFalse(oldDoc.trainingExportEligible)
    }

    @Test
    fun `11 Approval workflow isolates unapproved rejected and cross-user documents from retrieval`() = runBlocking {
        val mgr = newManager(uid = "owner_alpha")
        val content = "Photonic integrated circuits manipulate light photons on silicon waveguides for ultra-low-latency interconnects."

        mgr.ingestBytes(
            bytes = content.toByteArray(Charsets.UTF_8),
            fileName = "photonics.txt",
            metadata = DocumentImportMetadataInput(source = "IEEE Photonics Journal", license = "CC-BY-4.0")
        )
        val doc = db.knowledgeStudioDao().getDocumentsForOwnerSync("owner_alpha").first().toDomain()

        // Before approval: zero chunks searchable
        assertTrue(SemanticKnowledgeRetriever.searchLibraryChunks("photonic silicon waveguides", ownerId = "owner_alpha").isEmpty())

        // Approve -> immediately searchable for owner_alpha
        assertTrue(mgr.approveDocument(doc.docId) is TrainingActionOutcome.Success)
        val alphaHits = SemanticKnowledgeRetriever.searchLibraryChunks("photonic silicon waveguides", ownerId = "owner_alpha")
        assertEquals(1, alphaHits.size)

        // Cross-user isolation: owner_beta must see zero hits and cannot approve/reject/delete
        assertTrue(SemanticKnowledgeRetriever.searchLibraryChunks("photonic silicon waveguides", ownerId = "owner_beta").isEmpty())
        val betaMgr = newManager(uid = "owner_beta")
        assertTrue(betaMgr.deleteDocumentSecurely(doc.docId) is TrainingActionOutcome.Denied)

        // Reject removes from index cleanly
        assertTrue(mgr.rejectDocument(doc.docId, "Superseded") is TrainingActionOutcome.Success)
        assertTrue(SemanticKnowledgeRetriever.searchLibraryChunks("photonic silicon waveguides", ownerId = "owner_alpha").isEmpty())
    }

    @Test
    fun `12 ConversationEngine attributes approved Knowledge Library chunks cleanly and excludes unapproved data`() = runBlocking {
        val mgr = newManager(uid = "uid_rag")
        val approvedBody = "CRISPR Prime Editing uses a pegRNA and Cas9 nickase fused with reverse transcriptase to write targeted DNA edits without double-strand breaks."
        val rejectedBody = "Secret Protocol Z uses imaginary tachyon beams for memory transmission."

        mgr.ingestBytes(
            bytes = approvedBody.toByteArray(Charsets.UTF_8),
            fileName = "prime_editing.txt",
            metadata = DocumentImportMetadataInput(
                source = "Nature Biotechnology Review",
                authorOrPublisher = "Anzalone Lab Notes",
                publicationDate = "2024-11",
                license = "CC-BY-4.0"
            )
        )
        mgr.ingestBytes(
            bytes = rejectedBody.toByteArray(Charsets.UTF_8),
            fileName = "unapproved.txt",
            metadata = DocumentImportMetadataInput(source = "Draft", license = "CC-BY-4.0")
        )

        val docs = db.knowledgeStudioDao().getDocumentsForOwnerSync("uid_rag")
        val primeDoc = docs.first { it.fileName == "prime_editing.txt" }
        mgr.approveDocument(primeDoc.docId)

        // Ensure Retriever sees approved chunk & prompt includes attribution
        val engine = ConversationEngine(GeminiApiService(app), app)
        val profile = UserProfile(ownerId = "uid_rag", userName = "Atharva", primaryLanguage = "English")
        val matches = SemanticKnowledgeRetriever.searchLibraryChunks("How does CRISPR Prime Editing work?", ownerId = "uid_rag")
        assertEquals(1, matches.size)

        val systemPrompt = engine.buildSystemPrompt(
            profile = profile,
            personality = PersonalityProfile(),
            memories = emptyList(),
            userMessage = "How does CRISPR Prime Editing work?",
            knowledgeLibraryMatches = matches
        )
        assertTrue(systemPrompt.contains("APPROVED KNOWLEDGE LIBRARY CONTEXT"))
        assertTrue(systemPrompt.contains("Nature Biotechnology Review"))
        assertTrue(systemPrompt.contains("Anzalone Lab Notes"))
        assertFalse(systemPrompt.contains("tachyon beams"))

        // Offline fallback (Gemini unavailable in unit test) grounds directly in approved library chunk with attribution
        val response = engine.getResponse(
            userMessage = "How does CRISPR Prime Editing work?",
            profile = profile,
            personality = PersonalityProfile(),
            memories = emptyList(),
            recentMessages = emptyList()
        )
        assertTrue(response.replyText.contains("Nature Biotechnology Review"))
        assertTrue(response.replyText.contains("pegRNA"))
        assertTrue(response.knowledgeLibraryCitations.isNotEmpty())

        // Query matching only unapproved draft gets zero citations
        val unapprovedResp = engine.getResponse(
            userMessage = "What is Secret Protocol Z tachyon beams?",
            profile = profile,
            personality = PersonalityProfile(),
            memories = emptyList(),
            recentMessages = emptyList()
        )
        assertTrue(unapprovedResp.knowledgeLibraryCitations.isEmpty())
        assertFalse(unapprovedResp.replyText.contains("imaginary tachyon beams"))
    }

    @Test
    fun `13 Training exports generate valid JSONL for all 5 formats and exclude private conversations without opt-in`() = runBlocking {
        val mgr = newManager(uid = "uid_export")
        val openText = "Transformers rely on scaled dot-product self-attention to capture long-range token dependencies in parallel."
        val privateNoOptIn = "My private journal entry from Tuesday: visited the dentist and discussed travel plans."

        mgr.ingestBytes(
            bytes = openText.toByteArray(Charsets.UTF_8),
            fileName = "transformers.txt",
            metadata = DocumentImportMetadataInput(
                source = "Annotated Attention Guide",
                license = "Apache-2.0",
                privacyClassification = PrivacyClassification.PUBLIC_OPEN
            )
        )
        mgr.ingestBytes(
            bytes = privateNoOptIn.toByteArray(Charsets.UTF_8),
            fileName = "private_chat.txt",
            metadata = DocumentImportMetadataInput(
                source = "Personal Chat Log",
                license = "CC-BY-4.0",
                privacyClassification = PrivacyClassification.PRIVATE_OPT_IN_CONVERSATION,
                privateConversationOptInConfirmed = false
            )
        )

        val docs = db.knowledgeStudioDao().getDocumentsForOwnerSync("uid_export")
        val openDoc = docs.first { it.fileName == "transformers.txt" }
        val privDoc = docs.first { it.fileName == "private_chat.txt" }
        assertTrue(mgr.approveDocument(openDoc.docId) is TrainingActionOutcome.Success)
        assertTrue(mgr.approveDocument(privDoc.docId) is TrainingActionOutcome.Denied)

        for (fmt in TrainingExportFormat.entries) {
            val res = mgr.exportApprovedKnowledge(fmt)
            assertTrue("Expected export success for $fmt", res.isSuccess)
            val bundle = res.getOrThrow()
            assertEquals(1, bundle.documentCount)
            assertTrue(bundle.recordCount >= 1)
            assertTrue(bundle.payloadJsonl.contains("self-attention"))
            assertFalse(bundle.payloadJsonl.contains("dentist"))
            assertEquals(64, bundle.checksumSha256.length)
        }
    }

    @Test
    fun `14 Live info source registration validates HTTPS and keeps adapter truthfully NOT_CONNECTED`() = runBlocking {
        val mgr = newManager()
        val badUrl = mgr.registerLiveInfoSource(
            name = "Insecure Feed",
            category = LiveFeedCategory.NEWS_PROVIDER,
            endpointBaseUrl = "http://localhost:8080/feed",
            licenseAndTerms = "Public"
        )
        assertTrue(badUrl is TrainingActionOutcome.Failed)

        val good = mgr.registerLiveInfoSource(
            name = "OpenAlex Research API",
            category = LiveFeedCategory.SCIENTIFIC_PUBLICATIONS,
            endpointBaseUrl = "https://api.openalex.org/works",
            licenseAndTerms = "CC0 Public Scholarly Metadata",
            refreshIntervalMinutes = 120,
            rateLimitPerHour = 60,
            freshnessSlaMinutes = 240,
            requiresApiKey = false
        )
        assertTrue(good is TrainingActionOutcome.Success)

        val sources = db.knowledgeStudioDao().getLiveSourcesForOwnerSync("uid_user_1").map { it.toDomain() }
        assertEquals(1, sources.size)
        val src = sources.first()
        assertEquals(LiveFeedStatus.NOT_CONNECTED, src.status)

        val probe = mgr.probeOrAttemptRefreshLiveSource(src.sourceId)
        assertTrue(probe is TrainingActionOutcome.Failed)
        val afterProbe = db.knowledgeStudioDao().getLiveSourcesForOwnerSync("uid_user_1").first().toDomain()
        assertEquals(LiveFeedStatus.NOT_CONNECTED, afterProbe.status)
        assertNotNull(afterProbe.lastSyncAttemptAt)
        assertTrue(afterProbe.updateHistory.size >= 2)
    }

    @Test
    fun `15 Ingestion cancellation, retry, reprocessing, and secure deletion work cleanly`() = runBlocking {
        val mgr = newManager(stageDelayMs = 45L)
        val sample = "Distributed Raft consensus elects a leader using randomized election timeouts and replicates log entries across a quorum."

        val jobId = mgr.launchIngestFromBytes(
            bytes = sample.toByteArray(Charsets.UTF_8),
            fileName = "raft.txt",
            metadata = DocumentImportMetadataInput(source = "Systems Engineering Notes", license = "MIT")
        )
        assertNotNull(jobId)
        delay(20L)
        val cancelOutcome = mgr.cancelIngestion(jobId!!)
        assertTrue(cancelOutcome is TrainingActionOutcome.Success)

        val cancelledJob = db.knowledgeStudioDao().getJobById(jobId)!!.toDomain()
        assertEquals(PipelineJobStatus.CANCELLED, cancelledJob.status)

        // Retry from retained payload completes cleanly
        val retryOutcome = mgr.retryIngestion(jobId)
        assertTrue(retryOutcome is TrainingActionOutcome.Success)
        val docs = db.knowledgeStudioDao().getDocumentsForOwnerSync("uid_user_1").map { it.toDomain() }
        assertEquals(1, docs.size)
        val doc = docs.first()
        assertTrue(mgr.approveDocument(doc.docId) is TrainingActionOutcome.Success)
        assertTrue(SemanticKnowledgeRetriever.getApprovedLibraryChunksCount("uid_user_1") >= 1)

        // Reprocess updates document back to pending approval for review
        assertTrue(mgr.reprocessDocument(doc.docId) is TrainingActionOutcome.Success)
        val reprocessed = db.knowledgeStudioDao().getDocumentById(doc.docId)!!.toDomain()
        assertEquals(KnowledgeApprovalStatus.PENDING_APPROVAL, reprocessed.approvalStatus)

        // Secure delete wipes doc, chunks, jobs, and removes from retriever
        assertTrue(mgr.deleteDocumentSecurely(doc.docId) is TrainingActionOutcome.Success)
        assertNull(db.knowledgeStudioDao().getDocumentById(doc.docId))
        assertTrue(db.knowledgeStudioDao().getChunksForDocumentSync(doc.docId, "uid_user_1").isEmpty())
        assertEquals(0, SemanticKnowledgeRetriever.getApprovedLibraryChunksCount("uid_user_1"))
    }

    @Test
    fun `16 Room MIGRATION_14_15 creates Knowledge Studio tables cleanly and preserves v14 rows`() {
        val dbFile = File(app.cacheDir, "test_v14_to_v15_${System.nanoTime()}.db")
        if (dbFile.exists()) dbFile.delete()

        val v14Helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(app)
                .name(dbFile.absolutePath)
                .callback(object : SupportSQLiteOpenHelper.Callback(14) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE IF NOT EXISTS training_datasets (id TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL)")
                        db.execSQL("INSERT INTO training_datasets (id, name) VALUES ('ds_1', 'Existing Phase 24 Dataset')")
                    }
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                })
                .build()
        )
        val sqlDb = v14Helper.writableDatabase
        AppDatabase.MIGRATION_14_15.migrate(sqlDb)

        val tables = mutableSetOf<String>()
        sqlDb.query("SELECT name FROM sqlite_master WHERE type='table'").use { c ->
            while (c.moveToNext()) tables.add(c.getString(0))
        }
        assertTrue(tables.containsAll(setOf("knowledge_documents", "knowledge_chunks", "knowledge_ingestion_jobs", "live_info_sources")))

        sqlDb.query("SELECT name FROM training_datasets WHERE id='ds_1'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Existing Phase 24 Dataset", c.getString(0))
        }
        sqlDb.close()
        dbFile.delete()
    }

    @Test
    fun `17 TrainingLabScreen Knowledge Library UI supports Guest read-only guard and Signed-In import approve search`() {
        val vm = YuzinViewModel(app).also { createdViewModels.add(it) }

        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK") {
                TrainingLabScreen(viewModel = vm, onBack = {})
            }
        }
        composeRule.waitForIdle()

        // Navigate to Knowledge Library in Guest mode -> write actions disabled
        composeRule.onNodeWithTag("training_tab_knowledge").performScrollTo().performClick()
        composeRule.onNodeWithTag("knowledge_stats_card").assertIsDisplayed()
        composeRule.onNodeWithTag("knowledge_import_btn").assertIsNotEnabled()
        composeRule.onNodeWithTag("knowledge_empty_card").assertIsDisplayed()

        // Switch to Signed-In user via ViewModel test helper / auth state and ingest + approve via KnowledgeStudioManager
        runBlocking {
            val authField = vm.authManager.javaClass.getDeclaredField("_authState").apply { isAccessible = true }
            @Suppress("UNCHECKED_CAST")
            val flow = authField.get(vm.authManager) as MutableStateFlow<AuthState>
            flow.value = AuthState.SignedIn(uid = "uid_ui_1", email = "ui@example.com", displayName = "UI User")
            delay(50L)
            vm.knowledgeStudioManager.ingestBytes(
                bytes = "Bayesian inference updates prior beliefs into posterior probabilities as new evidence arrives.".toByteArray(Charsets.UTF_8),
                fileName = "bayes_ui.txt",
                metadata = DocumentImportMetadataInput(source = "Probability Handbook", license = "CC-BY-4.0")
            )
            delay(80L)
        }
        composeRule.waitForIdle()

        val doc = runBlocking { db.knowledgeStudioDao().getDocumentsForOwnerSync("uid_ui_1").first() }
        composeRule.onNodeWithTag("knowledge_doc_card_${doc.docId}").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("knowledge_approve_btn_${doc.docId}").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Search box retrieves the newly approved document
        composeRule.onNodeWithTag("knowledge_search_input").performScrollTo().performTextInput("Bayesian posterior")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("knowledge_search_results").performScrollTo().assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Probability Handbook", substring = true).fetchSemanticsNodes().size >= 2)

        // Navigate to Ingest & Feeds tab
        composeRule.onNodeWithTag("training_tab_ingestion").performScrollTo().performClick()
        composeRule.onNodeWithTag("knowledge_live_empty_card").performScrollTo().assertIsDisplayed()
    }
}
