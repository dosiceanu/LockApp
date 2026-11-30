package com.locktime.data

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

sealed class PinResult {
    data object Ok : PinResult()
    data class Wrong(val attemptsLeft: Int) : PinResult()
    data class LockedOut(val untilMs: Long) : PinResult()
}

/** One 6-digit PIN for the whole app, stored as a salted PBKDF2 hash. */
object Pin {
    const val LENGTH = 6
    private const val MAX_ATTEMPTS = 5
    private const val LOCKOUT_MS = 30_000L
    private const val ITERATIONS = 10_000

    private const val K_HASH = "pin_hash"
    private const val K_SALT = "pin_salt"
    private const val K_FAILS = "pin_fails"
    private const val K_LOCK_UNTIL = "pin_lock_until"

    fun isValidFormat(pin: String) = pin.length == LENGTH && pin.all(Char::isDigit)

    fun isSet(store: Store) = store.getString(K_HASH) != null

    fun set(store: Store, pin: String) {
        require(isValidFormat(pin))
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        store.edit {
            putString(K_SALT, b64(salt))
            putString(K_HASH, b64(hash(pin, salt)))
            putInt(K_FAILS, 0)
            putLong(K_LOCK_UNTIL, 0L)
        }
    }

    /** Remaining lock-out in ms, or 0. */
    fun lockoutRemaining(store: Store, now: Long = System.currentTimeMillis()): Long =
        (store.getLong(K_LOCK_UNTIL) - now).coerceAtLeast(0L)

    fun verify(store: Store, pin: String, now: Long = System.currentTimeMillis()): PinResult {
        val lockUntil = store.getLong(K_LOCK_UNTIL)
        if (lockUntil > now) return PinResult.LockedOut(lockUntil)
        val salt = store.getString(K_SALT)?.let(::unb64) ?: return PinResult.Wrong(0)
        val expected = store.getString(K_HASH)?.let(::unb64) ?: return PinResult.Wrong(0)
        if (MessageDigest.isEqual(hash(pin, salt), expected)) {
            store.edit { putInt(K_FAILS, 0); putLong(K_LOCK_UNTIL, 0L) }
            return PinResult.Ok
        }
        val fails = store.getInt(K_FAILS) + 1
        return if (fails >= MAX_ATTEMPTS) {
            val until = now + LOCKOUT_MS
            store.edit { putInt(K_FAILS, 0); putLong(K_LOCK_UNTIL, until) }
            PinResult.LockedOut(until)
        } else {
            store.edit { putInt(K_FAILS, fails) }
            PinResult.Wrong(MAX_ATTEMPTS - fails)
        }
    }

    private fun hash(pin: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, 256)).encoded

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun unb64(s: String) = Base64.decode(s, Base64.NO_WRAP)
}
