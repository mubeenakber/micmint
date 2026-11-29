package com.example

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.speech.RecognizerIntent
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ai.MicMintAiService
import com.example.audio.SpeechRecognizerCallbacks
import com.example.audio.SpeechRecognizerController
import com.example.data.MicMintRepository
import com.example.firebase.configureAppCheck
import com.example.model.AppLanguage
import com.example.model.Expense
import com.example.model.NumberGrouping
import com.example.model.SupportedCurrency
import com.example.notifications.QuoteNotificationManager
import com.example.security.AppSecurityConfig
import com.example.security.AppSecurityStore
import com.example.security.BiometricAuthHelper
import com.example.security.DeviceSecurityStatus
import com.example.security.LockClockPolicy
import com.example.security.LockTimeoutOption
import com.example.ui.DataState
import com.example.ui.MicMintViewModel
import com.example.ui.screens.AppLockScreen
import com.example.ui.screens.BankSmsParserSheet
import com.example.ui.screens.BudgetsScreen
import com.example.ui.screens.DailyQuoteDialog
import com.example.ui.screens.ExpenseEditBottomSheet
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.InsightsScreen
import com.example.ui.screens.OnboardingGuideScreen
import com.example.ui.screens.PinDialogMode
import com.example.ui.screens.PinSetupDialog
import com.example.ui.screens.ReceiptReconcileDialog
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SharedWalletsScreen
import com.example.ui.theme.EmeraldDeep
import com.example.ui.theme.MicMintTheme
import com.example.ui.theme.MintBright
import com.example.ui.theme.OutfitFontFamily
import kotlinx.coroutines.launch

private enum class MicMintRoute(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("home", R.string.nav_home, Icons.Filled.Home, Icons.Outlined.Home),
    BUDGETS("budgets", R.string.nav_budgets, Icons.Filled.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet),
    INSIGHTS("insights", R.string.nav_insights, Icons.Filled.Insights, Icons.Outlined.Insights),
    SHARED("shared", R.string.nav_shared, Icons.Filled.Groups, Icons.Outlined.Groups),
    SETTINGS("settings", R.string.nav_settings, Icons.Filled.Settings, Icons.Outlined.Settings)
}

class MainActivity : FragmentActivity() {
    private lateinit var securityStore: AppSecurityStore
    private lateinit var speechRecognizerController: SpeechRecognizerController
    private val launchOpenQuote = mutableStateOf(false)
    private val launchSharedSms = mutableStateOf<String?>(null)
    private val showMicRationaleDialog = mutableStateOf(false)
    private val micPermissionError = mutableStateOf<String?>(null)
    private val showOpenSettingsDialog = mutableStateOf(false)
    private val isSessionUnlocked = mutableStateOf(false)
    private val deviceSecurityStatus = mutableStateOf(
        DeviceSecurityStatus(
            biometricReady = false,
            biometricNoneEnrolled = false,
            deviceCredentialReady = false
        )
    )
    private var latestSecurityConfig = AppSecurityConfig()
    private var lastBackgroundedElapsedMillis: Long? = null
    private var pendingMicGrantedAction: (() -> Unit)? = null
    private var activeVoiceCancelCallback: (() -> Unit)? = null
    private var pendingSystemSpeechResult: ((String) -> Unit)? = null
    private var pendingSystemSpeechError: ((String) -> Unit)? = null

