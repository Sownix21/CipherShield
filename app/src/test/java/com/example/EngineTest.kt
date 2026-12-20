package com.example

import java.util.Base64
import java.nio.charset.CharacterCodingException
import org.junit.Assert.*
import org.junit.Test
import com.example.CipherShieldEngine as Engine

class EngineTest {

    @Test fun clearingOrStartingANewOperationRejectsOldResults() {
        val gate = SensitiveOperationGate()
        val stopped = gate.begin()
        gate.invalidate()
        assertFalse(gate.isCurrent(stopped))
        val previous = gate.begin()
        val current = gate.begin()
        assertFalse(gate.isCurrent(previous))
        assertTrue(gate.isCurrent(current))
    }

    @Test fun malformedSurrogatesAreRejectedRatherThanChanged() {
        assertThrows(CharacterCodingException::class.java) {
            Engine.shield("\uD800", "Unicode-Fixture!42".toCharArray())
        }
    }

    @Test fun byteLimitIsEnforcedForMultibytePlaintext() {
        assertThrows(IllegalArgumentException::class.java) {
            Engine.shield("€".repeat(Engine.MAX_PLAINTEXT_BYTES / 3 + 1), "Size-Fixture!42".toCharArray())
        }
    }

    @Test
    fun testKeyStrengthEvaluator_Heuristics() {
        // Weak passwords
        assertEquals(KeyStrengthEvaluator.StrengthTier.WEAK, KeyStrengthEvaluator.evaluate("password".toCharArray()))
        assertEquals(KeyStrengthEvaluator.StrengthTier.WEAK, KeyStrengthEvaluator.evaluate("123456".toCharArray()))
        assertEquals(KeyStrengthEvaluator.StrengthTier.WEAK, KeyStrengthEvaluator.evaluate("aaaa".toCharArray()))
        assertEquals(KeyStrengthEvaluator.StrengthTier.WEAK, KeyStrengthEvaluator.evaluate("PasswordPassword1!".toCharArray()))
        assertEquals(KeyStrengthEvaluator.StrengthTier.WEAK, KeyStrengthEvaluator.evaluate("abc12345-Strong!".toCharArray()))
        assertEquals(KeyStrengthEvaluator.StrengthTier.WEAK, KeyStrengthEvaluator.evaluate("Ab1!Ab1!Ab1!Ab1!".toCharArray()))

        // Medium
        assertEquals(KeyStrengthEvaluator.StrengthTier.MEDIUM, KeyStrengthEvaluator.evaluate("NormalPass1".toCharArray()))

        // Excellent / Strong
        assertEquals(KeyStrengthEvaluator.StrengthTier.EXCELLENT, KeyStrengthEvaluator.evaluate("SuperHardKey!2026@XYZ_".toCharArray()))
    }


    @Test fun generatedSecretsCarry32RandomBytes() {
        val keys = List(100) { generateHighEntropyKey() }
        assertEquals(keys.size, keys.distinct().size)
        keys.forEach { assertEquals(32, Base64.getUrlDecoder().decode(it).size) }
        val pass = keys.first().toCharArray()
        assertEquals("text", Engine.unshield(Engine.shield("text", pass), pass))
    }

    @Test fun exactUtf8AndFreshRandomnessInBothModes() {
        val text = "  [Interface]\r\nPrivateKey = abc+/=\n{\"sms\":\"سلام 👋\"}\n東京\u0000  "
        val pass = "🌿 Test fixture رمز 42".toCharArray()
        val seed = Engine.newSeed()
        val publicKey = Engine.publicKey(seed)
        val first = Engine.shield(text, pass)
        assertNotEquals(first, Engine.shield(text, pass))
        assertEquals(text, Engine.unshield(first.chunked(40).joinToString("\n"), pass))
        val second = Engine.encryptFor(text, publicKey)
        assertNotEquals(second, Engine.encryptFor(text, publicKey))
        assertEquals(text, Engine.decryptFor(second, seed))
        assertThrows(java.security.GeneralSecurityException::class.java) { Engine.unshield(first, "wrong".toCharArray()) }
        assertThrows(java.security.GeneralSecurityException::class.java) { Engine.decryptFor(second, Engine.newSeed()) }
    }

