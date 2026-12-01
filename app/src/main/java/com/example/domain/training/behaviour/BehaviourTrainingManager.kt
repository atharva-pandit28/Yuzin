package com.example.domain.training.behaviour

import com.example.data.local.BehaviourTrainingDao
import com.example.data.local.TrainingLabDao
import com.example.data.model.AuthState
import com.example.data.model.BehaviourConsentEntity
import com.example.data.model.BehaviourDatasetEntity
import com.example.data.model.BehaviourExampleEntity
import com.example.data.model.ConversationFeedbackEntity
import com.example.data.model.TrainingAuditEventEntity
import com.example.domain.training.DatasetRecord
import com.example.domain.training.PrivacyClassification
import com.example.domain.training.TrainingSecurityPolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class BehaviourTrainingManager(
    private val dao: BehaviourTrainingDao,
    private val trainingLabDao: TrainingLabDao,
    private val authStateFlow: StateFlow<AuthState>,
    parentScope: CoroutineScope? = null,
    private val clockMillis: () -> Long = { System.currentTimeMillis() }
) {
    private val scope: CoroutineScope = parentScope
        ?: CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ownsScope: Boolean = parentScope == null
    private val mutationMutex = Mutex()
    private val observerJob: Job

    private val _uiState = MutableStateFlow(
        BehaviourTrainingUiState(
            isLoading = true,
            isGuestMode = authStateFlow.value !is AuthState.SignedIn,
            activeOwnerId = resolveOwnerId(authStateFlow.value),
            policyRules = PersonalityBehaviourFramework.defaultPolicies
        )
    )
    val uiState: StateFlow<BehaviourTrainingUiState> = _uiState.asStateFlow()

    init {
        observerJob = scope.launch {
            authStateFlow
                .map { auth -> (auth as? AuthState.SignedIn)?.uid ?: "local_user" }
                .distinctUntilChanged()
                .flatMapLatest { ownerId ->
                    combine(
                        dao.observeFeedbackForOwner(ownerId),
                        dao.observeExamplesForOwner(ownerId),
                        dao.observeDatasetsForOwner(ownerId),
                        dao.observeConsentSettings(ownerId)
                    ) { feedbackEntities, exampleEntities, datasetEntities, consentEntity ->
                        val feedbackList = feedbackEntities.map { it.toDomain() }
                        val examples = exampleEntities.map { it.toDomain() }
                        val datasets = datasetEntities.map { it.toDomain() }
                        val consent = consentEntity?.toDomain() ?: BehaviourConsentSettings(ownerId = ownerId)
                        val isGuest = authStateFlow.value !is AuthState.SignedIn
                        val health = BehaviourExampleCuratorAndExporter.computeHealthReport(feedbackList, examples)
                        QuadrupleSnapshot(ownerId, isGuest, feedbackList, examples, datasets, consent, health)
                    }
                }
                .collect { snap ->
                    _uiState.update { current ->
                        current.copy(
                            isLoading = false,
                            isGuestMode = snap.isGuest,
                            activeOwnerId = snap.ownerId,
                            feedbackList = snap.feedbackList,
                            examples = snap.examples,
                            datasets = snap.datasets,
                            consentSettings = snap.consent,
                            healthReport = snap.health,
                            policyRules = PersonalityBehaviourFramework.defaultPolicies
                        )
                    }
                }
        }
    }

    private data class QuadrupleSnapshot(
        val ownerId: String,
        val isGuest: Boolean,
        val feedbackList: List<ConversationFeedbackRecord>,
        val examples: List<BehaviourExampleRecord>,
        val datasets: List<BehaviourDatasetRecord>,
        val consent: BehaviourConsentSettings,
        val health: BehaviourDatasetHealthReport
    )

    fun clearBanner() {
        _uiState.update { it.copy(lastBanner = null, isLastBannerError = false) }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun selectCategoryFilter(category: BehaviourCategory?) {
        _uiState.update { it.copy(selectedCategoryFilter = category) }
    }

    fun selectLanguageFilter(language: String) {
        _uiState.update { it.copy(selectedLanguageFilter = language.ifBlank { "All" }) }
    }

    fun selectReviewFilter(status: BehaviourReviewStatus?) {
        _uiState.update { it.copy(selectedReviewFilter = status) }
    }

    suspend fun getApprovedExamplesForRuntime(ownerId: String): List<BehaviourExampleRecord> {
        val currentAuthOwner = (authStateFlow.value as? AuthState.SignedIn)?.uid ?: return emptyList()
        if (currentAuthOwner != ownerId) return emptyList()
        return dao.getApprovedExamplesForOwnerSync(ownerId).map { it.toDomain() }
    }

    suspend fun submitConversationFeedback(
        sessionId: String,
        messageId: Long,
        messageTimestamp: Long,
        userPrompt: String,
        assistantReply: String,
        rating: FeedbackRating,
        reasons: Set<FeedbackIssueType> = emptySet(),
        userCorrection: String = "",
        writtenNote: String = "",
        language: String = "English",
        taskCategory: String = "GENERAL_KNOWLEDGE"
    ): BehaviourTrainingOperationResult {
        return mutationMutex.withLock {
            val auth = authStateFlow.value
            val ownerId = resolveOwnerId(auth)
            val consent = dao.getConsentSettingsSync(ownerId)?.toDomain() ?: BehaviourConsentSettings(ownerId = ownerId)
            if (!consent.allowFeedbackCollection) {
                return@withLock fail("Feedback collection is paused in Privacy & Consent settings.")
            }

            val redactedPrompt = BehaviourExampleCuratorAndExporter.scanAndRedactPii(userPrompt, autoRedact = true).sanitizedText
            val redactedReply = BehaviourExampleCuratorAndExporter.scanAndRedactPii(assistantReply, autoRedact = true).sanitizedText
            val redactedCorrection = BehaviourExampleCuratorAndExporter.scanAndRedactPii(userCorrection, autoRedact = true).sanitizedText
            val redactedNote = BehaviourExampleCuratorAndExporter.scanAndRedactPii(writtenNote, autoRedact = true).sanitizedText
            val detectedLang = BehaviourExampleCuratorAndExporter.detectLanguageLabel("$redactedPrompt $redactedReply", language)
            val existing = dao.getFeedbackByMessageForOwner(messageId, ownerId)
            val now = clockMillis()

            // Feedback collection NEVER turns a private conversation into training data automatically (optedInForTraining = false)
            val record = ConversationFeedbackRecord(
                feedbackId = existing?.feedbackId ?: "fb_${UUID.randomUUID().toString().take(10)}",
                ownerId = ownerId,
                sessionId = sessionId,
                messageId = messageId,
                messageTimestamp = messageTimestamp,
                userPromptRedacted = redactedPrompt.take(600),
                assistantReplyRedacted = redactedReply.take(900),
                rating = rating,
                reasons = reasons,
                userCorrectionRedacted = redactedCorrection.take(900),
                writtenNoteRedacted = redactedNote.take(400),
                language = detectedLang,
                taskCategory = taskCategory,
                optedInForTraining = false,
                promotedExampleId = existing?.promotedExampleId,
                createdAt = now
            )
            dao.upsertFeedback(ConversationFeedbackEntity.fromDomain(record))
            logAudit(ownerId, auth, "SUBMIT_FEEDBACK", "FEEDBACK", record.feedbackId, "SUCCESS", "Feedback saved separately from training consent")
            succeed("Feedback saved (${rating.label}). Private chats stay excluded from training unless you opt in.", record.feedbackId)
        }
    }

    suspend fun promoteFeedbackToDraftExample(
        feedbackId: String,
        explicitUserOptInConfirmed: Boolean,
        behaviourCategory: BehaviourCategory? = null,
        preferredCorrectedResponseOverride: String? = null,
        expectedCharacteristics: List<String> = emptyList(),
        conversationContext: List<DialogueTurnSnippet> = emptyList(),
        datasetId: String? = null
    ): BehaviourTrainingOperationResult {
        val signedIn = authStateFlow.value as? AuthState.SignedIn
            ?: return fail("Sign in with Google is required. Guest mode is strictly excluded from behaviour training datasets.")
        val ownerId = signedIn.uid

        return mutationMutex.withLock {
            val consent = dao.getConsentSettingsSync(ownerId)?.toDomain() ?: BehaviourConsentSettings(ownerId = ownerId)
            if (!explicitUserOptInConfirmed || !consent.allowPrivateConversationTrainingOptIn) {
                logAudit(ownerId, signedIn, "PROMOTE_FEEDBACK", "FEEDBACK", feedbackId, "DENIED", "Missing explicit opt-in or private conversation consent")
                return@withLock fail("Explicit user opt-in and Private Conversation Opt-In consent are required before converting feedback into a training example.")
            }

            val fbEntity = dao.getFeedbackByIdForOwner(feedbackId, ownerId)
                ?: return@withLock fail("Feedback entry not found for active account.")
            val fb = fbEntity.toDomain()

            val targetCategory = behaviourCategory ?: inferBehaviourCategory(fb)
            val preferred = preferredCorrectedResponseOverride?.takeIf { it.isNotBlank() }
                ?: fb.userCorrectionRedacted.takeIf { it.isNotBlank() }
                ?: if (fb.rating == FeedbackRating.POSITIVE) fb.assistantReplyRedacted else ""
            if (preferred.isBlank()) {
                return@withLock fail("Provide a corrected ideal response before promoting negative feedback to a training example.")
            }

            val chars = if (expectedCharacteristics.isNotEmpty()) {
                expectedCharacteristics
            } else {
                listOf(targetCategory.label, "${fb.language} consistency")
            }

            val result = createBehaviourExampleLocked(
                ownerId = ownerId,
                authState = signedIn,
                consent = consent,
                datasetId = datasetId,
                sourceFeedbackId = fb.feedbackId,
                conversationContext = if (consent.allowMultiTurnContextExamples) conversationContext else emptyList(),
                userInstruction = fb.userPromptRedacted,
                assistantResponse = fb.assistantReplyRedacted,
                preferredCorrectedResponse = preferred,
                languageHint = fb.language,
                behaviourCategory = targetCategory,
                taskCategory = fb.taskCategory,
                expectedCharacteristics = chars,
                qualityNotes = fb.writtenNoteRedacted.ifBlank { "Promoted from reviewed user feedback" },
                provenance = "Opt-in conversation feedback (${fb.feedbackId})",
                privacyClassification = PrivacyClassification.PRIVATE_OPT_IN_CONVERSATION,
                explicitConsentConfirmed = true
            )
            if (result.success && result.affectedId != null) {
                dao.upsertFeedback(
                    ConversationFeedbackEntity.fromDomain(
                        fb.copy(
                            optedInForTraining = true,
                            promotedExampleId = result.affectedId
                        )
                    )
                )
            }
            result
        }
    }

    suspend fun createBehaviourExample(
        userInstruction: String,
        assistantResponse: String,
        preferredCorrectedResponse: String = "",
        languageHint: String = "Auto",
        behaviourCategory: BehaviourCategory = BehaviourCategory.FRIENDLY_CONVERSATION,
        taskCategory: String = "GENERAL_KNOWLEDGE",
        expectedCharacteristics: List<String> = listOf("Clear", "Natural", "Accurate"),
        qualityNotes: String = "",
        conversationContext: List<DialogueTurnSnippet> = emptyList(),
        provenance: String = "Owner-authored curated behaviour example",
        privacyClassification: PrivacyClassification = PrivacyClassification.INTERNAL_NON_PII,
        explicitConsentConfirmed: Boolean = false,
        datasetId: String? = null
    ): BehaviourTrainingOperationResult {
        val signedIn = authStateFlow.value as? AuthState.SignedIn
            ?: return fail("Sign in with Google is required. Guest mode is excluded from creating behaviour training examples.")
        return mutationMutex.withLock {
            val consent = dao.getConsentSettingsSync(signedIn.uid)?.toDomain()
                ?: BehaviourConsentSettings(ownerId = signedIn.uid)
            createBehaviourExampleLocked(
                ownerId = signedIn.uid,
                authState = signedIn,
                consent = consent,
                datasetId = datasetId,
                sourceFeedbackId = null,
                conversationContext = conversationContext,
                userInstruction = userInstruction,
                assistantResponse = assistantResponse,
                preferredCorrectedResponse = preferredCorrectedResponse,
                languageHint = languageHint,
                behaviourCategory = behaviourCategory,
                taskCategory = taskCategory,
                expectedCharacteristics = expectedCharacteristics,
                qualityNotes = qualityNotes,
                provenance = provenance,
                privacyClassification = privacyClassification,
                explicitConsentConfirmed = explicitConsentConfirmed
            )
        }
    }

    private suspend fun createBehaviourExampleLocked(
        ownerId: String,
        authState: AuthState,
        consent: BehaviourConsentSettings,
        datasetId: String?,
        sourceFeedbackId: String?,
        conversationContext: List<DialogueTurnSnippet>,
        userInstruction: String,
        assistantResponse: String,
        preferredCorrectedResponse: String,
        languageHint: String,
        behaviourCategory: BehaviourCategory,
        taskCategory: String,
        expectedCharacteristics: List<String>,
        qualityNotes: String,
        provenance: String,
        privacyClassification: PrivacyClassification,
        explicitConsentConfirmed: Boolean
    ): BehaviourTrainingOperationResult {
        if (privacyClassification == PrivacyClassification.RESTRICTED_PII_BLOCKED) {
            return fail("Restricted PII examples cannot be saved into training datasets.")
        }
        if (privacyClassification == PrivacyClassification.PRIVATE_OPT_IN_CONVERSATION &&
            (!explicitConsentConfirmed || !consent.allowPrivateConversationTrainingOptIn)
        ) {
            return fail("Private conversation examples require explicit owner opt-in consent.")
        }

        val instrScan = BehaviourExampleCuratorAndExporter.scanAndRedactPii(userInstruction, consent.autoRedactPiiOnCreate)
        val respScan = BehaviourExampleCuratorAndExporter.scanAndRedactPii(assistantResponse, consent.autoRedactPiiOnCreate)
        val prefScan = BehaviourExampleCuratorAndExporter.scanAndRedactPii(preferredCorrectedResponse, consent.autoRedactPiiOnCreate)
        val anyPiiDetected = instrScan.piiDetected || respScan.piiDetected || prefScan.piiDetected
        val anyRedacted = instrScan.wasRedacted || respScan.wasRedacted || prefScan.wasRedacted

        if (anyPiiDetected && !consent.autoRedactPiiOnCreate) {
            return fail("PII or sensitive secrets detected; enable Auto-Redact PII or remove sensitive fields before saving.")
        }

        val cleanInstr = instrScan.sanitizedText
        val cleanResp = respScan.sanitizedText
        val cleanPref = prefScan.sanitizedText.ifBlank { cleanResp }
        if (cleanInstr.length < 4 || cleanPref.length < 8) {
            return fail("Instruction (min 4 chars) and response (min 8 chars) are required.")
        }

        val redactedContext = if (consent.allowMultiTurnContextExamples) {
            conversationContext.map { turn ->
                DialogueTurnSnippet(
                    role = turn.role,
                    content = BehaviourExampleCuratorAndExporter.scanAndRedactPii(turn.content, true).sanitizedText
                )
            }.filter { it.content.isNotBlank() }.takeLast(4)
        } else {
            emptyList()
        }

        val now = clockMillis()
        val activeDataset = ensureActiveDatasetLocked(ownerId, datasetId, now)
        val existing = dao.getExamplesForOwnerSync(ownerId).map { it.toDomain() }
        val dupResult = BehaviourExampleCuratorAndExporter.findDuplicate(cleanInstr, cleanPref, existing)
        val detectedLang = BehaviourExampleCuratorAndExporter.detectLanguageLabel("$cleanInstr $cleanPref", languageHint)
        val (qualityScore, issues) = BehaviourExampleCuratorAndExporter.scoreExampleQuality(
            instruction = cleanInstr,
            preferredReply = cleanPref,
            expectedCharacteristics = expectedCharacteristics,
            piiDetected = anyPiiDetected && !anyRedacted,
            isDuplicate = dupResult.isDuplicate
        )

        val exampleId = "bex_${UUID.randomUUID().toString().take(10)}"
        val record = BehaviourExampleRecord(
            exampleId = exampleId,
            ownerId = ownerId,
            datasetId = activeDataset.datasetId,
            datasetVersion = activeDataset.version,
            sourceFeedbackId = sourceFeedbackId,
            conversationContext = redactedContext,
            userInstruction = cleanInstr,
            assistantResponse = cleanResp.ifBlank { cleanPref },
            preferredCorrectedResponse = cleanPref,
            language = detectedLang,
            behaviourCategory = behaviourCategory,
            taskCategory = taskCategory,
            expectedCharacteristics = expectedCharacteristics.map { it.trim() }.filter { it.isNotBlank() },
            qualityNotes = if (qualityNotes.isNotBlank()) qualityNotes.trim() else issues.joinToString("; "),
            qualityScore = qualityScore,
            duplicateOfExampleId = dupResult.matchedExampleId,
            duplicateSimilarity = dupResult.similarity,
            provenance = provenance,
            license = activeDataset.license,
            privacyClassification = privacyClassification,
            explicitConsentConfirmed = explicitConsentConfirmed,
            piiDetected = anyPiiDetected && !anyRedacted,
            piiRedacted = anyRedacted,
            reviewStatus = BehaviourReviewStatus.PENDING_REVIEW,
            reviewNotes = if (anyRedacted) "PII automatically redacted on save" else "",
            exportEligible = false,
            createdAt = now,
            updatedAt = now
        )
        dao.upsertExample(BehaviourExampleEntity.fromDomain(record))
        recomputeDatasetCountsLocked(ownerId, activeDataset.datasetId, now)
        logAudit(ownerId, authState, "CREATE_BEHAVIOUR_EXAMPLE", "BEHAVIOUR_EXAMPLE", exampleId, "SUCCESS", "Created draft example ($detectedLang, ${behaviourCategory.name})")

        val dupNote = if (dupResult.isDuplicate) " (flagged near-duplicate of ${dupResult.matchedExampleId})" else ""
        val piiNote = if (anyRedacted) " [PII auto-redacted]" else ""
        return succeed("Behaviour example saved as Pending Review$piiNote$dupNote.", exampleId)
    }

    suspend fun updateBehaviourExample(
        exampleId: String,
        userInstruction: String,
        preferredCorrectedResponse: String,
        behaviourCategory: BehaviourCategory,
        languageHint: String,
        expectedCharacteristics: List<String>,
        qualityNotes: String
    ): BehaviourTrainingOperationResult {
        val signedIn = authStateFlow.value as? AuthState.SignedIn
            ?: return fail("Sign in with Google is required to edit behaviour examples.")
        val ownerId = signedIn.uid
        return mutationMutex.withLock {
            val existing = dao.getExampleByIdForOwner(exampleId, ownerId)?.toDomain()
                ?: return@withLock fail("Behaviour example not found for active user.")
            val consent = dao.getConsentSettingsSync(ownerId)?.toDomain() ?: BehaviourConsentSettings(ownerId = ownerId)

            val instrScan = BehaviourExampleCuratorAndExporter.scanAndRedactPii(userInstruction, consent.autoRedactPiiOnCreate)
            val prefScan = BehaviourExampleCuratorAndExporter.scanAndRedactPii(preferredCorrectedResponse, consent.autoRedactPiiOnCreate)
            val anyPii = instrScan.piiDetected || prefScan.piiDetected
            val anyRedacted = instrScan.wasRedacted || prefScan.wasRedacted
            if (anyPii && !consent.autoRedactPiiOnCreate) {
                return@withLock fail("PII detected while auto-redaction is disabled.")
            }

            val allOther = dao.getExamplesForOwnerSync(ownerId).map { it.toDomain() }
            val dupResult = BehaviourExampleCuratorAndExporter.findDuplicate(
                instruction = instrScan.sanitizedText,
                preferredReply = prefScan.sanitizedText,
                existingExamples = allOther,
                ignoreExampleId = exampleId
            )
            val (score, _) = BehaviourExampleCuratorAndExporter.scoreExampleQuality(
                instruction = instrScan.sanitizedText,
                preferredReply = prefScan.sanitizedText,
                expectedCharacteristics = expectedCharacteristics,
                piiDetected = false,
                isDuplicate = dupResult.isDuplicate
            )
            val now = clockMillis()
            val updated = existing.copy(
                userInstruction = instrScan.sanitizedText,
                preferredCorrectedResponse = prefScan.sanitizedText,
                behaviourCategory = behaviourCategory,
                language = BehaviourExampleCuratorAndExporter.detectLanguageLabel(
                    "${instrScan.sanitizedText} ${prefScan.sanitizedText}",
                    languageHint
                ),
                expectedCharacteristics = expectedCharacteristics.map { it.trim() }.filter { it.isNotBlank() },
                qualityNotes = qualityNotes.trim(),
                qualityScore = score,
                duplicateOfExampleId = dupResult.matchedExampleId,
                duplicateSimilarity = dupResult.similarity,
                piiDetected = existing.piiDetected && !anyRedacted,
                piiRedacted = existing.piiRedacted || anyRedacted,
                reviewStatus = BehaviourReviewStatus.PENDING_REVIEW,
                exportEligible = false,
                updatedAt = now
            )
            dao.upsertExample(BehaviourExampleEntity.fromDomain(updated))
            recomputeDatasetCountsLocked(ownerId, updated.datasetId, now)
            logAudit(ownerId, signedIn, "UPDATE_BEHAVIOUR_EXAMPLE", "BEHAVIOUR_EXAMPLE", exampleId, "SUCCESS", "Example updated and queued for review")
            succeed("Behaviour example updated and queued for review.", exampleId)
        }
    }

    suspend fun approveExample(exampleId: String, notes: String = "Approved for behaviour training"): BehaviourTrainingOperationResult {
        val signedIn = authStateFlow.value as? AuthState.SignedIn
            ?: return fail("Sign in with Google is required to approve behaviour examples.")
        val ownerId = signedIn.uid
        return mutationMutex.withLock {
            val existing = dao.getExampleByIdForOwner(exampleId, ownerId)?.toDomain()
                ?: return@withLock fail("Behaviour example not found for active account.")
            if (existing.privacyClassification == PrivacyClassification.RESTRICTED_PII_BLOCKED || existing.piiDetected) {
                return@withLock fail("Cannot approve an example with unredacted PII or restricted privacy classification.")
            }
            if (existing.privacyClassification == PrivacyClassification.PRIVATE_OPT_IN_CONVERSATION && !existing.explicitConsentConfirmed) {
                return@withLock fail("Cannot approve private conversation example without explicit opt-in consent.")
            }
            val now = clockMillis()
            val approved = existing.copy(
                reviewStatus = BehaviourReviewStatus.APPROVED,
                reviewNotes = notes.ifBlank { "Approved" },
                exportEligible = true,
                updatedAt = now
            )
            dao.upsertExample(BehaviourExampleEntity.fromDomain(approved))
            recomputeDatasetCountsLocked(ownerId, approved.datasetId, now)
            logAudit(ownerId, signedIn, "APPROVE_BEHAVIOUR_EXAMPLE", "BEHAVIOUR_EXAMPLE", exampleId, "SUCCESS", "Example approved")
            succeed("Behaviour example approved and marked export-ready.", exampleId)
        }
    }

    suspend fun rejectExample(exampleId: String, reason: String = "Rejected during behaviour review"): BehaviourTrainingOperationResult {
        val signedIn = authStateFlow.value as? AuthState.SignedIn
            ?: return fail("Sign in with Google is required to reject behaviour examples.")
        val ownerId = signedIn.uid
        return mutationMutex.withLock {
            val existing = dao.getExampleByIdForOwner(exampleId, ownerId)?.toDomain()
                ?: return@withLock fail("Behaviour example not found for active account.")
            val now = clockMillis()
            val rejected = existing.copy(
                reviewStatus = BehaviourReviewStatus.REJECTED,
                reviewNotes = reason.ifBlank { "Rejected" },
                exportEligible = false,
                updatedAt = now
            )
            dao.upsertExample(BehaviourExampleEntity.fromDomain(rejected))
            recomputeDatasetCountsLocked(ownerId, rejected.datasetId, now)
            logAudit(ownerId, signedIn, "REJECT_BEHAVIOUR_EXAMPLE", "BEHAVIOUR_EXAMPLE", exampleId, "SUCCESS", "Example rejected")
            succeed("Behaviour example rejected and excluded from exports.", exampleId)
        }
    }

    suspend fun deleteFeedback(feedbackId: String): BehaviourTrainingOperationResult {
        return mutationMutex.withLock {
            val ownerId = resolveOwnerId(authStateFlow.value)
            val existing = dao.getFeedbackByIdForOwner(feedbackId, ownerId)
                ?: return@withLock fail("Feedback entry not found.")
            dao.deleteFeedback(existing.feedbackId, ownerId)
            logAudit(ownerId, authStateFlow.value, "DELETE_FEEDBACK", "FEEDBACK", feedbackId, "SUCCESS", "Feedback deleted")
            succeed("Feedback entry deleted.", feedbackId)
        }
    }

    suspend fun deleteExample(exampleId: String): BehaviourTrainingOperationResult {
        val signedIn = authStateFlow.value as? AuthState.SignedIn
            ?: return fail("Sign in with Google is required to delete behaviour examples.")
        val ownerId = signedIn.uid
        return mutationMutex.withLock {
            val existing = dao.getExampleByIdForOwner(exampleId, ownerId)
                ?: return@withLock fail("Behaviour example not found.")
            dao.deleteExample(exampleId, ownerId)
            recomputeDatasetCountsLocked(ownerId, existing.datasetId, clockMillis())
            logAudit(ownerId, signedIn, "DELETE_BEHAVIOUR_EXAMPLE", "BEHAVIOUR_EXAMPLE", exampleId, "SUCCESS", "Example deleted")
            succeed("Behaviour example deleted.", exampleId)
        }
    }

    suspend fun createOrBumpDatasetVersion(
        name: String,
        description: String,
        version: String,
        targetMethod: BehaviourTargetMethod = BehaviourTargetMethod.SFT,
        languageScope: String = "English, Hindi, Hinglish",
        domainMixingValidated: Boolean = false
    ): BehaviourTrainingOperationResult {
        val signedIn = authStateFlow.value as? AuthState.SignedIn
            ?: return fail("Sign in with Google is required to manage behaviour datasets.")
        val ownerId = signedIn.uid
        if (name.trim().length < 3) {
            return fail("Dataset name must be at least 3 characters.")
        }
        if (!version.trim().matches(Regex("""^\d+\.\d+\.\d+$"""))) {
            return fail("Dataset version must follow semver format (e.g., 1.0.0).")
        }

        return mutationMutex.withLock {
            val now = clockMillis()
            val datasetId = "bds_${UUID.randomUUID().toString().take(8)}"
            val record = BehaviourDatasetRecord(
                datasetId = datasetId,
                ownerId = ownerId,
                name = name.trim(),
                description = description.trim().ifBlank { "Curated multilingual behaviour training dataset" },
                version = version.trim(),
                targetMethod = targetMethod,
                languageScope = languageScope.trim().ifBlank { "English, Hindi, Hinglish" },
                domainMixingValidated = domainMixingValidated,
                lifecycleStatus = "ACTIVE",
                exampleCount = 0,
                approvedCount = 0,
                piiBlockedCount = 0,
                createdAt = now,
                updatedAt = now
            )
            dao.upsertDataset(BehaviourDatasetEntity.fromDomain(record))
            logAudit(ownerId, signedIn, "CREATE_BEHAVIOUR_DATASET", "BEHAVIOUR_DATASET", datasetId, "SUCCESS", "Created dataset version ${record.version}")
            succeed("Created behaviour dataset '${record.name}' v${record.version}.", datasetId)
        }
    }

    suspend fun validateAgainstExternalKnowledgeDataset(
        behaviourDatasetId: String,
        externalDataset: DatasetRecord
    ): BehaviourTrainingOperationResult {
        val signedIn = authStateFlow.value as? AuthState.SignedIn
            ?: return fail("Sign in with Google is required.")
        val ds = dao.getDatasetByIdForOwner(behaviourDatasetId, signedIn.uid)?.toDomain()
            ?: return fail("Behaviour dataset not found.")
        return try {
            BehaviourExampleCuratorAndExporter.validateDatasetCompatibility(ds, externalDataset)
            succeed("Dataset schemas validated for cross-dataset composition.", behaviourDatasetId)
        } catch (ex: BehaviourDatasetMixingException) {
            fail(ex.message ?: "Incompatible dataset schemas cannot be mixed.")
        }
    }

    suspend fun deleteDataset(datasetId: String): BehaviourTrainingOperationResult {
        val signedIn = authStateFlow.value as? AuthState.SignedIn
            ?: return fail("Sign in with Google is required to delete behaviour datasets.")
        val ownerId = signedIn.uid
        return mutationMutex.withLock {
            dao.getDatasetByIdForOwner(datasetId, ownerId)
                ?: return@withLock fail("Behaviour dataset not found.")
            dao.deleteExamplesForDataset(datasetId, ownerId)
            dao.deleteDataset(datasetId, ownerId)
            logAudit(ownerId, signedIn, "DELETE_BEHAVIOUR_DATASET", "BEHAVIOUR_DATASET", datasetId, "SUCCESS", "Dataset and owned examples deleted")
            succeed("Behaviour dataset and its examples deleted.", datasetId)
        }
    }

    suspend fun updatePrivacyConsentSettings(settings: BehaviourConsentSettings): BehaviourTrainingOperationResult {
        val signedIn = authStateFlow.value as? AuthState.SignedIn
            ?: return fail("Sign in with Google is required to save training consent settings.")
        val ownerId = signedIn.uid
        return mutationMutex.withLock {
            val cleaned = settings.copy(ownerId = ownerId, updatedAt = clockMillis())
            dao.upsertConsentSettings(BehaviourConsentEntity.fromDomain(cleaned))
            logAudit(
                ownerId,
                signedIn,
                "UPDATE_BEHAVIOUR_CONSENT",
                "CONSENT",
                ownerId,
                "SUCCESS",
                "Updated privacy consent (privateOptIn=${cleaned.allowPrivateConversationTrainingOptIn})"
            )
            succeed("Behaviour privacy & consent preferences updated.")
        }
    }

    suspend fun exportApprovedBehaviourDataset(
        format: BehaviourExportFormat,
        datasetId: String? = null
    ): BehaviourTrainingOperationResult {
        val signedIn = authStateFlow.value as? AuthState.SignedIn
            ?: return fail("Sign in with Google is required. Guest mode cannot export training datasets.")
        val ownerId = signedIn.uid
        return mutationMutex.withLock {
            val now = clockMillis()
            val datasets = dao.getDatasetsForOwnerSync(ownerId).map { it.toDomain() }
            val targetDataset = (datasetId?.let { id -> datasets.firstOrNull { it.datasetId == id } } ?: datasets.firstOrNull())
                ?: ensureActiveDatasetLocked(ownerId, null, now)
            val allOwnerExamples = dao.getExamplesForOwnerSync(ownerId).map { it.toDomain() }
            val datasetScoped = allOwnerExamples.filter { it.datasetId == targetDataset.datasetId }
                .ifEmpty { allOwnerExamples }

            val bundle = BehaviourExampleCuratorAndExporter.exportApprovedExamplesJsonl(
                dataset = targetDataset,
                examples = datasetScoped,
                format = format,
                nowMillis = now
            )
            _uiState.update { it.copy(latestExportBundle = bundle) }
            logAudit(
                ownerId,
                signedIn,
                "EXPORT_BEHAVIOUR_DATASET",
                "BEHAVIOUR_DATASET",
                targetDataset.datasetId,
                if (bundle.recordCount > 0) "SUCCESS" else "BLOCKED",
                "Exported ${bundle.recordCount} examples (${format.name})"
            )
            if (bundle.recordCount == 0) {
                fail("No approved export-eligible examples available for ${format.label}. Review and approve examples first.")
            } else {
                succeed("Prepared ${bundle.recordCount} approved example(s) as ${format.label} (checksum ${bundle.checksumSha256.take(10)}...).", bundle.exportId)
            }
        }
    }

    suspend fun clearAllOwnerData(ownerId: String) {
        mutationMutex.withLock {
            dao.clearFeedbackForOwner(ownerId)
            dao.clearExamplesForOwner(ownerId)
            dao.clearDatasetsForOwner(ownerId)
            dao.clearConsentForOwner(ownerId)
        }
    }

    private suspend fun ensureActiveDatasetLocked(
        ownerId: String,
        requestedId: String?,
        now: Long
    ): BehaviourDatasetRecord {
        if (!requestedId.isNullOrBlank()) {
            dao.getDatasetByIdForOwner(requestedId, ownerId)?.let { return it.toDomain() }
        }
        val existing = dao.getDatasetsForOwnerSync(ownerId)
        if (existing.isNotEmpty()) return existing.first().toDomain()

        val defaultId = "bds_default_$ownerId".take(36)
        val created = BehaviourDatasetRecord(
            datasetId = defaultId,
            ownerId = ownerId,
            name = "Yuzin Core Behaviour Corpus",
            description = "Curated English, Hindi & Hinglish conversational behaviour examples",
            version = "1.0.0",
            targetMethod = BehaviourTargetMethod.SFT,
            languageScope = "English, Hindi, Hinglish",
            domainMixingValidated = false,
            lifecycleStatus = "ACTIVE",
            createdAt = now,
            updatedAt = now
        )
        dao.upsertDataset(BehaviourDatasetEntity.fromDomain(created))
        return created
    }

    private suspend fun recomputeDatasetCountsLocked(ownerId: String, datasetId: String, now: Long) {
        val ds = dao.getDatasetByIdForOwner(datasetId, ownerId)?.toDomain() ?: return
        val examples = dao.getExamplesForOwnerSync(ownerId).filter { it.datasetId == datasetId }.map { it.toDomain() }
        val updated = ds.copy(
            exampleCount = examples.size,
            approvedCount = examples.count { it.reviewStatus == BehaviourReviewStatus.APPROVED && it.exportEligible },
            piiBlockedCount = examples.count { it.piiDetected || it.privacyClassification == PrivacyClassification.RESTRICTED_PII_BLOCKED },
            updatedAt = now
        )
        dao.upsertDataset(BehaviourDatasetEntity.fromDomain(updated))
    }

    private fun inferBehaviourCategory(fb: ConversationFeedbackRecord): BehaviourCategory {
        if (FeedbackIssueType.WRONG_LANGUAGE in fb.reasons) {
            return when (fb.language) {
                "Hindi" -> BehaviourCategory.HINDI_NATURALNESS
                "Hinglish" -> BehaviourCategory.HINGLISH_NATURALNESS
                else -> BehaviourCategory.MULTILINGUAL_SWITCHING
            }
        }
        if (FeedbackIssueType.UNHELPFUL_VOICE_RESPONSE in fb.reasons) return BehaviourCategory.VOICE_FRIENDLY_RESPONSE
        if (FeedbackIssueType.CONTEXT_MISUNDERSTANDING in fb.reasons) return BehaviourCategory.FOLLOW_UP_CONTEXT
        if (FeedbackIssueType.POOR_REASONING in fb.reasons) return BehaviourCategory.REASONING_STEP_BY_STEP
        if (FeedbackIssueType.POOR_TONE in fb.reasons) return BehaviourCategory.FRIENDLY_CONVERSATION
        if (FeedbackIssueType.INCORRECT_ACTION_SUGGESTION in fb.reasons) return BehaviourCategory.ASSISTANT_ACTION_CONFIRMATION
        return when (fb.language) {
            "Hindi" -> BehaviourCategory.HINDI_NATURALNESS
            "Hinglish" -> BehaviourCategory.HINGLISH_NATURALNESS
            else -> BehaviourCategory.CLARITY_AND_EXPLANATION
        }
    }

    private suspend fun logAudit(
        ownerId: String,
        authState: AuthState,
        action: String,
        targetType: String,
        targetId: String,
        outcome: String,
        reason: String
    ) {
        try {
            val role = TrainingSecurityPolicy.resolveRole(authState)
            trainingLabDao.insertAuditEvent(
                TrainingAuditEventEntity(
                    eventId = "baud_${UUID.randomUUID().toString().take(8)}",
                    actorUid = ownerId,
                    actorRole = role.name,
                    action = action,
                    targetType = targetType,
                    targetId = TrainingSecurityPolicy.redactSensitiveText(targetId, 64),
                    outcome = outcome,
                    reason = TrainingSecurityPolicy.redactSensitiveText(reason, 180),
                    timestampMillis = clockMillis()
                )
            )
        } catch (_: Exception) {
        }
    }

    private fun succeed(message: String, id: String? = null): BehaviourTrainingOperationResult {
        _uiState.update { it.copy(lastBanner = message, isLastBannerError = false) }
        return BehaviourTrainingOperationResult(true, message, id)
    }

    private fun fail(message: String): BehaviourTrainingOperationResult {
        _uiState.update { it.copy(lastBanner = message, isLastBannerError = true) }
        return BehaviourTrainingOperationResult(false, message, null)
    }

    private fun resolveOwnerId(auth: AuthState): String {
        return (auth as? AuthState.SignedIn)?.uid ?: "local_user"
    }

    fun shutdown() {
        observerJob.cancel()
        if (ownsScope) {
            scope.cancel()
        }
    }
}
