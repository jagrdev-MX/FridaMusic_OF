// ProfileLock.kt

package com.mochyy.mochymusic.profiles

import android.content.Context
import android.os.Build
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** what a passcode or answer try came to */
sealed interface LockCheck {
    data object Right : LockCheck
    data class Wrong(val triesLeft: Int) : LockCheck
    /** too many wrong tries, nothing is checked until then */
    data class Waiting(val untilMillis: Long) : LockCheck
}

// passcodes and backup answers: stored as slow salted hashes, with a growing wait after too many wrong tries
object ProfileLock {
    const val PasscodeLength = 6
    private const val Rounds = 120_000
    private const val FreeTries = 5
    private const val FirstWaitMillis = 30_000L
    private const val LongestWaitMillis = 15 * 60_000L

    suspend fun hash(secret: String): SaltedHash = withContext(Dispatchers.Default) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        SaltedHash(encode(salt), encode(pbkdf2(secret, salt, Rounds)), Rounds)
    }

    // an answer is matched without caring about case or the spaces around it
    fun normalizeAnswer(answer: String): String = answer.trim().lowercase().replace(Regex("\\s+"), " ")

    /** checks [passcode] for profile [id], counting wrong tries so a guesser has to wait */
    suspend fun checkPasscode(context: Context, id: String, passcode: String): LockCheck =
        check(context, id, passcode) { it.passcode }

    /** checks the backup answer the same way, it shares the passcode's wrong tries */
    suspend fun checkAnswer(context: Context, id: String, answer: String): LockCheck =
        check(context, id, normalizeAnswer(answer)) { it.answer }

    private suspend fun check(context: Context, id: String, secret: String, stored: (MochyProfile) -> SaltedHash?): LockCheck {
        val profile = Profiles.byId(id) ?: return LockCheck.Wrong(0)
        val now = System.currentTimeMillis()
        if (profile.lockedUntil > now) return LockCheck.Waiting(profile.lockedUntil)
        val expected = stored(profile) ?: return LockCheck.Right
        val right = withContext(Dispatchers.Default) { matches(secret, expected) }
        if (right) {
            if (profile.failedTries != 0 || profile.lockedUntil != 0L) {
                Profiles.update(context, id) { it.copy(failedTries = 0, lockedUntil = 0L) }
            }
            return LockCheck.Right
        }
        val tries = profile.failedTries + 1
        val over = tries - FreeTries
        if (over < 0) {
            Profiles.update(context, id) { it.copy(failedTries = tries) }
            return LockCheck.Wrong(FreeTries - tries)
        }
        // every wrong try past the free ones doubles the wait
        val wait = (FirstWaitMillis shl over.coerceAtMost(5)).coerceAtMost(LongestWaitMillis)
        val until = now + wait
        Profiles.update(context, id) { it.copy(failedTries = tries, lockedUntil = until) }
        return LockCheck.Waiting(until)
    }

    private fun matches(secret: String, expected: SaltedHash): Boolean {
        val salt = decode(expected.salt) ?: return false
        val want = decode(expected.hash) ?: return false
        return MessageDigest.isEqual(pbkdf2(secret, salt, expected.rounds), want)
    }

    // pbkdf2 with hmac-sha256; android 7 doesn't have it built in, so it's worked out by hand there
    private fun pbkdf2(secret: String, salt: ByteArray, rounds: Int): ByteArray {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val spec = PBEKeySpec(secret.toCharArray(), salt, rounds, 256)
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        }
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(secret.toByteArray(), "HmacSHA256")) }
        var block = mac.doFinal(salt + byteArrayOf(0, 0, 0, 1))
        val out = block.copyOf()
        repeat(rounds - 1) {
            block = mac.doFinal(block)
            for (i in out.indices) out[i] = (out[i].toInt() xor block[i].toInt()).toByte()
        }
        return out
    }

    private fun encode(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

    private fun decode(text: String): ByteArray? = runCatching { Base64.decode(text, Base64.NO_WRAP) }.getOrNull()
}
