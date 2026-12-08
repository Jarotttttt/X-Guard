package com.xguard.app.core.security

import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.security.GeneralSecurityException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class TokenCipherTest {

    @Test
    fun `encrypt prepends 12-byte IV with Base64 NO_WRAP and decrypt recovers original token`() {
        val secretKey = generateAes256Key()
        val cipher = AndroidKeystoreTokenCipher(
            keyAlias = AndroidKeystoreTokenCipher.DEFAULT_KEY_ALIAS,
            keyProvider = { secretKey },
        )
        val plainToken = "123456789:AAH_test_bot_token_SecretValue-0123"

        val encrypted1 = cipher.encrypt(plainToken)
        val encrypted2 = cipher.encrypt(plainToken)

        assertNotEquals(plainToken, encrypted1)
        assertNotEquals(encrypted1, encrypted2)
        assertFalse(encrypted1.contains('\n'))
        assertFalse(encrypted1.contains('\r'))

        val decodedBytes = Base64.decode(encrypted1, Base64.NO_WRAP)
        // 12-byte IV + ciphertext + 16-byte (128-bit) GCM tag
        assertTrue(decodedBytes.size > 12 + 16)
        assertEquals(plainToken, cipher.decrypt(encrypted1))
        assertEquals(plainToken, cipher.decrypt(encrypted2))
    }

    @Test
    fun `decrypt throws when payload is malformed too short or tampered`() {
        val secretKey = generateAes256Key()
        val cipher = AndroidKeystoreTokenCipher(
            keyAlias = AndroidKeystoreTokenCipher.DEFAULT_KEY_ALIAS,
            keyProvider = { secretKey },
        )

        var shortPayloadFailed = false
        try {
            cipher.decrypt(Base64.encodeToString(ByteArray(12), Base64.NO_WRAP))
        } catch (_: IllegalArgumentException) {
            shortPayloadFailed = true
        }
        assertTrue(shortPayloadFailed)

        val encrypted = cipher.encrypt("valid-token")
        val raw = Base64.decode(encrypted, Base64.NO_WRAP)
        raw[raw.lastIndex] = (raw.last().toInt() xor 0xFF).toByte()
        val tampered = Base64.encodeToString(raw, Base64.NO_WRAP)

        var tamperedFailed = false
        try {
            cipher.decrypt(tampered)
        } catch (_: GeneralSecurityException) {
            tamperedFailed = true
        }
        assertTrue(tamperedFailed)
    }

    @Test
    fun `PassthroughTokenCipher returns input unchanged`() {
        val sample = "123:abc"
        assertEquals(sample, PassthroughTokenCipher.encrypt(sample))
        assertEquals(sample, PassthroughTokenCipher.decrypt(sample))
    }

    private fun generateAes256Key(): SecretKey =
        KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
}
