package com.moneytracker.share

import android.content.Context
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
        val input = InputImage.fromFilePath(context, image)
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
}
