package ru.layerpilot.data.identity

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import ru.layerpilot.MainActivity
import java.io.File

/**
 * Пользовательская иконка. Android не позволяет подменить иконку уже
 * установленного приложения без переустановки, поэтому сохраняем фото
 * и закрепляем его как отдельный ярлык на рабочем столе.
 */
object CustomIconStore {
    private const val MAX_BYTES = 12 * 1024 * 1024
    private const val MAX_SIDE = 1024

    private fun file(context: Context): File = File(context.filesDir, "custom_icon.png")

    fun save(context: Context, uri: Uri): Boolean = runCatching {
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            readLimited(input, MAX_BYTES)
        } ?: return false

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false

        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, MAX_SIDE)
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return false
        val square = cropSquare(decoded)
        try {
            file(context).outputStream().use { out ->
                square.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        } finally {
            if (!square.isRecycled) square.recycle()
        }
        true
    }.getOrDefault(false)

    fun clear(context: Context) {
        runCatching { file(context).delete() }
    }

    fun load(context: Context): Bitmap? = runCatching {
        val path = file(context).absolutePath
        if (!File(path).exists()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, MAX_SIDE)
        }
        BitmapFactory.decodeFile(path, options)
    }.getOrNull()

    fun pin(context: Context, label: String): Boolean = runCatching {
        val bitmap = load(context) ?: return false
        val shortcut = ShortcutInfoCompat.Builder(context, "bambuk_custom_icon")
            .setShortLabel(label.take(24))
            .setLongLabel(label)
            .setIcon(IconCompat.createWithAdaptiveBitmap(bitmap))
            .setIntent(
                Intent(context, MainActivity::class.java).apply {
                    action = Intent.ACTION_MAIN
                    addCategory(Intent.CATEGORY_LAUNCHER)
                },
            )
            .build()
        ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
        true
    }.getOrDefault(false)

    private fun readLimited(input: java.io.InputStream, limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > limit) throw IllegalArgumentException("Изображение слишком большое")
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun sampleSize(width: Int, height: Int, maxSide: Int): Int {
        var sample = 1
        while (width / sample > maxSide || height / sample > maxSide) {
            sample *= 2
        }
        return sample
    }

    private fun cropSquare(bitmap: Bitmap): Bitmap {
        val side = minOf(bitmap.width, bitmap.height)
        if (side <= 0) return bitmap
        if (side == bitmap.width && side == bitmap.height) return bitmap
        val x = (bitmap.width - side) / 2
        val y = (bitmap.height - side) / 2
        val cropped = Bitmap.createBitmap(bitmap, x, y, side, side)
        if (cropped !== bitmap) bitmap.recycle()
        return cropped
    }
}
