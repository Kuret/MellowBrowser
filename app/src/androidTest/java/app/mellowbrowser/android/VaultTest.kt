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
    @Test fun interruptedReplacementReopensTheLastCompleteEncryptedProfile() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val vault = Vault(context, "interrupted-profile")
        val file = File(context.noBackupFilesDir, "interrupted-profile.gcm")
        val original = Profile().encode()
        try {
            vault.save(original)
            // Simulate process death before AtomicFile publishes a new write.
            android.util.AtomicFile(file).startWrite().use { it.write(byteArrayOf(1, 2)) }
            assertEquals(original, Vault(context, "interrupted-profile").load())
            // Android's legacy protocol can leave just the backup.
            assertTrue(file.renameTo(File(file.path + ".bak")))
            val reopened = Vault(context, "interrupted-profile")
            assertTrue(reopened.exists())
            assertEquals(original, reopened.load())
            val latest = Profile().encode()
            reopened.save(latest)
            assertEquals(latest, vault.load())
        } finally {
            vault.clear()
        }
    }

    @Test fun unreadableExistingProfileCannotBeMistakenForAnEmptyFirstRun() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val vault = Vault(context, "incomplete-profile")
        try {
            File(context.noBackupFilesDir, "incomplete-profile.gcm").writeBytes(byteArrayOf(1, 2))
            assertTrue(vault.exists())
            assertThrows(IllegalArgumentException::class.java) { vault.load() }
        } finally {
            vault.clear()
        }
    }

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
