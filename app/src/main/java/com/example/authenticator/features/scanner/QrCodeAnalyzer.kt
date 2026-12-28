package com.example.authenticator.features.scanner

import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.atomic.AtomicBoolean

/**
 * CameraX analyzer that runs the bundled ML Kit QR detector on preview frames.
 * Frames are processed in memory and closed immediately; nothing is saved or uploaded.
 */
class QrCodeAnalyzer(
    private val scanner: BarcodeScanner,
    private val onPayload: (String) -> Unit,
) : ImageAnalysis.Analyzer {

    private val stopped = AtomicBoolean(false)

    /** Stops delivering results (after a successful scan). */
    fun stop() = stopped.set(true)

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {
        val mediaImage = imageProxy.image
        if (stopped.get() || mediaImage == null) {
            imageProxy.close()
            return
        }
        val input = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
        scanner.process(input)
            .addOnSuccessListener { barcodes ->
                if (stopped.get()) return@addOnSuccessListener
                barcodes.firstNotNullOfOrNull { it.rawValue }?.let(onPayload)
            }
            .addOnCompleteListener { imageProxy.close() }
    }
}
