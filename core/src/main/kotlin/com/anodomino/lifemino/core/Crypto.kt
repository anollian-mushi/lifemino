package com.anodomino.lifemino.core

import java.io.DataInputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Locks backups with a password: AES-256-GCM, with a key from PBKDF2-HMAC-SHA256. */
object Crypto {
    const val ROUNDS = 600_000
    private const val CHUNK = 1 shl 20

    fun random(size: Int) = ByteArray(size).also { SecureRandom().nextBytes(it) }
    fun base64(data: ByteArray): String = Base64.getEncoder().encodeToString(data)
    fun unbase64(text: String): ByteArray = Base64.getDecoder().decode(text)
    fun hex(data: ByteArray) = data.joinToString("") { "%02x".format(it) }

    fun key(password: String, salt: ByteArray, rounds: Int = ROUNDS): ByteArray {
        require(rounds in 1..5_000_000)
        val spec = PBEKeySpec(password.toCharArray(), salt, rounds, 256)
        return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded } finally { spec.clearPassword() }
    }

    private fun cipher(mode: Int, key: ByteArray, nonce: ByteArray, context: ByteArray) = Cipher.getInstance("AES/GCM/NoPadding").apply {
        init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        updateAAD(context)
    }

    fun encrypt(data: ByteArray, key: ByteArray, nonce: ByteArray, context: String): ByteArray =
        cipher(Cipher.ENCRYPT_MODE, key, nonce, context.encodeToByteArray()).doFinal(data)

    /** Fails when the password is wrong or anything was changed. */
    @Throws(GeneralSecurityException::class)
    fun decrypt(data: ByteArray, key: ByteArray, nonce: ByteArray, context: String): ByteArray =
        cipher(Cipher.DECRYPT_MODE, key, nonce, context.encodeToByteArray()).doFinal(data)

    fun hmac(key: ByteArray, text: String): ByteArray =
        Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal(text.encodeToByteArray()) }

    fun sha256(input: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(1 shl 16)
        while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }
        return hex(digest.digest())
    }

    /**
     * Locks one photo, video or recording. It is done in blocks, so a long video does not fill the
     * memory. The key belongs to this content alone, so counting blocks gives safe nonces; the last
     * block is marked, so a shortened file is noticed.
     */
    fun encryptFile(input: InputStream, output: OutputStream, master: ByteArray, sha256: String) {
        val key = hmac(master, "file:$sha256")
        output.write(MAGIC)
        var block = readBlock(input)
        var number = 0L
        while (true) {
            val next = if (block.size == CHUNK) readBlock(input) else ByteArray(0)
            val last = next.isEmpty()
            val sealed = encrypt(block, key, nonce(number), if (last) "last" else "more")
            output.write(byteArrayOf(if (last) 1 else 0) + intBytes(sealed.size) + sealed)
            if (last) return
            block = next
            number++
        }
    }

    @Throws(GeneralSecurityException::class)
    fun decryptFile(input: InputStream, output: OutputStream, master: ByteArray, sha256: String) {
        val key = hmac(master, "file:$sha256")
        val data = DataInputStream(input.buffered())
        val start = ByteArray(MAGIC.size).also { data.readFully(it) }
        if (!start.contentEquals(MAGIC)) throw GeneralSecurityException("not a Lifemino media file")
        var number = 0L
        while (true) {
            val last = data.readByte().toInt() == 1
            val size = data.readInt()
            if (size !in 16..CHUNK + 16) throw GeneralSecurityException("damaged")
            output.write(decrypt(ByteArray(size).also { data.readFully(it) }, key, nonce(number++), if (last) "last" else "more"))
            if (last) return
        }
    }

    private val MAGIC = "LMM1".encodeToByteArray()
    private fun intBytes(n: Int) = byteArrayOf((n ushr 24).toByte(), (n ushr 16).toByte(), (n ushr 8).toByte(), n.toByte())
    private fun nonce(number: Long) = ByteArray(12).also { for (i in 0..7) it[11 - i] = (number ushr (8 * i)).toByte() }
    private fun readBlock(input: InputStream): ByteArray {
        val buffer = ByteArray(CHUNK)
        var size = 0
        while (size < CHUNK) { val n = input.read(buffer, size, CHUNK - size); if (n < 0) break; size += n }
        return if (size == CHUNK) buffer else buffer.copyOf(size)
    }
}
