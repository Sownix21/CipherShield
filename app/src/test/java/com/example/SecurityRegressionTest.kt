package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.nio.charset.CharacterCodingException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SecurityRegressionTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test fun routingClearsSecretsAndRequiresNewRecipientVerification() {
        val owner = androidx.lifecycle.LifecycleRegistry.createUnsafe(object : androidx.lifecycle.LifecycleOwner {
            override val lifecycle: androidx.lifecycle.Lifecycle get() = error("No observer needed")
        })
        val session = Session(context, owner, kotlinx.coroutines.MainScope())
        session.changePassword("temporary-secret", automatic = true)
        session.visible = true
        session.load(CipherShieldEngine.shield("hello", "fixture".toCharArray()))
        assertEquals(ShieldTab.UNSHIELD, session.tab)
        assertTrue(session.password.isEmpty() && session.generated.isEmpty())
        assertFalse(session.visible)
        val publicKey = CipherShieldEngine.publicKey(CipherShieldEngine.newSeed())
        session.load(publicKey)
        assertEquals(ShieldTab.SHIELD, session.tab)
        assertEquals(Mode.RECIPIENT, session.mode)
        session.verified = true
        session.changeRecipient(publicKey.dropLast(1))
        assertFalse(session.verified)
        session.load("private text")
        session.confirmSave = true
        session.clear()
        assertTrue(session.input.isEmpty())
        assertFalse(session.confirmSave)
    }

    @Test fun fileImportPreservesWhitespaceAndUnicodeAndRejectsMalformedBytes() {
        val file = File.createTempFile("ciphershield-import", ".txt", context.cacheDir)
        try {
            val expected = "  سلام 🌿\r\n[Interface]\nPrivateKey = abc+/=  \n"
            file.writeBytes(expected.toByteArray(Charsets.UTF_8))
            assertEquals(expected to file.length().toInt(), readBoundedUtf8Text(context, Uri.fromFile(file)))
            assertThrows(IllegalArgumentException::class.java) { readBoundedUtf8Text(context, Uri.fromFile(file), 4) }
            val boundary = "a".repeat(8_192) + "é"
            file.writeText(boundary)
            assertEquals(boundary to 8_194, readBoundedUtf8Text(context, Uri.fromFile(file), 8_194))
            assertThrows(IllegalArgumentException::class.java) { readBoundedUtf8Text(context, Uri.fromFile(file), 8_193) }
            file.writeBytes(byteArrayOf(0xC3.toByte(), 0x28))
            assertThrows(CharacterCodingException::class.java) { readBoundedUtf8Text(context, Uri.fromFile(file)) }
        } finally { file.delete() }
    }

    @Test fun galleryQrBoundsProbeDoesNotDiscardValidImages() {
        val expected = "CipherShield gallery regression ✓"
        val matrix = MultiFormatWriter().encode(expected, BarcodeFormat.QR_CODE, 512, 512,
            mapOf(com.google.zxing.EncodeHintType.CHARACTER_SET to "UTF-8"))
        val bitmap = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(512 * 512) { index -> if (matrix[index % 512, index / 512]) Color.BLACK else Color.WHITE }
        bitmap.setPixels(pixels, 0, 512, 0, 0, 512, 512)
        val file = File.createTempFile("ciphershield-qr", ".png", context.cacheDir)
        try {
            file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            assertEquals(expected, decodeUriToQr(context, Uri.fromFile(file)))
        } finally {
            bitmap.recycle()
            file.delete()
        }
    }
}
