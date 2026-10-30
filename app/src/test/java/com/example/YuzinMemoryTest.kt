package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.MemoryCertainty
import com.example.data.model.MemoryItem
import com.example.data.model.MemoryLayer
import com.example.data.model.PersonalityProfile
import com.example.data.model.UserProfile
import com.example.domain.ai.PersonalityPromptBuilder
import com.example.domain.memory.ContextualMemoryRetriever
import com.example.domain.memory.MemoryFormationEngine
import com.example.domain.memory.MemoryFormationResult
import com.example.domain.memory.MemoryPrivacyFilter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YuzinMemoryTest {

    private lateinit var db: AppDatabase
    private lateinit var memoryDao: com.example.data.local.MemoryDao

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        memoryDao = db.memoryDao()
    }

    @After
    fun closeDb() {
        db.close()
    }

    @Test
    fun testRoomLayeredMemoryPersistenceAndFiltering() = runBlocking {
        // Save items across different memory layers
        val projectMemory = MemoryItem(
            category = "Project",
            content = "Building Yuzin AI assistant using Jetpack Compose and Room",
            confidence = "Confirmed",
            layer = MemoryLayer.PROJECT.name
        )
        val semanticMemory = MemoryItem(
            category = "Fact",
            content = "User is vegetarian and loves Indian cuisine",
            confidence = "Confirmed",
            layer = MemoryLayer.SEMANTIC.name
        )
        val episodicMemory = MemoryItem(
            category = "Milestone",
            content = "Completed Android security audit on Oct 2026",
            confidence = "Confirmed",
            layer = MemoryLayer.EPISODIC.name
        )
        val interactionMemory = MemoryItem(
            category = "Communication Style",
            content = "User explicitly requested replies in Hinglish",
            confidence = "Confirmed",
            layer = MemoryLayer.INTERACTION.name
        )

        val id1 = memoryDao.insertMemory(projectMemory)
        val id2 = memoryDao.insertMemory(semanticMemory)
        val id3 = memoryDao.insertMemory(episodicMemory)
        val id4 = memoryDao.insertMemory(interactionMemory)

        assertTrue(id1 > 0)
        assertTrue(id2 > 0)
        assertTrue(id3 > 0)
        assertTrue(id4 > 0)

        // Verify total retrieval
        val all = memoryDao.getAllMemories().first()
        assertEquals(4, all.size)

        // Verify layer-specific querying
        val projectMemories = memoryDao.getMemoriesByLayer(MemoryLayer.PROJECT.name).first()
        assertEquals(1, projectMemories.size)
        assertEquals(MemoryLayer.PROJECT.name, projectMemories.first().layer)
        assertEquals("Project", projectMemories.first().category)

        val interactionMemories = memoryDao.getMemoriesByLayer(MemoryLayer.INTERACTION.name).first()
        assertEquals(1, interactionMemories.size)
        assertEquals(MemoryLayer.INTERACTION.name, interactionMemories.first().layer)
    }

    @Test
    fun testConfirmedVsInferredDistinctionInPrompt() {
        val confirmedItem = MemoryItem(
            id = 1,
            category = "Project",
            content = "Building Yuzin companion app in Kotlin",
            confidence = MemoryCertainty.CONFIRMED.displayName,
            layer = MemoryLayer.PROJECT.name
        )
        val inferredItem = MemoryItem(
            id = 2,
            category = "Communication Style",
            content = "Frequently responds in short 2-3 word sentences",
            confidence = MemoryCertainty.INFERRED.displayName,
            layer = MemoryLayer.INTERACTION.name
        )

        val prompt = PersonalityPromptBuilder.buildSystemPrompt(
            profile = UserProfile(userName = "Aarav", memoryEnabled = true),
            personality = PersonalityProfile(),
            memories = listOf(confirmedItem, inferredItem)
        )

        // Verify prompt formatting and tags
        assertTrue(prompt.contains("[CONFIRMED]"))
        assertTrue(prompt.contains("[INFERRED]"))
        assertTrue(prompt.contains("PROJECT MEMORY"))
        assertTrue(prompt.contains("INTERACTION MEMORY"))
        assertTrue(prompt.contains("CRITICAL MEMORY HONESTY RULE"))
        assertTrue(prompt.contains("NEVER treat inferred hints as rigid confirmed facts"))
    }

    @Test
    fun testPrivacyFilterBlocksSensitiveData() {
        // Passwords and API keys must be caught
        assertTrue(MemoryPrivacyFilter.containsSensitiveData("My password is SuperSecretPassword123!"))
        assertTrue(MemoryPrivacyFilter.containsSensitiveData("Use api_key = AIzaSyD98xYz1234567890abcdef"))
        assertTrue(MemoryPrivacyFilter.containsSensitiveData("Bearer eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9"))
        assertTrue(MemoryPrivacyFilter.containsSensitiveData("My credit card is 4532-1234-5678-9010"))
        assertTrue(MemoryPrivacyFilter.containsSensitiveData("Aadhaar card: 1234 5678 9012"))

        // Regular conversation must pass
        assertFalse(MemoryPrivacyFilter.containsSensitiveData("I am building an Android app with Jetpack Compose"))
        assertFalse(MemoryPrivacyFilter.containsSensitiveData("I love eating paneer butter masala"))
        assertFalse(MemoryPrivacyFilter.containsSensitiveData("Talk to me in Hinglish"))

        // MemoryFormationEngine must discard messages containing sensitive information
        val result = MemoryFormationEngine.extractMemoryFromUserMessage(
            userMessage = "My project is secret and my password is Password123!",
            existingMemories = emptyList()
        )
        assertEquals(MemoryFormationResult.Ignored, result)
    }

    @Test
    fun testContextualMemoryRetrievalPositiveAndNegativeInjection() {
        val projectMemory = MemoryItem(
            id = 1,
            category = "Project",
            content = "Building Yuzin AI companion using Room database and Jetpack Compose",
            confidence = "Confirmed",
            layer = MemoryLayer.PROJECT.name
        )
        val foodMemory = MemoryItem(
            id = 2,
            category = "Fact",
            content = "User is vegetarian and prefers spicy food",
            confidence = "Confirmed",
            layer = MemoryLayer.SEMANTIC.name
        )
        val styleMemory = MemoryItem(
            id = 3,
            category = "Communication Style",
            content = "User explicitly requested replies in Hinglish",
            confidence = "Confirmed",
            layer = MemoryLayer.INTERACTION.name
        )

        val allMemories = listOf(projectMemory, foodMemory, styleMemory)

        // 1. Positive Retrieval for technical query
        val techQuery = "What database library should I use for local caching in my app?"
        val retrievedForTech = ContextualMemoryRetriever.retrieveRelevant(
            userPrompt = techQuery,
            allMemories = allMemories
        )

        // Project memory MUST be retrieved for tech question
        assertTrue(retrievedForTech.any { it.id == projectMemory.id })
        // Food memory MUST NOT be injected into a technical database question (Negative injection test)
        assertFalse(retrievedForTech.any { it.id == foodMemory.id })

        // 2. Positive Retrieval for lifestyle query
        val foodQuery = "What should I cook for dinner tonight with vegetables?"
        val retrievedForFood = ContextualMemoryRetriever.retrieveRelevant(
            userPrompt = foodQuery,
            allMemories = allMemories
        )

        // Food memory MUST be retrieved
        assertTrue(retrievedForFood.any { it.id == foodMemory.id })
        // Project memory MUST NOT be injected into dinner discussion (Negative injection test)
        assertFalse(retrievedForFood.any { it.id == projectMemory.id })
    }

    @Test
    fun testConflictResolutionUpdatesExistingMemory() {
        val existingFlutterMemory = MemoryItem(
            id = 10,
            category = "Project",
            content = "Developing mobile app using Flutter",
            confidence = "Confirmed",
            layer = MemoryLayer.PROJECT.name
        )

        // User states stack migration
        val newStatement = "I am developing mobile app using Kotlin Compose now"
        val result = MemoryFormationEngine.extractMemoryFromUserMessage(
            userMessage = newStatement,
            existingMemories = listOf(existingFlutterMemory)
        )

        // Should resolve as an Update to the existing memory, not an uncontrolled duplicate
        assertTrue(result is MemoryFormationResult.UpdateMemory)
        val update = result as MemoryFormationResult.UpdateMemory
        assertEquals(10L, update.existingId)
        assertTrue(update.updated.content.contains("Kotlin Compose", ignoreCase = true))
    }

    @Test
    fun testMemoryDeletionExclusion() = runBlocking {
        val item = MemoryItem(
            category = "Fact",
            content = "Secret dream is to visit Tokyo",
            confidence = "Confirmed",
            layer = MemoryLayer.SEMANTIC.name
        )
        val id = memoryDao.insertMemory(item)

        var list = memoryDao.getAllMemories().first()
        assertEquals(1, list.size)

        // Delete item
        memoryDao.deleteMemoryById(id)

        list = memoryDao.getAllMemories().first()
        assertTrue(list.isEmpty())

        // Prompt built with empty memory contains zero memory references
        val prompt = PersonalityPromptBuilder.buildSystemPrompt(
            profile = UserProfile(userName = "User", memoryEnabled = true),
            personality = PersonalityProfile(),
            memories = list
        )
        assertFalse(prompt.contains("Tokyo"))
        assertTrue(prompt.contains("No prior memories recorded yet"))
    }
}
