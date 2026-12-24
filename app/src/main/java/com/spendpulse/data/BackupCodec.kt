package com.spendpulse.data

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * A backup file is "SPB1", a salt, a nonce, then the data under AES-256-GCM with a key made
 * from the user's password. Without the password the file cannot be read, and a changed or
 * damaged file is refused rather than half restored.
 */
object BackupCodec {
    private val magic = "SPB1".toByteArray()
    private const val SALT = 16
    private const val NONCE = 12
    private const val ROUNDS = 200_000
    const val MIN_PASSWORD = 6

    private fun cipher(mode: Int, password: String, salt: ByteArray, nonce: ByteArray): Cipher {
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(password.toCharArray(), salt, ROUNDS, 256)).encoded
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        }
    }

    fun seal(plain: ByteArray, password: String): ByteArray {
        val random = SecureRandom()
        val salt = ByteArray(SALT).also { random.nextBytes(it) }
        val nonce = ByteArray(NONCE).also { random.nextBytes(it) }
        return magic + salt + nonce + cipher(Cipher.ENCRYPT_MODE, password, salt, nonce).doFinal(plain)
    }

    /** Null for a wrong password, a damaged file or a file that is not a backup. */
    fun open(sealed: ByteArray, password: String): ByteArray? {
        val head = magic.size + SALT + NONCE
        if (sealed.size <= head || !sealed.copyOfRange(0, magic.size).contentEquals(magic)) return null
        return try {
            val salt = sealed.copyOfRange(magic.size, magic.size + SALT)
            val nonce = sealed.copyOfRange(magic.size + SALT, head)
            cipher(Cipher.DECRYPT_MODE, password, salt, nonce).doFinal(sealed, head, sealed.size - head)
        } catch (_: Exception) {
            null
        }
    }
}
