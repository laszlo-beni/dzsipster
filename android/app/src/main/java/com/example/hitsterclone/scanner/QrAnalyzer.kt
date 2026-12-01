package com.example.hitsterclone.scanner

import android.annotation.SuppressLint
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.common.InputImage

/**
 * ImageAnalysis.Analyzer that decodes QR codes via ML Kit and emits the raw
 * value through [onScanned]. A debounce window prevents the same code from
 * firing many times while it stays in frame.
 */
class QrAnalyzer(
    private val onScanned: (String) -> Unit,
    private val debounceMs: Long = 1500L,
) : ImageAnalysis.Analyzer {

    private val scanner = BarcodeScanning.getClient(
        BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
    )

    private var lastHitAt: Long = 0L
    private var lastValue: String? = null

    @SuppressLint("UnsafeOptInUsageError")
    @OptIn(ExperimentalGetImage::class)
    override fun analyze(proxy: ImageProxy) {
        val media = proxy.image
        if (media == null) {
            proxy.close()
            return
        }
        val image = InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees)
        scanner.process(image)
            .addOnSuccessListener { barcodes ->
                val value = barcodes.firstOrNull()?.rawValue ?: return@addOnSuccessListener
                val now = System.currentTimeMillis()
                if (value == lastValue && now - lastHitAt < debounceMs) return@addOnSuccessListener
                lastValue = value
                lastHitAt = now
                onScanned(value)
            }
            .addOnCompleteListener { proxy.close() }
    }
}
