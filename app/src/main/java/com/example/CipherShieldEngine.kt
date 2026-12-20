package com.example

import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import org.bouncycastle.crypto.kems.MLKEMExtractor
import org.bouncycastle.crypto.kems.MLKEMGenerator
import org.bouncycastle.crypto.params.MLKEMParameters
import org.bouncycastle.crypto.params.MLKEMPrivateKeyParameters
import org.bouncycastle.crypto.params.MLKEMPublicKeyParameters
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

object CipherShieldEngine {
    const val MAX_PLAINTEXT_BYTES = 5 * 1024 * 1024
    const val MAX_PASSWORD_CHARS = 1024
    const val PASSWORD = "CS4P."
    const val RECIPIENT = "CS4R."
    const val PUBLIC = "CS4K."
    const val BACKUP = "CS4B."
    const val SEED_SIZE = 64
    private const val KEM_SIZE = 1568
    private const val SALT_SIZE = 16
    private const val NONCE_SIZE = 12
    private const val TAG_SIZE = 16
    private const val MAX_WRAPPING = 8192
    const val MAX_ENCODED_PAYLOAD_CHARS =
        5 + ((MAX_PLAINTEXT_BYTES + KEM_SIZE + NONCE_SIZE + TAG_SIZE + 2) / 3) * 4 + MAX_WRAPPING
    private val kem = MLKEMParameters.ml_kem_1024
    private val random = SecureRandom()

    fun newSeed(): ByteArray = ByteArray(SEED_SIZE).also(random::nextBytes)

    private fun privateKey(seed: ByteArray): MLKEMPrivateKeyParameters {
        require(seed.size == SEED_SIZE)
        return MLKEMPrivateKeyParameters(kem, seed)
    }

    fun publicKey(seed: ByteArray): String = PUBLIC + encode(privateKey(seed).publicKey)

    private fun parsePublicKey(text: String): MLKEMPublicKeyParameters =
        MLKEMPublicKeyParameters(kem, decode(text, PUBLIC, KEM_SIZE, KEM_SIZE))

    fun fingerprint(publicKey: String): String {
        val hash = MessageDigest.getInstance("SHA-256").digest(parsePublicKey(publicKey).encoded)
        return hash.joinToString("") { "%02X".format(it) }.chunked(8).joinToString(" ")
    }

    // A routing hint only. Always authenticate the domain and header when opening a message.
    fun prefix(text: String): String {
        val start = text.indexOfFirst { !it.isWhitespace() }
        return if (start < 0) "" else text.substring(start, minOf(start + 5, text.length))
    }

    private fun encode(bytes: ByteArray) = Base64.getEncoder().encodeToString(bytes)

    private fun decode(text: String, domain: String, min: Int, max: Int): ByteArray {
        val limit = (max + 2) / 3 * 4
        require(text.length <= domain.length + limit + MAX_WRAPPING)
        val input = text.trim()
        require(input.startsWith(domain))
        val body = input.substring(domain.length)
        val data = if (body.any { it.isWhitespace() }) {
            body.filterNot { it == '\n' || it == '\r' || it == ' ' || it == '\t' }
        } else body
        require(data.length in 4..limit && data.length % 4 == 0)
        val decoded = Base64.getDecoder().decode(data)
        require(decoded.size in min..max)
        // The JVM decoder tolerates nonzero unused bits. Only the last quartet needs re-encoding.
        if (data.endsWith('=')) {
            val tail = decoded.size % 3
            require(tail > 0 && data.endsWith(encode(decoded.copyOfRange(decoded.size - tail, decoded.size))))
        }
        return decoded
    }

    private fun utf8(chars: CharBuffer): ByteArray {
        val buffer = Charsets.UTF_8.newEncoder().encode(chars)
        return try {
            ByteArray(buffer.remaining()).also(buffer::get)
        } finally {
            if (buffer.hasArray()) buffer.array().fill(0)
        }
    }

