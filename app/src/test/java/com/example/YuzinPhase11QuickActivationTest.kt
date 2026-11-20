package com.example

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Looper
import android.service.quicksettings.Tile
import android.speech.RecognitionListener
import android.speech.SpeechRecognizer
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.UserProfile
import com.example.data.repository.YuzinRepository
import com.example.domain.proactive.ReminderReceiver
import com.example.domain.speech.RecognizerHandle
import com.example.domain.speech.SpeechRecognitionService
import com.example.domain.speech.SpeechRecognitionState
import com.example.domain.speech.SpeechRecognizerAdapter
import com.example.domain.wake.QuickActivationHelper
import com.example.domain.wake.QuickActivationReceiver
import com.example.domain.wake.WakePhraseDetector
import com.example.domain.wake.WakePhraseManager
import com.example.domain.wake.WakePhraseService
import com.example.domain.wake.WakeServiceStatus
import com.example.domain.wake.YuzinQuickTileService
import com.example.ui.viewmodel.YuzinViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.Executors

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YuzinPhase11QuickActivationTest {

    private lateinit var app: Application
    private lateinit var repository: YuzinRepository
    private val createdViewModels = mutableListOf<YuzinViewModel>()

    private class CountingFakeRecognizerAdapter(
        var permissionGranted: Boolean = true,
        var available: Boolean = true
    ) : SpeechRecognizerAdapter {
        var createCount = 0
        var startCount = 0
        var cancelCount = 0
        var destroyCount = 0
        var lastListener: RecognitionListener? = null

        override fun isRecognitionAvailable(): Boolean = available
        override fun hasRecordAudioPermission(): Boolean = permissionGranted

        override fun createRecognizer(listener: RecognitionListener): RecognizerHandle {
            createCount++
            lastListener = listener
            return object : RecognizerHandle {
                override fun startListening(intent: Intent) {
                    startCount++
                }

                override fun stopListening() {}
                override fun cancel() {
                    cancelCount++
                }

                override fun destroy() {
                    destroyCount++
                }
            }
        }
    }

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        WakePhraseManager.resetForTest(app)
        QuickActivationHelper.cancelShortcutNotification(app)
        Shadows.shadowOf(app).grantPermissions(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.POST_NOTIFICATIONS
        )
        val executor = Executors.newSingleThreadExecutor()
        try {
            executor.submit { AppDatabase.getInstance(app).clearAllTables() }.get()
        } finally {
            executor.shutdown()
        }
        repository = YuzinRepository(AppDatabase.getInstance(app))
    }

    @After
    fun tearDown() {
        createdViewModels.forEach { vm ->
            try {
                vm.speechService.shutdown()
                vm.ttsService.shutdown()
            } catch (_: Exception) {}
        }
        createdViewModels.clear()
        WakePhraseManager.resetForTest(app)
        QuickActivationHelper.cancelShortcutNotification(app)
        com.google.firebase.FirebaseApp.getApps(app).toList().forEach { firebaseApp ->
            try {
                firebaseApp.delete()
            } catch (_: Exception) {}
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun drainMain(advanceMs: Long = 0L) {
        if (advanceMs > 0L) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(advanceMs))
        } else {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private suspend fun waitUntil(timeoutMs: Long = 5000L, condition: suspend () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            drainMain()
            if (condition()) return
            Thread.sleep(25L)
        }
        drainMain()
        assertTrue("Condition timed out after ${timeoutMs}ms", condition())
    }

    // =========================================================================
    // 1. Home screen shortcut intent + direct Voice Conversation launch
    // =========================================================================

    @Test
    fun test01_homeScreenShortcutBuildsTalkToYuzinIntentAndLaunchesVoiceMode() = runBlocking {
        val shortcutInfo = QuickActivationHelper.buildTalkShortcutInfo(app)
        assertEquals(QuickActivationHelper.SHORTCUT_ID_TALK, shortcutInfo.id)
        assertEquals("Talk to Yuzin", shortcutInfo.shortLabel.toString())
        assertEquals(QuickActivationHelper.ACTION_TALK_TO_YUZIN, shortcutInfo.intent.action)

        val speechAdapter = CountingFakeRecognizerAdapter(permissionGranted = true)
        val vm = YuzinViewModel(app)
        createdViewModels.add(vm)
        vm.installVoiceServicesForTest(
            SpeechRecognitionService(app, speechAdapter),
            vm.ttsService
        )
        waitUntil { vm.currentSessionId.value.isNotBlank() }

        // Even when onboarding wasn't completed, Talk to Yuzin enters Voice Conversation Mode directly
        vm.handleQuickActivationIntent(QuickActivationHelper.ACTION_TALK_TO_YUZIN)
        assertTrue(vm.bypassOnboardingForVoiceEntry.value)
        assertTrue(vm.userProfile.value.voiceConversationEnabled)
        // Must NOT start listening before app reaches foreground
        assertEquals(0, speechAdapter.startCount)

        // Foreground reached with permission -> starts listening once
        vm.onAppForegrounded(hasMicPermission = true)
        waitUntil { speechAdapter.startCount == 1 }
        assertTrue(vm.speechState.value is SpeechRecognitionState.Starting)
    }

    // =========================================================================
    // 2. Notification actions (Active mic FGS + Optional shortcut notification)
    // =========================================================================

    @Test
    fun test02_persistentNotificationActionsRespectPermissionAndStopListening() = runBlocking {
        // Active foreground service notification identifies microphone usage and carries all 3 actions
        val serviceController = Robolectric.buildService(
            WakePhraseService::class.java,
            Intent(app, WakePhraseService::class.java).apply {
                action = WakePhraseService.ACTION_START_LISTENING
            }
        ).create().startCommand(0, 1)
        val service = serviceController.get()
        val fgsNotif = service.buildForegroundNotification()
        assertTrue(
            fgsNotif.extras.getString(Notification.EXTRA_TITLE)?.contains("microphone", ignoreCase = true) == true
        )
        assertEquals(
            listOf("Talk to Yuzin", "Open Chat", "Stop Listening"),
            fgsNotif.actions.map { it.title.toString() }
        )
        serviceController.destroy()
        WakePhraseService.isServiceRunning.set(false)

        // Optional persistent shortcut notification respects POST_NOTIFICATIONS permission
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        Shadows.shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val deniedPosted = QuickActivationHelper.syncShortcutNotification(
            app,
            UserProfile(notificationShortcutEnabled = true)
        )
        assertFalse("Must not post persistent notification without POST_NOTIFICATIONS", deniedPosted)
        assertNull(Shadows.shadowOf(nm).getNotification(QuickActivationHelper.SHORTCUT_NOTIFICATION_ID))

        // Granted + enabled posts shortcut notification with all 3 actions and honest Mic Off state
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val grantedPosted = QuickActivationHelper.syncShortcutNotification(
            app,
            UserProfile(notificationShortcutEnabled = true)
        )
        assertTrue(grantedPosted)
        val shortcutNotif = Shadows.shadowOf(nm).getNotification(QuickActivationHelper.SHORTCUT_NOTIFICATION_ID)!!
        assertTrue(shortcutNotif.extras.getString(Notification.EXTRA_TITLE)!!.contains("Microphone Off"))
        assertEquals(
            listOf("Talk to Yuzin", "Open Chat", "Stop Listening"),
            shortcutNotif.actions.map { it.title.toString() }
        )

        // Handling Stop Listening broadcast persists opt-out and cancels active/shortcut state
        repository.saveUserProfile(
            UserProfile(
                wakeWordEnabled = true,
                backgroundListeningEnabled = true,
                notificationShortcutEnabled = true
            )
        )
        WakePhraseManager.updateStatus(WakeServiceStatus.LISTENING)
        val receiver = QuickActivationReceiver()
        receiver.onReceive(
            app,
            Intent(app, QuickActivationReceiver::class.java).apply {
                action = QuickActivationHelper.ACTION_STOP_ALL_LISTENING
            }
        )
        waitUntil {
            val p = repository.getUserProfileSync()
            !p.wakeWordEnabled && !p.backgroundListeningEnabled
        }
        assertTrue(WakePhraseManager.isUserExplicitlyStopped(app))
        assertEquals(WakeServiceStatus.DISABLED, WakePhraseManager.status.value)
    }

    // =========================================================================
    // 3. Quick Settings Tile lifecycle & honest state
    // =========================================================================

    @Test
    fun test03_quickSettingsTileLifecycleReflectsStateAndHandlesClicks(): Unit = runBlocking {
        val controller = Robolectric.buildService(YuzinQuickTileService::class.java)
        val tileService = controller.create().get()
        // Provide a mockable/real Robolectric Shadow Tile if attached, or verify Robolectric tile attachment
        val tile = tileService.qsTile
        if (tile != null) {
            // Initially inactive
            tileService.onStartListening()
            assertEquals(Tile.STATE_INACTIVE, tile.state)
            assertEquals("Talk to Yuzin", tile.label.toString())

            // When active listening + mic permission granted -> STATE_ACTIVE
            WakePhraseManager.updateStatus(WakeServiceStatus.LISTENING)
            tileService.onStartListening()
            assertEquals(Tile.STATE_ACTIVE, tile.state)
            assertEquals("Yuzin Listening", tile.label.toString())

            // Clicking active tile stops listening and marks explicit stop
            tileService.onClick()
            assertEquals(WakeServiceStatus.DISABLED, WakePhraseManager.status.value)
            assertTrue(WakePhraseManager.isUserExplicitlyStopped(app))
            assertEquals(Tile.STATE_INACTIVE, tile.state)

            // Clicking inactive tile triggers Talk to Yuzin launch without claiming permission bypass
            tileService.onClick()
            val started = Shadows.shadowOf(app).nextStartedActivity
            assertNotNull("Tile tap when inactive must open MainActivity voice entry", started)
            assertEquals(QuickActivationHelper.ACTION_TALK_TO_YUZIN, started.action)
        } else {
            // Verify onClick still works cleanly even without attached system tile binder
            WakePhraseManager.updateStatus(WakeServiceStatus.LISTENING)
            tileService.onClick()
            assertEquals(WakeServiceStatus.DISABLED, WakePhraseManager.status.value)
            assertTrue(WakePhraseManager.isUserExplicitlyStopped(app))
        }
    }

    // =========================================================================
    // 4 & 10. Auto-listen preference, background/foreground, and no duplicate rotation sessions
    // =========================================================================

    @Test
    fun test04_autoListenDefaultsOffRespectsForegroundBackgroundAndPreventsDuplicates() = runBlocking {
        val defaults = UserProfile()
        assertFalse("autoListenOnOpen must default OFF", defaults.autoListenOnOpen)
        assertFalse("notificationShortcutEnabled must default OFF", defaults.notificationShortcutEnabled)
        assertFalse("backgroundListeningEnabled must default OFF", defaults.backgroundListeningEnabled)
        assertFalse("wakeWordEnabled must default OFF", defaults.wakeWordEnabled)

        val speechAdapter = CountingFakeRecognizerAdapter(permissionGranted = true)
        val vm = YuzinViewModel(app)
        createdViewModels.add(vm)
        vm.installVoiceServicesForTest(
            SpeechRecognitionService(app, speechAdapter),
            vm.ttsService
        )
        waitUntil { vm.currentSessionId.value.isNotBlank() }

        // Default OFF: foregrounding must NOT auto-listen
        vm.onAppForegrounded(hasMicPermission = true)
        drainMain(100L)
        assertEquals(0, speechAdapter.startCount)

        // Enable auto-listen: foreground starts exactly ONE session
        vm.setAutoListenOnOpen(true)
        vm.onAppForegrounded(hasMicPermission = true)
        waitUntil { speechAdapter.startCount == 1 }

        // Repeated onResume / recomposition / config-change recreation in same foreground does NOT start another
        vm.onAppForegrounded(hasMicPermission = true)
        drainMain(100L)
        assertEquals("Re-foregrounding without backgrounding must not duplicate sessions", 1, speechAdapter.startCount)

        // App backgrounds -> pauses/cancels recognition
        vm.onAppBackgrounded()
        drainMain()
        assertEquals(SpeechRecognitionState.Idle, vm.speechState.value)

        // Returning to foreground after real backgrounding allows a fresh session
        vm.onAppForegrounded(hasMicPermission = true)
        waitUntil { speechAdapter.startCount == 2 }
    }

    // =========================================================================
    // 5. Permission denied behavior
    // =========================================================================

    @Test
    fun test05_permissionDeniedNeverStartsServiceOrRecognizerAndGuidesUser() = runBlocking {
        Shadows.shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO)
        assertEquals(
            PackageManager.PERMISSION_DENIED,
            app.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
        )

        // Starting background WakePhraseService without mic permission fails cleanly
        val started = WakePhraseManager.startWakeService(app, userInitiated = true)
        assertFalse(started)
        assertEquals(WakeServiceStatus.PERMISSION_MISSING, WakePhraseManager.status.value)
        assertNull(Shadows.shadowOf(app).nextStartedService)

        val speechAdapter = CountingFakeRecognizerAdapter(permissionGranted = false)
        val vm = YuzinViewModel(app)
        createdViewModels.add(vm)
        vm.installVoiceServicesForTest(
            SpeechRecognitionService(app, speechAdapter),
            vm.ttsService
        )
        waitUntil { vm.currentSessionId.value.isNotBlank() }

        vm.setAutoListenOnOpen(true)
        vm.onAppForegrounded(hasMicPermission = false)
        drainMain(100L)
        assertEquals("Recognizer must never start without mic permission", 0, speechAdapter.startCount)

        vm.onMicrophonePermissionResult(granted = false, shouldShowRationale = false)
        drainMain()
        assertTrue(vm.micPermissionDeniedPermanently.value)
        assertTrue(vm.errorMessage.value?.contains("Settings", ignoreCase = true) == true)
    }

    // =========================================================================
    // 6 & 7. Service start, stop, and duplicate service prevention
    // =========================================================================

    @Test
    fun test06_07_serviceStartStopAndDuplicatePrevention(): Unit = runBlocking {
        // First start dispatches foreground service intent
        val started1 = WakePhraseManager.startWakeService(app, userInitiated = true)
        assertTrue(started1)
        assertEquals(WakeServiceStatus.STARTING, WakePhraseManager.status.value)
        val firstIntent = Shadows.shadowOf(app).nextStartedService
        assertNotNull(firstIntent)
        assertEquals(WakePhraseService.ACTION_START_LISTENING, firstIntent.action)

        // Start real service lifecycle via Robolectric
        val controller = Robolectric.buildService(WakePhraseService::class.java, firstIntent).create()
        val startResult = controller.get().onStartCommand(firstIntent, 0, 1)
        assertEquals("Service must use START_NOT_STICKY for battery/privacy", Service.START_NOT_STICKY, startResult)
        assertTrue(WakePhraseService.isServiceRunning.get())
        assertEquals(WakeServiceStatus.LISTENING, WakePhraseManager.status.value)

        // Clear shadow queue & attempt duplicate start -> prevented cleanly!
        val startedDup = WakePhraseManager.startWakeService(app, userInitiated = true)
        assertTrue(startedDup)
        assertNull(
            "Duplicate service start must not dispatch another startService Intent while already running",
            Shadows.shadowOf(app).nextStartedService
        )

        // Stop service cleanly
        WakePhraseManager.stopWakeService(app, explicitUserStop = true)
        assertFalse(WakePhraseService.isServiceRunning.get())
        assertEquals(WakeServiceStatus.DISABLED, WakePhraseManager.status.value)
        assertTrue(WakePhraseManager.isUserExplicitlyStopped(app))
        controller.destroy()
    }

    // =========================================================================
    // 8. Custom wake phrase persistence & matching (keeping Yuzin product identity)
    // =========================================================================

    @Test
    fun test08_customWakePhraseAndNicknamePersistAcrossDatabaseReopen() = runBlocking {
        assertTrue(WakePhraseDetector.isWakePhraseMatch("Hey Buddy what time is it", nickname = "Buddy", customWakePhrase = "Hey Buddy"))
        assertTrue("Default Yuzin product wake name must stay supported", WakePhraseDetector.isWakePhraseMatch("Hey Yuzin hello", nickname = "Buddy", customWakePhrase = "Hey Buddy"))
        assertEquals("what time is it", WakePhraseDetector.extractTrailingCommand("Hey Buddy, what time is it", "Buddy", "Hey Buddy"))
        assertEquals("Yuzin", app.getString(R.string.app_name))

        val dbFile = File(app.filesDir, "yuzin_phase11_prefs_test.db")
        if (dbFile.exists()) dbFile.delete()

        val db1 = Room.databaseBuilder(app, AppDatabase::class.java, dbFile.name)
            .addMigrations(
                AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4,
                AppDatabase.MIGRATION_4_5, AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7,
                AppDatabase.MIGRATION_7_8, AppDatabase.MIGRATION_8_9, AppDatabase.MIGRATION_9_10
            )
            .allowMainThreadQueries()
            .build()
        val repo1 = YuzinRepository(db1)
        repo1.saveUserProfile(
            UserProfile(
                aiNickname = "Buddy",
                wakeWordPhrase = "Hey Buddy",
                wakeWordEnabled = true,
                autoListenOnOpen = true,
                notificationShortcutEnabled = true,
                backgroundListeningEnabled = false
            )
        )
        db1.close()

        val db2 = Room.databaseBuilder(app, AppDatabase::class.java, dbFile.name)
            .addMigrations(
                AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4,
                AppDatabase.MIGRATION_4_5, AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7,
                AppDatabase.MIGRATION_7_8, AppDatabase.MIGRATION_8_9, AppDatabase.MIGRATION_9_10
            )
            .allowMainThreadQueries()
            .build()
        try {
            val loaded = YuzinRepository(db2).getUserProfileSync()
            assertEquals("Buddy", loaded.aiNickname)
            assertEquals("Hey Buddy", loaded.wakeWordPhrase)
            assertTrue(loaded.wakeWordEnabled)
            assertTrue(loaded.autoListenOnOpen)
            assertTrue(loaded.notificationShortcutEnabled)
            assertFalse(loaded.backgroundListeningEnabled)
        } finally {
            db2.close()
            dbFile.delete()
        }
    }

    // =========================================================================
    // 9. User disabling listening never silently restarts
    // =========================================================================

    @Test
    fun test09_userDisablingListeningNeverSilentlyRestarts() = runBlocking {
        val vm = YuzinViewModel(app)
        createdViewModels.add(vm)
        waitUntil { vm.currentSessionId.value.isNotBlank() }

        // User explicitly enables background listening, then stops immediately
        vm.setBackgroundListeningEnabled(true)
        drainMain()
        assertNotNull(Shadows.shadowOf(app).nextStartedService)

        vm.stopAllListeningImmediately()
        waitUntil { !repository.getUserProfileSync().backgroundListeningEnabled }
        assertFalse(vm.userProfile.value.wakeWordEnabled)
        assertFalse(vm.userProfile.value.backgroundListeningEnabled)
        assertTrue(WakePhraseManager.isUserExplicitlyStopped(app))

        // Null-intent restart attempt (e.g. OS recreation) refuses to listen
        val serviceController = Robolectric.buildService(WakePhraseService::class.java).create()
        val stickyRes = serviceController.get().onStartCommand(null, 0, 2)
        assertEquals(Service.START_NOT_STICKY, stickyRes)
        assertFalse(WakePhraseService.isServiceRunning.get())
        assertEquals(WakeServiceStatus.DISABLED, WakePhraseManager.status.value)
        serviceController.destroy()

        // Non-user start attempt refuses to restart while explicitly stopped
        assertFalse(WakePhraseManager.startWakeService(app, userInitiated = false))
        assertNull(Shadows.shadowOf(app).nextStartedService)

        // Foregrounding also must NOT restart background listening
        vm.onAppForegrounded(hasMicPermission = true)
        drainMain(100L)
        assertNull(Shadows.shadowOf(app).nextStartedService)
    }

    // =========================================================================
    // 11. Process/Activity recreation & Device reboot handling
    // =========================================================================

    @Test
    fun test11_activityRecreationAndBootCompletedRespectAndroid14Restrictions() = runBlocking {
        // Activity recreation with savedInstanceState != null must NOT replay shortcut intent
        val shortcutLaunch = QuickActivationHelper.createTalkToYuzinIntent(app)
        val activityController = Robolectric.buildActivity(MainActivity::class.java, shortcutLaunch)
        val savedBundle = Bundle().apply { putBoolean("recreated", true) }
        activityController.create(savedBundle).resume()
        drainMain(150L)
        val activity = activityController.get()
        val recreatedVm = androidx.lifecycle.ViewModelProvider(activity)[YuzinViewModel::class.java]
        assertFalse(
            "Activity recreation with savedInstanceState != null must NOT replay Talk-to-Yuzin shortcut intent",
            recreatedVm.bypassOnboardingForVoiceEntry.value
        )
        assertEquals(SpeechRecognitionState.Idle, recreatedVm.speechState.value)
        activityController.pause().stop().destroy()

        // Device reboot when user opted into backgroundListening + notificationShortcut:
        // Android 14+ (SDK 36) MUST NOT call startForegroundService from BOOT_COMPLETED;
        // instead sets REQUIRES_FOREGROUND_RESUME and posts a tap-to-resume shortcut notification.
        WakePhraseManager.resetForTest(app)
        repository.saveUserProfile(
            UserProfile(
                wakeWordEnabled = true,
                backgroundListeningEnabled = true,
                notificationShortcutEnabled = true
            )
        )
        val bootReceiver = ReminderReceiver()
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        bootReceiver.onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        waitUntil {
            WakePhraseManager.status.value == WakeServiceStatus.REQUIRES_FOREGROUND_RESUME &&
                Shadows.shadowOf(nm).getNotification(QuickActivationHelper.SHORTCUT_NOTIFICATION_ID) != null
        }
        assertNull(
            "Android 14+ BOOT_COMPLETED must never attempt illegal microphone FGS start",
            Shadows.shadowOf(app).nextStartedService
        )
        val rebootNotif = Shadows.shadowOf(nm).getNotification(QuickActivationHelper.SHORTCUT_NOTIFICATION_ID)
        assertNotNull("Reboot with notificationShortcutEnabled should restore quick access notification", rebootNotif)
        assertTrue(rebootNotif!!.extras.getString(Notification.EXTRA_TITLE)!!.contains("resume mic", ignoreCase = true))

        // Reboot when user explicitly stopped listening -> remains DISABLED
        WakePhraseManager.setUserExplicitlyStopped(app, true)
        QuickActivationHelper.cancelShortcutNotification(app)
        repository.saveUserProfile(
            UserProfile(
                wakeWordEnabled = true,
                backgroundListeningEnabled = true,
                notificationShortcutEnabled = false
            )
        )
        bootReceiver.onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        waitUntil { WakePhraseManager.status.value == WakeServiceStatus.DISABLED }
        assertNull(Shadows.shadowOf(app).nextStartedService)
    }
}
