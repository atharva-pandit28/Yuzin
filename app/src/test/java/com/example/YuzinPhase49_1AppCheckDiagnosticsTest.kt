package com.example

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.room.Database
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.AuthState
import com.example.data.model.SyncStatusSummary
import com.example.data.model.UserProfile
import com.example.domain.ai.AiDiagnostic
import com.example.domain.ai.AiDiagnosticCode
import com.example.domain.speech.SpeechRecognitionState
import com.example.domain.wake.WakeServiceStatus
import com.example.util.AppCheckRuntimeStatus
import com.example.util.AppCheckStatusTracker
import com.example.util.DiagnosticCheckStatus
import com.example.util.SafeDiagnosticsCollector
import com.example.util.classifyAppCheckErrorCategory
import com.example.util.configureAppCheck
import com.example.util.probeAppCheckTokenStatus
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YuzinPhase49_1AppCheckDiagnosticsTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        FirebaseApp.getApps(app).toList().forEach { try { it.delete() } catch (_: Exception) {} }
        AppCheckStatusTracker.latestStatus = AppCheckRuntimeStatus()
    }

    @After
    fun tearDown() {
        FirebaseApp.getApps(app).toList().forEach { try { it.delete() } catch (_: Exception) {} }
        AppCheckStatusTracker.latestStatus = AppCheckRuntimeStatus()
    }

    @Test
    fun `immutable invariants preserve package ID and Room DB version 16`() {
        assertEquals("com.aistudio.yuzin.kmzrt", BuildConfig.APPLICATION_ID)
        val db = androidx.room.Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            assertEquals(16, db.openHelper.readableDatabase.version)
        } finally {
            db.close()
        }
    }

    @Test
    fun `configureAppCheck populates Firebase project metadata and never leaks intent debug token`() {
        val options = FirebaseOptions.Builder()
            .setApplicationId("1:519376884017:android:e22861719e07cb3da0e010")
            .setApiKey("AIzaSyFakePhase49_1UnitTestKeyOnly0000000")
            .setProjectId("gen-lang-client-0148336519")
            .build()
        val fbApp = FirebaseApp.initializeApp(app, options)
        val syntheticSecret = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
        val intent = Intent().putExtra("FIREBASE_APPCHECK_DEBUG_TOKEN", syntheticSecret)

        configureAppCheck(app, intent)

        val status = AppCheckStatusTracker.latestStatus
        assertTrue(status.firebaseInitialized)
        assertEquals("DEBUG_PROVIDER", status.providerName)
        assertEquals("INTENT_EXTRA", status.tokenSource)
        assertEquals("gen-lang-client-0148336519", status.firebaseProjectId)
        assertTrue(status.firebaseAppIdPresent)
        assertTrue(status.debugTokenProvided)
        assertEquals("NOT_CHECKED", status.tokenAcquisitionState)
        assertFalse(status.safeGuidance().contains(syntheticSecret))
        assertFalse(status.toString().contains(syntheticSecret))

        val stored = app.getSharedPreferences(
            "com.google.firebase.appcheck.debug.store.${fbApp.persistenceKey}",
            Context.MODE_PRIVATE
        ).getString("com.google.firebase.appcheck.debug.DEBUG_SECRET", null)
        assertEquals(syntheticSecret, stored)
    }

    @Test
    fun `AUTO_GENERATED_LOGCAT_UUID and PERSISTED_SECRET provide exact 5-step Console registration guidance`() {
        val autoStatus = AppCheckRuntimeStatus(
            firebaseInitialized = true,
            providerName = "DEBUG_PROVIDER",
            debugTokenProvided = false,
            tokenSource = "AUTO_GENERATED_LOGCAT_UUID"
        )
        val autoGuidance = autoStatus.safeGuidance()
        assertTrue(autoGuidance.contains("DebugAppCheckProvider"))
        assertTrue(autoGuidance.contains("Manage debug tokens"))
        assertTrue(autoGuidance.contains("1)"))
        assertTrue(autoGuidance.contains("5)"))
        assertTrue(autoGuidance.contains("TEST LIVE GEMINI"))

        val persistedStatus = autoStatus.copy(
            debugTokenProvided = true,
            tokenSource = "PERSISTED_SECRET"
        )
        assertTrue(persistedStatus.safeGuidance().contains("Manage debug tokens"))

        val playIntegrityStatus = AppCheckRuntimeStatus(
            firebaseInitialized = true,
            providerName = "PLAY_INTEGRITY_PROVIDER",
            tokenSource = "PLAY_INTEGRITY"
        )
        assertTrue(playIntegrityStatus.safeGuidance().contains("Play Integrity"))
    }

    @Test
    fun `AiDiagnostic appCheckFailure preserves HTTP 403 and includes debug and release guidance`() {
        val diag = AiDiagnostic.appCheckFailure("HTTP 403 Forbidden: App attestation failed")
        assertEquals(AiDiagnosticCode.APP_CHECK_FAILURE, diag.code)
        assertEquals(403, diag.httpStatusCode)
        assertFalse(diag.isLiveVerified)
        assertTrue(diag.actionableGuidance.contains("DebugAppCheckProvider"))
        assertTrue(diag.actionableGuidance.contains("Manage debug tokens"))
        assertTrue(diag.actionableGuidance.contains("Play Integrity"))
        assertTrue(diag.actionableGuidance.contains("reCAPTCHA"))
    }

    @Test
    fun `classifyAppCheckErrorCategory maps known errors safely without leaking payloads`() {
        val rawSecret = "secret-token-value-12345"
        assertEquals(
            "HTTP_403_UNREGISTERED_TOKEN",
            classifyAppCheckErrorCategory(IllegalStateException("403 App attestation failed for $rawSecret"))
        )
        assertEquals(
            "HTTP_429_RATE_LIMITED",
            classifyAppCheckErrorCategory(IllegalStateException("429 Too many requests"))
        )
        assertEquals(
            "TIMEOUT",
            classifyAppCheckErrorCategory(IllegalStateException("Request timed out"))
        )
        assertEquals(
            "NETWORK_ERROR",
            classifyAppCheckErrorCategory(IllegalStateException("Unable to resolve host"))
        )
        assertEquals(
            "PLAY_INTEGRITY_ERROR",
            classifyAppCheckErrorCategory(IllegalStateException("Play Integrity check failed"))
        )
        assertEquals(
            "RECAPTCHA_ERROR",
            classifyAppCheckErrorCategory(IllegalStateException("reCAPTCHA token invalid"))
        )
        val fallback = classifyAppCheckErrorCategory(IllegalStateException("weird $rawSecret"))
        assertEquals("TOKEN_EXCHANGE_FAILED", fallback)
        assertFalse(fallback.contains(rawSecret))
    }

    @Test
    fun `probeAppCheckTokenStatus reports NO_FIREBASE_APP cleanly when Firebase is uninitialized`() = runBlocking {
        val status = probeAppCheckTokenStatus(app, timeoutMs = 1_000L)
        assertFalse(status.firebaseInitialized)
        assertEquals("NO_FIREBASE_APP", status.tokenAcquisitionState)
        assertEquals("NO_FIREBASE_APP", status.tokenAcquisitionError)
    }

    @Test
    fun `SafeDiagnostics flags TOKEN_FAILED as ACTION_REQUIRED and renders safe App Check fields`() {
        AppCheckStatusTracker.latestStatus = AppCheckRuntimeStatus(
            firebaseInitialized = true,
            providerName = "DEBUG_PROVIDER",
            debugTokenProvided = false,
            tokenSource = "AUTO_GENERATED_LOGCAT_UUID",
            firebaseProjectId = "gen-lang-client-0148336519",
            firebaseAppIdPresent = true,
            tokenAcquisitionState = "TOKEN_FAILED",
            tokenAcquisitionError = "HTTP_403_UNREGISTERED_TOKEN"
        )

        val snapshot = SafeDiagnosticsCollector.collect(
            context = app,
            profile = UserProfile(userName = "Test", ttsEngineMode = "DEVICE_SYSTEM"),
            authState = AuthState.Guest,
            syncSummary = SyncStatusSummary(),
            syncConflictCount = 0,
            isNetworkOnline = true,
            speechState = SpeechRecognitionState.Idle,
            wakeStatus = WakeServiceStatus.DISABLED,
            pendingRemindersCount = 0,
            activeTimersCount = 0,
            lastErrorCategory = "NONE",
            lastErrorTimestampMillis = null
        )

        val fbCheck = snapshot.checks.first { it.id == "firebase_init" }
        assertEquals(DiagnosticCheckStatus.ACTION_REQUIRED, fbCheck.status)
        assertTrue(fbCheck.summary.contains("HTTP_403_UNREGISTERED_TOKEN"))
        assertTrue(fbCheck.guidance.contains("Manage debug tokens"))

        val report = snapshot.formatHumanReadableReport()
        assertTrue(report.contains("Project=gen-lang-client-0148336519"))
        assertTrue(report.contains("AppIdPresent=true"))
        assertTrue(report.contains("App Check Token Exchange: TOKEN_FAILED (Error=HTTP_403_UNREGISTERED_TOKEN)"))
    }
}
