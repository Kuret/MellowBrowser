package app.mellowbrowser.android

import android.app.Activity
import android.app.ActivityManager
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h720dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BatteryUsageOptionTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val host get() = shadowOf(ui.activity)
    private val option get() = ui.onNodeWithText("Unrestricted battery use")
    private val allowed get() = ui.onNodeWithText("Allowed for Mellow", substring = true)

    private fun grant(value: Boolean) {
        shadowOf(ui.activity.getSystemService(PowerManager::class.java))
            .setIgnoringBatteryOptimizations(ui.activity.packageName, value)
    }

    private fun show(enabled: Boolean = true, notice: (String) -> Unit = { fail(it) }) {
        ui.setContent {
            MellowTheme {
                Column(Modifier.width(310.dp).background(Paper)) { BatteryUsageOption(enabled, notice) }
            }
        }
        ui.waitForIdle()
        assertNull(host.peekNextStartedActivityForResult())
    }

    private fun tap(action: String): Intent {
        option.assertIsDisplayed().performClick()
        return host.nextStartedActivityForResult.intent.also {
            assertEquals(action, it.action)
            assertEquals("package:${ui.activity.packageName}", it.dataString)
        }
    }

    @Test fun anUnsuccessfulRequestNeverLaunchesAnotherScreenOnItsOwn() {
        show()
        ui.onRoot().saveRender("battery-request")
        val request = tap(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
        ui.runOnIdle { host.receiveResult(request, Activity.RESULT_OK, null) }
        allowed.assertDoesNotExist()
        assertNull(host.peekNextStartedActivityForResult())
        tap(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
    }

    @Test fun theSystemSettingWinsOverTheDialogResultAndRefreshesOnResume() {
        show()
        val request = tap(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
        grant(true)
        ui.runOnIdle { host.receiveResult(request, Activity.RESULT_CANCELED, null) }
        allowed.assertIsDisplayed()
        ui.onRoot().saveRender("battery-allowed")
        tap(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        ui.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        grant(false)
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        allowed.assertDoesNotExist()
        assertNull(host.peekNextStartedActivityForResult())
    }

    @Test fun noRequestWhenBackgroundWorkIsOff() {
        show(enabled = false)
        option.assertDoesNotExist()
    }

    @Test fun anExistingGrantCanStillBeManagedWhenBackgroundWorkIsOff() {
        grant(true)
        show(enabled = false)
        allowed.assertIsDisplayed()
        tap(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
    }

    @Test fun aSeparateBackgroundRestrictionRequiresAppSettingsEvenWithAnExemption() {
        grant(true)
        shadowOf(ui.activity.getSystemService(ActivityManager::class.java)).setBackgroundRestricted(true)
        show()
        allowed.assertDoesNotExist()
        tap(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
    }

    @Suppress("DEPRECATION")
    @Test fun aMissingDialogFallsBackToSettingsForThisApp() {
        show()
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ui.activity.packageName}"))
        shadowOf(ui.activity.packageManager).addResolveInfoForIntent(intent, ResolveInfo().apply {
            isDefault = true
            activityInfo = ActivityInfo().apply {
                packageName = "com.android.settings"
                name = "AppInfo"
                applicationInfo = ui.activity.applicationInfo
            }
        })
        withActivityChecks {
            tap(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            allowed.assertDoesNotExist()
        }
    }

    @Test fun missingSystemScreensAreReportedWithoutChangingTheSetting() {
        var notices = 0
        show { notices++ }
        withActivityChecks {
            option.performClick()
            ui.runOnIdle { assertEquals(1, notices) }
            allowed.assertDoesNotExist()
        }
    }

    private fun withActivityChecks(test: () -> Unit) {
        shadowOf(ui.activity.application).checkActivities(true)
        try {
            test()
        } finally {
            shadowOf(ui.activity.application).checkActivities(false)
        }
    }
}
