package com.baytna.domain.crypto

import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * End-to-end encryption of what a household stores in the cloud.
 *
 * Each household has one random AES-128 key that exists only on members' phones. Every synced row is sealed with
 * AES-GCM and bound to its household, type and id, so the cloud (and anyone with console access) sees only
 * ciphertext, and a row cannot be moved or swapped without failing to open.
 *
 * The key reaches a new member inside their invite code: the invite document carries the key sealed with a key
 * derived from the code, and the code itself is never stored (only its hash, under a different label). The same key,
 * written as a 26-character recovery key, restores a phone when no other member can invite it again.
 */
object HouseholdCrypto {
    const val KEY_BYTES = 16
    private const val PREFIX = "e1:"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val KEY_CHECK = "baytna-key-check-v1"
    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
    const val RECOVERY_LENGTH = 26

    class KeyException(message: String, cause: Throwable? = null) : Exception(message, cause)

    fun newKey(random: SecureRandom = SecureRandom()): ByteArray = ByteArray(KEY_BYTES).also(random::nextBytes)

    fun isSealed(value: String): Boolean = value.startsWith(PREFIX)

    fun rowContext(householdId: String, type: String, id: String) = "row/$householdId/$type/$id"

    /** Encrypts [plaintext]; [context] must be given again to open it. */
    fun seal(key: ByteArray, plaintext: String, context: String, random: SecureRandom = SecureRandom()): String {
        require(key.size == KEY_BYTES) { "bad key size" }
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(context.toByteArray())
        val ct = cipher.doFinal(plaintext.toByteArray())
        return PREFIX + Base64.getEncoder().encodeToString(iv + ct)
    }

    /** Decrypts a value made by [seal]. Throws [KeyException] for a wrong key, a wrong context or tampered data. */
    fun open(key: ByteArray, sealed: String, context: String): String {
        if (!isSealed(sealed) || key.size != KEY_BYTES) throw KeyException("not sealed")
        try {
            val raw = Base64.getDecoder().decode(sealed.substring(PREFIX.length))
            if (raw.size <= IV_BYTES) throw KeyException("too short")
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, raw, 0, IV_BYTES))
            cipher.updateAAD(context.toByteArray())
            return String(cipher.doFinal(raw, IV_BYTES, raw.size - IV_BYTES))
        } catch (e: GeneralSecurityException) {
            throw KeyException("cannot open", e)
        } catch (e: IllegalArgumentException) {
            throw KeyException("bad encoding", e)
        }
    }

    // ------------------------------------------------------------------ key check

    /** A small sealed value stored with the household so a phone can tell whether a key is the right one. */
    fun keyCheck(key: ByteArray, householdId: String): String = seal(key, KEY_CHECK, "check/$householdId")

    fun verifyKeyCheck(key: ByteArray, householdId: String, check: String): Boolean =
        runCatching { open(key, check, "check/$householdId") == KEY_CHECK }.getOrDefault(false)

    // ------------------------------------------------------------------ invites

    /** Seals the household key for an invite. [normalizedCode] is the 20-character code (100 random bits). */
    fun wrapForInvite(key: ByteArray, normalizedCode: String): String = seal(inviteKey(normalizedCode), key.toB64(), "invite")

    fun unwrapFromInvite(wrapped: String, normalizedCode: String): ByteArray {
        val key = runCatching { Base64.getDecoder().decode(open(inviteKey(normalizedCode), wrapped, "invite")) }
            .getOrElse { throw KeyException("cannot unwrap", it) }
        if (key.size != KEY_BYTES) throw KeyException("bad key size")
        return key
    }

    private fun inviteKey(normalizedCode: String): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec("baytna-invite-key-v1".toByteArray(), "HmacSHA256"))
        return mac.doFinal(normalizedCode.toByteArray()).copyOf(KEY_BYTES)
    }

    // ------------------------------------------------------------------ recovery key

    /** The key as 26 characters of the invite-code alphabet, shown in groups of four or five. */
    fun toRecoveryKey(key: ByteArray): String {
        require(key.size == KEY_BYTES)
        var n = java.math.BigInteger(1, key)
        val chars = CharArray(RECOVERY_LENGTH)
        for (i in RECOVERY_LENGTH - 1 downTo 0) {
            chars[i] = ALPHABET[n.toInt() and 31]
            n = n.shiftRight(5)
        }
        return String(chars)
    }

    fun formatRecoveryKey(recovery: String): String = recovery.chunked(4).joinToString("-")

    /** Parses a recovery key, forgiving dashes, spaces, lower case, Arabic digits and O/I/L. Null if invalid. */
    fun fromRecoveryKey(input: String): ByteArray? {
        var n = java.math.BigInteger.ZERO
        var count = 0
        for (ch in input) {
            val c = when {
                ch == '-' || ch.isWhitespace() -> continue
                ch.isDigit() -> Character.forDigit(Character.digit(ch, 10), 10)
                else -> ch.uppercaseChar()
            }
            val mapped = when (c) { 'O' -> '0'; 'I', 'L' -> '1'; else -> c }
            val v = ALPHABET.indexOf(mapped)
            if (v < 0) return null
            n = n.shiftLeft(5).or(java.math.BigInteger.valueOf(v.toLong()))
            count++
        }
        if (count != RECOVERY_LENGTH || n.bitLength() > KEY_BYTES * 8) return null
        val bytes = n.toByteArray()
        return when {
            bytes.size == KEY_BYTES -> bytes
            bytes.size > KEY_BYTES -> bytes.copyOfRange(bytes.size - KEY_BYTES, bytes.size)
            else -> ByteArray(KEY_BYTES - bytes.size) + bytes
        }
    }

    private fun ByteArray.toB64(): String = Base64.getEncoder().encodeToString(this)
}
