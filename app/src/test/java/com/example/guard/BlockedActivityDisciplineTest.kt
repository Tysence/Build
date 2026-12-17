package com.example.guard

import android.accessibilityservice.AccessibilityService
import android.app.Application
import android.content.Intent
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.IslePrefsState
import com.example.domain.VacationPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.lang.ref.WeakReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BlockedActivityDisciplineTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        setActiveServiceInstance(null)
    }

    @After
    fun tearDown() {
        setActiveServiceInstance(null)
    }

    @Test
    fun disciplineLimitShield_hidesOpenPhoneButton_andHomeButtonNavigatesHomeAndFinishes() {
        val intent = BlockedActivity.createIntent(
            context = app,
            appLabel = "Instagram",
            mode = ShieldMode.DISCIPLINE_LIMIT
        )

        ActivityScenario.launch<BlockedActivity>(intent).use { scenario ->
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("blocked_shield_title").assertIsDisplayed()
            composeRule.onNodeWithTag("blocked_shield_detail").assertIsDisplayed()
            composeRule.onNodeWithTag("blocked_home_button").assertIsDisplayed()
            composeRule.onNodeWithTag("blocked_open_phone_button").assertDoesNotExist()

            composeRule.onNodeWithTag("blocked_home_button").performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            val startedHomeIntent = Shadows.shadowOf(app).nextStartedActivity
            assertNotNull("Expected fallback HOME intent when service is not connected", startedHomeIntent)
            assertEquals(Intent.ACTION_MAIN, startedHomeIntent?.action)
            assertTrue(startedHomeIntent?.categories?.contains(Intent.CATEGORY_HOME) == true)

            scenario.onActivity { activity ->
                assertTrue("BlockedActivity should finish after Home is clicked", activity.isFinishing)
            }
        }
    }

    @Test
    fun guardAccessibilityService_disciplineLimitBlocksOnlyInaccessibleApps_allowsSettings_andRequestGoHomeWorks() {
        val service = Robolectric.buildService(GuardAccessibilityService::class.java).create().get()
        setActiveServiceInstance(service)

        val todayIso = VacationPolicy.logicalDateFor(
            nowWallMs = System.currentTimeMillis(),
            dayStartHour = 0
        ).toIso()

        val prefsField = GuardAccessibilityService::class.java.getDeclaredField("latestPrefs")
        prefsField.isAccessible = true
        prefsField.set(
            service,
            IslePrefsState(
                dayStartHour = 0,
                dailyGoalMinutes = 120,
                disciplineModeEnabled = true,
                disciplineDailyLimitLatchDateIso = todayIso
            )
        )

        // Drain any previously started activities
        while (Shadows.shadowOf(app).nextStartedActivity != null) {
            // drain
        }

        // 1. Opening Settings during Discipline daily limit MUST NOT trigger BlockedActivity
        service.onAccessibilityEvent(windowStateEvent("com.android.settings"))
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertNull("Settings must remain accessible", Shadows.shadowOf(app).nextStartedActivity)

        // 2. Opening a non-launcher-named OEM Home screen MUST NOT trigger BlockedActivity
        service.onAccessibilityEvent(windowStateEvent("com.miui.home"))
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertNull("Home launcher must remain accessible", Shadows.shadowOf(app).nextStartedActivity)

        // 3. Opening an inaccessible app (e.g. Instagram) during Discipline daily limit MUST launch BlockedActivity
        service.onAccessibilityEvent(windowStateEvent("com.instagram.android"))
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val blockedIntent = Shadows.shadowOf(app).nextStartedActivity
        assertNotNull("Inaccessible app must trigger Discipline BlockedActivity", blockedIntent)
        assertEquals(BlockedActivity::class.java.name, blockedIntent?.component?.className)
        assertEquals(ShieldMode.DISCIPLINE_LIMIT.name, blockedIntent?.getStringExtra("extra_shield_mode"))

        // 4. Tapping Home calls requestGoHome() -> invokes GLOBAL_ACTION_HOME synchronously and guards transitional flash
        assertTrue(GuardAccessibilityService.requestGoHome())
        val actionsPerformed = Shadows.shadowOf(service).globalActionsPerformed
        assertTrue(actionsPerformed.contains(AccessibilityService.GLOBAL_ACTION_HOME))

        // Transitional flash of the same dismissed package within grace window does NOT re-open BlockedActivity
        service.onAccessibilityEvent(windowStateEvent("com.instagram.android"))
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertNull(
            "Transitional flash right after Home should not bounce back to BlockedActivity",
            Shadows.shadowOf(app).nextStartedActivity
        )

        // Once Home takes foreground, re-opening Instagram blocks immediately
        service.onAccessibilityEvent(windowStateEvent("com.miui.home"))
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertNull(Shadows.shadowOf(app).nextStartedActivity)

        service.onAccessibilityEvent(windowStateEvent("com.instagram.android"))
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertNotNull(
            "Re-opening inaccessible app after reaching Home must block immediately",
            Shadows.shadowOf(app).nextStartedActivity
        )

        // 5. Turning Discipline Mode OFF stops Discipline daily limit blocking on inaccessible apps
        prefsField.set(
            service,
            IslePrefsState(
                dayStartHour = 0,
                dailyGoalMinutes = 120,
                disciplineModeEnabled = false,
                disciplineDailyLimitLatchDateIso = ""
            )
        )
        // Navigate away & back cleanly
        service.onAccessibilityEvent(windowStateEvent("com.miui.home"))
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        while (Shadows.shadowOf(app).nextStartedActivity != null) {
            // drain
        }
        service.onAccessibilityEvent(windowStateEvent("com.instagram.android"))
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertNull(
            "BlockedActivity must not appear when Discipline Mode is off",
            Shadows.shadowOf(app).nextStartedActivity
        )
        assertFalse(BlockedActivity.isCurrentlyVisible)
    }

    private fun windowStateEvent(pkg: String): AccessibilityEvent {
        return AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED).apply {
            packageName = pkg
            className = "$pkg.MainActivity"
            eventTime = SystemClock.uptimeMillis()
        }
    }

    private fun setActiveServiceInstance(service: GuardAccessibilityService?) {
        val companionField = GuardAccessibilityService::class.java.getDeclaredField("activeInstance")
        companionField.isAccessible = true
        companionField.set(null, service?.let { WeakReference(it) })
    }
}
