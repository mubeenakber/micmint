package com.example

import com.example.security.LockClockPolicy
import com.example.security.LockTimeoutOption
import com.example.security.PinHasher
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSecurityTest {

    @Test
    fun pinFormatValidationAcceptsFourDigitsOnly() {
        assertTrue(PinHasher.isValidPinFormat("1234"))
        assertTrue(PinHasher.isValidPinFormat("0000"))
        assertFalse(PinHasher.isValidPinFormat("123"))
        assertFalse(PinHasher.isValidPinFormat("12345"))
        assertFalse(PinHasher.isValidPinFormat("12a4"))
        assertFalse(PinHasher.isValidPinFormat(""))
    }

    @Test
    fun pinHashingUsesUniqueSaltAndVerifiesCorrectPinOnly() {
        val saltA = PinHasher.generateSalt()
        val saltB = PinHasher.generateSalt()
        assertNotEquals(saltA, saltB)

        val hashA = PinHasher.hashPin("4829", saltA)
        val hashB = PinHasher.hashPin("4829", saltB)
        assertNotEquals(hashA, hashB)
        assertNotEquals("4829", hashA)

        assertTrue(PinHasher.verifyPin("4829", saltA, hashA))
        assertFalse(PinHasher.verifyPin("4820", saltA, hashA))
        assertFalse(PinHasher.verifyPin("4829", saltB, hashA))
        assertFalse(PinHasher.verifyPin("4829", null, hashA))
    }

    @Test
    fun lockClockPolicyRespectsTimeoutModes() {
        // Immediate mode locks whenever app was backgrounded
        assertTrue(
            LockClockPolicy.shouldLockOnResume(
                isLockEnabled = true,
                isCurrentlyLocked = false,
                lockTimeoutSeconds = LockTimeoutOption.IMMEDIATE.seconds,
                backgroundedAtElapsedMillis = 10_000L,
                nowElapsedMillis = 10_005L
            )
        )

        // 1-minute mode stays unlocked before 60s, locks at >= 60s
        assertFalse(
            LockClockPolicy.shouldLockOnResume(
                isLockEnabled = true,
                isCurrentlyLocked = false,
                lockTimeoutSeconds = LockTimeoutOption.ONE_MINUTE.seconds,
                backgroundedAtElapsedMillis = 10_000L,
                nowElapsedMillis = 69_999L
            )
        )
        assertTrue(
            LockClockPolicy.shouldLockOnResume(
                isLockEnabled = true,
                isCurrentlyLocked = false,
                lockTimeoutSeconds = LockTimeoutOption.ONE_MINUTE.seconds,
                backgroundedAtElapsedMillis = 10_000L,
                nowElapsedMillis = 70_000L
            )
        )

        // App launch only mode never re-locks on resume
        assertFalse(
            LockClockPolicy.shouldLockOnResume(
                isLockEnabled = true,
                isCurrentlyLocked = false,
                lockTimeoutSeconds = LockTimeoutOption.ON_LAUNCH.seconds,
                backgroundedAtElapsedMillis = 10_000L,
                nowElapsedMillis = 999_999L
            )
        )

        // Disabled lock never locks
        assertFalse(
            LockClockPolicy.shouldLockOnResume(
                isLockEnabled = false,
                isCurrentlyLocked = true,
                lockTimeoutSeconds = LockTimeoutOption.IMMEDIATE.seconds,
                backgroundedAtElapsedMillis = 10_000L,
                nowElapsedMillis = 20_000L
            )
        )
    }
}
