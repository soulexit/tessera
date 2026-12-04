package tessera.launcher

import android.content.Context
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import tessera.core.TesseraSettings
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Tessera's lock screen PIN. Only a salted, deliberately slow hash is kept, in the launcher's private
 * storage (never in the shared settings other apps can read). Wrong tries pause entry for a while.
 *
 * This is an app-level lock: it keeps out someone who picks the phone up, but it isn't Android's
 * lock and doesn't take part in Android's storage encryption.
 */
object LockPin {
    const val MIN_LENGTH = 4
    const val MAX_LENGTH = 16
    private const val FREE_TRIES = 5
    private const val FIRST_PAUSE_MS = 30_000L
    // Enough to make guessing from a copied file slow, quick enough to feel instant on a phone. The
    // pause after wrong tries is what protects a short PIN in practice.
    private const val ITERATIONS = 10_000
    // PINs set before the count was lowered; upgraded the next time they're entered correctly.
    private const val OLD_ITERATIONS = 120_000

    sealed interface Result {
        data object Correct : Result
        data class Wrong(val triesBeforePause: Int) : Result
        /** Too many wrong tries: try again after [untilMs] (wall clock). */
        data class Paused(val untilMs: Long) : Result
    }

    fun isSet(context: Context): Boolean = prefs(context).contains(KEY_HASH)

    /** Hashes and stores [pin], replacing any old one. Slow: call off the main thread. */
    fun set(context: Context, pin: String) {
        require(pin.length in MIN_LENGTH..MAX_LENGTH && pin.all { it.isDigit() })
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs(context).edit()
            .putString(KEY_SALT, encode(salt))
            .putString(KEY_HASH, encode(hash(pin, salt, ITERATIONS)))
            .putInt(KEY_ITERATIONS, ITERATIONS)
            // Kept only so "unlock without pressing ok" knows when the PIN is complete.
            .putInt(KEY_LENGTH, pin.length)
            .putInt(KEY_FAILURES, 0)
            .putLong(KEY_PAUSED_UNTIL, 0)
            .commit()
        report(context)
    }

    fun clear(context: Context) {
        prefs(context).edit().clear().commit()
        report(context)
    }

    /** Tells Tessera Settings whether a PIN is set (only that, never the PIN), for its PIN switch. */
    fun report(context: Context) {
        TesseraSettings.write(context, TesseraSettings.KEY_PIN_SET, isSet(context).toString())
    }

    /** The PIN's length, for unlocking without ok; null if unknown. */
    fun length(context: Context): Int? = prefs(context).getInt(KEY_LENGTH, 0).takeIf { it > 0 }

    /** When entry is paused after wrong tries, until when (wall clock); else null. */
    fun pausedUntil(context: Context): Long? =
        prefs(context).getLong(KEY_PAUSED_UNTIL, 0).takeIf { it > System.currentTimeMillis() }

    /** Checks [pin], counting wrong tries. Slow: call off the main thread. */
    fun check(context: Context, pin: String): Result {
        val prefs = prefs(context)
        pausedUntil(context)?.let { return Result.Paused(it) }
        val salt = prefs.getString(KEY_SALT, null)?.let(::decode) ?: return Result.Correct
        val stored = prefs.getString(KEY_HASH, null)?.let(::decode) ?: return Result.Correct
        val iterations = prefs.getInt(KEY_ITERATIONS, OLD_ITERATIONS)
        if (MessageDigest.isEqual(hash(pin, salt, iterations), stored)) {
            if (iterations != ITERATIONS) set(context, pin) else {
                prefs.edit().putInt(KEY_FAILURES, 0).putLong(KEY_PAUSED_UNTIL, 0).apply()
            }
            return Result.Correct
        }
        val failures = prefs.getInt(KEY_FAILURES, 0) + 1
        val editor = prefs.edit().putInt(KEY_FAILURES, failures)
        // After the free tries, each further wrong PIN pauses entry, twice as long each time.
        return if (failures >= FREE_TRIES) {
            val until = System.currentTimeMillis() + FIRST_PAUSE_MS * (1L shl (failures - FREE_TRIES).coerceAtMost(6))
            editor.putLong(KEY_PAUSED_UNTIL, until).apply()
            Result.Paused(until)
        } else {
            editor.apply()
            Result.Wrong(FREE_TRIES - failures)
        }
    }

    private fun hash(pin: String, salt: ByteArray, iterations: Int): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(pin.toCharArray(), salt, iterations, 256))
            .encoded

    /** Loads the crypto provider ahead of the first check. */
    fun warmUp() {
        runCatching { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256") }
    }

    private fun prefs(context: Context) = context.getSharedPreferences("lock_pin", Context.MODE_PRIVATE)
    private fun encode(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)
    private fun decode(text: String) = Base64.decode(text, Base64.NO_WRAP)

    private const val KEY_SALT = "salt"
    private const val KEY_HASH = "hash"
    private const val KEY_LENGTH = "length"
    private const val KEY_ITERATIONS = "iterations"
    private const val KEY_FAILURES = "failures"
    private const val KEY_PAUSED_UNTIL = "paused_until"
}
