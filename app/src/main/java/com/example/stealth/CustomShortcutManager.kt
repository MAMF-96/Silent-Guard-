package com.example.stealth

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.Icon
import android.os.Build
import android.util.LruCache
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

enum class CustomIconGlyph(val displayName: String, val iconRes: Int) {
    SHIELD("Cyber Shield", R.drawable.ic_launcher_cyber),
    CALCULATOR("Calculator", R.drawable.ic_alias_calculator),
    NOTES("Notes Document", R.drawable.ic_alias_notes),
    WEATHER("Sun & Cloud", R.drawable.ic_alias_weather),
    SETTINGS("Gear & Tools", R.drawable.ic_alias_settings),
    FILES("Folder & Files", R.drawable.ic_alias_files),
    FITNESS("Heart Pulse", R.drawable.ic_alias_fitness),
    TASKS("Checklist", R.drawable.ic_alias_tasks)
}

enum class CustomColorTheme(val displayName: String, val bgColor: Long, val fgColor: Long) {
    CYAN_DARK("Obsidian Cyan", 0xFF0A0E17, 0xFF00E5FF),
    NAVY_BLUE("Navy Blue", 0xFF1E3A8A, 0xFF60A5FA),
    EMERALD_GREEN("Emerald", 0xFF065F46, 0xFF34D399),
    PURPLE_VIOLET("Royal Violet", 0xFF581C87, 0xFFA78BFA),
    SUNSET_AMBER("Amber Warm", 0xFF78350F, 0xFFFBBF24),
    ROSE_RED("Crimson Rose", 0xFF881337, 0xFFFB7185),
    STEALTH_SLATE("Stealth Slate", 0xFF1E293B, 0xFF94A3B8)
}

private val iconCache = LruCache<Int, Bitmap>(15)

object CustomShortcutManager {

