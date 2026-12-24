package app.mellowbrowser.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.*

@RunWith(AndroidJUnit4::class)
class RuntimeTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val application get() = runner.targetContext.applicationContext as MellowBrowser

    @Test fun geckoLoadsBothBundledExtensions() {
        val installed = CountDownLatch(2)
        val guard = AtomicBoolean()
        val account = AtomicBoolean()
        runner.runOnMainSync {
            val runtime = application.runtime
            runtime.webExtensionController.ensureBuiltIn(
                "resource://android/assets/extensions/account/", AccountPage.EXTENSION,
            ).accept({ account.set(it?.isBuiltIn == true); installed.countDown() }, { installed.countDown() })
            lateinit var protection: Protection
            protection = Protection(runtime) {
                guard.set(protection.available == true)
                installed.countDown()
            }
            protection.start()
        }
        assertTrue("Gecko initialization timed out", installed.await(40, TimeUnit.SECONDS))
        assertTrue("Account bridge failed", account.get())
        assertTrue("Protection failed", guard.get())
    }
}
