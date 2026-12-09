package com.moneytracker.share

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.util.Log
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.moneytracker.domain.receipt.OcrLine
import com.moneytracker.domain.receipt.OcrSnapshot
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Reads a shared receipt image into an [OcrSnapshot], keeping where each line sat.
 *
 * The recogniser model is bundled in the APK and runs entirely on the device: nothing is uploaded,
 * and the app has no INTERNET permission to upload it with.
 */
object ReceiptOcr {

    private const val TAG = "MoneyOcr"

    /** Below this, small print is unreliable; the image is scaled up before recognition. */
    private const val MIN_WIDTH_FOR_OCR = 1080

    suspend fun read(context: Context, image: Uri): OcrSnapshot = try {
        val bitmap = loadBitmap(context, image)
        if (bitmap == null) {
            OcrSnapshot(emptyList())
        } else {
            recognise(bitmap)
        }
    } catch (t: Throwable) {
        Log.w(TAG, "could not read the receipt", t)
        OcrSnapshot(emptyList())
    }

    private suspend fun recognise(bitmap: Bitmap): OcrSnapshot {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val width = bitmap.width.toFloat().coerceAtLeast(1f)
        val height = bitmap.height.toFloat().coerceAtLeast(1f)

        val lines = suspendCancellableCoroutine { continuation ->
            recognizer.process(InputImage.fromBitmap(bitmap, 0))
                .addOnSuccessListener { text ->
                    val out = text.textBlocks
                        .flatMap { block -> block.lines }
                        .mapNotNull { line ->
                            val box = line.boundingBox ?: return@mapNotNull null
                            OcrLine(
                                text = line.text,
                                left = box.left / width,
                                top = box.top / height,
                                right = box.right / width,
                                bottom = box.bottom / height,
                            )
                        }
                        .sortedWith(compareBy({ it.top }, { it.left }))
                    continuation.resume(out)
                }
                .addOnFailureListener { error ->
                    Log.w(TAG, "recognition failed", error)
                    continuation.resume(emptyList())
                }
                .addOnCanceledListener { continuation.resume(emptyList()) }
        }
        return OcrSnapshot(lines, bitmap.width, bitmap.height)
    }

    private fun loadBitmap(context: Context, uri: Uri): Bitmap? {
        val raw = if (isPdf(context, uri)) renderFirstPage(context, uri) else decode(context, uri)
        return raw?.let(::upscaleIfSmall)
    }

    private fun decode(context: Context, uri: Uri): Bitmap? =
        runCatching {
            val source = android.graphics.ImageDecoder.createSource(context.contentResolver, uri)
            android.graphics.ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.isMutableRequired = false
            }
        }.getOrElse {
            Log.w(TAG, "could not decode the shared image", it)
            null
        }

    /** Small images lose their small print; recognition is far better with something to look at. */
    private fun upscaleIfSmall(bitmap: Bitmap): Bitmap {
        if (bitmap.width >= MIN_WIDTH_FOR_OCR) return bitmap
        val scale = MIN_WIDTH_FOR_OCR.toFloat() / bitmap.width
        return runCatching {
            Bitmap.createScaledBitmap(
                bitmap,
                MIN_WIDTH_FOR_OCR,
                (bitmap.height * scale).toInt().coerceAtLeast(1),
                true,
            )
        }.getOrDefault(bitmap)
    }

    private fun isPdf(context: Context, uri: Uri): Boolean =
        context.contentResolver.getType(uri) == "application/pdf" ||
            uri.toString().endsWith(".pdf", ignoreCase = true)

    /** Some apps share a receipt as a one-page PDF; Android rasterises it with no extra library. */
    private fun renderFirstPage(context: Context, uri: Uri): Bitmap? = try {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                if (renderer.pageCount == 0) {
                    null
                } else {
                    renderer.openPage(0).use { page ->
                        val bitmap = Bitmap.createBitmap(
                            page.width * 2,
                            page.height * 2,
                            Bitmap.Config.ARGB_8888,
                        )
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmap
                    }
                }
            }
        }
    } catch (t: Throwable) {
        Log.w(TAG, "could not rasterise the shared pdf", t)
        null
    }
}