    @Test fun independentNodeOpenSslFixtures() {
        // Node 24 crypto.argon2Sync, encapsulate and createCipheriv with seed bytes 0..63.
        assertEquals("Independent fixture", Engine.unshield("CS4P.BQUFBQUFBQUFBQUFBQUFBQMDAwMDAwMDAwMDA8jJeeeaGb/shaDl5icKqh66q7YquZgXZwWcyfs5/9PmxDTn", "Independent-Fixture!42".toCharArray()))
        val message = "CS4R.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"
        assertEquals("Independent fixture", Engine.decryptFor(message, ByteArray(64) { it.toByte() }))
    }

    @Test fun backupIsAuthenticatedAndCannotBeOpenedAsAMessage() {
        val pass = "Backup fixture!478".toCharArray()
        val seed = Engine.newSeed()
        val backup = Engine.backup(seed, pass)
        val restored = Engine.restore(backup, pass)
        assertArrayEquals(seed, restored)
        assertEquals(Engine.publicKey(seed), Engine.publicKey(restored))
        assertThrows(java.security.GeneralSecurityException::class.java) { Engine.restore(backup, "wrong".toCharArray()) }
        assertThrows(java.security.GeneralSecurityException::class.java) {
            Engine.unshield(backup.replaceFirst(Engine.BACKUP, Engine.PASSWORD), pass)
        }
    }

    @Test fun rejectsChangesToHeadersNonceCiphertextAndTag() {
        val pass = "Key fixture!4200".toCharArray()
        val seed = Engine.newSeed()
        fun change(text: String, index: Int): String {
            val bytes = Base64.getDecoder().decode(text.drop(5))
            bytes[index] = (bytes[index].toInt() xor 1).toByte()
            return text.take(5) + Base64.getEncoder().encodeToString(bytes)
        }
        val p = Engine.shield("a", pass)
        val r = Engine.encryptFor("a", Engine.publicKey(seed))
        for (offset in listOf(0, 16, 28, 44)) {
            assertThrows(java.security.GeneralSecurityException::class.java) { Engine.unshield(change(p, offset), pass) }
            assertThrows(java.security.GeneralSecurityException::class.java) {
                Engine.decryptFor(change(r, if (offset == 0) 0 else offset + 1552), seed)
            }
        }
    }

    @Test fun strictParsingAndSizeBounds() {
        val pass = "Fixture123".toCharArray()
        val text = Engine.shield("ab", pass)
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        val alias = text.toCharArray()
        val i = text.indexOf('=') - 1
        alias[i] = alphabet[alphabet.indexOf(alias[i]) or 1]
        for (invalid in listOf(alias.concatToString(), text + "!", text.dropLast(1), "Q1N2Mw==",
            "CS4X." + text.drop(5), "A".repeat(Engine.MAX_ENCODED_PAYLOAD_CHARS + 1))) {
            assertThrows(IllegalArgumentException::class.java) { Engine.unshield(invalid, pass) }
        }
        assertThrows(IllegalArgumentException::class.java) { Engine.fingerprint(Engine.PUBLIC + "/".repeat(2092)) }
        assertThrows(IllegalArgumentException::class.java) { Engine.shield("a", CharArray(1025)) }
        assertThrows(IllegalArgumentException::class.java) { Engine.shield("x".repeat(Engine.MAX_PLAINTEXT_BYTES + 1), pass) }
        assertThrows(CharacterCodingException::class.java) { Engine.shield("test", charArrayOf('\uD800')) }
    }

    @Test fun bothModesSupportTheFullFiveMiB() {
        val text = "x".repeat(Engine.MAX_PLAINTEXT_BYTES)
        val pass = generateHighEntropyKey().toCharArray()
        val seed = Engine.newSeed()
        assertEquals(text, Engine.unshield(Engine.shield(text, pass), pass))
        assertEquals(text, Engine.decryptFor(Engine.encryptFor(text, Engine.publicKey(seed)), seed))
    }
}
