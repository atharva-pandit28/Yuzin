package com.example

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.repository.YuzinRepository
import com.example.domain.action.ActionExecutor
import com.example.domain.action.ActionParser
import com.example.domain.action.ActionType
import com.example.domain.action.AppLauncherHelper
import com.example.domain.action.AppResolutionResult
import com.example.domain.action.InstalledApp
import com.example.domain.wake.QuickActivationHelper
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YuzinAppLaunchTest {

    private lateinit var app: Application
    private lateinit var db: AppDatabase
    private lateinit var repository: YuzinRepository

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = YuzinRepository(db)
        QuickActivationHelper.setAppForegrounded(true)
        ActionExecutor.clearDeduplicationCacheForTest()
    }

    @After
    fun tearDown() {
        db.close()
        QuickActivationHelper.setAppForegrounded(true)
    }

    private fun registerLauncherApp(
        packageName: String,
        label: String,
        activityName: String = "$packageName.MainActivity"
    ) {
        val shadowPm = Shadows.shadowOf(app.packageManager)
        val appInfo = ApplicationInfo().apply {
            this.packageName = packageName
            this.name = label
            this.nonLocalizedLabel = label
        }
        val actInfo = ActivityInfo().apply {
            this.packageName = packageName
            this.name = activityName
            this.applicationInfo = appInfo
            this.nonLocalizedLabel = label
            this.exported = true
        }
        val resolveInfo = ResolveInfo().apply {
            this.activityInfo = actInfo
            this.nonLocalizedLabel = label
        }
        val mainIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        shadowPm.addResolveInfoForIntent(mainIntent, resolveInfo)

        val pkgSpecific = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            setPackage(packageName)
        }
        shadowPm.addResolveInfoForIntent(pkgSpecific, resolveInfo)

        val launchFilter = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            setClassName(packageName, activityName)
        }
        shadowPm.addResolveInfoForIntent(launchFilter, resolveInfo)
    }

    @Test
    fun `action parser extracts OPEN_APP cleanly across English Hinglish and voice wake inputs`() {
        val engWake = ActionParser.parseCommand("Yuzin, open Instagram.")
        assertNotNull(engWake)
        assertEquals(ActionType.OPEN_APP, engWake?.actionType)
        assertEquals("Instagram", engWake?.parameters?.get("appName"))

        val hinglish = ActionParser.parseCommand("Yuzin Instagram kholo.")
        assertNotNull(hinglish)
        assertEquals(ActionType.OPEN_APP, hinglish?.actionType)
        assertEquals("Instagram", hinglish?.parameters?.get("appName"))

        val politeFiller = ActionParser.parseCommand("Can you please open up Chrome")
        assertNotNull(politeFiller)
        assertEquals(ActionType.OPEN_APP, politeFiller?.actionType)
        assertEquals("Chrome", politeFiller?.parameters?.get("appName"))

        val withAppSuffix = ActionParser.parseCommand("Launch the Google Maps app")
        assertNotNull(withAppSuffix)
        assertEquals(ActionType.OPEN_APP, withAppSuffix?.actionType)
        assertEquals("Google Maps", withAppSuffix?.parameters?.get("appName"))

        val hinglishChalu = ActionParser.parseCommand("Camera chalu karo")
        assertNotNull(hinglishChalu)
        assertEquals(ActionType.OPEN_APP, hinglishChalu?.actionType)
        assertEquals("Camera", hinglishChalu?.parameters?.get("appName"))
    }

    @Test
    fun `action parser does not misclassify conversational open phrases as OPEN_APP`() {
        assertNull(ActionParser.parseCommand("What is an open question?"))
        assertNull(ActionParser.parseCommand("Tell me about open source software"))
        assertNull(ActionParser.parseCommand("Have an open mind about this"))
        assertEquals(ActionType.MANAGE_NOTE, ActionParser.parseCommand("Open my notes")?.actionType)
    }

    @Test
    fun `app resolution matches exact names and aliases strictly and rejects missing or ambiguous matches`() {
        val sampleApps = listOf(
            InstalledApp("com.instagram.android", "Instagram"),
            InstalledApp("com.whatsapp", "WhatsApp"),
            InstalledApp("com.google.android.youtube", "YouTube"),
            InstalledApp("com.android.chrome", "Chrome"),
            InstalledApp("com.google.android.apps.maps", "Maps"),
            InstalledApp("org.telegram.messenger", "Telegram"),
            InstalledApp("com.example.instacart", "Instacart"),
            InstalledApp("com.example.notepro", "NotePro"),
            InstalledApp("com.example.notepad", "NotePad")
        )

        val ig = AppLauncherHelper.resolveInstalledApp("ig", sampleApps)
        assertTrue(ig is AppResolutionResult.SingleMatch)
        assertEquals("com.instagram.android", (ig as AppResolutionResult.SingleMatch).app.packageName)

        val wa = AppLauncherHelper.resolveInstalledApp("wa", sampleApps)
        assertEquals("com.whatsapp", (wa as AppResolutionResult.SingleMatch).app.packageName)

        val yt = AppLauncherHelper.resolveInstalledApp("yt", sampleApps)
        assertEquals("com.google.android.youtube", (yt as AppResolutionResult.SingleMatch).app.packageName)

        val gmaps = AppLauncherHelper.resolveInstalledApp("Google Maps", sampleApps)
        assertEquals("com.google.android.apps.maps", (gmaps as AppResolutionResult.SingleMatch).app.packageName)

        val amb = AppLauncherHelper.resolveInstalledApp("Note", sampleApps)
        assertTrue("Expected Ambiguous for Note matching NotePro and NotePad", amb is AppResolutionResult.Ambiguous)

        val uncertain = AppLauncherHelper.resolveInstalledApp("gram", sampleApps)
        assertTrue(uncertain is AppResolutionResult.NotFound)

        val withoutInstagram = sampleApps.filterNot { it.packageName == "com.instagram.android" }
        val missingInsta = AppLauncherHelper.resolveInstalledApp("insta", withoutInstagram)
        assertTrue("Missing Instagram must not match Instacart", missingInsta is AppResolutionResult.NotFound)
    }

    @Test
    fun `foreground app launch fires direct launcher intent and confirms Opening app`() = runBlocking<Unit> {
        registerLauncherApp("com.instagram.android", "Instagram")
        QuickActivationHelper.setAppForegrounded(true)

        val req = ActionParser.parseCommand("Yuzin, open Instagram.")!!
        val result = ActionExecutor.executeAction(app, req, repository)

        assertTrue(result.isSuccess)
        assertEquals("Opening Instagram.", result.message)

        val startedIntent = Shadows.shadowOf(app).nextStartedActivity
        assertNotNull("Expected direct launcher Activity intent in foreground", startedIntent)
        assertEquals("com.instagram.android", startedIntent?.component?.packageName ?: startedIntent?.`package`)
    }

    @Test
    fun `missing app clearly tells user app is not installed and starts zero activities`() = runBlocking<Unit> {
        QuickActivationHelper.setAppForegrounded(true)
        Shadows.shadowOf(app).clearNextStartedActivities()

        val req = ActionParser.parseCommand("Open Instagram")!!
        val result = ActionExecutor.executeAction(app, req, repository)

        assertFalse(result.isSuccess)
        assertTrue(result.message.contains("not installed", ignoreCase = true))
        assertNull(Shadows.shadowOf(app).nextStartedActivity)
    }

    @Test
    fun `ambiguous app match never launches an uncertain app`() = runBlocking<Unit> {
        registerLauncherApp("com.example.notepro", "NotePro")
        registerLauncherApp("com.example.notepad", "NotePad")
        QuickActivationHelper.setAppForegrounded(true)
        Shadows.shadowOf(app).clearNextStartedActivities()

        val result = AppLauncherHelper.executeAppLaunch(
            context = app,
            rawAppName = "Note",
            isForeground = true
        )

        assertFalse(result.isSuccess)
        assertTrue(result.message.contains("Multiple apps match", ignoreCase = true))
        assertNull("Ambiguous match must never launch an arbitrary app", Shadows.shadowOf(app).nextStartedActivity)
    }

    @Test
    fun `background wake OPEN_APP uses BAL-compliant notification handoff instead of crashing background startActivity`() {
        registerLauncherApp("com.google.android.youtube", "YouTube")
        QuickActivationHelper.setAppForegrounded(false)
        Shadows.shadowOf(app).clearNextStartedActivities()

        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(QuickActivationHelper.APP_LAUNCH_NOTIFICATION_ID)

        val result = AppLauncherHelper.executeAppLaunch(
            context = app,
            rawAppName = "YouTube",
            isForeground = false
        )

        assertTrue(result.isSuccess)
        assertTrue(result.message.contains("notification", ignoreCase = true))
        assertNull("Background launch must not force startActivity", Shadows.shadowOf(app).nextStartedActivity)

        val posted = Shadows.shadowOf(nm).getNotification(QuickActivationHelper.APP_LAUNCH_NOTIFICATION_ID)
        assertNotNull("BAL-compliant app-launch handoff notification should be posted", posted)
    }
}
