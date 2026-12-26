package app.mellowbrowser.android

import android.app.Activity
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Process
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
import org.robolectric.shadows.ShadowRoleManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h720dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DefaultBrowserOptionTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val browser = RoleManager.ROLE_BROWSER
    private val user get() = Process.myUserHandle()
    private val host get() = shadowOf(ui.activity)

    private fun show() {
        ui.setContent {
            MellowTheme {
                Column(Modifier.width(310.dp).background(Paper)) {
                    DefaultBrowserOption { fail(it) }
                }
            }
        }
        ui.onNodeWithText("Default browser").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        assertNull(host.peekNextStartedActivityForResult())
    }

    @Test fun onlyATapCanRequestTheBrowserRoleAndCancellationStopsThere() {
        ShadowRoleManager.addRoleHolder(browser, "org.example.other", user)
        show()
        ui.onNodeWithText("Set Mellow Browser as default").assertIsDisplayed()
        ui.onRoot().saveRender("browser-choice")
        ui.onNodeWithText("Default browser").performClick()
        val request = host.nextStartedActivityForResult.intent
        assertEquals("android.app.role.action.REQUEST_ROLE", request.action)
        assertEquals(browser, request.getStringExtra("android.intent.extra.ROLE_NAME"))
        assertNull(request.data)
        ui.runOnIdle { host.receiveResult(request, Activity.RESULT_CANCELED, null) }
        ui.onNodeWithText("Choose in Android settings").assertIsDisplayed()
        assertNull(host.peekNextStartedActivityForResult())
        ui.onNodeWithText("Default browser").performClick()
        assertEquals(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, host.nextStartedActivityForResult.intent.action)
    }

    @Test fun theMenuReflectsSystemChangesOnReturnWithoutPrompting() {
        ShadowRoleManager.addRoleHolder(browser, ui.activity.packageName, user)
        show()
        ui.onNodeWithText("Mellow Browser").assertIsDisplayed()
        ui.onRoot().saveRender("browser-current")
        ui.onNodeWithText("Default browser").performClick()
        assertEquals(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, host.nextStartedActivityForResult.intent.action)
        ui.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        ShadowRoleManager.removeRoleHolder(browser, ui.activity.packageName, user)
        ShadowRoleManager.addRoleHolder(browser, "org.example.other", user)
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        ui.onNodeWithText("Set Mellow Browser as default").assertIsDisplayed()
        assertNull(host.peekNextStartedActivityForResult())
    }

    @Test @Config(sdk = [28]) fun olderAndroidOpensDefaultAppsOnlyAfterATap() {
        show()
        ui.onNodeWithText("Default browser").performClick()
        assertEquals(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, host.nextStartedActivityForResult.intent.action)
    }

    @Suppress("DEPRECATION")
    @Test @Config(sdk = [28]) fun olderAndroidRecognizesMellowAsTheWebLinkHandler() {
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.invalid/")).addCategory(Intent.CATEGORY_BROWSABLE)
        shadowOf(ui.activity.packageManager).addResolveInfoForIntent(web, ResolveInfo().apply {
            isDefault = true
            activityInfo = ActivityInfo().apply {
                packageName = ui.activity.packageName
                name = LinkActivity::class.java.name
                applicationInfo = ui.activity.applicationInfo
            }
        })
        show()
        ui.onNodeWithText("Mellow Browser").assertIsDisplayed()
    }
}
