package app.mellowbrowser.core

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.util.concurrent.CancellationException
import kotlin.test.*

class DownloadTest {
    @Test fun streamsWithoutBufferingTheWholeFile() {
        val bytes = ByteArray(1_000_003) { (it % 211).toByte() }
        val log = mutableListOf<Long>()
        val target = ByteArrayOutputStream()
        assertEquals(bytes.size.toLong(), copyDownload(bytes.inputStream(), target, null, log::add))
        assertContentEquals(bytes, target.toByteArray())
        assertTrue(log.size > 1 && log.zipWithNext().all { it.first < it.second })
        assertEquals(bytes.size.toLong(), log.last())
        assertEquals(0, copyDownload(byteArrayOf().inputStream(), target, 0) {})
    }

    @Test fun aTruncatedOrCancelledBodyCannotReportSuccess() {
        for (size in listOf(4L, 6L)) assertFailsWith<EOFException> {
            copyDownload(ByteArray(5).inputStream(), ByteArrayOutputStream(), size) {}
        }
        val target = ByteArrayOutputStream()
        assertFailsWith<CancellationException> {
            copyDownload(ByteArray(200_000).inputStream(), target, null) { throw CancellationException() }
        }
        assertTrue(target.size() < 200_000)
    }

    @Test fun namesCannotSelectAPathOrReverseTheApparentExtension() {
        assertEquals("invoice.exe", safeFilename("../../x\\invoice\u202e.exe"))
        assertEquals("download", safeFilename(".."))
        assertEquals("one two.pdf", safeFilename(" one two.pdf\n"))
    }
}
