package com.example.authenticator.features.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** QR-only ML Kit scanner using the model bundled in the APK (works offline). */
object QrScannerFactory {
    fun create(): BarcodeScanner = BarcodeScanning.getClient(
        BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build(),
    )
}

/**
 * Decodes QR codes from an image the user picked. The image is read once, downsampled
 * in memory and never copied or stored.
 */
class QrImageDecoder @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    suspend fun decode(uri: Uri): List<String> {
        val bitmap = withContext(Dispatchers.IO) { loadSampledBitmap(uri) } ?: return emptyList()
        val scanner = QrScannerFactory.create()
        return try {
            suspendCancellableCoroutine { continuation ->
                scanner.process(InputImage.fromBitmap(bitmap, 0))
                    .addOnSuccessListener { barcodes ->
                        if (continuation.isActive) continuation.resume(barcodes.mapNotNull { it.rawValue })
                    }
                    .addOnFailureListener {
                        if (continuation.isActive) continuation.resume(emptyList())
                    }
            }
        } finally {
            scanner.close()
            bitmap.recycle()
        }
    }

    private fun loadSampledBitmap(uri: Uri): Bitmap? = try {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            null
        } else {
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_DIMENSION) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        }
    } catch (e: IOException) {
        null
    } catch (e: SecurityException) {
        null
    } catch (e: OutOfMemoryError) {
        null
    }

    private companion object {
        const val MAX_DIMENSION = 2048
    }
}
