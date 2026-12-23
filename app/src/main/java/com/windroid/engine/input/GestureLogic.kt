package com.windroid.engine.input

import android.view.KeyEvent
import com.windroid.engine.SessionOptions
import com.winlator.xserver.XKeycode
import kotlin.math.hypot

/** Small, pure decisions about touches and keys (unit-tested). */
object GestureLogic {
    /** A finger that lands this soon after a tap, near it, starts "double tap and drag". */
    const val DOUBLE_TAP_MS = 300L

    @JvmStatic
    fun isSecondTap(lastTapUpTime: Long, lastX: Float, lastY: Float, now: Long, x: Float, y: Float, slop: Float): Boolean =
        lastTapUpTime > 0 && now - lastTapUpTime in 0..DOUBLE_TAP_MS && hypot(x - lastX, y - lastY) <= slop

    /** What a volume key does for [mode]; null = Android's own volume change. */
    sealed class VolumeAction {
        data class Key(val code: XKeycode) : VolumeAction()
        data class Wheel(val up: Boolean) : VolumeAction()
    }

    @JvmStatic
    fun volumeAction(mode: SessionOptions.VolumeKeys, keyCode: Int): VolumeAction? {
        val up = when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> true
            KeyEvent.KEYCODE_VOLUME_DOWN -> false
            else -> return null
        }
        return when (mode) {
            SessionOptions.VolumeKeys.NONE -> null
            SessionOptions.VolumeKeys.PAGE -> VolumeAction.Key(if (up) XKeycode.KEY_PRIOR else XKeycode.KEY_NEXT)
            SessionOptions.VolumeKeys.ARROWS -> VolumeAction.Key(if (up) XKeycode.KEY_UP else XKeycode.KEY_DOWN)
            SessionOptions.VolumeKeys.WHEEL -> VolumeAction.Wheel(up)
        }
    }

    /** Keys that repeat while held on the on-screen keyboard (not modifiers, not Esc/Enter/Tab/F-keys). */
    @JvmStatic
    fun repeats(code: XKeycode): Boolean = when (code) {
        XKeycode.KEY_BKSP, XKeycode.KEY_DEL, XKeycode.KEY_SPACE,
        XKeycode.KEY_UP, XKeycode.KEY_DOWN, XKeycode.KEY_LEFT, XKeycode.KEY_RIGHT,
        XKeycode.KEY_PRIOR, XKeycode.KEY_NEXT -> true
        else -> code.name.length == 5 && code.name.startsWith("KEY_") && code.name[4].isLetterOrDigit()   // KEY_A, KEY_7
    }
}
