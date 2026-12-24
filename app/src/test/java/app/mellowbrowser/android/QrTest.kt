package app.mellowbrowser.android

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.nio.ByteBuffer
import org.junit.Assert.*
import org.junit.Test

class QrTest {
    @Test fun nonContiguousCameraRowsDecodeAtEveryQuarterTurn() {
        val link = "https://example.org/a?value=tea%20time"
        val width = 216
        val stride = width + 15
        val code = QRCodeWriter().encode(link, BarcodeFormat.QR_CODE, width, width)
        repeat(4) {
            val luma = ByteBuffer.allocate(4 + width * stride)
            for (row in 0 until width) for (x in 0 until width) {
                luma.put(4 + row * stride + x, if (code[x, row]) 0 else (-1).toByte())
            }
            luma.position(4)
            assertEquals(link, QrDecoder.frame(luma, stride, width, width))
            code.rotate90()
        }
    }

    @Test fun malformedOrEmptyFramesAreIgnored() {
        assertNull(QrDecoder.frame(ByteBuffer.allocate(16), 8, 8, 5))
        assertNull(QrDecoder.frame(ByteBuffer.allocate(64), 8, 8, 8))
        assertNull(QrDecoder.frame(ByteBuffer.allocate(64), 8, 12, 4))
    }
}
