package com.windroid.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Builds the per-program launcher APK on the device from the template bundled in Windroid's
 * assets (produced by the :stub module). The heavy lifting is in [StubApkAssembler]; this
 * class only adds the Android-specific parts (assets, Bitmap -> PNG).
 */
object StubApkBuilder {
    private const val TEMPLATE_ASSET = "windroid/stub-template.apk"
    private const val KEYSTORE_ASSET = "windroid/stub-signing.p12"

    /** "com.windroid.app.p" + [programId]; [programId] must be 12 lowercase hex characters. */
    fun packageNameFor(programId: String): String = StubApkAssembler.packageNameFor(programId)

    /**
     * Writes a signed launcher APK for the program to [out]. Blocking (disk + crypto): call it
     * off the main thread.
     *
     * @param label program name shown in the app drawer (trimmed, at most 50 characters)
     * @param icon launcher icon, scaled to 192x192; null keeps the template's generic icon
     */
    fun build(context: Context, programId: String, label: String, icon: Bitmap?, out: File) {
        val assets = context.assets
        val template = assets.open(TEMPLATE_ASSET).use { it.readBytes() }
        val iconPng = icon?.let { toLauncherPng(it) }
        assets.open(KEYSTORE_ASSET).use { keystore ->
            StubApkAssembler.build(
                template = template,
                programId = programId,
                label = label,
                iconPng = iconPng,
                keystore = keystore,
                out = out,
                workDir = out.absoluteFile.parentFile ?: context.cacheDir,
            )
        }
    }

    /** Scales [icon] into a 192x192 ARGB bitmap (aspect ratio kept, centered) and encodes PNG. */
    private fun toLauncherPng(icon: Bitmap): ByteArray {
        val size = StubApkAssembler.ICON_SIZE_PX
        val scaled = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        try {
            val scale = minOf(size.toFloat() / icon.width, size.toFloat() / icon.height)
            val w = (icon.width * scale).toInt().coerceIn(1, size)
            val h = (icon.height * scale).toInt().coerceIn(1, size)
            val left = (size - w) / 2
            val top = (size - h) / 2
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            Canvas(scaled).drawBitmap(icon, null, Rect(left, top, left + w, top + h), paint)
            return ByteArrayOutputStream().also { scaled.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        } finally {
            scaled.recycle()
        }
    }
}
