package app.mellowbrowser.android

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AccountTest {
    @Test fun onlyAcceptsMozillaAsTopLevelSignInOrigin() {
        assertTrue(AccountPage.isAccountOrigin("https://accounts.firefox.com/oauth"))
        for (uri in listOf("https://accounts.firefox.com.evil.example", "https://accounts.firefox.com@evil.example",
            "https://accounts.firefox.com:8080/", "http://accounts.firefox.com/", "data:text/html,hi")) {
            assertFalse(AccountPage.isAccountOrigin(uri))
        }
    }

    /** Fetch public service metadata only. Never creates or signs into an account. */
    @androidx.test.filters.LargeTest
    @Test fun beginsAnOAuthFlowUsingTheNativeClient() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("network") == "true")
        val client = MozillaAccount(InstrumentationRegistry.getInstrumentation().targetContext)
        try {
            val url = Uri.parse(client.begin())
            assertEquals("accounts.firefox.com", url.host)
            assertFalse(url.getQueryParameter("state").isNullOrBlank())
            assertFalse(url.getQueryParameter("code_challenge").isNullOrBlank())
            assertFalse(url.getQueryParameter("keys_jwk").isNullOrBlank())
            assertFalse(client.connected())
        } finally {
            client.close()
        }
    }
}
