package com.windroid.engine

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * Per-program options for the running session (how Back behaves, the volume keys, the mouse, the
 * floating tools button...). Kept next to the program (files/programs/<id>/session.json), read by
 * the engine process when the program starts and edited both from the program's page and from the
 * tools menu while it runs. Pure parts (JSON, clamping) are unit-tested.
 */
data class SessionOptions(
    /** Back asks what to do (exit / Esc / menu); otherwise [backAction] runs directly. */
    val backAction: BackAction = BackAction.ASK,
    val keepScreenOn: Boolean = true,
    /** Keep the program running while Windroid is in the background (installs, downloads). */
    val runInBackground: Boolean = false,
    val volumeKeys: VolumeKeys = VolumeKeys.NONE,
    val touchMode: TouchMode = TouchMode.DEFAULT,
    /** Multiplier of the cursor speed in touchpad mode. */
    val pointerSpeed: Float = 1f,
    val showCursor: Boolean = true,
    val touchCircles: Boolean = false,
    val fadeTools: Boolean = true,
    val toolsHidden: Boolean = false,
    val haptics: Boolean = true,
    val batteryWarning: Boolean = true,
    val keyboardHebrew: Boolean = false,
    /** Floating button position, relative (0..1). */
    val handleX: Float = 1f,
    val handleY: Float = 0.35f,
    /** How long the program took to show its first window last time (ms), 0 = unknown. */
    val lastLoadMs: Long = 0,
) {
    enum class BackAction { ASK, MENU, ESC }
    enum class VolumeKeys { NONE, PAGE, WHEEL, ARROWS }
    enum class TouchMode { DEFAULT, DIRECT, TOUCHPAD }

    fun toJson(): JSONObject = JSONObject()
        .put("backAction", backAction.name)
        .put("keepScreenOn", keepScreenOn)
        .put("runInBackground", runInBackground)
        .put("volumeKeys", volumeKeys.name)
        .put("touchMode", touchMode.name)
        .put("pointerSpeed", pointerSpeed.toDouble())
        .put("showCursor", showCursor)
        .put("touchCircles", touchCircles)
        .put("fadeTools", fadeTools)
        .put("toolsHidden", toolsHidden)
        .put("haptics", haptics)
        .put("batteryWarning", batteryWarning)
        .put("keyboardHebrew", keyboardHebrew)
        .put("handleX", handleX.toDouble())
        .put("handleY", handleY.toDouble())
        .put("lastLoadMs", lastLoadMs)

    companion object {
        const val MIN_SPEED = 0.25f
        const val MAX_SPEED = 3f

        private inline fun <reified T : Enum<T>> JSONObject.enumOf(key: String, default: T): T =
            optString(key, default.name).let { v -> enumValues<T>().firstOrNull { it.name == v } } ?: default

        private fun JSONObject.float(key: String, default: Float): Float =
            optDouble(key, default.toDouble()).toFloat().takeIf { !it.isNaN() } ?: default

        fun fromJson(text: String?): SessionOptions {
            val d = SessionOptions()
            val o = runCatching { JSONObject(text ?: return d) }.getOrNull() ?: return d
            return SessionOptions(
                backAction = o.enumOf("backAction", d.backAction),
                keepScreenOn = o.optBoolean("keepScreenOn", d.keepScreenOn),
                runInBackground = o.optBoolean("runInBackground", d.runInBackground),
                volumeKeys = o.enumOf("volumeKeys", d.volumeKeys),
                touchMode = o.enumOf("touchMode", d.touchMode),
                pointerSpeed = o.float("pointerSpeed", d.pointerSpeed).coerceIn(MIN_SPEED, MAX_SPEED),
                showCursor = o.optBoolean("showCursor", d.showCursor),
                touchCircles = o.optBoolean("touchCircles", d.touchCircles),
                fadeTools = o.optBoolean("fadeTools", d.fadeTools),
                toolsHidden = o.optBoolean("toolsHidden", d.toolsHidden),
                haptics = o.optBoolean("haptics", d.haptics),
                batteryWarning = o.optBoolean("batteryWarning", d.batteryWarning),
                keyboardHebrew = o.optBoolean("keyboardHebrew", d.keyboardHebrew),
                handleX = o.float("handleX", d.handleX).coerceIn(0f, 1f),
                handleY = o.float("handleY", d.handleY).coerceIn(0f, 1f),
                lastLoadMs = o.optLong("lastLoadMs", 0L).coerceAtLeast(0L),
            )
        }
    }
}

/** Reads and writes [SessionOptions] of one program. */
object SessionPrefs {
    fun file(context: Context, programId: String) = File(context.filesDir, "programs/$programId/session.json")

    @JvmStatic
    fun load(context: Context, programId: String): SessionOptions {
        if (programId.isEmpty()) return SessionOptions()
        val f = file(context, programId)
        return SessionOptions.fromJson(if (f.isFile) runCatching { f.readText() }.getOrNull() else null)
    }

    @JvmStatic
    fun save(context: Context, programId: String, options: SessionOptions) {
        if (programId.isEmpty()) return
        val f = file(context, programId)
        runCatching {
            f.parentFile?.mkdirs()
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(options.toJson().toString())
            if (!tmp.renameTo(f)) { f.writeText(tmp.readText()); tmp.delete() }
        }
    }

    fun update(context: Context, programId: String, change: (SessionOptions) -> SessionOptions): SessionOptions =
        change(load(context, programId)).also { save(context, programId, it) }
}
