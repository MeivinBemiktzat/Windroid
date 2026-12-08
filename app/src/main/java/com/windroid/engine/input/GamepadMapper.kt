package com.windroid.engine.input

import android.os.Handler
import android.os.Looper
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import com.winlator.xserver.Pointer
import com.winlator.xserver.XKeycode
import com.winlator.xserver.XServer
import kotlin.math.abs

/**
 * Ready-made controller templates for programs that do not support controllers:
 *  - [Mode.MOUSE]: left stick moves the mouse, right stick scrolls, A = left click, B = right click,
 *    X = Enter, Y = Esc, D-pad = arrows, L1/R1 = PgUp/PgDn, Start = Enter, Select = Tab.
 *  - [Mode.KEYS]: D-pad / left stick = arrows, A = Enter, B = Esc, X = Space, Y = Tab,
 *    L1/R1 = PgUp/PgDn, Start = Enter, Select = Esc.
 * In [Mode.XINPUT] nothing is mapped here: the controller goes to Windows as an XInput controller.
 */
class GamepadMapper(private val xServer: XServer, val mode: Mode) {
    enum class Mode { XINPUT, MOUSE, KEYS;
        companion object { fun of(name: String?) = entries.firstOrNull { it.name.equals(name, true) } ?: XINPUT }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var lx = 0f; private var ly = 0f; private var rx = 0f; private var ry = 0f
    private var scrollAccum = 0f
    private val heldArrows = HashSet<XKeycode>()
    private var ticking = false
    private val tick = object : Runnable {
        override fun run() {
            if (mode == Mode.MOUSE) {
                val dx = curve(lx) * MOUSE_SPEED
                val dy = curve(ly) * MOUSE_SPEED
                if (dx != 0f || dy != 0f) xServer.injectPointerMoveDelta(Math.round(dx), Math.round(dy))
                scrollAccum += curve(ry)
                if (scrollAccum > 3f) { click(Pointer.Button.BUTTON_SCROLL_DOWN); scrollAccum = 0f }
                else if (scrollAccum < -3f) { click(Pointer.Button.BUTTON_SCROLL_UP); scrollAccum = 0f }
            }
            if (lx == 0f && ly == 0f && rx == 0f && ry == 0f) { ticking = false; return }
            handler.postDelayed(this, 16)
        }
    }

    val isActive get() = mode != Mode.XINPUT

    fun onKeyEvent(event: KeyEvent): Boolean {
        if (!isActive || !isGamepad(event.device)) return false
        if (event.repeatCount > 0) return true
        val down = event.action == KeyEvent.ACTION_DOWN
        if (event.action != KeyEvent.ACTION_DOWN && event.action != KeyEvent.ACTION_UP) return false
        val mouse = mode == Mode.MOUSE
        when (event.keyCode) {
            KeyEvent.KEYCODE_BUTTON_A -> if (mouse) button(Pointer.Button.BUTTON_LEFT, down) else key(XKeycode.KEY_ENTER, down)
            KeyEvent.KEYCODE_BUTTON_B -> if (mouse) button(Pointer.Button.BUTTON_RIGHT, down) else key(XKeycode.KEY_ESC, down)
            KeyEvent.KEYCODE_BUTTON_X -> key(if (mouse) XKeycode.KEY_ENTER else XKeycode.KEY_SPACE, down)
            KeyEvent.KEYCODE_BUTTON_Y -> key(if (mouse) XKeycode.KEY_ESC else XKeycode.KEY_TAB, down)
            KeyEvent.KEYCODE_BUTTON_L1 -> key(XKeycode.KEY_PRIOR, down)
            KeyEvent.KEYCODE_BUTTON_R1 -> key(XKeycode.KEY_NEXT, down)
            KeyEvent.KEYCODE_BUTTON_START -> key(XKeycode.KEY_ENTER, down)
            KeyEvent.KEYCODE_BUTTON_SELECT -> key(if (mouse) XKeycode.KEY_TAB else XKeycode.KEY_ESC, down)
            KeyEvent.KEYCODE_DPAD_UP -> key(XKeycode.KEY_UP, down)
            KeyEvent.KEYCODE_DPAD_DOWN -> key(XKeycode.KEY_DOWN, down)
            KeyEvent.KEYCODE_DPAD_LEFT -> key(XKeycode.KEY_LEFT, down)
            KeyEvent.KEYCODE_DPAD_RIGHT -> key(XKeycode.KEY_RIGHT, down)
            else -> return false
        }
        return true
    }

    fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (!isActive || !event.isFromSource(InputDevice.SOURCE_JOYSTICK) || event.action != MotionEvent.ACTION_MOVE) return false
        lx = dead(event.getAxisValue(MotionEvent.AXIS_X)); ly = dead(event.getAxisValue(MotionEvent.AXIS_Y))
        rx = dead(event.getAxisValue(MotionEvent.AXIS_Z)); ry = dead(event.getAxisValue(MotionEvent.AXIS_RZ))
        val hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X)
        val hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
        // D-pad reported as a hat (many controllers), and in KEYS mode the left stick too: arrows.
        val sx = if (mode == Mode.KEYS) lx else 0f
        val sy = if (mode == Mode.KEYS) ly else 0f
        arrow(XKeycode.KEY_LEFT, hatX < -0.5f || sx < -0.6f)
        arrow(XKeycode.KEY_RIGHT, hatX > 0.5f || sx > 0.6f)
        arrow(XKeycode.KEY_UP, hatY < -0.5f || sy < -0.6f)
        arrow(XKeycode.KEY_DOWN, hatY > 0.5f || sy > 0.6f)
        if (!ticking && (lx != 0f || ly != 0f || rx != 0f || ry != 0f)) { ticking = true; handler.post(tick) }
        return true
    }

    fun release() {
        handler.removeCallbacks(tick)
        heldArrows.toList().forEach { xServer.injectKeyRelease(it) }
        heldArrows.clear()
    }

    private fun arrow(code: XKeycode, pressed: Boolean) {
        if (pressed && heldArrows.add(code)) xServer.injectKeyPress(code)
        else if (!pressed && heldArrows.remove(code)) xServer.injectKeyRelease(code)
    }

    private fun key(code: XKeycode, down: Boolean) = if (down) xServer.injectKeyPress(code) else xServer.injectKeyRelease(code)

    private fun button(b: Pointer.Button, down: Boolean) = if (down) xServer.injectPointerButtonPress(b) else xServer.injectPointerButtonRelease(b)

    private fun click(b: Pointer.Button) { xServer.injectPointerButtonPress(b); xServer.injectPointerButtonRelease(b) }

    companion object {
        private const val DEAD_ZONE = 0.15f
        private const val MOUSE_SPEED = 14f

        fun dead(v: Float) = if (abs(v) < DEAD_ZONE) 0f else v

        /** Gentle near the centre, fast at the edge. */
        fun curve(v: Float) = v * abs(v)

        fun isGamepad(device: InputDevice?): Boolean {
            val s = device?.sources ?: return false
            return (s and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD || (s and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
        }
    }
}
