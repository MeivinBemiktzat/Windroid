package com.windroid.engine

import android.app.Presentation
import android.content.Context
import android.graphics.Color
import android.hardware.display.DisplayManager
import android.hardware.input.InputManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.InputDevice
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout

/**
 * A second screen (HDMI, a monitor through a USB-C dock, a wireless display): the program is shown
 * there full size, and the phone becomes the touchpad and keyboard.
 */
object ExternalDisplay {
    fun find(context: Context): Display? {
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        return dm.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).firstOrNull { it.displayId != Display.DEFAULT_DISPLAY && it.isValid }
    }

    class Screen(context: Context, display: Display) : Presentation(context, display) {
        val root: FrameLayout = FrameLayout(context).apply { setBackgroundColor(Color.BLACK) }

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            setContentView(root, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
    }

    /** Calls [onRemoved] once if [display] is disconnected. */
    fun watch(context: Context, display: Display, onRemoved: () -> Unit): () -> Unit {
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) {}
            override fun onDisplayChanged(displayId: Int) {}
            override fun onDisplayRemoved(displayId: Int) { if (displayId == display.displayId) { dm.unregisterDisplayListener(this); onRemoved() } }
        }
        dm.registerDisplayListener(listener, Handler(Looper.getMainLooper()))
        return { dm.unregisterDisplayListener(listener) }
    }
}

/**
 * "PC mode": notices when a real mouse or keyboard (Bluetooth or USB) is connected or removed,
 * so the touch helpers can step aside while one is in use.
 */
class PcModeDetector(private val context: Context, private val onChange: (Boolean) -> Unit) : InputManager.InputDeviceListener {
    private val im = context.getSystemService(Context.INPUT_SERVICE) as InputManager
    var active = false
        private set

    fun start() {
        im.registerInputDeviceListener(this, Handler(Looper.getMainLooper()))
        active = detect()
        if (active) onChange(true)
    }

    fun stop() = im.unregisterInputDeviceListener(this)

    private fun refresh() {
        val now = detect()
        if (now != active) { active = now; onChange(now) }
    }

    override fun onInputDeviceAdded(deviceId: Int) = refresh()
    override fun onInputDeviceRemoved(deviceId: Int) = refresh()
    override fun onInputDeviceChanged(deviceId: Int) = refresh()

    private fun detect(): Boolean = im.inputDeviceIds.any { id -> im.getInputDevice(id)?.let(::isPcDevice) == true }

    companion object {
        fun isPcDevice(d: InputDevice): Boolean {
            if (d.isVirtual) return false
            val external = android.os.Build.VERSION.SDK_INT < 29 || d.isExternal
            if (!external) return false
            val s = d.sources
            val mouse = (s and InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE && (s and InputDevice.SOURCE_TOUCHSCREEN) != InputDevice.SOURCE_TOUCHSCREEN
            val keyboard = d.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC
            return mouse || keyboard
        }
    }
}
