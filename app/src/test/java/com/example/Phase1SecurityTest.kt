package com.example

import com.example.data.AppSettingsEngine
import com.example.data.AppSettingsRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase1SecurityTest {

    @Test
    fun isValidPinDigits_acceptsOnlyFourToSixNumericDigits() {
        assertTrue(AppSettingsEngine.isValidPinDigits("4829"))
        assertTrue(AppSettingsEngine.isValidPinDigits("48291"))
        assertTrue(AppSettingsEngine.isValidPinDigits("294716"))
        assertFalse(AppSettingsEngine.isValidPinDigits("123"))
        assertFalse(AppSettingsEngine.isValidPinDigits("1234567"))
        assertFalse(AppSettingsEngine.isValidPinDigits("12a4"))
        assertFalse(AppSettingsEngine.isValidPinDigits(""))
    }

    @Test
    fun isWeakPin_blocksRepeatedSequentialAndCommonPins() {
        val weakPins = listOf(
            "0000", "1111", "1234", "4321", "111111",
            "123456", "654321", "121212", "23456", "9876"
        )
        for (pin in weakPins) {
            assertTrue("Expected weak PIN rejected: $pin", AppSettingsEngine.isWeakPin(pin))
        }
        val strongPins = listOf("294716", "4829", "73915", "840291")
        for (pin in strongPins) {
            assertFalse("Expected strong PIN accepted: $pin", AppSettingsEngine.isWeakPin(pin))
        }
    }

    @Test
    fun constantTimeEquals_checksExactMatch() {
        assertTrue(AppSettingsEngine.constantTimeEquals("abc123", "abc123"))
        assertFalse(AppSettingsEngine.constantTimeEquals("abc123", "abc124"))
        assertFalse(AppSettingsEngine.constantTimeEquals("abc", "abcd"))
        assertTrue(AppSettingsEngine.constantTimeEquals("", ""))
    }

    @Test
    fun hashPinHardened_generatesSaltedPbkdf2AndVerifiesLegacyAndTamperedHashes() {
        val h1 = AppSettingsRepository.hashPinHardened("294716")
        val h2 = AppSettingsRepository.hashPinHardened("294716")
        assertTrue(h1.startsWith("v3_pbkdf2:"))
        assertTrue(h2.startsWith("v3_pbkdf2:"))
        assertNotEquals("Random salt must produce distinct hashes", h1, h2)

        assertTrue(AppSettingsRepository.verifyPinHash("294716", h1))
        assertFalse(AppSettingsRepository.verifyPinHash("294715", h1))
        assertFalse(AppSettingsRepository.verifyPinHash("", h1))

        val tampered = h1.dropLast(1) + if (h1.endsWith("0")) "1" else "0"
        assertFalse(AppSettingsRepository.verifyPinHash("294716", tampered))
        assertFalse(
            AppSettingsRepository.verifyPinHash(
                "294716",
                "v3_pbkdf2:zzzz:120000:${"a".repeat(64)}"
            )
        )
        assertFalse(
            AppSettingsRepository.verifyPinHash(
                "294716",
                "v3_pbkdf2:${"ab".repeat(16)}:999999999:${"a".repeat(64)}"
            )
        )

        // Deterministic parity vector
        val fixedSalt = "0102030405060708090a0b0c0d0e0f10"
        val det1 = AppSettingsRepository.hashPinHardened("294716", fixedSalt, 120_000)
        val det2 = AppSettingsRepository.hashPinHardened("294716", fixedSalt, 120_000)
        assertEquals(det1, det2)

        // Legacy v2 SHA-256 hash compatibility
        val legacyHash = AppSettingsRepository.hashPin("4829")
        assertFalse(legacyHash.startsWith("v3_pbkdf2:"))
        assertTrue(AppSettingsRepository.verifyPinHash("4829", legacyHash))
        assertFalse(AppSettingsRepository.verifyPinHash("9999", legacyHash))
    }

    @Test
    fun pinLockout_enforcesExponentialCooldownAndResetsOnSuccess() {
        val free = AppSettingsEngine.PIN_LOCKOUT_FREE_ATTEMPTS
        assertEquals(0L, AppSettingsEngine.computePinLockoutCooldownMs(0))
        assertEquals(0L, AppSettingsEngine.computePinLockoutCooldownMs(free - 1))
        assertEquals(30_000L, AppSettingsEngine.computePinLockoutCooldownMs(free))
        assertEquals(60_000L, AppSettingsEngine.computePinLockoutCooldownMs(free + 1))
        assertEquals(120_000L, AppSettingsEngine.computePinLockoutCooldownMs(free + 2))
        assertEquals(300_000L, AppSettingsEngine.computePinLockoutCooldownMs(free + 3))
        assertEquals(600_000L, AppSettingsEngine.computePinLockoutCooldownMs(free + 4))
        assertEquals(600_000L, AppSettingsEngine.computePinLockoutCooldownMs(free + 20))

        var state = AppSettingsEngine.PinLockoutState()
        val t0 = 1_000_000L
        repeat(free - 1) {
            state = AppSettingsEngine.recordPinFailure(state, t0)
            assertEquals(0L, AppSettingsEngine.getPinLockoutRemainingMs(state, t0))
        }
        state = AppSettingsEngine.recordPinFailure(state, t0)
        assertEquals(free, state.failedAttempts)
        assertEquals(30_000L, AppSettingsEngine.getPinLockoutRemainingMs(state, t0))
        assertEquals(15_000L, AppSettingsEngine.getPinLockoutRemainingMs(state, t0 + 15_000L))
        assertEquals(0L, AppSettingsEngine.getPinLockoutRemainingMs(state, t0 + 30_000L))

        assertEquals("1m 5s", AppSettingsEngine.formatLockoutRemaining(65_000L))
        assertEquals("2m", AppSettingsEngine.formatLockoutRemaining(120_000L))
        assertEquals("10s", AppSettingsEngine.formatLockoutRemaining(9_200L))

        val cleared = AppSettingsEngine.recordPinSuccess()
        assertEquals(0, cleared.failedAttempts)
        assertEquals(0L, cleared.lockoutUntilMs)
    }

    @Test
    fun observabilityScrubSecrets_redactsAllSupportedKeyAndBearerPatterns() {
        val cases = listOf(
            "Key sk-or-v1-abc1234567890xyz failed" to "[REDACTED]",
            "Key sk-or-abcdef123456 failed" to "[REDACTED]",
            "Key sk-proj1234567890abcdef1234 failed" to "[REDACTED]",
            "Key AIzaSyABCDEF12345678901234567890 failed" to "[REDACTED]",
            "Key nvapi-1234567890abcdef123456 failed" to "[REDACTED]",
            "Token ghp_1234567890abcdef123456 failed" to "[REDACTED]",
            "Token github_pat_1234567890abcdef_xyz failed" to "[REDACTED]",
            "Header Bearer mysecrettoken123456789" to "Bearer [REDACTED]"
        )
        for ((input, expectedToken) in cases) {
            val scrubbed = com.example.data.ObservabilityTracker.scrubSecrets(input)
            assertTrue("Expected $expectedToken in '$scrubbed'", scrubbed.contains(expectedToken))
            assertFalse("Secret leaked in '$scrubbed'", scrubbed.contains("1234567890"))
        }
    }
}
