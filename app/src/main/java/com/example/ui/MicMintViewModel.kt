package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.MicMintAiService
import com.example.audio.VoiceRecorderManager
import com.example.data.MicMintRepository
import com.example.model.AppLanguage
import com.example.model.BudgetStatus
import com.example.model.CategoryBudget
import com.example.model.DailyQuote
import com.example.model.Expense
import com.example.model.ExpenseSource
import com.example.model.GoalStep
import com.example.model.MerchantRule
import com.example.model.MilestoneBadge
import com.example.model.MoneyFormatter
import com.example.model.NumberGrouping
import com.example.model.ParsedExpenseDraft
import com.example.model.QuoteCatalog
import com.example.model.SharedExpense
import com.example.model.SharedWallet
import com.example.model.SupportedCurrency
import com.example.model.UserProfile
import com.example.notifications.QuoteNotificationManager
import com.example.parser.FastEntryPlan
import com.example.parser.FastEntryResolver
import com.example.parser.LocalLexiconParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private const val TAG = "MicMintViewModel"

sealed interface DataState<out T> {
    data object Loading : DataState<Nothing>
    data class Success<T>(val data: T) : DataState<T>
    data class Error(val message: String) : DataState<Nothing>
}

sealed interface AiInsightState {
    data object Idle : AiInsightState
    data object Loading : AiInsightState
    data class Success(val insight: String) : AiInsightState
    data class Error(val message: String) : AiInsightState
}

sealed interface VoiceCaptureState {
    data object Idle : VoiceCaptureState
    data class Recording(
        val elapsedSeconds: Int,
        val amplitudeHistory: List<Float>
    ) : VoiceCaptureState
    data object Processing : VoiceCaptureState
    data class Error(val message: String) : VoiceCaptureState
}

data class VisualReceiptFeedback(
    val savedExpenseIds: List<String>,
    val primaryExpense: Expense,
    val savedExpenses: List<Expense>,
    val count: Int,
    val categoryRemainingText: String?,
    val parsedByAi: Boolean,
    val transcript: String? = null
)

data class ReceiptReconcileCandidate(
    val draft: ParsedExpenseDraft,
    val matchingExpense: Expense?
)