    private val systemSpeechPromptLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val onSuccess = pendingSystemSpeechResult
        val onError = pendingSystemSpeechError
        pendingSystemSpeechResult = null
        pendingSystemSpeechError = null
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val transcript = matches?.firstOrNull()?.trim().orEmpty()
            if (transcript.isNotEmpty()) {
                onSuccess?.invoke(transcript)
            } else {
                onError?.invoke("No speech detected. Tap the mic and speak clearly.")
            }
        }
    }

    private val recordAudioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingMicGrantedAction
        pendingMicGrantedAction = null
        if (granted && hasRecordAudioPermission()) {
            micPermissionError.value = null
            showOpenSettingsDialog.value = false
            action?.invoke()
        } else {
            val permanentlyDenied = !ActivityCompat.shouldShowRequestPermissionRationale(
                this,
                Manifest.permission.RECORD_AUDIO
            )
            if (permanentlyDenied) {
                showOpenSettingsDialog.value = true
            }
            micPermissionError.value =
                "Microphone permission is required for voice logging. Whisper Mode text logging is always available."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before UI or Firebase operations
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        securityStore = AppSecurityStore(applicationContext)
        speechRecognizerController = SpeechRecognizerController(this)
        lifecycle.addObserver(speechRecognizerController)
        deviceSecurityStatus.value = BiometricAuthHelper.checkStatus(this)
        QuoteNotificationManager.ensureChannels(this)
        handleIncomingIntent(intent)

        setContent {
            val securityConfig by securityStore.state.collectAsStateWithLifecycle(
                initialValue = AppSecurityConfig()
            )
            var showGuideOverlay by remember { mutableStateOf(false) }
            var openSettingsTabRequest by remember { mutableStateOf(false) }
            var pinDialogMode by remember { mutableStateOf<PinDialogMode?>(null) }
            var biometricError by remember { mutableStateOf<String?>(null) }
            var showNoBiometricSetupDialog by remember { mutableStateOf(false) }

            LaunchedEffect(securityConfig) {
                latestSecurityConfig = securityConfig
            }

            MicMintTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    when {
                        !securityConfig.loaded -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(EmeraldDeep),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = MintBright)
                            }
                        }
                        securityConfig.isLockEnabled && !isSessionUnlocked.value -> {
                            AppLockScreen(
                                hasPin = securityConfig.hasPin,
                                biometricEnabled = securityConfig.biometricEnabled,
                                onVerifyPin = { pin -> securityStore.verifyPin(pin) },
                                onTriggerBiometric = {
                                    biometricError = null
                                    BiometricAuthHelper.authenticate(
                                        activity = this@MainActivity,
                                        hasAppPinFallback = securityConfig.hasPin,
                                        onSuccess = {
                                            biometricError = null
                                            isSessionUnlocked.value = true
                                        },
                                        onUseAppPin = {
                                            biometricError = null
                                        },
                                        onCancelled = { },
                                        onError = { msg -> biometricError = msg }
                                    )
                                },
                                biometricError = biometricError,
                                onUnlockSuccess = {
                                    biometricError = null
                                    isSessionUnlocked.value = true
                                }
                            )
                        }
                        !securityConfig.hasSeenOnboarding || showGuideOverlay -> {
                            OnboardingGuideScreen(
                                isReplay = securityConfig.hasSeenOnboarding && showGuideOverlay,
                                onFinish = {
                                    showGuideOverlay = false
                                    if (!securityConfig.hasSeenOnboarding) {
                                        lifecycleScope.launch { securityStore.markOnboardingSeen() }
                                    }
                                },
                                onSetupSecurity = {
                                    showGuideOverlay = false
                                    openSettingsTabRequest = true
                                    if (!securityConfig.hasSeenOnboarding) {
                                        lifecycleScope.launch { securityStore.markOnboardingSeen() }
                                    }
                                }
                            )
                        }
                        else -> {
                            MicMintApp(
                                openQuoteFlag = launchOpenQuote.value,
                                onQuoteHandled = { launchOpenQuote.value = false },
                                sharedSmsText = launchSharedSms.value,
                                onSharedSmsHandled = { launchSharedSms.value = null },
                                openSettingsTabRequest = openSettingsTabRequest,
                                onOpenSettingsTabHandled = { openSettingsTabRequest = false },
                                micPermissionError = micPermissionError.value,
                                onDismissMicPermissionError = { micPermissionError.value = null },
                                onRequestMicrophoneAndRun = { onGranted ->
                                    ensureRecordAudioPermission(onGranted)
                                },
                                speechRecognizerController = speechRecognizerController,
                                onRegisterVoiceCancel = { cancelFn ->
                                    activeVoiceCancelCallback = cancelFn
                                },
                                securityConfig = securityConfig,
                                deviceSecurityStatus = deviceSecurityStatus.value,
                                onRequestCreatePin = { pinDialogMode = PinDialogMode.CREATE },
                                onRequestChangePin = { pinDialogMode = PinDialogMode.CHANGE },
                                onRequestRemovePin = { pinDialogMode = PinDialogMode.VERIFY_REMOVE },
                                onToggleBiometric = { enable ->
                                    val status = BiometricAuthHelper.checkStatus(this@MainActivity)
                                    deviceSecurityStatus.value = status
                                    if (enable) {
                                        if (!status.canUsePhoneLock) {
                                            showNoBiometricSetupDialog = true
                                        } else {
                                            BiometricAuthHelper.authenticate(
                                                activity = this@MainActivity,
                                                hasAppPinFallback = false,
                                                title = "Enable Fingerprint / Face Lock",
                                                subtitle = "Verify your identity to protect MicMint",
                                                onSuccess = {
                                                    lifecycleScope.launch {
                                                        securityStore.setBiometricEnabled(true)
                                                        isSessionUnlocked.value = true
                                                    }
                                                },
                                                onError = {
                                                    if (!status.biometricReady) {
                                                        showNoBiometricSetupDialog = true
                                                    }
                                                }
                                            )
                                        }
                                    } else {
                                        if (status.canUsePhoneLock) {
                                            BiometricAuthHelper.authenticate(
                                                activity = this@MainActivity,
                                                hasAppPinFallback = securityConfig.hasPin,
                                                title = "Disable Fingerprint / Face Lock",
                                                subtitle = "Confirm your identity to turn off biometric lock",
                                                onSuccess = {
                                                    lifecycleScope.launch {
                                                        securityStore.setBiometricEnabled(false)
                                                    }
                                                },
                                                onUseAppPin = {
                                                    lifecycleScope.launch {
                                                        securityStore.setBiometricEnabled(false)
                                                    }
                                                }
                                            )
                                        } else {
                                            lifecycleScope.launch {
                                                securityStore.setBiometricEnabled(false)
                                            }
                                        }
                                    }
                                },
                                onOpenPhoneSecurity = {
                                    BiometricAuthHelper.openDeviceSecuritySettings(this@MainActivity)
                                },
                                onSelectLockTimeout = { option ->
                                    lifecycleScope.launch {
                                        securityStore.setLockTimeoutSeconds(option.seconds)
                                    }
                                },
                                onLockNow = {
                                    biometricError = null
                                    isSessionUnlocked.value = false
                                },
                                onOpenAppGuide = {
                                    showGuideOverlay = true
                                }
                            )
                        }
                    }

                    pinDialogMode?.let { mode ->
                        PinSetupDialog(
                            mode = mode,
                            onVerifyCurrentPin = { pin -> securityStore.verifyPin(pin) },
                            onSaveNewPin = { newPin ->
                                securityStore.savePin(newPin)
                                isSessionUnlocked.value = true
                            },
                            onRemovePin = {
                                securityStore.clearPin()
                            },
                            onDismiss = { pinDialogMode = null }
                        )
                    }

                    if (showNoBiometricSetupDialog) {
                        AlertDialog(
                            onDismissRequest = { showNoBiometricSetupDialog = false },
                            title = { Text("Phone Biometric Lock Not Enrolled") },
                            text = {
                                Text(
                                    "Your phone doesn't have Fingerprint, Face Unlock, or a screen lock set up yet. You can enroll it in Phone Settings or create a 4-digit App PIN right here."
                                )
                            },
                            confirmButton = {
                                Button(
                                    onClick = {
                                        showNoBiometricSetupDialog = false
                                        BiometricAuthHelper.openDeviceSecuritySettings(this@MainActivity)
                                    }
                                ) {
                                    Text("Phone Settings")
                                }
                            },
                            dismissButton = {
                                TextButton(
                                    onClick = {
                                        showNoBiometricSetupDialog = false
                                        pinDialogMode = PinDialogMode.CREATE
                                    }
                                ) {
                                    Text("Set App PIN")
                                }
                            }
                        )
                    }

                    if (showMicRationaleDialog.value) {
                        AlertDialog(
                            onDismissRequest = {
                                showMicRationaleDialog.value = false
                                pendingMicGrantedAction = null
                            },
                            title = { Text("Microphone Access for Voice Logging") },
                            text = {
                                Text(
                                    "MicMint uses your microphone only while recording an expense note so Firebase AI can transcribe and log it in seconds."
                                )
                            },
                            confirmButton = {
                                Button(
                                    onClick = {
                                        showMicRationaleDialog.value = false
                                        launchRecordAudioPermissionRequest()
                                    }
                                ) {
                                    Text("Allow Microphone")
                                }
                            },
                            dismissButton = {
                                TextButton(
                                    onClick = {
                                        showMicRationaleDialog.value = false
                                        pendingMicGrantedAction = null
                                        micPermissionError.value =
                                            "Microphone permission declined. Use Whisper Mode text input anytime."
                                    }
                                ) {
                                    Text("Not Now")
                                }
                            }
                        )
                    }

                    if (showOpenSettingsDialog.value) {
                        AlertDialog(
                            onDismissRequest = { showOpenSettingsDialog.value = false },
                            title = { Text("Enable Microphone in Settings") },
                            text = {
                                Text(
                                    "Microphone access was disabled. Enable Microphone permission in App Settings to record voice expense notes."
                                )
                            },
                            confirmButton = {
                                Button(
                                    onClick = {
                                        showOpenSettingsDialog.value = false
                                        val settingsIntent = Intent(
                                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                            Uri.fromParts("package", packageName, null)
                                        )
                                        startActivity(settingsIntent)
                                    }
                                ) {
                                    Text("Open Settings")
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { showOpenSettingsDialog.value = false }) {
                                    Text("Cancel")
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val bgAt = lastBackgroundedElapsedMillis
        lastBackgroundedElapsedMillis = null
        if (LockClockPolicy.shouldLockOnResume(
                isLockEnabled = latestSecurityConfig.isLockEnabled,
                isCurrentlyLocked = !isSessionUnlocked.value,
                lockTimeoutSeconds = latestSecurityConfig.lockTimeoutSeconds,
                backgroundedAtElapsedMillis = bgAt,
                nowElapsedMillis = SystemClock.elapsedRealtime()
            )
        ) {
            isSessionUnlocked.value = false
        }
    }

    override fun onResume() {
        super.onResume()
        deviceSecurityStatus.value = BiometricAuthHelper.checkStatus(this)
        if (hasRecordAudioPermission()) {
            micPermissionError.value = null
            showOpenSettingsDialog.value = false
        }
    }

    override fun onStop() {
        super.onStop()
        activeVoiceCancelCallback?.invoke()
        if (::speechRecognizerController.isInitialized) {
            speechRecognizerController.cancel()
        }
        if (!isChangingConfigurations) {
            lastBackgroundedElapsedMillis = SystemClock.elapsedRealtime()
            if (latestSecurityConfig.isLockEnabled &&
                latestSecurityConfig.lockTimeoutSeconds == LockTimeoutOption.IMMEDIATE.seconds
            ) {
                isSessionUnlocked.value = false
            }
        }
    }

    override fun onDestroy() {
        activeVoiceCancelCallback = null
        pendingMicGrantedAction = null
        pendingSystemSpeechResult = null
        pendingSystemSpeechError = null
        if (::speechRecognizerController.isInitialized) {
            lifecycle.removeObserver(speechRecognizerController)
            speechRecognizerController.destroy()
        }
        super.onDestroy()
    }

    fun startDeviceDefaultSpeech(
        language: AppLanguage,
        viewModel: MicMintViewModel,
        preferSystemPrompt: Boolean = false
    ) {
        ensureRecordAudioPermission {
            if (!speechRecognizerController.hasAudioPermission()) return@ensureRecordAudioPermission

            val callbacks = object : SpeechRecognizerCallbacks {
                override fun onReady() = Unit
                override fun onAmplitude(normalizedAmplitude: Float) {
                    viewModel.onExternalSpeechAmplitude(normalizedAmplitude)
                }
                override fun onPartialTranscript(partialText: String) = Unit
                override fun onFinalTranscript(transcript: String) {
                    viewModel.onExternalSpeechResult(transcript)
                }
                override fun onError(message: String) {
                    viewModel.onExternalSpeechError(message)
                }
            }

            if (preferSystemPrompt) {
                val launchedPrompt = launchSystemSpeechPrompt(
                    language = language,
                    onTranscript = { text -> viewModel.onExternalSpeechResult(text) },
                    onError = { msg -> viewModel.onExternalSpeechError(msg) }
                )
                if (launchedPrompt) return@ensureRecordAudioPermission
            }

            if (speechRecognizerController.isAvailable()) {
                viewModel.startDeviceSpeechRecording(
                    onStartExternalSpeech = { lang ->
                        speechRecognizerController.startListening(
                            language = lang,
                            callbacks = callbacks
                        )
                        true
                    },
                    onStopExternalSpeech = {
                        speechRecognizerController.stopListening()
                    },
                    onCancelExternalSpeech = {
                        speechRecognizerController.cancel()
                    }
                )
            } else {
                val launched = launchSystemSpeechPrompt(
                    language = language,
                    onTranscript = { text -> viewModel.onExternalSpeechResult(text) },
                    onError = { msg -> viewModel.onExternalSpeechError(msg) }
                )
                if (!launched) {
                    viewModel.onExternalSpeechError(
                        "Device speech recognition is not installed on this phone. Use Whisper text below."
                    )
                }
            }
        }
    }

    fun launchSystemSpeechPrompt(
        language: AppLanguage,
        onTranscript: (String) -> Unit,
        onError: (String) -> Unit
    ): Boolean {
        if (!hasRecordAudioPermission()) return false
        val speechIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.speechLocale)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language.speechLocale)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak expense (e.g. Chai 150)")
        }
        if (speechIntent.resolveActivity(packageManager) == null) {
            return false
        }
        pendingSystemSpeechResult = onTranscript
        pendingSystemSpeechError = onError
        return runCatching {
            systemSpeechPromptLauncher.launch(speechIntent)
            true
        }.getOrElse {
            pendingSystemSpeechResult = null
            pendingSystemSpeechError = null
            false
        }
    }

    fun hasRecordAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

    fun ensureRecordAudioPermission(onGranted: () -> Unit) {
        if (hasRecordAudioPermission()) {
            micPermissionError.value = null
            onGranted()
            return
        }
        pendingMicGrantedAction = onGranted
        if (ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.RECORD_AUDIO)) {
            showMicRationaleDialog.value = true
        } else {
            launchRecordAudioPermissionRequest()
        }
    }

    private fun launchRecordAudioPermissionRequest() {
        runCatching {
            recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }.onFailure {
            pendingMicGrantedAction = null
            micPermissionError.value =
                "Could not open microphone permission prompt. Enable Microphone permission in App Settings."
            showOpenSettingsDialog.value = true
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra("open_quote", false) ||
            (intent.action == Intent.ACTION_VIEW && intent.data?.host == "quote")
        ) {
            launchOpenQuote.value = true
        }
        if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val shared = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (!shared.isNullOrBlank()) {
                launchSharedSms.value = shared
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MicMintApp(
    openQuoteFlag: Boolean,
    onQuoteHandled: () -> Unit,
    sharedSmsText: String?,
    onSharedSmsHandled: () -> Unit,
    openSettingsTabRequest: Boolean,
    onOpenSettingsTabHandled: () -> Unit,
    micPermissionError: String?,
    onDismissMicPermissionError: () -> Unit,
    onRequestMicrophoneAndRun: (() -> Unit) -> Unit,
    speechRecognizerController: SpeechRecognizerController,
    onRegisterVoiceCancel: ((() -> Unit)?) -> Unit,
    securityConfig: AppSecurityConfig,
    deviceSecurityStatus: DeviceSecurityStatus,
    onRequestCreatePin: () -> Unit,
    onRequestChangePin: () -> Unit,
    onRequestRemovePin: () -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onOpenPhoneSecurity: () -> Unit,
    onSelectLockTimeout: (LockTimeoutOption) -> Unit,
    onLockNow: () -> Unit,
    onOpenAppGuide: () -> Unit
) {
    val context = LocalContext.current

    val viewModel: MicMintViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val repo = MicMintRepository(app)
                val ai = MicMintAiService()
                MicMintViewModel(
                    repository = repo,
                    aiService = ai,
                    appContext = app
                )
            }
        }
    )

    DisposableEffect(viewModel) {
        onRegisterVoiceCancel { viewModel.cancelVoiceRecording() }
        onDispose {
            onRegisterVoiceCancel(null)
            viewModel.cancelVoiceRecording()
        }
    }

    val dashboardState by viewModel.dashboardState.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val isBackgroundVoiceParsing by viewModel.isBackgroundVoiceParsing.collectAsStateWithLifecycle()
    val voiceState by viewModel.voiceState.collectAsStateWithLifecycle()
    val prefilledTranscript by viewModel.prefilledTranscript.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val visualReceipt by viewModel.visualReceipt.collectAsStateWithLifecycle()
    val aiInsightState by viewModel.aiInsightState.collectAsStateWithLifecycle()
    val reconcileCandidate by viewModel.receiptReconcileCandidate.collectAsStateWithLifecycle()
    val showQuoteModal by viewModel.showQuoteModal.collectAsStateWithLifecycle()
    val pendingSharedSms by viewModel.pendingSharedSmsText.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: MicMintRoute.HOME.route

    var editingExpense by remember { mutableStateOf<Expense?>(null) }
    var showSmsSheet by remember { mutableStateOf(false) }

    LaunchedEffect(openQuoteFlag) {
        if (openQuoteFlag) {
            viewModel.openQuoteModal()
            onQuoteHandled()
        }
    }

    LaunchedEffect(openSettingsTabRequest) {
        if (openSettingsTabRequest) {
            navController.navigate(MicMintRoute.SETTINGS.route) {
                popUpTo(MicMintRoute.HOME.route) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
            onOpenSettingsTabHandled()
        }
    }

    LaunchedEffect(sharedSmsText) {
        if (!sharedSmsText.isNullOrBlank()) {
            viewModel.setPendingSharedSms(sharedSmsText)
            showSmsSheet = true
            onSharedSmsHandled()
        }
    }

    LaunchedEffect(statusMessage) {
        statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 680.dp

        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(28.dp),
                            border = BorderStroke(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                            ),
                            modifier = Modifier.testTag("top_bar_logo")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(start = 5.dp, end = 14.dp, top = 4.dp, bottom = 4.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(
                                        width = 1.5.dp,
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                    ),
                                    shadowElevation = 2.dp,
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Image(
                                        painter = painterResource(id = R.drawable.img_topbar_logo),
                                        contentDescription = stringResource(R.string.app_name),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .scale(1.18f)
                                            .clip(CircleShape)
                                    )
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                                    Text(
                                        text = buildAnnotatedString {
                                            withStyle(
                                                SpanStyle(
                                                    color = MaterialTheme.colorScheme.onBackground,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            ) {
                                                append("Mic")
                                            }
                                            withStyle(
                                                SpanStyle(
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            ) {
                                                append("Mint")
                                            }
                                        },
                                        fontFamily = OutfitFontFamily,
                                        fontSize = 19.sp,
                                        lineHeight = 20.sp,
                                        letterSpacing = (-0.3).sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "VOICE EXPENSE LEDGER",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 9.sp,
                                            lineHeight = 11.sp,
                                            letterSpacing = 0.9.sp,
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar {
                        MicMintRoute.entries.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(dest.route) {
                                        popUpTo(MicMintRoute.HOME.route) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag("nav_${dest.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail {
                        MicMintRoute.entries.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(dest.route) {
                                        popUpTo(MicMintRoute.HOME.route) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag("rail_${dest.route}")
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Box(modifier = Modifier.widthIn(max = 680.dp).fillMaxSize()) {
                        when (val state = dashboardState) {
                            is DataState.Loading -> {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator()
                                }
                            }
                            is DataState.Error -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = state.message,
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodyLarge
                                    )
                                }
                            }
                            is DataState.Success -> {
                                val ui = state.data
                                NavHost(
                                    navController = navController,
                                    startDestination = MicMintRoute.HOME.route
                                ) {
                                    composable(MicMintRoute.HOME.route) {
                                        HomeScreen(
                                            ui = ui,
                                            isBusy = isBusy,
                                            isBackgroundVoiceParsing = isBackgroundVoiceParsing,
                                            voiceState = voiceState,
                                            prefilledTranscript = prefilledTranscript,
                                            micPermissionError = micPermissionError,
                                            visualReceipt = visualReceipt,
                                            onConsumePrefilledTranscript = { viewModel.consumePrefilledTranscript() },
                                            onStartVoiceRecording = {
                                                val lang = AppLanguage.fromCode(ui.profile.language)
                                                (context as? MainActivity)?.startDeviceDefaultSpeech(
                                                    language = lang,
                                                    viewModel = viewModel,
                                                    preferSystemPrompt = false
                                                )
                                            },
                                            onStartDeviceSpeech = {
                                                val lang = AppLanguage.fromCode(ui.profile.language)
                                                (context as? MainActivity)?.startDeviceDefaultSpeech(
                                                    language = lang,
                                                    viewModel = viewModel,
                                                    preferSystemPrompt = true
                                                )
                                            },
                                            onStopVoiceRecording = { viewModel.stopVoiceRecordingAndParse() },
                                            onCancelVoiceRecording = { viewModel.cancelVoiceRecording() },
                                            onDismissVoiceError = {
                                                onDismissMicPermissionError()
                                                viewModel.dismissVoiceError()
                                            },
                                            onSubmitCapture = { text, source ->
                                                viewModel.submitVoiceOrTextCapture(text, source)
                                            },
                                            onReceiptBitmap = { bmp ->
                                                viewModel.analyzeReceiptBitmap(bmp)
                                            },
                                            onOpenBankSms = { showSmsSheet = true },
                                            onOpenQuote = { viewModel.openQuoteModal() },
                                            onUndoVisualReceipt = { viewModel.undoLastVisualReceipt() },
                                            onDismissVisualReceipt = { viewModel.dismissVisualReceipt() },
                                            onEditExpense = { editingExpense = it },
                                            onToggleWhisperMode = { whisper ->
                                                viewModel.updateSettings(
                                                    currency = SupportedCurrency.fromCode(ui.profile.defaultCurrency),
                                                    language = AppLanguage.fromCode(ui.profile.language),
                                                    grouping = NumberGrouping.fromCode(ui.profile.numberGrouping),
                                                    whisperMode = whisper,
                                                    quoteNotifications = ui.profile.quoteNotificationsEnabled,
                                                    budgetAlerts = ui.profile.budgetAlertsEnabled
                                                )
                                            }
                                        )
                                    }
                                    composable(MicMintRoute.BUDGETS.route) {
                                        BudgetsScreen(
                                            ui = ui,
                                            onSaveBudget = { id, cat, amount, rollover ->
                                                viewModel.saveBudget(id, cat, amount, rollover)
                                            },
                                            onDeleteBudget = { id -> viewModel.deleteBudget(id) }
                                        )
                                    }
                                    composable(MicMintRoute.INSIGHTS.route) {
                                        InsightsScreen(
                                            ui = ui,
                                            aiInsightState = aiInsightState,
                                            onGenerateWeeklyInsight = { viewModel.generateWeeklyInsight() },
                                            onWeeklyReviewOpened = { viewModel.markWeeklyReviewOpened() }
                                        )
                                    }
                                    composable(MicMintRoute.SHARED.route) {
                                        SharedWalletsScreen(
                                            ui = ui,
                                            onSelectWallet = { viewModel.selectSharedWallet(it) },
                                            onCreateWallet = { name, cur, budget, members ->
                                                viewModel.createSharedWallet(name, cur, budget, members)
                                            },
                                            onLogSharedExpense = { w, paidBy, m, amt, cat, split, note ->
                                                viewModel.logSharedExpense(w, paidBy, m, amt, cat, split, note)
                                            },
                                            onToggleSettled = { exp ->
                                                viewModel.toggleSharedSettled(exp)
                                            },
                                            onDeleteSharedExpense = { expId ->
                                                viewModel.deleteSharedExpense(expId)
                                            }
                                        )
                                    }
                                    composable(MicMintRoute.SETTINGS.route) {
                                        SettingsScreen(
                                            ui = ui,
                                            securityConfig = securityConfig,
                                            deviceSecurityStatus = deviceSecurityStatus,
                                            onRequestCreatePin = onRequestCreatePin,
                                            onRequestChangePin = onRequestChangePin,
                                            onRequestRemovePin = onRequestRemovePin,
                                            onToggleBiometric = onToggleBiometric,
                                            onOpenPhoneSecurity = onOpenPhoneSecurity,
                                            onSelectLockTimeout = onSelectLockTimeout,
                                            onLockNow = onLockNow,
                                            onOpenAppGuide = onOpenAppGuide,
                                            onUpdateSettings = { cur, lang, grp, whisper, quoteNotif, budgetAlert ->
                                                viewModel.updateSettings(cur, lang, grp, whisper, quoteNotif, budgetAlert)
                                            },
                                            onDeleteMerchantRule = { viewModel.deleteMerchantRule(it) },
                                            onBuildCsvExport = { viewModel.buildCsvExport() },
                                            onBuildJsonExport = { viewModel.buildJsonExport() },
                                            onSendQuoteNotificationNow = {
                                                QuoteNotificationManager.showDailyQuoteNotification(context)
                                            }
                                        )
                                    }
                                }

                                if (showQuoteModal) {
                                    DailyQuoteDialog(
                                        quote = ui.dailyQuote,
                                        onDismiss = { viewModel.closeQuoteModal() },
                                        onTestNotification = {
                                            QuoteNotificationManager.showDailyQuoteNotification(context)
                                        }
                                    )
                                }

                                reconcileCandidate?.let { candidate ->
                                    ReceiptReconcileDialog(
                                        candidate = candidate,
                                        grouping = NumberGrouping.fromCode(ui.profile.numberGrouping),
                                        onAttachToExisting = { viewModel.confirmReceiptReconcile(true) },
                                        onCreateSeparate = { viewModel.confirmReceiptReconcile(false) },
                                        onDismiss = { viewModel.dismissReceiptReconcile() }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingExpense?.let { expense ->
        ExpenseEditBottomSheet(
            expense = expense,
            onDismiss = { editingExpense = null },
            onSave = { merchant, amount, currency, category, note, recurring, learn ->
                viewModel.saveExpenseEdit(expense, merchant, amount, currency, category, note, recurring, learn)
                editingExpense = null
            },
            onDelete = {
                viewModel.deleteExpense(expense.id)
                editingExpense = null
            }
        )
    }

    if (showSmsSheet) {
        BankSmsParserSheet(
            initialText = pendingSharedSms ?: "",
            onDismiss = {
                showSmsSheet = false
                viewModel.setPendingSharedSms(null)
            },
            onParseSms = { sms ->
                viewModel.parseAndSaveBankSms(sms)
                showSmsSheet = false
                viewModel.setPendingSharedSms(null)
            }
        )
    }
}
