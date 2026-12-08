package com.windroid.engine.input

import android.annotation.SuppressLint
import android.content.Context
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import com.winlator.xserver.XKeycode
import com.winlator.xserver.XServer

/**
 * Typing with the phone's own keyboard, in any language: text the keyboard commits (Hebrew,
 * Hebrew with niqqud, emoji-free symbols) is typed into the program as text, not as key codes,
 * so it does not depend on Windows' keyboard layout. Backspace, Enter and arrows still go as keys.
 * An invisible view that only exists to receive the keyboard's input.
 */
@SuppressLint("ViewConstructor")
class PhoneKeyboardInput(context: Context, private val xServer: XServer) : View(context) {
    init {
        isFocusable = true
        isFocusableInTouchMode = true
        alpha = 0f
    }

    override fun onCheckIsTextEditor() = true

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        // No suggestions / auto-correct: every key press must reach the program as typed.
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_ACTION_NONE
        return object : BaseInputConnection(this, false) {
            override fun commitText(text: CharSequence, newCursorPosition: Int): Boolean {
                if (text.isNotEmpty()) xServer.keyboard.typeText(text.toString())
                return true
            }

            override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean = true

            override fun finishComposingText(): Boolean = true

            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                repeat(beforeLength.coerceIn(0, 64)) { tap(XKeycode.KEY_BKSP) }
                repeat(afterLength.coerceIn(0, 64)) { tap(XKeycode.KEY_DEL) }
                return true
            }

            override fun sendKeyEvent(event: KeyEvent): Boolean {
                xServer.keyboard.runInOrder { xServer.keyboard.onKeyEvent(event) }
                return true
            }

            override fun performEditorAction(actionCode: Int): Boolean { tap(XKeycode.KEY_ENTER); return true }
        }
    }

    private fun tap(code: XKeycode) = xServer.keyboard.tapKey(code)

    fun show() {
        requestFocus()
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        post { imm.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT) }
    }

    fun hide() {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(windowToken, 0)
        clearFocus()
    }
}
