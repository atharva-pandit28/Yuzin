package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.animation.core.SnapSpec
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.domain.speech.SpeechRecognitionState
import com.example.ui.components.OrbState
import com.example.ui.components.StateIndicatorBadge
import com.example.ui.components.YuzinBadge
import com.example.ui.components.YuzinBannerSeverity
import com.example.ui.components.YuzinBoundedDialog
import com.example.ui.components.YuzinBrandLogo
import com.example.ui.components.YuzinDestructiveButton
import com.example.ui.components.YuzinMetricTile
import com.example.ui.components.YuzinOrb
import com.example.ui.components.YuzinOutlinedButton
import com.example.ui.components.YuzinPrimaryButton
import com.example.ui.components.YuzinSectionHeader
import com.example.ui.components.YuzinStatusBanner
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.components.YuzinTonalButton
import com.example.ui.theme.DarkCanvas
import com.example.ui.theme.DarkPrimary
import com.example.ui.theme.DarkSecondary
import com.example.ui.theme.DarkSurface
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LightCanvas
import com.example.ui.theme.LightPrimary
import com.example.ui.theme.LightSecondary
import com.example.ui.theme.LightSurface
import com.example.ui.theme.LocalYuzinColors
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.PlusJakartaSansFontFamily
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinMotion
import com.example.ui.theme.YuzinShapes
import com.example.ui.theme.YuzinSpacing
import com.example.ui.theme.YuzinTheme
import com.example.ui.theme.YuzinThemeMode
import com.example.ui.theme.YuzinWindowSize
import com.example.ui.theme.resolveIsDarkTheme
import com.example.ui.theme.resolveYuzinWindowSize
import com.example.ui.viewmodel.YuzinViewModel
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YuzinPhase28_2DesignSystemTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var db: AppDatabase
    private val createdViewModels = mutableListOf<YuzinViewModel>()

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        clearAppDatabaseSingleton()
        db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        installDatabaseSingletonForTests(db)
    }

    @After
    fun tearDown() {
        createdViewModels.forEach { vm ->
            try {
                vm.cloudSyncEngine.shutdown()
                vm.speechService.shutdown()
                vm.ttsService.shutdown()
            } catch (_: Exception) {
            }
        }
        createdViewModels.clear()
        db.close()
        clearAppDatabaseSingleton()
        FirebaseApp.getApps(app).toList().forEach {
            try { it.delete() } catch (_: Exception) {}
        }
    }

    private fun installDatabaseSingletonForTests(instance: AppDatabase) {
        val field = AppDatabase::class.java.getDeclaredField("INSTANCE")
        field.isAccessible = true
        field.set(null, instance)
    }

    private fun clearAppDatabaseSingleton() {
        val field = AppDatabase::class.java.getDeclaredField("INSTANCE")
        field.isAccessible = true
        field.set(null, null)
    }

    private fun createVm(): YuzinViewModel = YuzinViewModel(app).also { createdViewModels.add(it) }

    @Test
    fun `theme mode enum safely parses stored values and falls back to SYSTEM`() {
        assertEquals(YuzinThemeMode.SYSTEM, YuzinThemeMode.fromStored(null))
        assertEquals(YuzinThemeMode.SYSTEM, YuzinThemeMode.fromStored(""))
        assertEquals(YuzinThemeMode.SYSTEM, YuzinThemeMode.fromStored("  unknown_theme  "))
        assertEquals(YuzinThemeMode.DARK, YuzinThemeMode.fromStored("dark"))
        assertEquals(YuzinThemeMode.LIGHT, YuzinThemeMode.fromStored(" Light "))
        assertEquals(YuzinThemeMode.SYSTEM, YuzinThemeMode.fromStored("SYSTEM"))

        assertTrue(resolveIsDarkTheme("DARK", systemInDark = false))
        assertFalse(resolveIsDarkTheme("LIGHT", systemInDark = true))
        assertTrue(resolveIsDarkTheme("SYSTEM", systemInDark = true))
        assertFalse(resolveIsDarkTheme("SYSTEM", systemInDark = false))
        assertTrue(resolveIsDarkTheme("CORRUPT", systemInDark = true))
    }

    @Test
    fun `light and dark theme expose exact Calm Companion Canvas tokens and M3 scheme`() {
        val themeState = mutableStateOf("LIGHT")
        var observedScheme: ColorScheme? = null
        var observedIsDark: Boolean? = null
        var observedCompatIsDark: Boolean? = null
        var observedVoiceListeningHex: Int? = null

        composeRule.setContent {
            MyApplicationTheme(themeMode = themeState.value, reducedMotionOverride = true) {
                observedScheme = MaterialTheme.colorScheme
                observedIsDark = YuzinTheme.colors.isDark
                observedCompatIsDark = LocalYuzinColors.current.isDark
                observedVoiceListeningHex = YuzinTheme.colors.voiceListening.hashCode()
                Text("Theme Token Check")
            }
        }

        composeRule.waitForIdle()
        assertEquals(false, observedIsDark)
        assertEquals(false, observedCompatIsDark)
        assertEquals(LightCanvas, observedScheme?.background)
        assertEquals(LightSurface, observedScheme?.surface)
        assertEquals(LightPrimary, observedScheme?.primary)
        assertEquals(LightSecondary, observedScheme?.secondary)
        assertEquals(LightSecondary.hashCode(), observedVoiceListeningHex)

        themeState.value = "DARK"
        composeRule.waitForIdle()
        assertEquals(true, observedIsDark)
        assertEquals(true, observedCompatIsDark)
        assertEquals(DarkCanvas, observedScheme?.background)
        assertEquals(DarkSurface, observedScheme?.surface)
        assertEquals(DarkPrimary, observedScheme?.primary)
        assertEquals(DarkSecondary, observedScheme?.secondary)
        assertEquals(DarkSecondary.hashCode(), observedVoiceListeningHex)
    }

    @Test
    fun `typography, spacing, shapes, and reduced motion tokens match spec bounds`() {
        var displayFontEqual = false
        var bodyFontEqual = false
        var monoFontEqual = false
        var buttonMinHeightDp = 0f
        var reducedMotionFlag = false

        composeRule.setContent {
            MyApplicationTheme(themeMode = "LIGHT", reducedMotionOverride = true) {
                displayFontEqual = MaterialTheme.typography.headlineMedium.fontFamily == PlusJakartaSansFontFamily
                bodyFontEqual = MaterialTheme.typography.bodyLarge.fontFamily == InterFontFamily
                monoFontEqual = YuzinTheme.typography.technical.fontFamily == JetBrainsMonoFontFamily
                buttonMinHeightDp = YuzinTheme.spacing.buttonHeight.value
                reducedMotionFlag = YuzinTheme.motion.reducedMotion
                Text("Typography Check", style = YuzinTheme.typography.metricValue)
            }
        }

        composeRule.waitForIdle()
        assertTrue(displayFontEqual)
        assertTrue(bodyFontEqual)
        assertTrue(monoFontEqual)
        assertEquals(48f, buttonMinHeightDp, 0.01f)
        assertTrue(reducedMotionFlag)

        assertTrue(YuzinMotion.MICRO_DURATION_MS < 300)
        assertTrue(YuzinMotion.STANDARD_DURATION_MS < 300)
        assertTrue(YuzinMotion.NAVIGATION_DURATION_MS < 300)
        assertTrue(YuzinMotion.microSpring<Float>(reducedMotion = true) is SnapSpec)
        assertTrue(YuzinMotion.standardTween<Float>(reducedMotion = true) is SnapSpec)
        assertTrue(YuzinMotion.navigationTween<Float>(reducedMotion = true) is SnapSpec)

        assertEquals(YuzinWindowSize.COMPACT, resolveYuzinWindowSize(360.dp))
        assertEquals(YuzinWindowSize.MEDIUM, resolveYuzinWindowSize(600.dp))
        assertEquals(YuzinWindowSize.EXPANDED, resolveYuzinWindowSize(840.dp))
        assertEquals(48.dp, YuzinSpacing.minTouchTarget)
        assertNotNull(YuzinShapes.medium)
        assertNotNull(YuzinComponentShapes.Composer)
    }

    @Test
    fun `shared primitives, brand logo, orb, and state badge render in light and dark themes`() {
        val themeState = mutableStateOf("LIGHT")
        var primaryClicks = 0
        var bannerDismissed = false
        var orbClicks = 0

        composeRule.setContent {
            MyApplicationTheme(themeMode = themeState.value, reducedMotionOverride = true) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    YuzinBrandLogo(
                        height = 28.dp,
                        contentDescription = "Yuzin brand logo"
                    )
                    YuzinSectionHeader(
                        title = "Companion Surface",
                        subtitle = "Semantic primitives check"
                    )
                    YuzinSurfaceCard {
                        YuzinMetricTile(
                            label = "Latency",
                            value = "210 ms",
                            subtitle = "P95"
                        )
                        YuzinBadge(
                            label = "Ready",
                            selected = true,
                            icon = Icons.Rounded.AutoAwesome
                        )
                        YuzinBadge(
                            label = "Disabled",
                            enabled = false
                        )
                        YuzinStatusBanner(
                            title = "Cloud Ready",
                            message = "App Check active",
                            severity = YuzinBannerSeverity.SUCCESS,
                            onDismiss = { bannerDismissed = true }
                        )
                    }
                    YuzinPrimaryButton(
                        onClick = { primaryClicks++ },
                        modifier = Modifier.testTag("test_primary_btn")
                    ) { Text("Primary") }
                    YuzinTonalButton(onClick = {}) { Text("Tonal") }
                    YuzinOutlinedButton(onClick = {}) { Text("Outlined") }
                    YuzinDestructiveButton(onClick = {}) { Text("Destructive") }
                    Spacer(Modifier.height(4.dp))
                    YuzinOrb(
                        state = OrbState.LISTENING,
                        size = 72.dp,
                        audioLevel = 4f,
                        onClick = { orbClicks++ }
                    )
                    StateIndicatorBadge(
                        state = OrbState.SPEAKING,
                        speechState = SpeechRecognitionState.Idle
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Yuzin brand logo").assertIsDisplayed()
        composeRule.onNodeWithText("Companion Surface").assertIsDisplayed()
        composeRule.onNodeWithText("210 ms").assertIsDisplayed()
        composeRule.onNodeWithText("Cloud Ready").assertIsDisplayed()
        composeRule.onNodeWithTag("test_primary_btn")
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(1, primaryClicks)

        composeRule.onNodeWithContentDescription("Dismiss banner").performScrollTo().performClick()
        assertTrue(bannerDismissed)

        composeRule.onNodeWithTag("yuzin_orb")
            .performScrollTo()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(1, orbClicks)

        composeRule.onNodeWithTag("state_indicator_badge").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Speaking…").assertIsDisplayed()

        // Switch cleanly to DARK mode at runtime
        themeState.value = "DARK"
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Yuzin brand logo").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("state_indicator_badge").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Speaking…").assertIsDisplayed()
    }

    @Test
    fun `bounded dialog displays title, content, and actions cleanly`() {
        var confirmed = false
        composeRule.setContent {
            MyApplicationTheme(themeMode = "DARK", reducedMotionOverride = true) {
                YuzinBoundedDialog(
                    onDismissRequest = {},
                    title = "Confirm Action",
                    subtitle = "Bounded container test",
                    confirmButton = {
                        YuzinPrimaryButton(onClick = { confirmed = true }) {
                            Text("Confirm")
                        }
                    }
                ) {
                    Text("Inside bounded dialog body")
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Confirm Action").assertIsDisplayed()
        composeRule.onNodeWithText("Inside bounded dialog body").assertIsDisplayed()
        composeRule.onNodeWithText("Confirm").performClick()
        assertTrue(confirmed)
    }

    @Test
    fun `persisted theme preference updates Room profile and normalizes invalid strings`() = runBlocking<Unit> {
        val repository = com.example.data.repository.YuzinRepository(db)
        val vm = createVm()
        delay(150)

        vm.setThemeMode("dark")
        repeat(20) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (repository.getUserProfileSync().themeMode == "DARK") return@repeat
            delay(40)
        }
        assertEquals("DARK", repository.getUserProfileSync().themeMode)

        vm.setThemeMode("light")
        repeat(20) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (repository.getUserProfileSync().themeMode == "LIGHT") return@repeat
            delay(40)
        }
        assertEquals("LIGHT", repository.getUserProfileSync().themeMode)

        vm.setThemeMode("INVALID_THEME")
        repeat(20) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (repository.getUserProfileSync().themeMode == "SYSTEM") return@repeat
            delay(40)
        }
        assertEquals("SYSTEM", repository.getUserProfileSync().themeMode)
    }
}
