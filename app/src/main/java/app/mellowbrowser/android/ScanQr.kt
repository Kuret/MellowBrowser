package app.mellowbrowser.android

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.mellowbrowser.core.Address
import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import kotlinx.coroutines.*

internal object QrDecoder {
    private fun decode(source: LuminanceSource) = runCatching {
        QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text
    }.getOrNull()

    fun frame(buffer: ByteBuffer, stride: Int, width: Int, height: Int): String? {
        if (width <= 0 || height <= 0 || stride < width || width.toLong() * height > 8_000_000 ||
            (height - 1L) * stride + width > buffer.remaining()) return null
        val rows = ByteArray(width * height)
        val start = buffer.position()
        for (row in 0 until height) {
            buffer.position(start + row * stride)
            buffer.get(rows, row * width, width)
        }
        return decode(PlanarYUVLuminanceSource(rows, width, height, 0, 0, width, height, false))
    }

    fun image(context: Context, uri: Uri): String? {
        if (uri.scheme != "content") return null
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val resolver = context.contentResolver
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        val size = maxOf(options.outWidth, options.outHeight)
        if (size <= 0) return null
        options.inJustDecodeBounds = false
        while (size / options.inSampleSize.coerceAtLeast(1) > 1600) {
            options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
        }
        val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
        try {
            val width = bitmap.width
            val height = bitmap.height
            if (width.toLong() * height > 4_000_000) return null
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            return decode(RGBLuminanceSource(width, height, pixels))
        } finally { bitmap.recycle() }
    }
}

@Composable
private fun QrCamera(found: (String) -> Unit, failed: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val view = remember { PreviewView(context).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }
    val onRead by rememberUpdatedState(found)
    val onFailure by rememberUpdatedState(failed)
    AndroidView(factory = { view }, modifier = Modifier.fillMaxWidth().padding(8.dp).height(242.dp).clip(SmallCorner))
    DisposableEffect(owner, view) {
        val main = ContextCompat.getMainExecutor(context)
        val executor = Executors.newSingleThreadExecutor()
        val future = ProcessCameraProvider.getInstance(context)
        val preview = Preview.Builder().build()
        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
        var provider: ProcessCameraProvider? = null
        var live = true
        var previous = 0L
        future.addListener({
            if (!live) return@addListener
            try {
                val camera = future.get()
                provider = camera
                preview.setSurfaceProvider(view.surfaceProvider)
                analysis.setAnalyzer(executor) { image ->
                    try {
                        val now = SystemClock.elapsedRealtime()
                        if (now - previous < 180) return@setAnalyzer
                        previous = now
                        val plane = image.planes.firstOrNull() ?: return@setAnalyzer
                        if (plane.pixelStride != 1) return@setAnalyzer
                        val raw = QrDecoder.frame(plane.buffer, plane.rowStride, image.width, image.height)
                        if (raw != null) main.execute { if (live) onRead(raw) }
                    } finally { image.close() }
                }
                val lens = if (camera.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA))
                    CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
                camera.bindToLifecycle(owner, lens, preview, analysis)
            } catch (_: Exception) { if (live) onFailure() }
        }, main)
        onDispose {
            live = false
            analysis.clearAnalyzer()
            provider?.unbind(preview, analysis)
            executor.shutdown()
        }
    }
}

@Composable
internal fun ScanQr(model: BrowserModel, request: Panel.Scan, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var permitted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED) }
    var cameraError by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permitted = it }
    fun accept(raw: String?) {
        if (model.panel !== request) return
        val link = raw?.trim()?.let(Address::typed)
        model.panel = Panel.Scanned(link)
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            loading = true
            val result = withContext(Dispatchers.IO) { runCatching { QrDecoder.image(context, uri) }.getOrNull() }
            accept(result)
            loading = false
        }
    }
    Sheet("Scan QR code", close) {
        when {
            loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
            cameraError -> Note("The camera is unavailable. Try choosing an image instead.", Danger)
            permitted -> {
                QrCamera(::accept) { cameraError = true }
                Note("Point your camera at a QR code. You’ll see the address before it opens.", Muted)
            }
            else -> {
                Note("Allow camera access to scan a QR code, or choose an image. Scanning happens on this device.")
                Primary("Use camera") { permission.launch(Manifest.permission.CAMERA) }
            }
        }
        Option("Choose an image", Glyph.Grid, enabled = !loading) { picker.launch("image/*") }
    }
}

@Composable
internal fun ScannedLink(model: BrowserModel, request: Panel.Scanned, close: () -> Unit) {
    val url = request.url
    Sheet("Scanned link", close) {
        if (url == null) Note("No web address found. Only HTTP and HTTPS links can open here.", Danger)
        else {
            Note(Address.host(url), Bright)
            Note(url, Soft)
            Primary("Open link") {
                if (model.panel === request) model.incoming(url, external = false)
            }
            Option("Open in Glance", Glyph.Out) {
                if (model.panel === request) model.glances.show(url)
            }
        }
        Option("Scan again", Glyph.Reload) { model.panel = Panel.Scan() }
    }
}
