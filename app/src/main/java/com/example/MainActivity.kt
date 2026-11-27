package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ai.MicMintAiService
import com.example.auth.signOutUser
import com.example.data.MicMintRepository
import com.example.firebase.configureAppCheck
import com.example.model.AppLanguage
import com.example.model.Expense
import com.example.model.NumberGrouping
import com.example.model.SupportedCurrency
import com.example.notifications.QuoteNotificationManager
import com.example.ui.DataState
import com.example.ui.MicMintViewModel
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.BankSmsParserSheet
import com.example.ui.screens.BudgetsScreen
import com.example.ui.screens.DailyQuoteDialog
import com.example.ui.screens.ExpenseEditBottomSheet
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.InsightsScreen
import com.example.ui.screens.ReceiptReconcileDialog
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SharedWalletsScreen
import com.example.ui.theme.MicMintTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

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

class MainActivity : ComponentActivity() {
    private val launchOpenQuote = mutableStateOf(false)
    private val launchSharedSms = mutableStateOf<String?>(null)
    private val showMicRationaleDialog = mutableStateOf(false)
    private val micPermissionError = mutableStateOf<String?>(null)
    private val showOpenSettingsDialog = mutableStateOf(false)
    private var pendingMicGrantedAction: (() -> Unit)? = null

    private val recordAudioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingMicGrantedAction
        pendingMicGrantedAction = null
        if (granted) {
            micPermissionError.value = null
            showOpenSettingsDialog.value = false
            action?.invoke()
        } else {
            val permanentlyDenied = !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)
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
        QuoteNotificationManager.ensureChannels(this)
        handleIncomingIntent(intent)

        setContent {
            MicMintTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    MicMintRoot(
                        openQuoteFlag = launchOpenQuote.value,
                        onQuoteHandled = { launchOpenQuote.value = false },
                        sharedSmsText = launchSharedSms.value,
                        onSharedSmsHandled = { launchSharedSms.value = null },
                        micPermissionError = micPermissionError.value,
                        onDismissMicPermissionError = { micPermissionError.value = null },
                        onRequestMicrophoneAndRun = { onGranted ->
                            ensureRecordAudioPermission(onGranted)
                        }
                    )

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
                                        recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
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

    override fun onResume() {
        super.onResume()
        if (hasRecordAudioPermission()) {
            micPermissionError.value = null
            showOpenSettingsDialog.value = false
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
        if (shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
            showMicRationaleDialog.value = true
        } else {
            recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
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

@Composable
private fun MicMintRoot(
    openQuoteFlag: Boolean,
    onQuoteHandled: () -> Unit,
    sharedSmsText: String?,
    onSharedSmsHandled: () -> Unit,
    micPermissionError: String?,
    onDismissMicPermissionError: () -> Unit,
    onRequestMicrophoneAndRun: (() -> Unit) -> Unit
) {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            AuthenticatedMicMintApp(
                currentUserId = user.uid,
                displayName = user.displayName ?: user.email?.substringBefore("@") ?: "MicMint User",
                email = user.email,
                openQuoteFlag = openQuoteFlag,
                onQuoteHandled = onQuoteHandled,
                sharedSmsText = sharedSmsText,
                onSharedSmsHandled = onSharedSmsHandled,
                micPermissionError = micPermissionError,
                onDismissMicPermissionError = onDismissMicPermissionError,
                onRequestMicrophoneAndRun = onRequestMicrophoneAndRun
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedMicMintApp(
    currentUserId: String,
    displayName: String,
    email: String?,
    openQuoteFlag: Boolean,
    onQuoteHandled: () -> Unit,
    sharedSmsText: String?,
    onSharedSmsHandled: () -> Unit,
    micPermissionError: String?,
    onDismissMicPermissionError: () -> Unit,
    onRequestMicrophoneAndRun: (() -> Unit) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: MicMintViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val repo = MicMintRepository(app)
                val ai = MicMintAiService()
                MicMintViewModel(
                    repository = repo,
                    aiService = ai,
                    currentUserId = currentUserId,
                    displayName = displayName,
                    email = email,
                    appContext = app
                )
            }
        }
    )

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
                        Text(
                            text = "MicMint",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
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
                                                onRequestMicrophoneAndRun { viewModel.startVoiceRecording() }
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
                                            currentUserId = currentUserId,
                                            onSelectWallet = { viewModel.selectSharedWallet(it) },
                                            onCreateWallet = { name, cur, budget ->
                                                viewModel.createSharedWallet(name, cur, budget)
                                            },
                                            onJoinWallet = { code -> viewModel.joinSharedWallet(code) },
                                            onLogSharedExpense = { w, m, amt, cat, split, note ->
                                                viewModel.logSharedExpense(w, m, amt, cat, split, note)
                                            },
                                            onToggleSettled = { wId, exp ->
                                                viewModel.toggleSharedSettled(wId, exp)
                                            },
                                            onDeleteSharedExpense = { wId, expId ->
                                                viewModel.deleteSharedExpense(wId, expId)
                                            }
                                        )
                                    }
                                    composable(MicMintRoute.SETTINGS.route) {
                                        SettingsScreen(
                                            ui = ui,
                                            onUpdateSettings = { cur, lang, grp, whisper, quoteNotif, budgetAlert ->
                                                viewModel.updateSettings(cur, lang, grp, whisper, quoteNotif, budgetAlert)
                                            },
                                            onDeleteMerchantRule = { viewModel.deleteMerchantRule(it) },
                                            onBuildCsvExport = { viewModel.buildCsvExport() },
                                            onBuildJsonExport = { viewModel.buildJsonExport() },
                                            onSendQuoteNotificationNow = {
                                                QuoteNotificationManager.showDailyQuoteNotification(context)
                                            },
                                            onSignOut = {
                                                signOutUser(credentialManager, scope)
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
