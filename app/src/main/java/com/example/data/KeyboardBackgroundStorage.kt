package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Copies user-selected gallery photos into app-internal storage so both the main app and
 * BornoInputMethodService can render the background offline across any host app without
 * URI permission expiration or storage permissions.
 */
object KeyboardBackgroundStorage {

    private const val FILE_PREFIX = "aaboard_bg_"
    private const val MAX_DIMENSION_PX = 1080

    fun saveBackgroundFromUri(context: Context, uri: Uri): String? {
        val appContext = context.applicationContext
        val decoded = decodeScaledBitmap(appContext, uri) ?: return null
        return try {
            val outFile = File(appContext.filesDir, "${FILE_PREFIX}${System.currentTimeMillis()}.jpg")
            FileOutputStream(outFile).use { stream ->
                decoded.compress(Bitmap.CompressFormat.JPEG, 88, stream)
            }
            // Clean up older background images after writing the new one
            appContext.filesDir.listFiles()?.forEach { file ->
                if (file.name.startsWith(FILE_PREFIX) && file.absolutePath != outFile.absolutePath) {
                    file.delete()
                }
            }
            outFile.absolutePath
        } catch (_: Exception) {
            null
        } finally {
            decoded.recycle()
        }
    }

    fun deleteBackgroundFile(path: String?) {
        if (path.isNullOrBlank()) return
        try {
            val file = File(path)
            if (file.exists()) {
                file.delete()
            }
        } catch (_: Exception) {
        }
    }

    fun loadImageBitmap(path: String?): ImageBitmap? {
        if (path.isNullOrBlank()) return null
        return try {
            val file = File(path)
            if (!file.exists()) return null
            val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
            BitmapFactory.decodeFile(file.absolutePath, opts)?.asImageBitmap()
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeScaledBitmap(context: Context, uri: Uri): Bitmap? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val w = info.size.width
                    val h = info.size.height
                    val longest = max(w, h)
                    if (longest > MAX_DIMENSION_PX && longest > 0) {
                        val scale = MAX_DIMENSION_PX.toFloat() / longest.toFloat()
                        decoder.setTargetSize(
                            (w * scale).roundToInt().coerceAtLeast(1),
                            (h * scale).roundToInt().coerceAtLeast(1)
                        )
                    }
                }
            } else {
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, boundsOpts)
                }
                val srcW = boundsOpts.outWidth
                val srcH = boundsOpts.outHeight
                if (srcW <= 0 || srcH <= 0) return null

                var sampleSize = 1
                while (max(srcW / sampleSize, srcH / sampleSize) > MAX_DIMENSION_PX * 2) {
                    sampleSize *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, decodeOpts)
                } ?: return null

                val longest = max(raw.width, raw.height)
                if (longest > MAX_DIMENSION_PX) {
                    val scale = MAX_DIMENSION_PX.toFloat() / longest.toFloat()
                    val scaled = Bitmap.createScaledBitmap(
                        raw,
                        (raw.width * scale).roundToInt().coerceAtLeast(1),
                        (raw.height * scale).roundToInt().coerceAtLeast(1),
                        true
                    )
                    if (scaled !== raw) raw.recycle()
                    scaled
                } else {
                    raw
                }
            }
        } catch (_: Exception) {
            null
        }
    }
}