    private fun passwordKey(password: CharArray, salt: ByteArray): ByteArray {
        require(password.size in 1..MAX_PASSWORD_CHARS)
        val parameters = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withSalt(salt).withMemoryAsKB(32 * 1024).withIterations(3).withParallelism(1).build()
        val bytes = utf8(CharBuffer.wrap(password))
        return try {
            val generator = Argon2BytesGenerator()
            generator.init(parameters)
            ByteArray(32).also { generator.generateBytes(bytes, it) }
        } finally {
            bytes.fill(0)
            parameters.clear()
        }
    }

    private fun crypt(
        mode: Int, domain: String, material: ByteArray, nonce: ByteArray,
        key: ByteArray, data: ByteArray, offset: Int = 0
    ): ByteArray {
        try {
            require(key.size == 32)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            cipher.updateAAD(domain.toByteArray(Charsets.US_ASCII))
            cipher.updateAAD(material)
            cipher.updateAAD(nonce)
            return cipher.doFinal(data, offset, data.size - offset)
        } finally {
            key.fill(0)
        }
    }

    private fun seal(domain: String, material: ByteArray, key: ByteArray, data: ByteArray): String {
        val nonce = ByteArray(NONCE_SIZE).also(random::nextBytes)
        val encrypted = crypt(Cipher.ENCRYPT_MODE, domain, material, nonce, key, data)
        return domain + encode(material + nonce + encrypted)
    }

    private fun open(text: String, domain: String, derive: (ByteArray) -> ByteArray): ByteArray {
        val size = if (domain == RECIPIENT) KEM_SIZE else SALT_SIZE
        val header = size + NONCE_SIZE
        val minimum = header + TAG_SIZE + if (domain == BACKUP) SEED_SIZE else 1
        val maximum = if (domain == BACKUP) minimum else header + TAG_SIZE + MAX_PLAINTEXT_BYTES
        val bytes = decode(text, domain, minimum, maximum)
        val material = bytes.copyOfRange(0, size)
        val nonce = bytes.copyOfRange(size, header)
        return crypt(Cipher.DECRYPT_MODE, domain, material, nonce, derive(material), bytes, header)
    }

    private inline fun encryptText(text: String, encrypt: (ByteArray) -> String): String {
        require(text.length in 1..MAX_PLAINTEXT_BYTES)
        val bytes = utf8(CharBuffer.wrap(text))
        return try {
            require(bytes.size <= MAX_PLAINTEXT_BYTES)
            encrypt(bytes)
        } finally {
            bytes.fill(0)
        }
    }

    private fun plaintext(bytes: ByteArray): String = try {
        val chars = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes))
        try {
            chars.toString()
        } finally {
            if (chars.hasArray()) chars.array().fill('\u0000')
        }
    } finally {
        bytes.fill(0)
    }

    fun shield(text: String, password: CharArray): String = encryptText(text) { bytes ->
        val salt = ByteArray(SALT_SIZE).also(random::nextBytes)
        seal(PASSWORD, salt, passwordKey(password, salt), bytes)
    }

    fun unshield(text: String, password: CharArray): String =
        plaintext(open(text, PASSWORD) { passwordKey(password, it) })

    fun encryptFor(text: String, publicKey: String): String = encryptText(text) { bytes ->
        val encapsulated = MLKEMGenerator(random).generateEncapsulated(parsePublicKey(publicKey))
        try {
            seal(RECIPIENT, encapsulated.encapsulation, encapsulated.secret, bytes)
        } finally {
            encapsulated.destroy()
        }
    }

    fun decryptFor(text: String, seed: ByteArray): String =
        plaintext(open(text, RECIPIENT) { MLKEMExtractor(privateKey(seed)).extractSecret(it) })

    fun backup(seed: ByteArray, password: CharArray): String {
        require(seed.size == SEED_SIZE)
        val salt = ByteArray(SALT_SIZE).also(random::nextBytes)
        return seal(BACKUP, salt, passwordKey(password, salt), seed)
    }

    fun restore(text: String, password: CharArray): ByteArray =
        open(text, BACKUP) { passwordKey(password, it) }
}
