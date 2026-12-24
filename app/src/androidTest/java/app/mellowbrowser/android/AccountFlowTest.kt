package app.mellowbrowser.android

import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.*
import org.junit.Assume.assumeTrue
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AccountFlowTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun AccessibilityNodeInfo.all(): List<AccessibilityNodeInfo> =
        listOf(this) + (0 until childCount).flatMap { getChild(it)?.all().orEmpty() }

    /** Exercise the real WebChannel without credentials. Never submit the password form. */
    @LargeTest
    @SdkSuppress(minSdkVersion = 33)
    @Test fun continueToTheNextSignInStep() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("network") == "true")
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun nodes(): List<AccessibilityNodeInfo> {
            automation.clearCache()
            return automation.rootInActiveWindow?.all().orEmpty()
        }
        fun submit() = nodes().firstOrNull {
            it.className == "android.widget.Button" && it.isEnabled &&
                it.text?.toString() in setOf("Continue", "Sign up or sign in")
        }
        try {
            ui.runOnIdle { model.sync.begin() }
            ui.waitUntil(35_000) { model.sync.signingIn?.webChannelReady == true || model.sync.problem != null }
            checkNotNull(model.sync.signingIn)
            ui.waitUntil(15_000) { nodes().any { it.isEditable && !it.isPassword } }
            val address = "mellow-test-${System.nanoTime()}@example.com"
            val info = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, address)
            }
            check(nodes().first { it.isEditable && !it.isPassword }
                .performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, info))
            ui.waitUntil(5_000) { nodes().any { it.text?.toString() == address } && submit() != null }
            check(checkNotNull(submit()).performAction(AccessibilityNodeInfo.ACTION_CLICK))
            ui.waitUntil(30_000) { nodes().any { it.isEditable && it.isPassword } }
            ui.runOnIdle { Assert.assertFalse(model.sync.connected) }
        } finally {
            ui.runOnIdle { model.sync.cancelLogin() }
        }
    }
}
