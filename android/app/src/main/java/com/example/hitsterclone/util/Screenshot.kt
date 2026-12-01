package com.example.hitsterclone.util

import android.app.Activity
import android.content.ContentValues
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import android.view.PixelCopy
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAG = "Screenshot"

/**
 * Capture the entire window (camera preview + Compose overlays) as a PNG
 * and save to the device's gallery under Pictures/Dzsipster/.
 *
 * On Android 10+ no storage permission is needed (scoped storage via MediaStore).
 * On older Android, the manifest must declare WRITE_EXTERNAL_STORAGE.
 */
fun captureAndSaveScreenshot(
    activity: Activity,
    onResult: (success: Boolean, errorMessage: String?) -> Unit,
) {
    val window = activity.window
    val view = window.decorView
    val width = view.width
    val height = view.height

    if (width == 0 || height == 0) {
        onResult(false, "Empty window")
        return
    }

    val bitmap = try {
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    } catch (e: Throwable) {
        Log.e(TAG, "Bitmap allocation failed", e)
        onResult(false, "Memory error")
        return
    }

    try {
        PixelCopy.request(
            window,
            bitmap,
            { result ->
                if (result == PixelCopy.SUCCESS) {
                    saveToGallery(activity, bitmap) { ok, err ->
                        bitmap.recycle()
                        onResult(ok, err)
                    }
                } else {
                    bitmap.recycle()
                    Log.w(TAG, "PixelCopy failed with result $result")
                    onResult(false, "Capture failed (code $result)")
                }
            },
            Handler(Looper.getMainLooper()),
        )
    } catch (e: Throwable) {
        Log.e(TAG, "PixelCopy threw", e)
        bitmap.recycle()
        onResult(false, e.message)
    }
}

private fun saveToGallery(
    activity: Activity,
    bitmap: Bitmap,
    onResult: (success: Boolean, errorMessage: String?) -> Unit,
) {
    val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
    val name = "dzsipster_$timestamp.png"

    val resolver = activity.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, name)
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Dzsipster")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
    }

    val uri = try {
        resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
    } catch (e: Throwable) {
        Log.e(TAG, "Insert failed", e)
        null
    }
    if (uri == null) {
        onResult(false, "Could not create file in gallery")
        return
    }

    try {
        resolver.openOutputStream(uri)?.use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        } ?: throw IllegalStateException("openOutputStream returned null")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        onResult(true, null)
    } catch (e: Throwable) {
        Log.e(TAG, "Write failed", e)
        resolver.delete(uri, null, null)
        onResult(false, e.message)
    }
}
