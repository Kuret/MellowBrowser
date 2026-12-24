package app.mellowbrowser.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.mellowbrowser.core.Profile
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VaultTest {
    @Test fun encryptedStorageReopensWithTheDeviceKey() {
        val storage = InstrumentationRegistry.getInstrumentation().targetContext
        val vault = Vault(storage, "test-state")
        val data = Profile().encode()
        try {
            vault.save(data)
            assertFalse(File(storage.noBackupFilesDir, "test-state.gcm").readText().contains("sidebar"))
            assertEquals(data, Vault(storage, "test-state").load())
        } finally {
            vault.clear()
        }
        assertNull(vault.load())
    }
}
