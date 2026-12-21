package com.example

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.MemoryItem
import com.example.data.model.UserTask
import com.example.domain.assistant.PersonalGoal
import com.example.domain.assistant.SmartTaskManager
import com.example.domain.assistant.TaskPriority
import com.example.domain.conversation.EmotionAnalysisResult
import com.example.domain.conversation.EmotionAssessmentState
import com.example.domain.conversation.EmotionCategory
import com.example.domain.personalization.GoalHabitKind
import com.example.domain.personalization.PersonalizationFeedbackKind
import com.example.domain.personalization.PersonalizationIntelligenceCoordinator
import com.example.domain.personalization.PersonalizedRecallAndFeedback
import com.example.domain.personalization.PreferenceCategory
import com.example.domain.personalization.PreferenceLearningEngine
import com.example.domain.personalization.PreferenceProvenance
import com.example.domain.personalization.ProactiveGovernanceEngine
import com.example.domain.personalization.ProactiveGovernancePrefs
import com.example.domain.specialized.SpecializedCapabilityRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YuzinPhase46PersonalizationTest {

    @Test
    fun roomSchemaPreservedAt16AndRegistryExtendsTo27() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).allowMainThreadQueries().build()
        try {
            assertEquals(16, db.openHelper.readableDatabase.version)
        } finally {
            db.close()
        }
        assertEquals(12, SpecializedCapabilityRegistry.buildSnapshot().size)
        assertEquals(21, SpecializedCapabilityRegistry.buildExtendedSnapshot().size)
        assertEquals(27, SpecializedCapabilityRegistry.buildPhase46ExtendedSnapshot().size)
    }

    @Test
    fun preferenceLearningBlocksTemporarySensitiveAndWeakOverwrites() {
        val now = 1_760_000_000_000L
        val tmp = PreferenceLearningEngine.evaluateUpdate(
            "u1", PreferenceCategory.RESPONSE_LENGTH, "len", "short",
            PreferenceProvenance.TEMPORARY_INSTRUCTION, emptyList(), now
        )
        assertFalse(tmp.saved)

        val inferred = PreferenceLearningEngine.evaluateUpdate(
            "u1", PreferenceCategory.RESPONSE_LENGTH, "len", "concise",
            PreferenceProvenance.REPEATED_BEHAVIOR, emptyList(), now
        )
        assertTrue(inferred.saved)
        assertFalse(inferred.record!!.confirmedByUser)
        assertTrue(inferred.requiresUserConfirmation)

        val explicit = PreferenceLearningEngine.evaluateUpdate(
            "u1", PreferenceCategory.LANGUAGE, "lang", "Hinglish",
            PreferenceProvenance.EXPLICITLY_STATED, emptyList(), now
        )
        assertTrue(explicit.saved)
        assertTrue(explicit.record!!.confirmedByUser)

        val weakOverwrite = PreferenceLearningEngine.evaluateUpdate(
            "u1", PreferenceCategory.LANGUAGE, "lang", "French",
            PreferenceProvenance.UNCERTAIN_INFERENCE, listOf(explicit.record!!), now
        )
        assertFalse(weakOverwrite.saved)
        assertTrue(weakOverwrite.requiresUserConfirmation)

        val sensitive = PreferenceLearningEngine.evaluateUpdate(
            "u1", PreferenceCategory.COMMUNICATION, "health", "my diagnosis is diabetes",
            PreferenceProvenance.EXPLICITLY_STATED, emptyList(), now, explicitSensitiveConsent = false
        )
        assertFalse(sensitive.saved)

        val cred = PreferenceLearningEngine.evaluateUpdate(
            "u1", PreferenceCategory.COMMUNICATION, "key", "sk-1234567890abcdef1234",
            PreferenceProvenance.EXPLICITLY_STATED, emptyList(), now
        )
        assertFalse(cred.saved)
    }

    @Test
    fun currentTurnOverrideAndCautiousEmotionIntegrationWork() {
        val now = 1_760_000_000_000L
        val stored = PreferenceLearningEngine.evaluateUpdate(
            "u1", PreferenceCategory.RESPONSE_LENGTH, "l", "detailed",
            PreferenceProvenance.EXPLICITLY_STATED, emptyList(), now
        ).record!!
        val emotion = EmotionAnalysisResult(
            primaryEmotion = EmotionCategory.FRUSTRATED_ANNOYED,
            assessmentState = EmotionAssessmentState.CLEAR_EMOTION,
            confidence = 0.8f
        )
        val plan = PreferenceLearningEngine.buildCommunicationPlan(
            ownerId = "u1",
            preferences = listOf(stored),
            currentMessageOverride = PreferenceLearningEngine.extractTemporaryOverride("Keep it short in Hindi"),
            emotion = emotion,
            isVoiceOutput = true
        )
        assertTrue(plan.overriddenByCurrentMessage)
        assertEquals("concise", plan.effectiveLength)
        assertEquals("Hindi", plan.languageHint)
        assertEquals("spoken_plain", plan.formattingStyle)
        assertTrue(plan.emotionInterpretationCautious)
        assertTrue(plan.empathyNote.contains("uncertain", ignoreCase = true))
    }

    @Test
    fun proactiveGovernanceEnforcesQuietHoursDismissSnoozeCapAndOwnerIsolation() {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 14)
            set(Calendar.MINUTE, 0)
        }
        val now = cal.timeInMillis
        val task = UserTask(id = 1L, title = "Submit report", dueTimeEpochMillis = now - 3600_000L, ownerId = "owner_a", cloudId = "c1")
        val foreignTask = UserTask(id = 2L, title = "Foreign task", dueTimeEpochMillis = now - 3600_000L, ownerId = "owner_b", cloudId = "c2")
        val rich = SmartTaskManager.enrichTasks(listOf(task, foreignTask), emptyMap(), "owner_a", now)
        val goals = listOf(PersonalGoal(id = "g1", ownerId = "owner_a", title = "Ship v2"))
        val prefs = ProactiveGovernancePrefs(enabled = true, maxSuggestionsPerDay = 1, quietHoursEnabled = true, quietStartHour = 22, quietEndHour = 7)

        val (active, _) = ProactiveGovernanceEngine.generateGovernedSuggestions(
            "owner_a", rich, goals, emptyList(), emptyList(), prefs, emptySet(), emptyMap(), now
        )
        assertTrue(active.none { it.title.contains("Foreign task") })
        assertEquals(1, active.count { it.suppressedReason == null })

        val ovId = active.first { it.suppressedReason == null }.id
        val (dismissed, _) = ProactiveGovernanceEngine.generateGovernedSuggestions(
            "owner_a", rich, goals, emptyList(), emptyList(), prefs, setOf(ovId), emptyMap(), now
        )
        assertTrue(dismissed.first { it.id == ovId }.dismissed)

        val (snoozed, _) = ProactiveGovernanceEngine.generateGovernedSuggestions(
            "owner_a", rich, goals, emptyList(), emptyList(), prefs, emptySet(), mapOf(ovId to now + 3600_000L), now
        )
        assertEquals("Snoozed by user", snoozed.first { it.id == ovId }.suppressedReason)

        val quietCal = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 23) }.timeInMillis
        val (quietList, _) = ProactiveGovernanceEngine.generateGovernedSuggestions(
            "owner_a", rich, goals, emptyList(), emptyList(), prefs, emptySet(), emptyMap(), quietCal
        )
        assertTrue(quietList.all { it.suppressedReason != null })
    }

    @Test
    fun recallDedupConflictOutdatedAndOwnerIsolationWork() {
        val now = 1_760_000_000_000L
        val res = PersonalizedRecallAndFeedback.rankMemories(
            ownerId = "u1",
            query = "android compose",
            memories = listOf(
                MemoryItem(id = 1, ownerId = "u1", category = "Style", layer = "INTERACTION", content = "Short answers", confidence = "Confirmed", timestamp = now),
                MemoryItem(id = 2, ownerId = "u1", category = "Style", layer = "INTERACTION", content = "Detailed essays", confidence = "Confirmed", timestamp = now - 5000),
                MemoryItem(id = 3, ownerId = "u1", category = "Project", layer = "PROJECT", content = "Android Compose app", confidence = "Confirmed", timestamp = now - 200L * 86400_000L),
                MemoryItem(id = 4, ownerId = "u1", category = "Project", layer = "PROJECT", content = "Android Compose app", confidence = "Confirmed", timestamp = now - 201L * 86400_000L),
                MemoryItem(id = 5, ownerId = "other", category = "Project", layer = "PROJECT", content = "Foreign Android Compose", confidence = "Confirmed", timestamp = now)
            ),
            nowMillis = now
        )
        assertEquals(1, res.suppressedDuplicateCount)
        assertTrue(res.conflictsDetected.isNotEmpty())
        assertTrue(res.outdatedIds.isNotEmpty())
        assertFalse(res.semanticEmbeddingsConfigured)
        assertTrue(res.rankedMemories.none { it.ownerId == "other" })
    }

    @Test
    fun coordinatorFeedbackLeakageIsolationGoalsAndEvalsWork() {
        val coord = PersonalizationIntelligenceCoordinator()
        coord.upsertGoalOrCommitment("owner_a", GoalHabitKind.LEARNING_OBJECTIVE, "Master Compose navigation")
        coord.refresh("owner_a")
        val hashA = coord.diagnostics.value.ownerIdHash
        assertEquals(1, coord.diagnostics.value.trackedGoalsCount)
        assertFalse(coord.diagnostics.value.duplicateMemoryStoreCreated)
        assertFalse(coord.diagnostics.value.modelWeightsModified)
        assertFalse(coord.diagnostics.value.privateConversationTrainingEnabled)
        assertEquals(27, coord.diagnostics.value.extendedCapabilitiesCount)

        coord.refresh("owner_b")
        assertNotEquals(hashA, coord.diagnostics.value.ownerIdHash)
        assertEquals(0, coord.diagnostics.value.trackedGoalsCount)

        val blocked = coord.submitFeedback("owner_a", PersonalizationFeedbackKind.TOO_BRIEF, split = "held_out")
        assertFalse(blocked.accepted)

        val accepted = coord.submitFeedback("owner_a", PersonalizationFeedbackKind.TOO_DETAILED, split = "production")
        assertTrue(accepted.accepted)
        assertEquals("concise", accepted.updatedPreference?.value)

        val (dev, held) = coord.runEvaluations()
        assertEquals(dev.totalCases, dev.passedCases)
        assertEquals(held.totalCases, held.passedCases)
    }
}