data class MicMintDashboardUi(
    val profile: UserProfile = UserProfile(),
    val expenses: List<Expense> = emptyList(),
    val budgets: List<CategoryBudget> = emptyList(),
    val merchantRules: List<MerchantRule> = emptyList(),
    val sharedWallets: List<SharedWallet> = emptyList(),
    val selectedWalletId: String? = null,
    val sharedExpenses: List<SharedExpense> = emptyList(),
    val budgetStatuses: List<BudgetStatus> = emptyList(),
    val totalMonthBaseMinor: Long = 0L,
    val totalWeekBaseMinor: Long = 0L,
    val previousWeekBaseMinor: Long = 0L,
    val totalMonthlyBudgetBaseMinor: Long = 0L,
    val safeToSpendBaseMinor: Long = 0L,
    val categoryTotalsBaseMinor: List<Pair<String, Long>> = emptyList(),
    val needsReviewExpenses: List<Expense> = emptyList(),
    val recurringMerchants: Set<String> = emptySet(),
    val goalLadder: List<GoalStep> = emptyList(),
    val badges: List<MilestoneBadge> = emptyList(),
    val dailyQuote: DailyQuote = QuoteCatalog.quoteForToday(),
    val isOnline: Boolean = true,
    val errorMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class MicMintViewModel(
    private val repository: MicMintRepository,
    private val aiService: MicMintAiService,
    private val appContext: Context
) : ViewModel() {

    private val voiceRecorder = VoiceRecorderManager(appContext)
    private var recordingTickerJob: Job? = null
    private var audioStopJob: Job? = null
    private var externalSpeechTimeoutJob: Job? = null
    private var isStartingRecording: Boolean = false
    private var usingExternalSpeechRecognizer: Boolean = false
    private var externalSpeechAmplitude: Float = 0.08f
    private var externalSpeechStopHandler: (() -> Unit)? = null
    private var externalSpeechCancelHandler: (() -> Unit)? = null
    private var preferDeviceSpeechForSession: Boolean = true

    private val _selectedWalletId = MutableStateFlow<String?>(null)
    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _backgroundVoiceCount = MutableStateFlow(0)
    val isBackgroundVoiceParsing: StateFlow<Boolean> = _backgroundVoiceCount
        .map { it > 0 }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = false
        )

    private val _voiceState = MutableStateFlow<VoiceCaptureState>(VoiceCaptureState.Idle)
    val voiceState: StateFlow<VoiceCaptureState> = _voiceState.asStateFlow()

    private val _prefilledTranscript = MutableStateFlow<String?>(null)
    val prefilledTranscript: StateFlow<String?> = _prefilledTranscript.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _visualReceipt = MutableStateFlow<VisualReceiptFeedback?>(null)
    val visualReceipt: StateFlow<VisualReceiptFeedback?> = _visualReceipt.asStateFlow()

    private val _aiInsightState = MutableStateFlow<AiInsightState>(AiInsightState.Idle)
    val aiInsightState: StateFlow<AiInsightState> = _aiInsightState.asStateFlow()

    private val _receiptReconcileCandidate = MutableStateFlow<ReceiptReconcileCandidate?>(null)
    val receiptReconcileCandidate: StateFlow<ReceiptReconcileCandidate?> = _receiptReconcileCandidate.asStateFlow()

    private val _showQuoteModal = MutableStateFlow(false)
    val showQuoteModal: StateFlow<Boolean> = _showQuoteModal.asStateFlow()

    private val _pendingSharedSmsText = MutableStateFlow<String?>(null)
    val pendingSharedSmsText: StateFlow<String?> = _pendingSharedSmsText.asStateFlow()

    val isOnline: StateFlow<Boolean> = observeConnectivity(appContext)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = true
        )

    private val profileFlow = repository.observeUserProfile()
        .map<UserProfile?, DataState<UserProfile?>> { DataState.Success(it) }
        .catch { emit(DataState.Error(unwrapErrorMessage(it, "Failed to load profile"))) }

    private val expensesFlow = repository.observeExpenses()
        .map<List<Expense>, DataState<List<Expense>>> { DataState.Success(it) }
        .catch { emit(DataState.Error(unwrapErrorMessage(it, "Failed to load expenses"))) }

    private val budgetsFlow = repository.observeBudgets()
        .map<List<CategoryBudget>, DataState<List<CategoryBudget>>> { DataState.Success(it) }
        .catch { emit(DataState.Error(unwrapErrorMessage(it, "Failed to load budgets"))) }

    private val rulesFlow = repository.observeMerchantRules()
        .map<List<MerchantRule>, DataState<List<MerchantRule>>> { DataState.Success(it) }
        .catch { emit(DataState.Error(unwrapErrorMessage(it, "Failed to load merchant rules"))) }

    private val walletsFlow = repository.observeSharedWallets()
        .map<List<SharedWallet>, DataState<List<SharedWallet>>> { DataState.Success(it) }
        .catch { emit(DataState.Error(unwrapErrorMessage(it, "Failed to load shared ledgers"))) }

    private val sharedExpensesFlow = combine(_selectedWalletId, walletsFlow) { selectedId, walletsState ->
        val wallets = (walletsState as? DataState.Success)?.data.orEmpty()
        val effectiveId = selectedId?.takeIf { id -> wallets.any { it.id == id } } ?: wallets.firstOrNull()?.id
        effectiveId
    }.flatMapLatest { walletId ->
        if (walletId == null) {
            flowOf(DataState.Success(emptyList()))
        } else {
            repository.observeSharedExpenses(walletId)
                .map<List<SharedExpense>, DataState<List<SharedExpense>>> { DataState.Success(it) }
                .catch { emit(DataState.Error(unwrapErrorMessage(it, "Failed to load shared expenses"))) }
        }
    }

    val dashboardState: StateFlow<DataState<MicMintDashboardUi>> = combine(
        profileFlow,
        expensesFlow,
        budgetsFlow,
        rulesFlow,
        walletsFlow,
        sharedExpensesFlow,
        _selectedWalletId,
        isOnline
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val profState = values[0] as DataState<UserProfile?>
        @Suppress("UNCHECKED_CAST")
        val expState = values[1] as DataState<List<Expense>>
        @Suppress("UNCHECKED_CAST")
        val budState = values[2] as DataState<List<CategoryBudget>>
        @Suppress("UNCHECKED_CAST")
        val ruleState = values[3] as DataState<List<MerchantRule>>
        @Suppress("UNCHECKED_CAST")
        val walState = values[4] as DataState<List<SharedWallet>>
        @Suppress("UNCHECKED_CAST")
        val shExpState = values[5] as DataState<List<SharedExpense>>
        val selectedId = values[6] as String?
        val online = values[7] as Boolean

        val firstError = listOf(profState, expState, budState, ruleState, walState, shExpState)
            .filterIsInstance<DataState.Error>()
            .firstOrNull()

        if (firstError != null) {
            DataState.Error(firstError.message)
        } else if (profState is DataState.Loading || expState is DataState.Loading) {
            DataState.Loading
        } else {
            val profile = (profState as? DataState.Success)?.data ?: UserProfile()
            val expenses = (expState as? DataState.Success)?.data.orEmpty()
            val budgets = (budState as? DataState.Success)?.data.orEmpty()
            val rules = (ruleState as? DataState.Success)?.data.orEmpty()
            val wallets = (walState as? DataState.Success)?.data.orEmpty()
            val effectiveWalletId = selectedId?.takeIf { id -> wallets.any { it.id == id } } ?: wallets.firstOrNull()?.id
            val sharedExpenses = (shExpState as? DataState.Success)?.data.orEmpty()

            DataState.Success(
                buildDashboard(
                    profile = profile,
                    expenses = expenses,
                    budgets = budgets,
                    rules = rules,
                    wallets = wallets,
                    selectedWalletId = effectiveWalletId,
                    sharedExpenses = sharedExpenses,
                    isOnline = online
                )
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = DataState.Loading
    )

    init {
        viewModelScope.launch {
            repository.ensureUserProfile()
        }
    }

    fun selectSharedWallet(walletId: String) {
        _selectedWalletId.value = walletId
    }

    fun openQuoteModal() {
        _showQuoteModal.value = true
    }

    fun closeQuoteModal() {
        _showQuoteModal.value = false
    }

    fun setPendingSharedSms(text: String?) {
        _pendingSharedSmsText.value = text
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun dismissVisualReceipt() {
        _visualReceipt.value = null
    }

    fun dismissReceiptReconcile() {
        _receiptReconcileCandidate.value = null
    }

    fun consumePrefilledTranscript() {
        _prefilledTranscript.value = null
    }

    fun dismissVoiceError() {
        if (_voiceState.value is VoiceCaptureState.Error) {
            _voiceState.value = VoiceCaptureState.Idle
        }
    }

    fun startVoiceRecording(
        onStartExternalSpeech: ((AppLanguage) -> Boolean)? = null,
        onStopExternalSpeech: (() -> Unit)? = null,
        onCancelExternalSpeech: (() -> Unit)? = null
    ) {
        if (isStartingRecording ||
            _voiceState.value is VoiceCaptureState.Recording ||
            _voiceState.value is VoiceCaptureState.Processing
        ) {
            return
        }
        externalSpeechStopHandler = onStopExternalSpeech
        externalSpeechCancelHandler = onCancelExternalSpeech

        val ui = (dashboardState.value as? DataState.Success)?.data
        val language = AppLanguage.fromCode(ui?.profile?.language)

        if (onStartExternalSpeech != null && onStartExternalSpeech(language)) {
            beginExternalSpeechTicker()
        } else {
            _voiceState.value = VoiceCaptureState.Error(
                "Device speech recognition is not available on this phone. Use Whisper text below anytime."
            )
        }
    }

    fun startDeviceSpeechRecording(
        onStartExternalSpeech: (AppLanguage) -> Boolean,
        onStopExternalSpeech: () -> Unit,
        onCancelExternalSpeech: () -> Unit
    ) {
        if (isStartingRecording ||
            _voiceState.value is VoiceCaptureState.Recording ||
            _voiceState.value is VoiceCaptureState.Processing
        ) {
            return
        }
        externalSpeechStopHandler = onStopExternalSpeech
        externalSpeechCancelHandler = onCancelExternalSpeech

        val ui = (dashboardState.value as? DataState.Success)?.data
        val language = AppLanguage.fromCode(ui?.profile?.language)
        if (onStartExternalSpeech(language)) {
            preferDeviceSpeechForSession = true
            beginExternalSpeechTicker()
        } else {
            _voiceState.value = VoiceCaptureState.Error(
                "Device speech recognition is not available on this phone. Use Whisper text below anytime."
            )
        }
    }

    private suspend fun beginRecorderSession(
        language: AppLanguage,
        onStartExternalSpeech: ((AppLanguage) -> Boolean)?
    ) {
        val startRes = try {
            voiceRecorder.startRecording()
        } catch (t: Throwable) {
            Log.e(TAG, "Unexpected error starting voice recording", t)
            Result.failure(IllegalStateException(t.localizedMessage ?: "Could not start microphone recording.", t))
        }
        if (startRes.isFailure) {
            val err = startRes.exceptionOrNull()
            if (err !is SecurityException &&
                onStartExternalSpeech != null &&
                onStartExternalSpeech(language)
            ) {
                beginExternalSpeechTicker()
                return
            }
            _voiceState.value = VoiceCaptureState.Error(
                err?.message ?: "Could not start microphone recording."
            )
            return
        }

        usingExternalSpeechRecognizer = false
        val initialBars = List(24) { 0.1f }
        _voiceState.value = VoiceCaptureState.Recording(elapsedSeconds = 0, amplitudeHistory = initialBars)

        recordingTickerJob?.cancel()
        recordingTickerJob = viewModelScope.launch {
            val startMs = System.currentTimeMillis()
            while (isActive && voiceRecorder.isRecording) {
                delay(80L)
                val elapsedSec = ((System.currentTimeMillis() - startMs) / 1000L).toInt()
                val amp = voiceRecorder.readNormalizedAmplitude()
                val currentBars = (_voiceState.value as? VoiceCaptureState.Recording)?.amplitudeHistory ?: initialBars
                _voiceState.value = VoiceCaptureState.Recording(
                    elapsedSeconds = elapsedSec,
                    amplitudeHistory = (currentBars.drop(1) + amp)
                )
                if (elapsedSec >= 60) {
                    stopVoiceRecordingAndParse()
                    break
                }
            }
        }
    }

    private fun beginExternalSpeechTicker() {
        usingExternalSpeechRecognizer = true
        externalSpeechAmplitude = 0.1f
        val initialBars = List(24) { 0.1f }
        _voiceState.value = VoiceCaptureState.Recording(elapsedSeconds = 0, amplitudeHistory = initialBars)

        recordingTickerJob?.cancel()
        recordingTickerJob = viewModelScope.launch {
            val startMs = System.currentTimeMillis()
            while (isActive && usingExternalSpeechRecognizer) {
                delay(80L)
                val elapsedSec = ((System.currentTimeMillis() - startMs) / 1000L).toInt()
                val amp = externalSpeechAmplitude
                val currentBars = (_voiceState.value as? VoiceCaptureState.Recording)?.amplitudeHistory ?: initialBars
                _voiceState.value = VoiceCaptureState.Recording(
                    elapsedSeconds = elapsedSec,
                    amplitudeHistory = (currentBars.drop(1) + amp)
                )
                if (elapsedSec >= 60) {
                    stopVoiceRecordingAndParse()
                    break
                }
            }
        }
    }

    fun onExternalSpeechAmplitude(normalizedAmplitude: Float) {
        if (usingExternalSpeechRecognizer) {
            externalSpeechAmplitude = normalizedAmplitude.coerceIn(0.06f, 1f)
        }
    }

    fun onExternalSpeechResult(transcript: String) {
        recordingTickerJob?.cancel()
        recordingTickerJob = null
        externalSpeechTimeoutJob?.cancel()
        externalSpeechTimeoutJob = null
        usingExternalSpeechRecognizer = false
        val cleaned = transcript.trim()
        if (cleaned.isEmpty()) {
            _voiceState.value = VoiceCaptureState.Error(
                "No speech detected. Tap the mic and speak clearly."
            )
            return
        }
        _voiceState.value = VoiceCaptureState.Idle
        submitVoiceOrTextCapture(cleaned, ExpenseSource.VOICE, preferAi = true)
    }

    fun onExternalSpeechError(message: String) {
        recordingTickerJob?.cancel()
        recordingTickerJob = null
        externalSpeechTimeoutJob?.cancel()
        externalSpeechTimeoutJob = null
        usingExternalSpeechRecognizer = false
        _voiceState.value = VoiceCaptureState.Error(message)
    }

    fun cancelVoiceRecording() {
        recordingTickerJob?.cancel()
        recordingTickerJob = null
        externalSpeechTimeoutJob?.cancel()
        externalSpeechTimeoutJob = null
        if (usingExternalSpeechRecognizer) {
            usingExternalSpeechRecognizer = false
            externalSpeechCancelHandler?.invoke()
        }
        voiceRecorder.cancelRecording()
        if (_voiceState.value is VoiceCaptureState.Recording || _voiceState.value is VoiceCaptureState.Processing) {
            _voiceState.value = VoiceCaptureState.Idle
        }
    }

    fun stopVoiceRecordingAndParse() {
        if (_voiceState.value !is VoiceCaptureState.Recording) return
        recordingTickerJob?.cancel()
        recordingTickerJob = null

        if (usingExternalSpeechRecognizer) {
            _voiceState.value = VoiceCaptureState.Processing
            externalSpeechStopHandler?.invoke()
            externalSpeechTimeoutJob?.cancel()
            externalSpeechTimeoutJob = viewModelScope.launch {
                delay(5000L)
                if (_voiceState.value is VoiceCaptureState.Processing && usingExternalSpeechRecognizer) {
                    usingExternalSpeechRecognizer = false
                    externalSpeechCancelHandler?.invoke()
                    _voiceState.value = VoiceCaptureState.Error(
                        "Speech recognition timed out. Tap the mic and speak clearly."
                    )
                }
            }
            return
        }

        val ui = (dashboardState.value as? DataState.Success)?.data
        if (ui == null) {
            voiceRecorder.cancelRecording()
            _voiceState.value = VoiceCaptureState.Idle
            return
        }

        val baseCurrency = SupportedCurrency.fromCode(ui.profile.defaultCurrency)
        val language = AppLanguage.fromCode(ui.profile.language)

        // Immediately return the capture dock to Idle so the user never waits
        _voiceState.value = VoiceCaptureState.Idle
        _backgroundVoiceCount.value += 1

        val finalizeJob = viewModelScope.launch {
            val audioResult = withContext(Dispatchers.IO) {
                voiceRecorder.stopAndReadAudio()
            }
            val recorded = audioResult.getOrElse { err ->
                _backgroundVoiceCount.value = (_backgroundVoiceCount.value - 1).coerceAtLeast(0)
                _voiceState.value = VoiceCaptureState.Error(
                    err.message ?: "Failed to capture audio from microphone."
                )
                return@launch
            }

            if (!ui.isOnline) {
                _backgroundVoiceCount.value = (_backgroundVoiceCount.value - 1).coerceAtLeast(0)
                _voiceState.value = VoiceCaptureState.Error(
                    "You went offline. Type your note below to log with MicMint's offline lexicon."
                )
                return@launch
            }

            // Launch AI transcription/parsing independently from audio finalization
            viewModelScope.launch {
                try {
                    val aiResult = aiService.transcribeAndParseVoiceAudio(
                        audioBytes = recorded.bytes,
                        mimeType = recorded.mimeType,
                        defaultCurrency = baseCurrency,
                        language = language,
                        learnedRules = ui.merchantRules
                    )

                    aiResult.onSuccess { parsed ->
                        val transcript = parsed.transcript.trim()
                        val effectiveDrafts = if (parsed.drafts.isNotEmpty()) {
                            parsed.drafts
                        } else if (transcript.isNotEmpty()) {
                            LocalLexiconParser.parse(transcript, baseCurrency, ui.merchantRules)
                                .filter { it.amountMinor > 0L }
                        } else {
                            emptyList()
                        }
                        if (effectiveDrafts.isEmpty()) {
                            if (transcript.isNotEmpty()) {
                                _prefilledTranscript.value = transcript
                                _voiceState.value = VoiceCaptureState.Error(
                                    "Heard \"$transcript\" — no amount detected. Edit the note below and tap Send."
                                )
                            } else {
                                _voiceState.value = VoiceCaptureState.Error(
                                    "No speech detected in recording. Tap the mic and speak clearly."
                                )
                            }
                            return@onSuccess
                        }

                        val latestUi = (dashboardState.value as? DataState.Success)?.data ?: ui
                        saveDraftsToFirestore(
                            drafts = effectiveDrafts,
                            source = ExpenseSource.VOICE,
                            rawText = transcript.ifEmpty { "Voice note" },
                            ui = latestUi,
                            transcript = transcript.takeIf { it.isNotEmpty() }
                        )
                    }.onFailure { err ->
                        _voiceState.value = VoiceCaptureState.Error(
                            err.message ?: "Firebase AI failed to process voice note."
                        )
                    }
                } finally {
                    _backgroundVoiceCount.value = (_backgroundVoiceCount.value - 1).coerceAtLeast(0)
                }
            }
        }
        audioStopJob = finalizeJob
    }

    fun submitVoiceOrTextCapture(
        rawText: String,
        source: ExpenseSource,
        preferAi: Boolean = true
    ) {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return
        val ui = (dashboardState.value as? DataState.Success)?.data ?: return
        val baseCurrency = SupportedCurrency.fromCode(ui.profile.defaultCurrency)
        val language = AppLanguage.fromCode(ui.profile.language)

        when (
            val plan = FastEntryResolver.resolve(
                rawText = trimmed,
                defaultCurrency = baseCurrency,
                learnedRules = ui.merchantRules,
                isOnline = ui.isOnline,
                preferAi = preferAi
            )
        ) {
            is FastEntryPlan.InstantSave -> {
                viewModelScope.launch {
                    val savedExpenses = saveDraftsToFirestore(
                        drafts = plan.drafts,
                        source = source,
                        rawText = trimmed,
                        ui = ui,
                        transcript = if (source == ExpenseSource.VOICE) trimmed else null
                    )
                    if (plan.shouldRefineWithAi && savedExpenses.isNotEmpty()) {
                        launchBackgroundAiRefinement(
                            rawText = trimmed,
                            savedExpenses = savedExpenses,
                            baseCurrency = baseCurrency,
                            language = language,
                            learnedRules = ui.merchantRules
                        )
                    }
                }
            }
            is FastEntryPlan.RequiresAiFallback -> {
                if (!plan.canCallAi) {
                    if (source == ExpenseSource.VOICE) {
                        _prefilledTranscript.value = trimmed
                        _statusMessage.value = "Heard \"$trimmed\" — add an amount below and tap Send."
                    } else {
                        _statusMessage.value = "Couldn't detect an amount. Try e.g. 'Chai 150' or '2k grocery'."
                    }
                    return
                }
                viewModelScope.launch {
                    _isBusy.value = true
                    try {
                        val aiResult = aiService.parseExpensesWithAi(
                            rawText = trimmed,
                            defaultCurrency = baseCurrency,
                            language = language,
                            learnedRules = ui.merchantRules
                        )
                        val drafts = aiResult.getOrElse { err ->
                            Log.w(TAG, "AI fallback failed: ${err.message}")
                            emptyList()
                        }
                        if (drafts.isEmpty()) {
                            if (source == ExpenseSource.VOICE) {
                                _prefilledTranscript.value = trimmed
                                _statusMessage.value = "Heard \"$trimmed\" — add an amount below and tap Send."
                            } else {
                                _statusMessage.value = "Couldn't detect an amount. Try e.g. 'Chai 150' or '2k grocery'."
                            }
                            return@launch
                        }
                        saveDraftsToFirestore(
                            drafts = drafts,
                            source = source,
                            rawText = trimmed,
                            ui = ui,
                            transcript = if (source == ExpenseSource.VOICE) trimmed else null
                        )
                    } finally {
                        _isBusy.value = false
                    }
                }
            }
        }
    }

    private fun launchBackgroundAiRefinement(
        rawText: String,
        savedExpenses: List<Expense>,
        baseCurrency: SupportedCurrency,
        language: AppLanguage,
        learnedRules: List<MerchantRule>
    ) {
        viewModelScope.launch {
            val aiResult = aiService.parseExpensesWithAi(
                rawText = rawText,
                defaultCurrency = baseCurrency,
                language = language,
                learnedRules = learnedRules
            )
            val refined = aiResult.getOrNull().orEmpty().filter { it.amountMinor > 0L }
            if (refined.isEmpty()) return@launch

            val currentUi = (dashboardState.value as? DataState.Success)?.data
            val currentIds = currentUi?.expenses?.map { it.id }?.toSet()
            val savedIds = savedExpenses.map { it.id }

            if (refined.size == savedExpenses.size) {
                val updatedList = mutableListOf<Expense>()
                savedExpenses.zip(refined).forEach { (existing, draft) ->
                    if (currentIds != null && existing.id !in currentIds &&
                        _visualReceipt.value?.savedExpenseIds?.contains(existing.id) != true
                    ) {
                        return@forEach
                    }
                    val fx = SupportedCurrency.fxRate(draft.currency, baseCurrency)
                    val baseMinor = SupportedCurrency.convertMinor(draft.amountMinor, draft.currency, baseCurrency)
                    val res = repository.updateExpense(
                        expenseId = existing.id,
                        amountMinor = draft.amountMinor,
                        currency = draft.currency.code,
                        fxRateToBase = fx,
                        amountBaseMinor = baseMinor,
                        merchant = draft.merchant,
                        category = draft.category,
                        note = draft.note,
                        needsReview = draft.needsReview,
                        recurring = existing.recurring,
                        splitSummary = draft.splitSummary
                    )
                    if (res.isSuccess) {
                        updatedList.add(
                            existing.copy(
                                amountMinor = draft.amountMinor,
                                currency = draft.currency.code,
                                fxRateToBase = fx,
                                amountBaseMinor = baseMinor,
                                merchant = draft.merchant,
                                category = draft.category,
                                note = draft.note,
                                needsReview = draft.needsReview,
                                splitSummary = draft.splitSummary
                            )
                        )
                    }
                }

                val currentReceipt = _visualReceipt.value
                if (updatedList.size == savedExpenses.size && currentReceipt?.savedExpenseIds == savedIds) {
                    _visualReceipt.value = currentReceipt.copy(
                        primaryExpense = updatedList.first(),
                        savedExpenses = updatedList,
                        parsedByAi = true
                    )
                }
            } else {
                // LLM split the input into a different number of items; replace tentative entries safely
                val stillExists = currentIds == null || savedIds.all { it in currentIds }
                if (!stillExists) return@launch
                savedIds.forEach { repository.deleteExpense(it) }
                val latestUi = currentUi ?: return@launch
                val source = ExpenseSource.fromCode(savedExpenses.first().source)
                saveDraftsToFirestore(
                    drafts = refined,
                    source = source,
                    rawText = rawText,
                    ui = latestUi,
                    transcript = _visualReceipt.value?.takeIf { it.savedExpenseIds == savedIds }?.transcript
                )
            }
        }
    }

    fun analyzeReceiptBitmap(bitmap: Bitmap) {
        val ui = (dashboardState.value as? DataState.Success)?.data ?: return
        val baseCurrency = SupportedCurrency.fromCode(ui.profile.defaultCurrency)
        viewModelScope.launch {
            _isBusy.value = true
            try {
                if (!ui.isOnline) {
                    _statusMessage.value = "Receipt AI extraction needs internet. Log manually or wait until online."
                    return@launch
                }
                val scaled = scaleBitmap(bitmap, 1280)
                val result = aiService.parseReceiptImage(scaled, baseCurrency, ui.merchantRules)
                result.onSuccess { drafts ->
                    val draft = drafts.firstOrNull()
                    if (draft == null || draft.amountMinor <= 0L) {
                        _statusMessage.value = "No total found on receipt. Try a clearer photo."
                        return@onSuccess
                    }
                    // Check if a recent voice/text expense within 48h matches closely for reconciliation
                    val now = System.currentTimeMillis()
                    val candidate = ui.expenses.firstOrNull { exp ->
                        abs(now - exp.occurredAtMillis) <= 48 * 3600_000L &&
                            (abs(exp.amountMinor - draft.amountMinor) <= (draft.amountMinor * 0.15).toLong().coerceAtLeast(1000L) ||
                                exp.merchant.equals(draft.merchant, ignoreCase = true))
                    }
                    if (candidate != null) {
                        _receiptReconcileCandidate.value = ReceiptReconcileCandidate(draft, candidate)
                    } else {
                        saveDraftsToFirestore(listOf(draft), ExpenseSource.RECEIPT, "Receipt: ${draft.merchant}", ui)
                    }
                }.onFailure { err ->
                    _statusMessage.value = err.message ?: "Receipt extraction failed."
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun confirmReceiptReconcile(attachToExisting: Boolean) {
        val candidate = _receiptReconcileCandidate.value ?: return
        val ui = (dashboardState.value as? DataState.Success)?.data ?: return
        _receiptReconcileCandidate.value = null
        viewModelScope.launch {
            _isBusy.value = true
            try {
                if (attachToExisting && candidate.matchingExpense != null) {
                    val existing = candidate.matchingExpense
                    val baseCurrency = SupportedCurrency.fromCode(ui.profile.defaultCurrency)
                    val fx = SupportedCurrency.fxRate(candidate.draft.currency, baseCurrency)
                    val baseMinor = SupportedCurrency.convertMinor(candidate.draft.amountMinor, candidate.draft.currency, baseCurrency)
                    val res = repository.updateExpense(
                        expenseId = existing.id,
                        amountMinor = candidate.draft.amountMinor,
                        currency = candidate.draft.currency.code,
                        fxRateToBase = fx,
                        amountBaseMinor = baseMinor,
                        merchant = candidate.draft.merchant,
                        category = candidate.draft.category,
                        note = listOfNotNull(existing.note, "Receipt reconciled").joinToString(" • "),
                        needsReview = false,
                        recurring = existing.recurring,
                        splitSummary = existing.splitSummary
                    )
                    if (res.isSuccess) {
                        _statusMessage.value = "Reconciled receipt with ${existing.merchant}!"
                    } else {
                        _statusMessage.value = res.exceptionOrNull()?.message ?: "Reconcile failed"
                    }
                } else {
                    saveDraftsToFirestore(listOf(candidate.draft), ExpenseSource.RECEIPT, "Receipt: ${candidate.draft.merchant}", ui)
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun parseAndSaveBankSms(smsText: String) {
        val trimmed = smsText.trim()
        if (trimmed.isEmpty()) return
        val ui = (dashboardState.value as? DataState.Success)?.data ?: return
        val baseCurrency = SupportedCurrency.fromCode(ui.profile.defaultCurrency)

        viewModelScope.launch {
            _isBusy.value = true
            try {
                val local = LocalLexiconParser.parseBankSms(trimmed, baseCurrency, ui.merchantRules)
                val drafts = if (local != null) {
                    listOf(local)
                } else if (ui.isOnline) {
                    aiService.parseBankSmsWithAi(trimmed, baseCurrency, ui.merchantRules).getOrElse { emptyList() }
                } else {
                    emptyList()
                }
                if (drafts.isEmpty()) {
                    _statusMessage.value = "Could not detect transaction details in that message."
                } else {
                    saveDraftsToFirestore(drafts, ExpenseSource.SMS, trimmed.take(300), ui)
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun undoLastVisualReceipt() {
        val receipt = _visualReceipt.value ?: return
        _visualReceipt.value = null
        viewModelScope.launch {
            receipt.savedExpenseIds.forEach { id ->
                repository.deleteExpense(id)
            }
            _statusMessage.value = "Undid ${receipt.count} entry(s)"
        }
    }

    fun saveExpenseEdit(
        expense: Expense,
        merchant: String,
        amountMajorText: String,
        currency: SupportedCurrency,
        category: String,
        note: String,
        recurring: Boolean,
        learnMerchantRule: Boolean
    ) {
        val ui = (dashboardState.value as? DataState.Success)?.data ?: return
        val baseCurrency = SupportedCurrency.fromCode(ui.profile.defaultCurrency)
        val major = amountMajorText.replace(",", "").toDoubleOrNull()
        if (major == null || major < 0.0) {
            _statusMessage.value = "Enter a valid amount"
            return
        }
        val amountMinor = (major * 100.0).toLong()
        val fx = SupportedCurrency.fxRate(currency, baseCurrency)
        val amountBaseMinor = SupportedCurrency.convertMinor(amountMinor, currency, baseCurrency)

        viewModelScope.launch {
            _isBusy.value = true
            try {
                val res = repository.updateExpense(
                    expenseId = expense.id,
                    amountMinor = amountMinor,
                    currency = currency.code,
                    fxRateToBase = fx,
                    amountBaseMinor = amountBaseMinor,
                    merchant = merchant,
                    category = category,
                    note = note.ifBlank { null },
                    needsReview = false,
                    recurring = recurring,
                    splitSummary = expense.splitSummary
                )
                if (res.isSuccess) {
                    if (learnMerchantRule && merchant.isNotBlank()) {
                        repository.upsertMerchantRule(
                            aliasNormalized = expense.merchant.lowercase(Locale.ROOT),
                            canonicalMerchant = merchant,
                            category = category
                        )
                    }
                    _statusMessage.value = if (learnMerchantRule) {
                        "Updated & learned: $merchant -> $category"
                    } else {
                        "Expense updated"
                    }
                } else {
                    _statusMessage.value = res.exceptionOrNull()?.message ?: "Update failed"
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun deleteExpense(expenseId: String) {
        viewModelScope.launch {
            val res = repository.deleteExpense(expenseId)
            _statusMessage.value = if (res.isSuccess) "Expense deleted" else "Delete failed"
        }
    }

    fun saveBudget(
        existingBudgetId: String?,
        category: String,
        limitMajorText: String,
        rollover: Boolean
    ) {
        val ui = (dashboardState.value as? DataState.Success)?.data ?: return
        val major = limitMajorText.replace(",", "").toDoubleOrNull()
        if (major == null || major <= 0.0) {
            _statusMessage.value = "Enter a valid monthly budget amount"
            return
        }
        val limitMinor = (major * 100.0).toLong()
        viewModelScope.launch {
            val res = repository.upsertBudget(
                existingBudgetId = existingBudgetId,
                category = category,
                limitBaseMinor = limitMinor,
                currency = ui.profile.defaultCurrency,
                rollover = rollover
            )
            if (res.isSuccess) {
                val goals = (ui.profile.completedGoals + "set_budget").distinct()
                repository.updateStreakAndGoals(ui.profile.streakDays, ui.profile.lastLoggedDay, goals)
                _statusMessage.value = "Saved $category budget"
            } else {
                _statusMessage.value = res.exceptionOrNull()?.message ?: "Failed to save budget"
            }
        }
    }

    fun deleteBudget(budgetId: String) {
        viewModelScope.launch {
            repository.deleteBudget(budgetId)
        }
    }

    fun deleteMerchantRule(ruleId: String) {
        viewModelScope.launch {
            repository.deleteMerchantRule(ruleId)
        }
    }

    fun createSharedWallet(
        name: String,
        currency: SupportedCurrency,
        monthlyBudgetText: String,
        membersText: String
    ) {
        val major = monthlyBudgetText.replace(",", "").toDoubleOrNull() ?: 0.0
        val minor = (major * 100.0).toLong().coerceAtLeast(0L)
        val members = membersText.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val res = repository.createSharedWallet(
                    name = name,
                    currency = currency.code,
                    monthlyBudgetMinor = minor,
                    memberLabels = members
                )
                res.onSuccess { wallet ->
                    _selectedWalletId.value = wallet.id
                    _statusMessage.value = "Created '${wallet.name}' ledger"
                }.onFailure { err ->
                    _statusMessage.value = err.message ?: "Failed to create household ledger"
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun logSharedExpense(
        wallet: SharedWallet,
        paidByLabel: String,
        merchant: String,
        amountMajorText: String,
        category: String,
        splitTypeCode: String,
        note: String
    ) {
        val major = amountMajorText.replace(",", "").toDoubleOrNull()
        if (major == null || major <= 0.0) {
            _statusMessage.value = "Enter a valid amount"
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val res = repository.addSharedExpense(
                    walletId = wallet.id,
                    paidByLabel = paidByLabel,
                    amountMinor = (major * 100.0).toLong(),
                    currency = wallet.currency,
                    merchant = merchant,
                    category = category,
                    note = note.ifBlank { null },
                    splitType = splitTypeCode
                )
                _statusMessage.value = if (res.isSuccess) "Logged to ${wallet.name}" else "Failed to log shared expense"
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun toggleSharedSettled(expense: SharedExpense) {
        viewModelScope.launch {
            repository.toggleSharedExpenseSettled(expense.id, !expense.settled)
        }
    }

    fun deleteSharedExpense(expenseId: String) {
        viewModelScope.launch {
            repository.deleteSharedExpense(expenseId)
        }
    }

    fun updateSettings(
        currency: SupportedCurrency,
        language: AppLanguage,
        grouping: NumberGrouping,
        whisperMode: Boolean,
        quoteNotifications: Boolean,
        budgetAlerts: Boolean
    ) {
        viewModelScope.launch {
            val res = repository.updateUserSettings(
                defaultCurrency = currency.code,
                language = language.code,
                numberGrouping = grouping.code,
                whisperMode = whisperMode,
                quoteNotificationsEnabled = quoteNotifications,
                budgetAlertsEnabled = budgetAlerts
            )
            if (res.isSuccess) {
                QuoteNotificationManager.scheduleDailyQuote(appContext, quoteNotifications)
                _statusMessage.value = "Preferences saved"
            }
        }
    }

    fun markWeeklyReviewOpened() {
        val ui = (dashboardState.value as? DataState.Success)?.data ?: return
        if ("weekly_review" !in ui.profile.completedGoals) {
            viewModelScope.launch {
                repository.updateStreakAndGoals(
                    streakDays = ui.profile.streakDays,
                    lastLoggedDay = ui.profile.lastLoggedDay,
                    completedGoals = (ui.profile.completedGoals + "weekly_review").distinct()
                )
            }
        }
    }

    fun generateWeeklyInsight() {
        val ui = (dashboardState.value as? DataState.Success)?.data ?: return
        markWeeklyReviewOpened()
        if (!ui.isOnline) {
            _aiInsightState.value = AiInsightState.Error("Offline mode: connect to generate your Gemini Financial IQ review.")
            return
        }
        val baseCurrency = SupportedCurrency.fromCode(ui.profile.defaultCurrency)
        val grouping = NumberGrouping.fromCode(ui.profile.numberGrouping)
        val topCategories = ui.categoryTotalsBaseMinor.take(4).joinToString(", ") { (cat, amt) ->
            "$cat: ${MoneyFormatter.formatMinor(amt, baseCurrency, grouping)}"
        }.ifBlank { "No expenses logged yet" }

        val promptSummary = """
            This week total: ${MoneyFormatter.formatMinor(ui.totalWeekBaseMinor, baseCurrency, grouping)}
            Last week total: ${MoneyFormatter.formatMinor(ui.previousWeekBaseMinor, baseCurrency, grouping)}
            Month total so far: ${MoneyFormatter.formatMinor(ui.totalMonthBaseMinor, baseCurrency, grouping)}
            Monthly budget total: ${MoneyFormatter.formatMinor(ui.totalMonthlyBudgetBaseMinor, baseCurrency, grouping)}
            Top categories this month: $topCategories
            Current streak: ${ui.profile.streakDays} days
            Unreviewed entries: ${ui.needsReviewExpenses.size}
        """.trimIndent()

        viewModelScope.launch {
            _aiInsightState.value = AiInsightState.Loading
            val res = aiService.generateWeeklyCoachInsight(
                weeklySummaryPrompt = promptSummary,
                language = AppLanguage.fromCode(ui.profile.language)
            )
            _aiInsightState.value = res.fold(
                onSuccess = { AiInsightState.Success(it) },
                onFailure = { AiInsightState.Error(it.message ?: "Failed to generate weekly insight") }
            )
        }
    }

    fun buildCsvExport(): String {
        val ui = (dashboardState.value as? DataState.Success)?.data ?: return ""
        return repository.buildCsvExport(ui.expenses)
    }

    fun buildJsonExport(): String {
        val ui = (dashboardState.value as? DataState.Success)?.data ?: return "[]"
        return repository.buildJsonExport(ui.expenses)
    }

    private suspend fun saveDraftsToFirestore(
        drafts: List<ParsedExpenseDraft>,
        source: ExpenseSource,
        rawText: String,
        ui: MicMintDashboardUi,
        transcript: String? = null
    ): List<Expense> {
        val baseCurrency = SupportedCurrency.fromCode(ui.profile.defaultCurrency)
        val grouping = NumberGrouping.fromCode(ui.profile.numberGrouping)
        val now = System.currentTimeMillis()
        val savedIds = mutableListOf<String>()
        val savedList = mutableListOf<Expense>()

        for (draft in drafts) {
            val fx = SupportedCurrency.fxRate(draft.currency, baseCurrency)
            val baseMinor = SupportedCurrency.convertMinor(draft.amountMinor, draft.currency, baseCurrency)
            val expense = Expense(
                amountMinor = draft.amountMinor,
                currency = draft.currency.code,
                fxRateToBase = fx,
                amountBaseMinor = baseMinor,
                merchant = draft.merchant,
                category = draft.category,
                note = draft.note,
                source = source.code,
                rawText = rawText,
                occurredAtMillis = now,
                needsReview = draft.needsReview,
                recurring = false,
                splitSummary = draft.splitSummary
            )
            val res = repository.addExpense(expense)
            res.onSuccess { newId ->
                savedIds.add(newId)
                savedList.add(expense.copy(id = newId))
            }.onFailure { err ->
                _statusMessage.value = err.message ?: "Failed to save expense"
            }
        }

        if (savedIds.isNotEmpty() && savedList.isNotEmpty()) {
            val primary = savedList.first()
            val catStatus = ui.budgetStatuses.firstOrNull {
                it.budget.category.equals(primary.category, ignoreCase = true)
            }
            val addedForCat = drafts.filter { it.category.equals(primary.category, ignoreCase = true) }
                .sumOf { SupportedCurrency.convertMinor(it.amountMinor, it.currency, baseCurrency) }
            val remainingText = catStatus?.let { status ->
                val newRemaining = status.remainingBaseMinor - addedForCat
                val newPercent = ((status.spentBaseMinor + addedForCat).toFloat() / status.budget.limitBaseMinor.toFloat() * 100f).toInt()
                if (ui.profile.budgetAlertsEnabled && newPercent >= 70) {
                    val cal = Calendar.getInstance()
                    val daysLeft = (cal.getActualMaximum(Calendar.DAY_OF_MONTH) - cal.get(Calendar.DAY_OF_MONTH)).coerceAtLeast(1)
                    QuoteNotificationManager.showBudgetGuardrailNotification(
                        appContext,
                        primary.category,
                        newPercent,
                        daysLeft
                    )
                }
                "${MoneyFormatter.formatMinor(newRemaining, baseCurrency, grouping)} left in ${primary.category}"
            }

            _visualReceipt.value = VisualReceiptFeedback(
                savedExpenseIds = savedIds,
                primaryExpense = primary,
                savedExpenses = savedList,
                count = savedIds.size,
                categoryRemainingText = remainingText,
                parsedByAi = drafts.any { it.parsedByAi },
                transcript = transcript
            )

            updateStreakAfterLog(ui, savedIds.size)
        }
        return savedList
    }

    override fun onCleared() {
        recordingTickerJob?.cancel()
        recordingTickerJob = null
        externalSpeechTimeoutJob?.cancel()
        externalSpeechTimeoutJob = null
        if (usingExternalSpeechRecognizer) {
            usingExternalSpeechRecognizer = false
            externalSpeechCancelHandler?.invoke()
        }
        externalSpeechStopHandler = null
        externalSpeechCancelHandler = null
        voiceRecorder.cancelRecording()
        super.onCleared()
    }

    private suspend fun updateStreakAfterLog(ui: MicMintDashboardUi, newlyAdded: Int) {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val todayStr = fmt.format(Date())
        val prevDayStr = ui.profile.lastLoggedDay
        val newStreak = when {
            prevDayStr == todayStr -> ui.profile.streakDays.coerceAtLeast(1L)
            prevDayStr == null -> 1L
            else -> {
                val diffDays = runCatching {
                    val prev = fmt.parse(prevDayStr)?.time ?: 0L
                    val cur = fmt.parse(todayStr)?.time ?: 0L
                    ((cur - prev) / 86_400_000L).toInt()
                }.getOrDefault(99)
                // Forgiving streak: allows 1 missed day per week (diff <= 2 days)
                if (diffDays in 1..2) ui.profile.streakDays + 1L else 1L
            }
        }
        val totalCount = ui.expenses.size + newlyAdded
        val newGoals = ui.profile.completedGoals.toMutableSet()
        if (totalCount >= 5) newGoals.add("log_5")
        if (ui.budgets.isNotEmpty()) newGoals.add("set_budget")
        repository.updateStreakAndGoals(
            streakDays = newStreak,
            lastLoggedDay = todayStr,
            completedGoals = newGoals.toList()
        )
    }

    private fun buildDashboard(
        profile: UserProfile,
        expenses: List<Expense>,
        budgets: List<CategoryBudget>,
        rules: List<MerchantRule>,
        wallets: List<SharedWallet>,
        selectedWalletId: String?,
        sharedExpenses: List<SharedExpense>,
        isOnline: Boolean
    ): MicMintDashboardUi {
        val nowCal = Calendar.getInstance()
        val monthStartCal = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val monthStart = monthStartCal.timeInMillis
        val nowMs = nowCal.timeInMillis
        val weekAgo = nowMs - 7L * 86_400_000L
        val twoWeeksAgo = nowMs - 14L * 86_400_000L

        val monthExpenses = expenses.filter { it.occurredAtMillis >= monthStart }
        val totalMonth = monthExpenses.sumOf { it.amountBaseMinor }
        val totalWeek = expenses.filter { it.occurredAtMillis >= weekAgo }.sumOf { it.amountBaseMinor }
        val prevWeek = expenses.filter { it.occurredAtMillis in twoWeeksAgo until weekAgo }.sumOf { it.amountBaseMinor }

        val byCategory = monthExpenses.groupBy { it.category }
            .mapValues { (_, list) -> list.sumOf { it.amountBaseMinor } }

        val categoryTotals = byCategory.entries
            .sortedByDescending { it.value }
            .map { it.key to it.value }

        val budgetStatuses = budgets.map { budget ->
            val spent = byCategory[budget.category] ?: 0L
            val remaining = budget.limitBaseMinor - spent
            val pct = if (budget.limitBaseMinor > 0L) (spent.toFloat() / budget.limitBaseMinor.toFloat()) else 0f
            BudgetStatus(budget, spent, remaining, pct)
        }.sortedByDescending { it.percentUsed }

        val totalMonthlyBudget = budgets.sumOf { it.limitBaseMinor }
        val safeToSpend = if (totalMonthlyBudget > 0L) totalMonthlyBudget - totalMonth else 0L

        val recurringDetected = expenses
            .groupBy { it.merchant.lowercase(Locale.ROOT) }
            .filter { (_, list) -> list.size >= 2 || list.any { it.recurring } }
            .keys

        val receiptCount = expenses.count { it.source == ExpenseSource.RECEIPT.code }
        val goals = listOf(
            GoalStep("log_5", "Log 5 expenses", "${expenses.size.coerceAtMost(5)}/5 logged", expenses.size >= 5 || "log_5" in profile.completedGoals),
            GoalStep("weekly_review", "Review weekly recap", "Open your 60-second Insights digest", "weekly_review" in profile.completedGoals),
            GoalStep("set_budget", "Set 1 category budget", "Create a guardrail for Dining or Groceries", budgets.isNotEmpty() || "set_budget" in profile.completedGoals)
        )

        val badges = listOf(
            MilestoneBadge("first_week", "7-Day Rhythm", "Keep a forgiving streak for 7 days", profile.streakDays >= 7L),
            MilestoneBadge("receipt_pro", "Receipt Detective", "Scan & save 3 receipts", receiptCount >= 3),
            MilestoneBadge("sub_spotter", "Subscription Spotter", "Identify a recurring expense", recurringDetected.isNotEmpty()),
            MilestoneBadge("team_mint", "Household Mode", "Join or create a shared wallet", wallets.isNotEmpty())
        )

        return MicMintDashboardUi(
            profile = profile,
            expenses = expenses,
            budgets = budgets,
            merchantRules = rules,
            sharedWallets = wallets,
            selectedWalletId = selectedWalletId,
            sharedExpenses = sharedExpenses,
            budgetStatuses = budgetStatuses,
            totalMonthBaseMinor = totalMonth,
            totalWeekBaseMinor = totalWeek,
            previousWeekBaseMinor = prevWeek,
            totalMonthlyBudgetBaseMinor = totalMonthlyBudget,
            safeToSpendBaseMinor = safeToSpend,
            categoryTotalsBaseMinor = categoryTotals,
            needsReviewExpenses = expenses.filter { it.needsReview },
            recurringMerchants = recurringDetected,
            goalLadder = goals,
            badges = badges,
            dailyQuote = QuoteCatalog.quoteForToday(),
            isOnline = isOnline
        )
    }

    private fun unwrapErrorMessage(error: Throwable, fallback: String): String {
        if (error is CancellationException) throw error
        return error.localizedMessage ?: fallback
    }

    private fun scaleBitmap(bitmap: Bitmap, maxDim: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxDim && h <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / maxOf(w, h).toFloat()
        return Bitmap.createScaledBitmap(bitmap, (w * ratio).toInt().coerceAtLeast(1), (h * ratio).toInt().coerceAtLeast(1), true)
    }

    private fun observeConnectivity(context: Context): Flow<Boolean> = callbackFlow {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        fun checkOnline(): Boolean {
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }
        trySend(checkOnline())
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { trySend(true) }
            override fun onLost(network: Network) { trySend(checkOnline()) }
        }
        try {
            cm.registerDefaultNetworkCallback(callback)
        } catch (_: Exception) {
            trySend(true)
        }
        awaitClose {
            runCatching { cm.unregisterNetworkCallback(callback) }
        }
    }
}
