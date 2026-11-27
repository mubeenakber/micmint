package com.example.security

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.MessageDigest
import java.security.SecureRandom

private val Context.securityDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "micmint_security_prefs"
)

enum class LockTimeoutOption(val seconds: Long, val label: String) {
    IMMEDIATE(0L, "Immediately"),
    ONE_MINUTE(60L, "After 1 min"),
    ON_LAUNCH(-1L, "App launch only");

    companion object {
        fun fromSeconds(seconds: Long): LockTimeoutOption =
            entries.firstOrNull { it.seconds == seconds } ?: IMMEDIATE
    }
}

data class AppSecurityConfig(
    val loaded: Boolean = false,
    val hasSeenOnboarding: Boolean = false,
    val hasPin: Boolean = false,
    val biometricEnabled: Boolean = false,
    val lockTimeoutSeconds: Long = LockTimeoutOption.IMMEDIATE.seconds
) {
    val isLockEnabled: Boolean
        get() = hasPin || biometricEnabled
}

object PinHasher {
    const val PIN_LENGTH = 4
    private const val ITERATIONS = 1000
    private val secureRandom = SecureRandom()

    fun isValidPinFormat(pin: String): Boolean =
        pin.length == PIN_LENGTH && pin.all { it.isDigit() }

    fun generateSalt(): String {
        val bytes = ByteArray(16)
        secureRandom.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun hashPin(pin: String, salt: String): String {
        var digestBytes = "$salt:$pin:micmint_v1".toByteArray(Charsets.UTF_8)
        val md = MessageDigest.getInstance("SHA-256")
        repeat(ITERATIONS) {
            md.reset()
            digestBytes = md.digest(digestBytes)
        }
        return digestBytes.joinToString("") { "%02x".format(it) }
    }

    fun verifyPin(pin: String, salt: String?, expectedHash: String?): Boolean {
        if (!isValidPinFormat(pin) || salt.isNullOrBlank() || expectedHash.isNullOrBlank()) {
            return false
        }
        val actual = hashPin(pin, salt).toByteArray(Charsets.UTF_8)
        val expected = expectedHash.toByteArray(Charsets.UTF_8)
        return MessageDigest.isEqual(actual, expected)
    }
}

object LockClockPolicy {
    fun shouldLockOnResume(
        isLockEnabled: Boolean,
        isCurrentlyLocked: Boolean,
        lockTimeoutSeconds: Long,
        backgroundedAtElapsedMillis: Long?,
        nowElapsedMillis: Long
    ): Boolean {
        if (!isLockEnabled) return false
        if (isCurrentlyLocked) return true
        if (backgroundedAtElapsedMillis == null) return false
        if (lockTimeoutSeconds < 0L) return false
        if (lockTimeoutSeconds == 0L) return true
        return (nowElapsedMillis - backgroundedAtElapsedMillis) >= lockTimeoutSeconds * 1000L
    }
}

class AppSecurityStore(private val context: Context) {

    private object Keys {
        val HAS_SEEN_ONBOARDING = booleanPreferencesKey("has_seen_onboarding")
        val PIN_HASH = stringPreferencesKey("app_pin_hash")
        val PIN_SALT = stringPreferencesKey("app_pin_salt")
        val BIOMETRIC_ENABLED = booleanPreferencesKey("biometric_lock_enabled")
        val LOCK_TIMEOUT_SECONDS = longPreferencesKey("lock_timeout_seconds")
    }

    val state: Flow<AppSecurityConfig> = context.securityDataStore.data.map { prefs ->
        val pinHash = prefs[Keys.PIN_HASH]
        val pinSalt = prefs[Keys.PIN_SALT]
        AppSecurityConfig(
            loaded = true,
            hasSeenOnboarding = prefs[Keys.HAS_SEEN_ONBOARDING] ?: false,
            hasPin = !pinHash.isNullOrBlank() && !pinSalt.isNullOrBlank(),
            biometricEnabled = prefs[Keys.BIOMETRIC_ENABLED] ?: false,
            lockTimeoutSeconds = prefs[Keys.LOCK_TIMEOUT_SECONDS] ?: LockTimeoutOption.IMMEDIATE.seconds
        )
    }

    suspend fun markOnboardingSeen() {
        context.securityDataStore.edit { prefs ->
            prefs[Keys.HAS_SEEN_ONBOARDING] = true
        }
    }

    suspend fun savePin(pin: String) {
        require(PinHasher.isValidPinFormat(pin)) { "PIN must be ${PinHasher.PIN_LENGTH} digits" }
        val salt = PinHasher.generateSalt()
        val hash = PinHasher.hashPin(pin, salt)
        context.securityDataStore.edit { prefs ->
            prefs[Keys.PIN_SALT] = salt
            prefs[Keys.PIN_HASH] = hash
        }
    }

    suspend fun verifyPin(pin: String): Boolean {
        val prefs = context.securityDataStore.data.first()
        return PinHasher.verifyPin(
            pin = pin,
            salt = prefs[Keys.PIN_SALT],
            expectedHash = prefs[Keys.PIN_HASH]
        )
    }

    suspend fun clearPin() {
        context.securityDataStore.edit { prefs ->
            prefs.remove(Keys.PIN_HASH)
            prefs.remove(Keys.PIN_SALT)
        }
    }

    suspend fun setBiometricEnabled(enabled: Boolean) {
        context.securityDataStore.edit { prefs ->
            prefs[Keys.BIOMETRIC_ENABLED] = enabled
        }
    }

    suspend fun setLockTimeoutSeconds(seconds: Long) {
        context.securityDataStore.edit { prefs ->
            prefs[Keys.LOCK_TIMEOUT_SECONDS] = seconds
        }
    }

    suspend fun disableAllLocks() {
        context.securityDataStore.edit { prefs ->
            prefs.remove(Keys.PIN_HASH)
            prefs.remove(Keys.PIN_SALT)
            prefs[Keys.BIOMETRIC_ENABLED] = false
        }
    }
}
