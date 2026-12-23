package com.windroid.engine

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ClipboardManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.windroid.engine.input.GestureLogic
import com.windroid.programs.ProgramManager
import com.winlator.R
import com.winlator.XServerDisplayActivity
import com.winlator.renderer.GLRenderer
import com.winlator.xserver.Pointer
import com.winlator.xserver.Window
import com.winlator.xserver.XServer
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The experience around a running Windroid program: the loading screen, the tools menu actions
 * (screenshot, files, typing text, settings, activity log, second screen), Back, the volume keys,
 * the running notification, low battery / low memory notices, and the activity log record when the
 * session ends. One per session, created by [XServerDisplayActivity] for Windroid programs only.
 */
class SessionController private constructor(
    private val activity: XServerDisplayActivity,
    val programId: String,
    val programName: String,
    private val containerRootDir: File,
    private val xServer: XServer,
) : ProgramOverlay.Host {
    val startedAt = System.currentTimeMillis()
    private val startedUptime = SystemClock.elapsedRealtime()
    var options: SessionOptions = SessionPrefs.load(activity, programId)
        private set
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val ended = AtomicBoolean(false)
    private val firstWindow = AtomicBoolean(false)
    private var loadMs = 0L
    private var loadingView: LoadingView? = null
    var overlay: ProgramOverlay? = null
        private set
    private var circles: TouchCirclesView? = null
    private var rootView: FrameLayout? = null
    private var lastBackAt = 0L
    private var batteryWarnedAt = 101
    private var memoryWarnedAt = 0L
    private val receivers = ArrayList<BroadcastReceiver>()
    private var displayListener: DisplayManager.DisplayListener? = null
    private var pressedVolumeKey: com.winlator.xserver.XKeycode? = null

    private val heartbeat = object : Runnable {
        override fun run() {
            io.execute { UsageLog.markLive(activity, programId, programName, startedAt, loadMs) }
            main.postDelayed(this, 60_000)
        }
    }

    // ── Start ──────────────────────────────────────────────────────────────────

    private fun start() {
        io.execute {
            // A previous session that never closed (the engine was killed): log it as interrupted.
            UsageLog.recoverInterrupted(activity)
            UsageLog.markLive(activity, programId, programName, startedAt, 0)
        }
        main.postDelayed(heartbeat, 60_000)
        SessionNotification.show(activity, programName, startedAt, com.winlator.services.ForegroundService.isSessionActive())
        // The background-protection service (when on) shows this notification instead of its own.
        com.winlator.services.ForegroundService.onResumeSession(activity)
        register(object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { activity.runOnUiThread { activity.requestExit() } }
        }, IntentFilter(SessionNotification.ACTION_CLOSE))
        register(object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = onBattery(intent)
        }, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        watchDisplays()
    }

    private fun register(receiver: BroadcastReceiver, filter: IntentFilter) {
        runCatching { activity.registerReceiver(receiver, filter); receivers += receiver }
    }

    /** Builds the views that belong to the session, over [root]. */
    fun attachUi(root: FrameLayout, renderer: GLRenderer, keyButtons: List<String>): ProgramOverlay {
        rootView = root
        val o = ProgramOverlay(activity, xServer, renderer, keyButtons, programName, startedAt, options, this)
        overlay = o
        root.addView(o, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        if (options.touchCircles) setTouchCircles(true)
        val loading = LoadingView(activity, File(activity.filesDir, "programs/$programId/icon.png"), programName, options.lastLoadMs,
            onShowAnyway = { dismissLoading(recordTime = false) },
            onClose = { activity.requestExit() })
        loadingView = loading
        root.addView(loading, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        return o
    }

    /** Status line of the loading screen (from any thread). */
    fun setLoadingStatus(textRes: Int) = main.post { loadingView?.setStatus(textRes) }

    /** X server thread: the first real window of the program ends the loading screen. */
    fun onWindowMapped(window: Window) {
        if (firstWindow.get() || !window.isRenderable || window.isDesktopWindow || (window.className.isEmpty() && window.name.isEmpty())) return
        if (!firstWindow.compareAndSet(false, true)) return
        main.post { dismissLoading(recordTime = true) }
    }

    private fun dismissLoading(recordTime: Boolean) {
        val view = loadingView ?: return
        loadingView = null
        if (recordTime) {
            loadMs = SystemClock.elapsedRealtime() - startedUptime
            updateOptions(options.copy(lastLoadMs = loadMs))
        }
        view.dismiss()
        activity.applySessionOptions()
    }

    // ── Options ────────────────────────────────────────────────────────────────

    override fun optionsChanged(options: SessionOptions) = updateOptions(options)

    private fun updateOptions(newOptions: SessionOptions) {
        options = newOptions
        overlay?.let { if (it.options != newOptions) it.options = newOptions }
        io.execute { SessionPrefs.save(activity, programId, newOptions) }
    }

    /** The touch mode to use: direct touch, touchpad, or the app-wide setting. */
    fun moveCursorToTouchpoint(appDefault: Boolean): Boolean = when (options.touchMode) {
        SessionOptions.TouchMode.DIRECT -> true
        SessionOptions.TouchMode.TOUCHPAD -> false
        SessionOptions.TouchMode.DEFAULT -> appDefault
    }

    fun applyKeepScreenOn() {
        if (options.keepScreenOn) activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun setTouchCircles(on: Boolean) {
        val root = rootView ?: return
        if (on && circles == null) {
            circles = TouchCirclesView(activity).also { root.addView(it, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)) }
        } else if (!on) {
            circles?.let { root.removeView(it) }
            circles = null
        }
    }

    fun onPictureInPictureChanged(inPip: Boolean) {
        val visibility = if (inPip) View.GONE else View.VISIBLE
        overlay?.visibility = visibility
        circles?.visibility = visibility
        if (inPip) overlay?.hideKeyboard()
    }

    // ── Input ──────────────────────────────────────────────────────────────────

    fun onTouchEvent(event: MotionEvent) { circles?.track(event) }

    /** Three fingers: shows the tools again when hidden, otherwise the Windows keyboard. */
    fun onThreeFingerTap() {
        val o = overlay ?: return
        if (options.toolsHidden) {
            o.setToolsHidden(false)
            o.showBanner(activity.getString(R.string.wd_ses_tools_shown), null, null)
        } else o.toggleKeyboard()
    }

    /** Volume keys mapped to the program (PgUp/PgDn, arrows, mouse wheel); false = normal volume. */
    fun onKeyEvent(event: KeyEvent): Boolean {
        val action = GestureLogic.volumeAction(options.volumeKeys, event.keyCode) ?: return false
        when (action) {
            is GestureLogic.VolumeAction.Key -> when (event.action) {
                KeyEvent.ACTION_DOWN -> {
                    if (event.repeatCount > 0) xServer.injectKeyRelease(action.code)
                    xServer.injectKeyPress(action.code)
                    pressedVolumeKey = action.code
                }
                KeyEvent.ACTION_UP -> { xServer.injectKeyRelease(action.code); pressedVolumeKey = null }
            }
            is GestureLogic.VolumeAction.Wheel -> if (event.action == KeyEvent.ACTION_DOWN) {
                val button = if (action.up) Pointer.Button.BUTTON_SCROLL_UP else Pointer.Button.BUTTON_SCROLL_DOWN
                xServer.injectPointerButtonPress(button)
                xServer.injectPointerButtonRelease(button)
            }
        }
        return true
    }

    /** Back: asks what to do, or does the remembered choice. Twice quickly always asks. */
    fun onBackPressed() {
        val now = SystemClock.uptimeMillis()
        val twice = now - lastBackAt < 1500
        lastBackAt = now
        if (loadingView != null) { confirmClose(); return }
        when {
            twice || options.backAction == SessionOptions.BackAction.ASK -> showBackDialog()
            options.backAction == SessionOptions.BackAction.ESC -> {
                xServer.keyboard.tapKey(com.winlator.xserver.XKeycode.KEY_ESC)
                overlay?.showBanner(activity.getString(R.string.wd_ses_esc_sent), null, null)
            }
            else -> activity.openWindroidMenu()
        }
    }

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), activity.resources.displayMetrics).toInt()

    private fun showBackDialog() {
        val column = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8), dp(4), dp(8), 0) }
        val remember = CheckBox(activity).apply { setText(R.string.wd_ses_back_remember) }
        lateinit var dialog: AlertDialog
        fun row(textRes: Int, onClick: () -> Unit) {
            column.addView(TextView(activity).apply {
                setText(textRes)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                setPadding(dp(16), dp(12), dp(16), dp(12))
                val tv = TypedValue(); activity.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
                setBackgroundResource(tv.resourceId)
                setOnClickListener { dialog.dismiss(); onClick() }
            })
        }
        row(R.string.wd_ses_back_continue) {}
        row(R.string.wd_ses_back_esc) {
            if (remember.isChecked) updateOptions(options.copy(backAction = SessionOptions.BackAction.ESC))
            xServer.keyboard.tapKey(com.winlator.xserver.XKeycode.KEY_ESC)
        }
        row(R.string.wd_ses_back_menu) {
            if (remember.isChecked) updateOptions(options.copy(backAction = SessionOptions.BackAction.MENU))
            activity.openWindroidMenu()
        }
        if (options.toolsHidden) row(R.string.wd_ses_show_tools) { overlay?.setToolsHidden(false) }
        row(R.string.wd_ses_close_program) { activity.requestExit() }
        column.addView(remember, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(dp(12), dp(4), dp(12), dp(4)) })
        column.addView(TextView(activity).apply {
            setText(R.string.wd_ses_back_hint); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f); alpha = 0.7f
            setPadding(dp(16), 0, dp(16), dp(8))
        })
        dialog = AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.wd_ses_back_title, programName))
            .setView(ScrollView(activity).apply { addView(column) })
            .create()
        dialog.show()
    }

    // ── Tools menu ─────────────────────────────────────────────────────────────

    override fun openMenu() = activity.openWindroidMenu()

    override fun closeProgram() = confirmClose()

    private fun confirmClose() {
        AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.wd_ses_close_title, programName))
            .setMessage(R.string.wd_ses_close_body)
            .setPositiveButton(R.string.wd_ses_close_program) { _, _ -> activity.requestExit() }
            .setNegativeButton(R.string.wd_cancel, null)
            .show()
    }

    override fun takeScreenshot() {
        val view = activity.xServerView ?: return
        SessionScreenshot.capture(view) { bitmap ->
            if (bitmap == null) { banner(R.string.wd_ses_screenshot_failed); return@capture }
            io.execute {
                val saved = SessionScreenshot.save(activity, bitmap, SessionScreenshot.fileName(programName))
                main.post {
                    if (saved == null) banner(R.string.wd_ses_screenshot_failed)
                    else overlay?.showBanner(activity.getString(R.string.wd_ses_screenshot_saved), activity.getString(R.string.wd_ses_share)) {
                        startSafely(SessionScreenshot.shareIntent(saved, activity.getString(R.string.wd_ses_share)))
                    }
                }
            }
        }
    }

    override fun shareLastFile() {
        banner(R.string.wd_ses_searching)
        io.execute {
            val file = SessionFiles.newestDocument(SessionFiles.usersDir(containerRootDir), startedAt - 2_000)
            val intent = file?.let { SessionFiles.shareIntent(activity, it, activity.getString(R.string.wd_ses_share_file_title, it.name)) }
            main.post {
                when {
                    file == null -> banner(R.string.wd_ses_no_saved_file)
                    intent == null -> banner(R.string.wd_ses_share_failed)
                    else -> startSafely(intent)
                }
            }
        }
    }

    override fun sendFileToProgram() {
        val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
        try { activity.startActivityForResult(pick, REQUEST_SEND_FILE) } catch (e: RuntimeException) { banner(R.string.wd_ses_share_failed) }
    }

    /** Result of the file picker opened by [sendFileToProgram]; true when handled. */
    fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?): Boolean {
        if (requestCode != REQUEST_SEND_FILE) return false
        val uri = data?.data
        if (resultCode != Activity.RESULT_OK || uri == null) return true
        io.execute {
            val file = SessionFiles.importIntoProgram(activity, uri, containerRootDir)
            main.post {
                if (file == null) banner(R.string.wd_ses_send_failed)
                else {
                    val path = SessionFiles.INBOX_WINDOWS_PATH + "\\" + file.name
                    overlay?.showBanner(activity.getString(R.string.wd_ses_file_received, path), activity.getString(R.string.wd_ses_type_path)) {
                        xServer.keyboard.typeText(path)
                    }
                }
            }
        }
        return true
    }

    /** Types text into the program, as if typed on a keyboard (any language); offers the phone's clipboard. */
    override fun typeText() {
        val clip = (activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).let { cm ->
            runCatching { cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(activity)?.toString() }.getOrNull()
        }
        val edit = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            minLines = 2; maxLines = 6
            setHint(R.string.wd_ses_type_hint)
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG
            gravity = Gravity.TOP or Gravity.START
        }
        val box = FrameLayout(activity).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(edit) }
        val builder = AlertDialog.Builder(activity)
            .setTitle(R.string.wd_ses_type_text)
            .setMessage(R.string.wd_ses_type_body)
            .setView(box)
            .setPositiveButton(R.string.wd_ses_type_send) { _, _ ->
                val text = edit.text.toString()
                if (text.isNotEmpty()) {
                    xServer.keyboard.typeText(text)
                    banner(R.string.wd_ses_typing)
                }
            }
            .setNegativeButton(R.string.wd_cancel, null)
        if (!clip.isNullOrEmpty()) builder.setNeutralButton(R.string.wd_ses_paste_phone, null)
        val dialog = builder.create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener { edit.setText(clip); edit.setSelection(edit.text.length) }
            edit.requestFocus()
            dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        }
        dialog.show()
    }

    override fun openActivityLog() {
        startSafely(Intent().setClassName(activity, "com.windroid.ui.ActivityLogActivity").putExtra(EXTRA_FOCUS_PROGRAM, programId))
    }

    override fun hasSecondScreen() = activity.hasExternalDisplay()
    override fun isOnSecondScreen() = activity.isOnExternalDisplay()
    override fun toggleSecondScreen() {
        activity.toggleExternalDisplay()
        banner(if (activity.isOnExternalDisplay()) R.string.wd_external_display_on else R.string.wd_ses_back_on_phone)
    }

    private fun watchDisplays() {
        val dm = activity.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) {
                val d = dm.getDisplay(displayId) ?: return
                if (d.displayId == Display.DEFAULT_DISPLAY || activity.isOnExternalDisplay() || !activity.hasExternalDisplay()) return
                overlay?.showBanner(activity.getString(R.string.wd_ses_display_connected), activity.getString(R.string.wd_ses_move_there)) { toggleSecondScreen() }
            }
            override fun onDisplayRemoved(displayId: Int) {}
            override fun onDisplayChanged(displayId: Int) {}
        }
        runCatching { dm.registerDisplayListener(listener, main); displayListener = listener }
    }

    override fun openSessionSettings() = SessionSettingsDialog.show(activity, options, programName) { changed ->
        val before = options
        updateOptions(changed)
        if (before.touchCircles != changed.touchCircles) setTouchCircles(changed.touchCircles)
        activity.applySessionOptions()
    }

    private fun banner(textRes: Int) { overlay?.showBanner(activity.getString(textRes), null, null) }

    private fun startSafely(intent: Intent) {
        try { activity.startActivity(intent) } catch (e: RuntimeException) { banner(R.string.wd_ses_share_failed) }
    }

    // ── Watchdog ───────────────────────────────────────────────────────────────

    private fun onBattery(intent: Intent) {
        if (!options.batteryWarning) return
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        if (level < 0 || scale <= 0) return
        val percent = level * 100 / scale
        if (plugged) { batteryWarnedAt = 101; return }
        val threshold = when { percent <= 5 -> 5; percent <= 15 -> 15; else -> return }
        if (threshold >= batteryWarnedAt) return
        batteryWarnedAt = threshold
        main.post { overlay?.showBanner(activity.getString(R.string.wd_ses_battery_low, percent), null, null) }
    }

    fun onTrimMemory(level: Int) {
        if (level != ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW && level != ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) return
        val now = SystemClock.elapsedRealtime()
        if (now - memoryWarnedAt < 120_000) return
        memoryWarnedAt = now
        main.post { banner(R.string.wd_ses_memory_low) }
    }

    // ── End ────────────────────────────────────────────────────────────────────

    /**
     * The session is over (any thread): writes the activity log record and, when the program
     * crashed, offers to run it again. Runs once.
     */
    fun onSessionEnd(relaunch: Intent?) {
        if (!ended.compareAndSet(false, true)) return
        main.removeCallbacks(heartbeat)
        // The process ends right after this: save what is still queued (load time, button place...).
        SessionPrefs.save(activity, programId, options)
        val status = WdHelper.readStatus(containerRootDir)
        val outcome = UsageLog.outcomeOf(status?.exitCode, status?.startFailed == true)
        UsageLog.append(activity, UsageLog.Record(programId, programName, startedAt, System.currentTimeMillis() - startedAt, loadMs, status?.exitCode, outcome))
        UsageLog.clearLive(activity)
        SessionNotification.hide(activity)
        if (outcome == UsageLog.Outcome.CRASHED && relaunch != null) SessionNotification.showEndedUnexpectedly(activity, programName, relaunch)
    }

    fun release() {
        main.removeCallbacks(heartbeat)
        receivers.forEach { runCatching { activity.unregisterReceiver(it) } }
        receivers.clear()
        displayListener?.let { runCatching { (activity.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager).unregisterDisplayListener(it) } }
        displayListener = null
        pressedVolumeKey?.let { xServer.injectKeyRelease(it) }
        if (!ended.get()) SessionNotification.hide(activity)
        io.shutdown()
    }

    companion object {
        const val REQUEST_SEND_FILE = 0x5E5
        const val EXTRA_FOCUS_PROGRAM = "windroid_focus_program"

        /** A controller for a Windroid program session, or null for other sessions. */
        @JvmStatic
        fun create(activity: XServerDisplayActivity, programId: String, containerRootDir: File, xServer: XServer): SessionController? {
            if (programId.isEmpty()) return null
            val name = activity.intent.getStringExtra(ProgramManager.EXTRA_PROGRAM_NAME)?.takeIf { it.isNotBlank() } ?: programId
            return SessionController(activity, programId, name, containerRootDir, xServer).also { it.start() }
        }
    }
}
