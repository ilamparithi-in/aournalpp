package dev.ilamparithi.aournalpp.runtime

import android.annotation.SuppressLint
import android.app.WallpaperManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.util.Log
import java.io.File

object WallpaperHelper {
    private const val TAG = "WallpaperHelper"

    const val MODE_SYSTEM = "system"
    const val MODE_CUSTOM = "custom"
    const val MODE_THEME = "theme"

    const val PREF_KEY_WALLPAPER_MODE = AppPreferences.PREF_KEY_WALLPAPER_MODE
    private const val CUSTOM_WALLPAPER_FILENAME = "custom_wallpaper.png"

    fun getCustomWallpaperFile(context: Context): File {
        return File(context.filesDir, CUSTOM_WALLPAPER_FILENAME)
    }

    fun getWallpaperMode(context: Context): String {
        val prefs = AppPreferences.getGeneralPrefs(context)
        return prefs.getString(PREF_KEY_WALLPAPER_MODE, MODE_SYSTEM) ?: MODE_SYSTEM
    }

    fun setWallpaperMode(context: Context, mode: String) {
        val prefs = AppPreferences.getGeneralPrefs(context)
        prefs.edit().putString(PREF_KEY_WALLPAPER_MODE, mode).apply()
    }

    private const val MAX_CUSTOM_WALLPAPER_BYTES = 20L * 1024L * 1024L // 20 MiB

    fun saveCustomWallpaper(context: Context, sourceUri: Uri): Result<Unit> = runCatching {
        val destFile = getCustomWallpaperFile(context)
        val tempFile = File(destFile.parentFile, "${destFile.name}.tmp")
        try {
            var totalBytes = 0L
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                tempFile.outputStream().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        totalBytes += read
                        if (totalBytes > MAX_CUSTOM_WALLPAPER_BYTES) {
                            error("Wallpaper image exceeds maximum allowed size (20 MB)")
                        }
                        output.write(buffer, 0, read)
                    }
                }
            } ?: error("Failed to open source image stream")

            if (totalBytes == 0L) {
                error("Selected image file is empty")
            }

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(tempFile.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0 || bounds.outMimeType == null) {
                error("Selected file is not a valid supported image")
            }

            if (destFile.exists()) {
                destFile.delete()
            }
            if (!tempFile.renameTo(destFile)) {
                tempFile.copyTo(destFile, overwrite = true)
                tempFile.delete()
            }
            setWallpaperMode(context, MODE_CUSTOM)
        } catch (e: Exception) {
            tempFile.delete()
            throw e
        }
    }

    fun clearCustomWallpaper(context: Context) {
        val file = getCustomWallpaperFile(context)
        if (file.exists()) {
            file.delete()
        }
        setWallpaperMode(context, MODE_SYSTEM)
    }

    fun resolveWallpaperBitmap(
        context: Context,
        targetWidth: Int = 0,
        targetHeight: Int = 0
    ): Bitmap {
        val mode = getWallpaperMode(context)
        val w = if (targetWidth > 0) targetWidth else context.resources.displayMetrics.widthPixels
        val h = if (targetHeight > 0) targetHeight else context.resources.displayMetrics.heightPixels

        if (mode == MODE_CUSTOM) {
            val customFile = getCustomWallpaperFile(context)
            if (customFile.exists() && customFile.length() > 0L) {
                try {
                    val decoded = BitmapFactory.decodeFile(customFile.absolutePath)
                    if (decoded != null) {
                        return scaleBitmap(decoded, w, h)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to decode custom wallpaper image, falling back to system", e)
                }
            }
        }

        if (mode == MODE_SYSTEM) {
            try {
                val drawable = tryGetSystemWallpaperDrawable(context)
                if (drawable != null) {
                    return drawableToBitmap(drawable, w, h)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to extract system wallpaper drawable", e)
            }
        }

        return generateThemeBackdrop(context, w, h)
    }

    /**
     * Fetches the system wallpaper when storage access is available; falls back to null on SecurityException.
     * Suppressed because :runtime-manager is a library module and MANAGE_EXTERNAL_STORAGE is declared in :app.
     */
    @SuppressLint("MissingPermission")
    private fun tryGetSystemWallpaperDrawable(context: Context): Drawable? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            return null
        }
        return try {
            WallpaperManager.getInstance(context).drawable
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun drawableToBitmap(drawable: Drawable, targetWidth: Int, targetHeight: Int): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            return scaleBitmap(drawable.bitmap, targetWidth, targetHeight)
        }

        val width = if (drawable.intrinsicWidth > 0) drawable.intrinsicWidth else targetWidth
        val height = if (drawable.intrinsicHeight > 0) drawable.intrinsicHeight else targetHeight

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)

        return scaleBitmap(bitmap, targetWidth, targetHeight)
    }

    private fun scaleBitmap(source: Bitmap, targetWidth: Int, targetHeight: Int): Bitmap {
        if (source.width == targetWidth && source.height == targetHeight) {
            return source
        }
        return Bitmap.createScaledBitmap(source, targetWidth, targetHeight, true)
    }

    fun generateThemeBackdrop(context: Context, width: Int, height: Int): Bitmap {
        val w = if (width > 0) width else 1080
        val h = if (height > 0) height else 1920
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val nightModeFlags = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val isDark = nightModeFlags == Configuration.UI_MODE_NIGHT_YES

        val topColor = if (isDark) Color.rgb(26, 27, 38) else Color.rgb(238, 242, 246)
        val bottomColor = if (isDark) Color.rgb(18, 18, 26) else Color.rgb(218, 224, 233)

        val paint = Paint().apply {
            shader = LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                topColor, bottomColor, Shader.TileMode.CLAMP
            )
        }

        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        return bitmap
    }

    fun exportBitmapToPpm(bitmap: Bitmap, targetFile: File): Result<Unit> = runCatching {
        targetFile.outputStream().buffered(64 * 1024).use { out ->
            val width = bitmap.width
            val height = bitmap.height
            val header = "P6\n$width $height\n255\n".toByteArray(Charsets.US_ASCII)
            out.write(header)

            val rowPixels = IntArray(width)
            val rowBytes = ByteArray(width * 3)

            for (y in 0 until height) {
                bitmap.getPixels(rowPixels, 0, width, 0, y, width, 1)
                for (x in 0 until width) {
                    val c = rowPixels[x]
                    rowBytes[x * 3 + 0] = ((c shr 16) and 0xFF).toByte()
                    rowBytes[x * 3 + 1] = ((c shr 8) and 0xFF).toByte()
                    rowBytes[x * 3 + 2] = (c and 0xFF).toByte()
                }
                out.write(rowBytes)
            }
        }
    }
}
