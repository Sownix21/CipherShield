package com.example

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** One identity per installation. The wrapping key never leaves Android Keystore. */
internal object DeviceIdentity {
    private const val ALIAS = "ciphershield.mlkem.v4"
    private const val PROVIDER = "AndroidKeyStore"

    private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, "recipient.v4"))

    private fun wrappingKey(create: Boolean): SecretKey {
        val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        check(create) { "Device wrapping key unavailable" }
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).run {
            init(spec)
            generateKey()
        }
    }

    @Synchronized
    fun exists(context: Context) = file(context).baseFile.exists()

    @Synchronized
    fun install(context: Context, seed: ByteArray): String {
        require(seed.size == CipherShieldEngine.SEED_SIZE)
        check(!exists(context)) { "A recipient key already exists" }
        val publicKey = CipherShieldEngine.publicKey(seed)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, wrappingKey(create = true))
        check(cipher.iv.size == 12)
        val wrapped = cipher.iv + cipher.doFinal(seed)
        val target = file(context)
        val stream = target.startWrite()
        try {
            stream.write(wrapped)
            target.finishWrite(stream)
        } catch (error: Exception) {
            target.failWrite(stream)
            throw error
        }
        check(withSeed(context, CipherShieldEngine::publicKey) == publicKey)
        return publicKey
    }

    @Synchronized
    fun <T> withSeed(context: Context, action: (ByteArray) -> T): T {
        val wrapped = file(context).readFully()
        require(wrapped.size == 12 + CipherShieldEngine.SEED_SIZE + 16)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, wrappingKey(create = false), GCMParameterSpec(128, wrapped, 0, 12))
        val seed = cipher.doFinal(wrapped, 12, wrapped.size - 12)
        return try {
            action(seed)
        } finally {
            seed.fill(0)
        }
    }
}
