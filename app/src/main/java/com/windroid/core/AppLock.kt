package com.windroid.core

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** PIN hashing: PBKDF2-HMAC-SHA256 with a random salt; only the hash is stored. Pure, unit-tested. */
object PinHash {
    const val MIN_LENGTH = 4
    const val MAX_LENGTH = 8
    private const val ITERATIONS = 20_000
    private const val KEY_BITS = 256

    fun isValidPin(pin: String): Boolean = pin.length in MIN_LENGTH..MAX_LENGTH && pin.all { it in '0'..'9' }

    fun newSalt(): ByteArray = ByteArray(16).also { SecureRandom().nextBytes(it) }

    fun hash(pin: String, salt: ByteArray, iterations: Int = ITERATIONS): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, KEY_BITS)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    /** "v1:<iterations>:<salt>:<hash>" (Base64). */
    fun encode(pin: String, salt: ByteArray = newSalt(), iterations: Int = ITERATIONS): String {
        val b64 = Base64.getEncoder()
        return "v1:$iterations:${b64.encodeToString(salt)}:${b64.encodeToString(hash(pin, salt, iterations))}"
    }

    fun verify(pin: String, encoded: String?): Boolean {
        if (encoded == null) return false
        val parts = encoded.split(':')
        if (parts.size != 4 || parts[0] != "v1") return false
        val iterations = parts[1].toIntOrNull()?.takeIf { it in 1000..1_000_000 } ?: return false
        return runCatching {
            val d = Base64.getDecoder()
            MessageDigest.isEqual(hash(pin, d.decode(parts[2]), iterations), d.decode(parts[3]))
        }.getOrDefault(false)
    }

    /** Wait after [failures] wrong PINs in a row: none for the first 4, then 30 s doubling up to 15 minutes. */
    fun lockoutMillis(failures: Int): Long {
        if (failures < 5) return 0
        val steps = (failures - 5).coerceAtMost(5)
        return (30_000L shl steps).coerceAtMost(15 * 60_000L)
    }
}

/**
 * Optional lock: one PIN guards the whole app (library, settings), programs marked as locked, and
 * changes to time limits. The phone's own screen lock can be used instead of the PIN.
 * Only the salted hash of the PIN is stored (app-private preferences of the UI process).
 */
object AppLock {
    private const val PREFS = "windroid_lock"
    private const val KEY_PIN = "pin_hash"
    private const val KEY_APP = "lock_app"
    private const val KEY_DEVICE = "use_device_credential"
    private const val KEY_DELAY = "relock_delay_sec"
    private const val KEY_FAILURES = "failures"
    private const val KEY_UNTIL = "locked_until_wall"

    val RELOCK_DELAYS = listOf(10, 60, 300, 1800)

    @Volatile private var unlockedUntilElapsed = 0L
    @Volatile private var backgroundSinceElapsed = 0L
    private val programUnlocks = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun hasPin(context: Context) = prefs(context).getString(KEY_PIN, null) != null
    fun appLockEnabled(context: Context) = hasPin(context) && prefs(context).getBoolean(KEY_APP, false)
    fun setAppLock(context: Context, on: Boolean) = prefs(context).edit().putBoolean(KEY_APP, on).apply()
    fun useDeviceCredential(context: Context) = prefs(context).getBoolean(KEY_DEVICE, false) && deviceSecure(context)
    fun setUseDeviceCredential(context: Context, on: Boolean) = prefs(context).edit().putBoolean(KEY_DEVICE, on).apply()
    fun relockDelaySec(context: Context) = prefs(context).getInt(KEY_DELAY, 60)
    fun setRelockDelaySec(context: Context, sec: Int) = prefs(context).edit().putInt(KEY_DELAY, sec).apply()

    fun setPin(context: Context, pin: String) {
        require(PinHash.isValidPin(pin))
        prefs(context).edit().putString(KEY_PIN, PinHash.encode(pin)).putInt(KEY_FAILURES, 0).remove(KEY_UNTIL).apply()
        markUnlocked()
    }

    /** Removes the PIN and everything it guards (app lock, program locks stay stored but are inactive). */
    fun clearPin(context: Context) {
        prefs(context).edit().remove(KEY_PIN).putBoolean(KEY_APP, false).putInt(KEY_FAILURES, 0).remove(KEY_UNTIL).apply()
    }

    /** Milliseconds left before another PIN may be tried (after many wrong ones). */
    fun waitMillis(context: Context): Long = (prefs(context).getLong(KEY_UNTIL, 0) - System.currentTimeMillis()).coerceAtLeast(0)

    sealed class Check { object Ok : Check(); object Wrong : Check(); data class Wait(val millis: Long) : Check() }

    fun check(context: Context, pin: String): Check {
        val wait = waitMillis(context)
        if (wait > 0) return Check.Wait(wait)
        val p = prefs(context)
        if (PinHash.verify(pin, p.getString(KEY_PIN, null))) {
            p.edit().putInt(KEY_FAILURES, 0).remove(KEY_UNTIL).apply()
            markUnlocked()
            return Check.Ok
        }
        val failures = p.getInt(KEY_FAILURES, 0) + 1
        val lockout = PinHash.lockoutMillis(failures)
        p.edit().putInt(KEY_FAILURES, failures).apply { if (lockout > 0) putLong(KEY_UNTIL, System.currentTimeMillis() + lockout) }.apply()
        return if (lockout > 0) Check.Wait(lockout) else Check.Wrong
    }

    /** Called after any successful unlock (PIN or the phone's screen lock). */
    fun markUnlocked() {
        unlockedUntilElapsed = Long.MAX_VALUE
        backgroundSinceElapsed = 0
    }

    fun onAppBackground() { backgroundSinceElapsed = SystemClock.elapsedRealtime() }

    /** True when the app lock screen must be shown now. */
    fun needsAppUnlock(context: Context): Boolean {
        if (!appLockEnabled(context)) return false
        if (unlockedUntilElapsed == 0L) return true
        val since = backgroundSinceElapsed
        if (since != 0L && SystemClock.elapsedRealtime() - since >= relockDelaySec(context) * 1000L) {
            unlockedUntilElapsed = 0
            return true
        }
        return false
    }

    fun onAppForeground(context: Context) { needsAppUnlock(context); backgroundSinceElapsed = 0 }

    /** A locked program asks for the PIN before it starts (once per two minutes). */
    fun programNeedsUnlock(context: Context, programId: String): Boolean {
        if (!hasPin(context) || !ProgramPrefs.load(context, programId).locked) return false
        val at = programUnlocks[programId] ?: return true
        return SystemClock.elapsedRealtime() - at > 120_000
    }

    fun markProgramUnlocked(programId: String) { programUnlocks[programId] = SystemClock.elapsedRealtime() }

    fun deviceSecure(context: Context): Boolean =
        (context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager)?.isDeviceSecure == true

    /** The phone's own lock screen (PIN, pattern, fingerprint...), or null if the phone has none. */
    @Suppress("DEPRECATION")
    fun deviceCredentialIntent(context: Context, title: String, description: String?): Intent? =
        (context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager)?.takeIf { it.isDeviceSecure }
            ?.createConfirmDeviceCredentialIntent(title, description)
}
