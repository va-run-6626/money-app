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
import com.moneytracker.domain.sms.ReceiptText
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Reads a shared receipt screenshot. The recogniser model is bundled in the APK and runs entirely
 * on the device — nothing is uploaded, and the app has no INTERNET permission to upload it with.
 */
object ReceiptOcr {

    private const val TAG = "MoneyOcr"

    /** Returns the receipt's lines already flattened for the parser, or an empty string. */
    suspend fun read(context: Context, image: Uri): String = try {
        val input = if (isPdf(context, image)) {
            val page = renderFirstPage(context, image)
            if (page == null) null else InputImage.fromBitmap(page, 0)
        } else {
            InputImage.fromFilePath(context, image)
        } ?: return ""
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val lines = suspendCancellableCoroutine { continuation ->
            recognizer.process(input)
                .addOnSuccessListener { text ->
                    continuation.resume(text.textBlocks.flatMap { block -> block.lines.map { it.text } })
                }
                .addOnFailureListener { error ->
                    Log.w(TAG, "could not read the receipt", error)
                    continuation.resume(emptyList())
                }
                .addOnCanceledListener { continuation.resume(emptyList()) }
        }
        ReceiptText.flatten(lines)
    } catch (t: Throwable) {
        Log.w(TAG, "could not open the shared image", t)
        ""
    }

    private fun isPdf(context: Context, uri: Uri): Boolean =
        context.contentResolver.getType(uri) == "application/pdf" ||
            uri.toString().endsWith(".pdf", ignoreCase = true)

    /**
     * Some apps share a receipt as a one-page PDF. Android can rasterise it without any extra
     * dependency, and the recogniser reads the bitmap exactly as it would a screenshot.
     */
    private fun renderFirstPage(context: Context, uri: Uri): Bitmap? = try {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                if (renderer.pageCount == 0) {
                    null
                } else {
                    renderer.openPage(0).use { page ->
                        // Render at 2x so small print survives recognition.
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
