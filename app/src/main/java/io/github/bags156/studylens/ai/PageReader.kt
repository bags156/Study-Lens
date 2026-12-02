package io.github.bags156.studylens.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** What was read from one frame: the page text in layout order, and the frame turned upright. */
data class Page(val text: String, val image: File, val rotated: Int)

/**
 * Reads the text in a frame with Google's on-device text recognizer (bundled in the app, nothing is sent
 * anywhere). If the frame reads poorly, it tries the other three orientations and keeps the best, so a page
 * photographed sideways or upside down still comes out right.
 */
object PageReader {
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    /** Enough text to trust the first orientation without trying the others. */
    private const val GOOD = 160

    suspend fun read(frame: File): Page = withContext(Dispatchers.IO) {
        val bmp = BitmapFactory.decodeFile(frame.absolutePath) ?: return@withContext Page("", frame, 0)
        var best = 0
        var bestLines = recognize(bmp, 0)
        if (PageText.score(bestLines) < GOOD) {
            for (deg in listOf(90, 270, 180)) {
                val lines = recognize(bmp, deg)
                if (PageText.score(lines) > PageText.score(bestLines) * 1.3) {
                    best = deg
                    bestLines = lines
                }
            }
        }
        val image = if (best == 0) {
            frame
        } else {
            val m = Matrix().apply { postRotate(best.toFloat()) }
            val up = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            frame.outputStream().use { up.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            up.recycle()
            frame
        }
        bmp.recycle()
        Page(PageText.layout(bestLines), image, best)
    }

    private fun recognize(bmp: Bitmap, deg: Int): List<OcrLine> = runCatching {
        val result = Tasks.await(recognizer.process(InputImage.fromBitmap(bmp, deg)))
        result.textBlocks.flatMap { b ->
            b.lines.mapNotNull { l ->
                val r = l.boundingBox ?: return@mapNotNull null
                OcrLine(l.text, r.left, r.top, r.right, r.bottom)
            }
        }
    }.getOrDefault(emptyList())
}
