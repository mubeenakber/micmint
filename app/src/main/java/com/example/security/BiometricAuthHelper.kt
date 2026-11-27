package com.example.security

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

data class DeviceSecurityStatus(
    val biometricReady: Boolean,
    val biometricNoneEnrolled: Boolean,
    val deviceCredentialReady: Boolean
) {
    val canUsePhoneLock: Boolean
        get() = biometricReady || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && deviceCredentialReady)

    fun summaryLabel(): String = when {
        biometricReady -> "Fingerprint / Face Unlock ready on this phone"
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && deviceCredentialReady ->
            "Phone screen lock ready (enroll Fingerprint or Face in Phone Settings for faster unlock)"
        biometricNoneEnrolled ->
            "No Fingerprint or Face enrolled in Phone Settings yet"
        else ->
            "Biometric hardware unavailable on this device — use 4-digit App PIN"
    }
}

object BiometricAuthHelper {

    fun checkStatus(context: Context): DeviceSecurityStatus {
        val manager = BiometricManager.from(context)
        val bioResult = manager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK
        )
        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val deviceSecure = keyguard?.isDeviceSecure == true

        return DeviceSecurityStatus(
            biometricReady = bioResult == BiometricManager.BIOMETRIC_SUCCESS,
            biometricNoneEnrolled = bioResult == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED,
            deviceCredentialReady = deviceSecure
        )
    }

    fun openDeviceSecuritySettings(context: Context) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_BIOMETRIC_ENROLL).apply {
                putExtra(
                    Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED,
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.BIOMETRIC_WEAK
                )
            }
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }
        runCatching {
            context.startActivity(intent)
        }.onFailure {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
            }
        }
    }

    fun authenticate(
        activity: FragmentActivity,
        hasAppPinFallback: Boolean,
        title: String = "Unlock MicMint",
        subtitle: String = "Use Fingerprint, Face, or your phone lock",
        onSuccess: () -> Unit,
        onUseAppPin: () -> Unit = {},
        onCancelled: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val status = checkStatus(activity)
        val executor = ContextCompat.getMainExecutor(activity)

        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    when (errorCode) {
                        BiometricPrompt.ERROR_NEGATIVE_BUTTON -> {
                            if (hasAppPinFallback) onUseAppPin() else onCancelled()
                        }
                        BiometricPrompt.ERROR_USER_CANCELED,
                        BiometricPrompt.ERROR_CANCELED -> onCancelled()
                        else -> onError(errString.toString().ifBlank { "Biometric authentication failed." })
                    }
                }
            }
        )

        val builder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setConfirmationRequired(false)

        val configured = when {
            hasAppPinFallback && status.biometricReady -> {
                builder.setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.BIOMETRIC_WEAK
                )
                builder.setNegativeButtonText("Use App PIN")
                true
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                (status.biometricReady || status.deviceCredentialReady) -> {
                builder.setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
                true
            }
            status.biometricReady -> {
                builder.setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.BIOMETRIC_WEAK
                )
                builder.setNegativeButtonText(if (hasAppPinFallback) "Use App PIN" else "Cancel")
                true
            }
            else -> false
        }

        if (!configured) {
            onError("Set up Fingerprint, Face Unlock, or a screen lock in Phone Settings, or use an App PIN.")
            return
        }

        runCatching {
            prompt.authenticate(builder.build())
        }.onFailure { err ->
            onError(err.localizedMessage ?: "Unable to open biometric prompt.")
        }
    }
}
