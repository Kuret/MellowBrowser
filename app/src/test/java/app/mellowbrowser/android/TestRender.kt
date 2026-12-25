package app.mellowbrowser.android

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import java.io.File

internal fun SemanticsNodeInteraction.saveRender(name: String) {
    val directory = File("build/reports/renders")
    directory.mkdirs()
    val image = captureToImage().asAndroidBitmap()
    directory.resolve("$name.png").outputStream().use {
        check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
    }
}
