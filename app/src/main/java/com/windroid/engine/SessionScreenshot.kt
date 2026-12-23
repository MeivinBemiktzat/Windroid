package com.windroid.engine

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.provider.MediaStore
import android.view.PixelCopy
import android.view.SurfaceView
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Screenshot of the program only (the X server surface, without Windroid's buttons over it),
 * saved to Pictures/Windroid in the phone's gallery.
 */
object SessionScreenshot {
    private const val FOLDER = "Windroid"

    class Saved(val uri: Uri, val displayPath: String)

    fun fileName(programName: String, time: Long = System.currentTimeMillis()): String {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH-mm-ss", Locale.US).format(Date(time))
        val base = SessionFiles.safeName(programName.ifBlank { "Windroid" }).take(60)
        return "$base $stamp.png"
    }

    /** Copies the surface's pixels; [done] gets the bitmap (or null) on the main thread. */
    fun capture(view: SurfaceView, done: (Bitmap?) -> Unit) {
        val w = view.width
        val h = view.height
        val holder = view.holder
        if (w <= 0 || h <= 0 || holder.surface == null || !holder.surface.isValid) { done(null); return }
        val bitmap = runCatching { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }.getOrNull() ?: run { done(null); return }
        val thread = HandlerThread("windroid-screenshot").apply { start() }
        val main = Handler(view.context.mainLooper)
        try {
            PixelCopy.request(view, bitmap, { result ->
                thread.quitSafely()
                main.post { done(if (result == PixelCopy.SUCCESS) bitmap else null) }
            }, Handler(thread.looper))
        } catch (e: RuntimeException) {
            thread.quitSafely()
            done(null)
        }
    }

    /** Saves [bitmap] as PNG into the gallery (Pictures/Windroid). Runs on a worker thread. */
    fun save(context: Context, bitmap: Bitmap, name: String): Saved? = runCatching {
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/" + FOLDER)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
            resolver.openOutputStream(uri)!!.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            Saved(uri, Environment.DIRECTORY_PICTURES + "/" + FOLDER + "/" + name)
        } else {
            val canWritePublic = context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
            @Suppress("DEPRECATION")
            val dir = if (canWritePublic) File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), FOLDER)
                      else File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir, FOLDER)
            dir.mkdirs()
            val file = SessionFiles.uniqueFile(dir, name)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (canWritePublic) {
                @Suppress("DEPRECATION")
                context.sendBroadcast(Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, Uri.fromFile(file)))
            }
            val shareCopy = File(File(context.filesDir, "share").apply { mkdirs() }, file.name)
            file.copyTo(shareCopy, overwrite = true)
            Saved(FileProvider.getUriForFile(context, context.packageName + ".FileProvider", shareCopy), file.path)
        }
    }.getOrNull()

    fun shareIntent(saved: Saved, title: CharSequence): Intent = Intent.createChooser(
        Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, saved.uri)
            clipData = android.content.ClipData.newRawUri("", saved.uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }, title)
}