    fun getCachedDrawableBitmap(context: Context, @androidx.annotation.DrawableRes resId: Int, sizePx: Int = 192): Bitmap? {
        val cached = iconCache.get(resId)
        if (cached != null && !cached.isRecycled) return cached
        
        return try {
            val drawable = ContextCompat.getDrawable(context, resId) ?: return null
            val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, sizePx, sizePx)
            drawable.draw(canvas)
            iconCache.put(resId, bitmap)
            bitmap
        } catch (e: Exception) {
            null
        }
    }

    fun createShortcutBitmap(
        context: Context,
        glyph: CustomIconGlyph,
        theme: CustomColorTheme,
        sizePx: Int = 192
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Draw background shape (rounded squircle)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = theme.bgColor.toInt()
            style = Paint.Style.FILL
        }
        val cornerRadius = sizePx * 0.26f
        canvas.drawRoundRect(RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat()), cornerRadius, cornerRadius, paint)

        // Subtle inner border
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = theme.fgColor.toInt()
            style = Paint.Style.STROKE
            strokeWidth = sizePx * 0.02f
            alpha = 80
        }
        canvas.drawRoundRect(RectF(sizePx * 0.02f, sizePx * 0.02f, sizePx * 0.98f, sizePx * 0.98f), cornerRadius, cornerRadius, borderPaint)

        // Draw vector drawable glyph in center
        val drawable = ContextCompat.getDrawable(context, glyph.iconRes)
        if (drawable != null) {
            val padding = (sizePx * 0.20f).toInt()
            drawable.setBounds(padding, padding, sizePx - padding, sizePx - padding)
            drawable.draw(canvas)
        }

        return bitmap
    }

    fun pinCustomShortcut(
        context: Context,
        customName: String,
        glyph: CustomIconGlyph,
        theme: CustomColorTheme
    ): Boolean {
        val bitmap = createShortcutBitmap(context, glyph, theme)
        return pinShortcutWithBitmap(context, customName, bitmap)
    }

    /**
     * Full-bleed adaptive-icon bitmap (background then foreground layer) of [alias] in [pack],
     * for [Icon.createWithAdaptiveBitmap]. Returns null for GENERIC / non-disguise profiles.
     */
    fun createPackAdaptiveBitmap(
        context: Context,
        alias: LauncherAlias,
        pack: IconPack,
        sizePx: Int = 216
    ): Bitmap? {
        val layers = iconPackLayers(alias, pack) ?: return null
        return try {
            val background = ContextCompat.getDrawable(context, layers.background) ?: return null
            val foreground = ContextCompat.getDrawable(context, layers.foreground) ?: return null
            val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            background.setBounds(0, 0, sizePx, sizePx)
            background.draw(canvas)
            foreground.setBounds(0, 0, sizePx, sizePx)
            foreground.draw(canvas)
            bitmap
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Pins a launcher shortcut named [customName] that uses [alias]'s icon in [pack]
     * (falls back to the classic icon for GENERIC and the branded profiles).
     */
    fun pinAliasShortcut(
        context: Context,
        customName: String,
        alias: LauncherAlias,
        pack: IconPack
    ): Boolean {
        val adaptive = createPackAdaptiveBitmap(context, alias, pack)
        if (adaptive != null) {
            return pinShortcutWithIcon(context, customName, Icon.createWithAdaptiveBitmap(adaptive))
        }
        val classic = getCachedDrawableBitmap(context, alias.iconRes) ?: return false
        return pinShortcutWithBitmap(context, customName, classic)
    }

    fun createCustomImageShortcutBitmap(
        sourceBitmap: Bitmap,
        sizePx: Int = 192
    ): Bitmap {
        val output = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)

        // Rounded squircle mask for app icon
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val cornerRadius = sizePx * 0.26f
        val rect = RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat())

        // Create rounded background path / clipping
        val path = android.graphics.Path().apply {
            addRoundRect(rect, cornerRadius, cornerRadius, android.graphics.Path.Direction.CW)
        }
        canvas.clipPath(path)

        // Scale and draw source image center-cropped
        val scale = maxOf(sizePx.toFloat() / sourceBitmap.width, sizePx.toFloat() / sourceBitmap.height)
        val scaledWidth = sourceBitmap.width * scale
        val scaledHeight = sourceBitmap.height * scale
        val left = (sizePx - scaledWidth) / 2f
        val top = (sizePx - scaledHeight) / 2f

        val destRect = RectF(left, top, left + scaledWidth, top + scaledHeight)
        canvas.drawBitmap(sourceBitmap, null, destRect, paint)

        // Draw subtle border around icon edge
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = sizePx * 0.02f
            alpha = 70
        }
        canvas.drawRoundRect(RectF(1f, 1f, sizePx - 1f, sizePx - 1f), cornerRadius, cornerRadius, borderPaint)

        return output
    }

    fun pinShortcutWithBitmap(
        context: Context,
        customName: String,
        bitmap: Bitmap
    ): Boolean = pinShortcutWithIcon(context, customName, Icon.createWithBitmap(bitmap))

    private fun pinShortcutWithIcon(
        context: Context,
        customName: String,
        icon: Icon
    ): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val shortcutManager = context.getSystemService(ShortcutManager::class.java) ?: return false
            if (!shortcutManager.isRequestPinShortcutSupported) return false

            val finalName = customName.trim().ifBlank { "Silent Guard" }

            val intent = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }

            val shortcutId = "user_shortcut_${System.currentTimeMillis()}"
            val pinShortcutInfo = ShortcutInfo.Builder(context, shortcutId)
                .setShortLabel(finalName)
                .setLongLabel(finalName)
                .setIcon(icon)
                .setIntent(intent)
                .build()

            return shortcutManager.requestPinShortcut(pinShortcutInfo, null)
        }
        return false
    }

    fun saveCustomIconToDisk(context: Context, bitmap: Bitmap): String {
        return try {
            val file = java.io.File(context.filesDir, "custom_user_app_icon.png")
            java.io.FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            file.absolutePath
        } catch (e: Exception) {
            ""
        }
    }

    fun decodeUriToBitmap(context: Context, uri: android.net.Uri, maxDimension: Int = 512): Bitmap? {
        return try {
            val options = android.graphics.BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                android.graphics.BitmapFactory.decodeStream(stream, null, options)
            }
            var sampleSize = 1
            while (options.outWidth / sampleSize > maxDimension * 2 || options.outHeight / sampleSize > maxDimension * 2) {
                sampleSize *= 2
            }
            val decodeOptions = android.graphics.BitmapFactory.Options().apply {
                inSampleSize = sampleSize
            }
            val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
                android.graphics.BitmapFactory.decodeStream(stream, null, decodeOptions)
            } ?: return null

            // Scale to maxDimension while maintaining aspect ratio
            val scale = maxDimension.toFloat() / maxOf(raw.width, raw.height)
            if (scale < 1.0f) {
                val targetW = (raw.width * scale).toInt().coerceAtLeast(1)
                val targetH = (raw.height * scale).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(raw, targetW, targetH, true)
            } else {
                raw
            }
        } catch (e: Exception) {
            null
        }
    }

    fun loadCustomIconFromDisk(path: String): Bitmap? {
        if (path.isBlank()) return null
        return try {
            val file = java.io.File(path)
            if (file.exists()) {
                android.graphics.BitmapFactory.decodeFile(file.absolutePath)
            } else null
        } catch (e: Exception) {
            null
        }
    }
}
