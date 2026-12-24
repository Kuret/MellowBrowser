package app.mellowbrowser.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.mellowbrowser.core.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SidebarArchiveTest {
    @Test fun rotatedCopiesAreEncryptedAndIndependentOfTheOriginalImport() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val archive = SidebarArchive(context, "test-")
        archive.clear()
        val first = Sidebar.fresh().addFolder("Saved on this device")
        try {
            archive.remember(first, beforeImport = true)
            repeat(8) { i -> archive.remember(first.addFolder("copy $i")) }
            val saved = archive.list()
            assertEquals(6, saved.size)
            assertEquals(first, archive.read(saved.single { it.slot == 0 }))
            assertEquals((3..7).map { "copy $it" }.toSet(), saved.filter { it.slot != 0 }.map {
                archive.read(it).pins().last().item.label
            }.toSet())
            assertFalse(context.noBackupFilesDir.resolve("test-sidebar-1.gcm").readText().contains("Saved on"))
        } finally {
            archive.clear()
        }
        assertTrue(archive.list().isEmpty())
    }
}
