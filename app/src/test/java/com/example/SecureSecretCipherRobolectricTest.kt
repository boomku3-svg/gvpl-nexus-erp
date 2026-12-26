package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.SecureSecretCipher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SecureSecretCipherRobolectricTest {

    @Test
    fun encryptDecryptRoundTripAndLegacyCompatibility() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val raw = "nvapi-robolectric-test-9876543210abcdef"
        val sealed = SecureSecretCipher.encryptSecret(context, raw)

        assertTrue(SecureSecretCipher.isEncrypted(sealed))
        assertNotEquals(raw, sealed)
        assertFalse(sealed.contains("robolectric-test"))
        assertEquals(raw, SecureSecretCipher.decryptSecret(context, sealed))

        // Legacy plaintext backward compatibility
        val legacy = "AIzaLegacyPlainKey12345678"
        assertFalse(SecureSecretCipher.isEncrypted(legacy))
        assertEquals(legacy, SecureSecretCipher.decryptSecret(context, legacy))

        assertEquals("", SecureSecretCipher.encryptSecret(context, "   "))
        assertEquals("", SecureSecretCipher.decryptSecret(context, null))
    }
}
