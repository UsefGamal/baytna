package com.baytna.app.capture

import android.content.Context
import android.net.Uri
import com.baytna.domain.invest.OcrLine
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.tasks.await

/**
 * Portfolio screenshots shared into the app (or picked on the import screen). The image is read on this phone with
 * ML Kit's bundled text model (offline, nothing uploaded) and never copied or stored: only the numbers the person
 * confirms are saved.
 */
object ScreenshotImport {
    /** A screenshot shared into the app, waiting for the import screen to open it. */
    val pending = MutableStateFlow<Uri?>(null)

    /** The text lines in the image at [uri], with their positions. Throws if the image cannot be opened or read. */
    suspend fun read(context: Context, uri: Uri): List<OcrLine> {
        val image = InputImage.fromFilePath(context, uri)
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val text = recognizer.process(image).await()
            return text.textBlocks.flatMap { block ->
                block.lines.mapNotNull { line ->
                    val box = line.boundingBox ?: return@mapNotNull null
                    OcrLine(line.text, box.left, box.top, box.right, box.bottom)
                }
            }
        } finally {
            recognizer.close()
        }
    }
}
