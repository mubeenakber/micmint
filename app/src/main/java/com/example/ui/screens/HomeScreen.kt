package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AppLanguage
import com.example.model.Expense
import com.example.model.ExpenseSource
import com.example.model.MoneyFormatter
import com.example.model.NumberGrouping
import com.example.model.SupportedCurrency
import com.example.ui.MicMintDashboardUi
import com.example.ui.VisualReceiptFeedback
import com.example.ui.VoiceCaptureState
import com.example.ui.components.DailySpendBarChartCard
import com.example.ui.theme.AmberBright
import com.example.ui.theme.AmberGold
import com.example.ui.theme.EmeraldDeep
import com.example.ui.theme.EmeraldForest
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MintBright
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(
    ui: MicMintDashboardUi,
    isBusy: Boolean,
    isBackgroundVoiceParsing: Boolean,
    voiceState: VoiceCaptureState,
    prefilledTranscript: String?,
    micPermissionError: String?,
    visualReceipt: VisualReceiptFeedback?,
    onConsumePrefilledTranscript: () -> Unit,
    onStartVoiceRecording: () -> Unit,
    onStartDeviceSpeech: (() -> Unit)? = null,
    onStopVoiceRecording: () -> Unit,
    onCancelVoiceRecording: () -> Unit,
    onDismissVoiceError: () -> Unit,
    onSubmitCapture: (String, ExpenseSource) -> Unit,
    onReceiptBitmap: (Bitmap) -> Unit,
    onOpenBankSms: () -> Unit,
    onOpenQuote: () -> Unit,
    onUndoVisualReceipt: () -> Unit,
    onDismissVisualReceipt: () -> Unit,
    onEditExpense: (Expense) -> Unit,
    onToggleWhisperMode: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val baseCurrency = SupportedCurrency.fromCode(ui.profile.defaultCurrency)
    val grouping = NumberGrouping.fromCode(ui.profile.numberGrouping)
    val language = AppLanguage.fromCode(ui.profile.language)

    var quickInput by remember { mutableStateOf("") }

    LaunchedEffect(prefilledTranscript) {
        if (!prefilledTranscript.isNullOrBlank()) {
            quickInput = prefilledTranscript
            onConsumePrefilledTranscript()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            onCancelVoiceRecording()
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri))
                } else {
                    @Suppress("DEPRECATION")
                    MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
                }
                onReceiptBitmap(bitmap)
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Header Status Row: Spend Total + Offline Sync + Forgiving Streak
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = EmeraldDeep),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "THIS MONTH'S SPEND",
                                style = MaterialTheme.typography.labelSmall,
                                color = MintBright
                            )
                            Text(
                                text = MoneyFormatter.formatMinor(ui.totalMonthBaseMinor, baseCurrency, grouping),
                                style = MaterialTheme.typography.displayLarge,
                                color = Color.White,
                                fontFamily = JetBrainsMonoFontFamily
                            )
                        }
                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                color = if (ui.isOnline) MintBright.copy(alpha = 0.16f) else AmberBright.copy(alpha = 0.22f),
                                shape = RoundedCornerShape(50)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (ui.isOnline) Icons.Filled.CloudDone else Icons.Filled.CloudOff,
                                        contentDescription = null,
                                        tint = if (ui.isOnline) MintBright else AmberBright,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = if (ui.isOnline) "AI Ready" else "Offline",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (ui.isOnline) MintBright else AmberBright
                                    )
                                }
                            }
                            Surface(
                                color = Color.White.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(50)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.LocalFireDepartment,
                                        contentDescription = null,
                                        tint = AmberBright,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "${ui.profile.streakDays}d streak",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }

                    if (ui.totalMonthlyBudgetBaseMinor > 0L) {
                        Spacer(modifier = Modifier.height(12.dp))
                        val pct = (ui.totalMonthBaseMinor.toFloat() / ui.totalMonthlyBudgetBaseMinor.toFloat()).coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { pct },
                            color = if (pct >= 0.9f) AmberBright else MintBright,
                            trackColor = Color.White.copy(alpha = 0.16f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(50))
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Safe to spend: ${MoneyFormatter.formatMinor(ui.safeToSpendBaseMinor, baseCurrency, grouping)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                }
            }
        }

        // 2. Daily Financial Quote Card with Read Quote Button
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    AsyncDrawableImage(
                        resId = R.drawable.img_quote_banner,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        maxDim = 720,
                        modifier = Modifier.matchParentSize()
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.horizontalGradient(
                                    listOf(EmeraldForest.copy(alpha = 0.94f), EmeraldDeep.copy(alpha = 0.78f))
                                )
                            )
                    )
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.quote_of_the_day).uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = AmberBright
                            )
                            Text(
                                text = ui.dailyQuote.iqPrinciple,
                                style = MaterialTheme.typography.labelSmall,
                                color = MintBright
                            )
                        }
                        Text(
                            text = "\"${ui.dailyQuote.quote}\"",
                            style = MaterialTheme.typography.bodyLarge,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "— ${ui.dailyQuote.author}",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.78f)
                            )
                            Button(
                                onClick = onOpenQuote,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AmberBright,
                                    contentColor = EmeraldDeep
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("read_quote_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.read_quote),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Voice + Whisper Mode + Receipt + Bank SMS Capture Dock
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = MaterialTheme.shapes.large,
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (ui.profile.whisperMode) "Whisper Mode (Discreet Text)" else "3-Second Voice & AI Log",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "${language.label} • ${baseCurrency.code}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FilterChip(
                            selected = ui.profile.whisperMode,
                            onClick = { onToggleWhisperMode(!ui.profile.whisperMode) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.VisibilityOff,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text("Whisper") },
                            modifier = Modifier.testTag("whisper_mode_chip")
                        )
                    }

                    if (!ui.profile.whisperMode) {
                        when (voiceState) {
                            is VoiceCaptureState.Recording -> {
                                Surface(
                                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.weight(1f),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                RecordingPulseDot()
                                                Text(
                                                    text = "Recording (${language.label})",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            val mins = voiceState.elapsedSeconds / 60
                                            val secs = voiceState.elapsedSeconds % 60
                                            Text(
                                                text = String.format(Locale.US, "%02d:%02d / 01:00", mins, secs),
                                                style = MaterialTheme.typography.labelLarge,
                                                fontFamily = JetBrainsMonoFontFamily,
                                                color = MaterialTheme.colorScheme.error,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }

                                        val barColor = MaterialTheme.colorScheme.primary
                                        Canvas(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(44.dp)
                                        ) {
                                            val bars = voiceState.amplitudeHistory
                                            if (bars.isNotEmpty() && size.width > 0f && size.height > 0f) {
                                                val slotWidth = size.width / bars.size
                                                val barWidth = (slotWidth * 0.58f).coerceAtLeast(4f)
                                                val minBarHeight = 6f.coerceAtMost(size.height)
                                                bars.forEachIndexed { idx, amp ->
                                                    val barHeight = (size.height * amp).coerceIn(minBarHeight, size.height)
                                                    val left = idx * slotWidth + (slotWidth - barWidth) / 2f
                                                    val top = (size.height - barHeight) / 2f
                                                    drawRoundRect(
                                                        color = barColor,
                                                        topLeft = Offset(left, top),
                                                        size = Size(barWidth, barHeight),
                                                        cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                                                    )
                                                }
                                            }
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = onCancelVoiceRecording,
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 48.dp)
                                                    .testTag("voice_cancel_button")
                                            ) {
                                                Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    text = "Cancel",
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Button(
                                                onClick = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    onStopVoiceRecording()
                                                },
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = MaterialTheme.colorScheme.error,
                                                    contentColor = Color.White
                                                ),
                                                modifier = Modifier
                                                    .weight(1.35f)
                                                    .heightIn(min = 48.dp)
                                                    .testTag("voice_stop_button")
                                            ) {
                                                Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    text = "Stop & Parse",
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            is VoiceCaptureState.Processing -> {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(16.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(28.dp),
                                            strokeWidth = 3.dp
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Recognizing your speech...",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = "Extracting merchant, amount, currency & splits.",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                            is VoiceCaptureState.Idle, is VoiceCaptureState.Error -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onStartVoiceRecording()
                                        },
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primary,
                                        shadowElevation = 6.dp,
                                        modifier = Modifier
                                            .size(74.dp)
                                            .testTag("voice_mic_button")
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Filled.Mic,
                                                contentDescription = "Record expense voice note",
                                                tint = Color.White,
                                                modifier = Modifier.size(34.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(16.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Tap mic to record expense",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "Speak naturally in ${language.label} using your device mic.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val activeVoiceError = (voiceState as? VoiceCaptureState.Error)?.message ?: micPermissionError
                    if (activeVoiceError != null) {
                        val showDeviceSpeechFallback = onStartDeviceSpeech != null && (
                            activeVoiceError.contains("App Check", ignoreCase = true) ||
                                activeVoiceError.contains("Firebase AI", ignoreCase = true) ||
                                activeVoiceError.contains("timed out", ignoreCase = true) ||
                                activeVoiceError.contains("unavailable", ignoreCase = true) ||
                                activeVoiceError.contains("not complete", ignoreCase = true) ||
                                activeVoiceError.contains("403")
                            )
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = activeVoiceError,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = onDismissVoiceError) {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = "Dismiss error",
                                            tint = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                    }
                                }
                                if (showDeviceSpeechFallback) {
                                    OutlinedButton(
                                        onClick = {
                                            onDismissVoiceError()
                                            onStartDeviceSpeech?.invoke()
                                        },
                                        modifier = Modifier.testTag("use_device_speech_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Mic,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text("Use Device Speech Instead")
                                    }
                                }
                            }
                        }
                    }

                    if (isBackgroundVoiceParsing) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("background_voice_parsing_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                                Text(
                                    text = "Parsing voice transcript with Firebase AI — keep logging anytime",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val submitQuickNote = {
                            if (quickInput.isNotBlank()) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onSubmitCapture(quickInput, ExpenseSource.TEXT)
                                quickInput = ""
                            }
                        }
                        OutlinedTextField(
                            value = quickInput,
                            onValueChange = { quickInput = it },
                            placeholder = {
                                Text("e.g. do hazaar ka grocery, chai 150")
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = { submitQuickNote() }),
                            trailingIcon = {
                                IconButton(
                                    onClick = submitQuickNote,
                                    enabled = quickInput.isNotBlank(),
                                    modifier = Modifier.testTag("submit_quick_expense_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Send,
                                        contentDescription = "Log expense",
                                        tint = if (quickInput.isNotBlank()) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_expense_input")
                        )
                    }

                    if (isBusy) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("scan_receipt_button")
                        ) {
                            Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Receipt Photo")
                        }
                        OutlinedButton(
                            onClick = onOpenBankSms,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("parse_sms_button")
                        ) {
                            Icon(Icons.Filled.Sms, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Bank Alert")
                        }
                    }
                }
            }
        }

        // 4. Two-Second Visual Receipt Confirmation Banner
        item {
            AnimatedVisibility(visible = visualReceipt != null) {
                visualReceipt?.let { receipt ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("visual_receipt_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = if (receipt.count > 1) {
                                            "Saved ${receipt.count} split entries"
                                        } else {
                                            "Logged ${receipt.primaryExpense.merchant}"
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                                if (receipt.parsedByAi) {
                                    Icon(
                                        imageVector = Icons.Filled.AutoAwesome,
                                        contentDescription = "Parsed with AI",
                                        tint = AmberGold,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            if (!receipt.transcript.isNullOrBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Transcript: \"${receipt.transcript}\"",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontStyle = FontStyle.Italic,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }

                            if (receipt.savedExpenses.size > 1) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    receipt.savedExpenses.forEach { item ->
                                        val itemAmt = MoneyFormatter.formatMinor(
                                            item.amountMinor,
                                            SupportedCurrency.fromCode(item.currency),
                                            grouping
                                        )
                                        Text(
                                            text = "• ${item.merchant}: $itemAmt (${item.category})",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }
                            } else {
                                val formatted = MoneyFormatter.formatMinor(
                                    receipt.primaryExpense.amountMinor,
                                    SupportedCurrency.fromCode(receipt.primaryExpense.currency),
                                    grouping
                                )
                                Text(
                                    text = "$formatted • ${receipt.primaryExpense.category}" +
                                        (receipt.categoryRemainingText?.let { " • $it" } ?: ""),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TextButton(onClick = onDismissVisualReceipt) {
                                    Text("Keep")
                                }
                                TextButton(onClick = { onEditExpense(receipt.primaryExpense) }) {
                                    Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Edit / Learn")
                                }
                                TextButton(
                                    onClick = onUndoVisualReceipt,
                                    modifier = Modifier.testTag("undo_visual_receipt_button")
                                ) {
                                    Icon(Icons.Filled.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Undo")
                                }
                            }
                        }
                    }
                }
            }
        }

        // 5. Needs Review Queue (if any ambiguous entries exist)
        if (ui.needsReviewExpenses.isNotEmpty()) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onEditExpense(ui.needsReviewExpenses.first()) }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${ui.needsReviewExpenses.size} unreviewed entry(s)",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = "Tap to confirm amount & teach MicMint in 10 seconds.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
            }
        }

        // 5b. Daily Spending Bar Chart (7D / 30D)
        item {
            DailySpendBarChartCard(
                expenses = ui.expenses,
                baseCurrency = baseCurrency,
                grouping = grouping
            )
        }

        // 6. Recent Expenses Section Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Recent Transactions",
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = "${ui.expenses.size} total",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (ui.expenses.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ReceiptLong,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(40.dp)
                        )
                        Text(
                            text = "No expenses logged yet",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Tap the mic above or try 'do hazaar ka grocery' to log your first entry in 3 seconds.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(ui.expenses, key = { it.id }) { expense ->
                ExpenseItemCard(
                    expense = expense,
                    baseCurrency = baseCurrency,
                    grouping = grouping,
                    isRecurringDetected = expense.recurring || expense.merchant.lowercase(Locale.ROOT) in ui.recurringMerchants,
                    onClick = { onEditExpense(expense) }
                )
            }
        }
    }
}

@Composable
private fun ExpenseItemCard(
    expense: Expense,
    baseCurrency: SupportedCurrency,
    grouping: NumberGrouping,
    isRecurringDetected: Boolean,
    onClick: () -> Unit
) {
    val origCurrency = SupportedCurrency.fromCode(expense.currency)
    val dateStr = remember(expense.occurredAtMillis) {
        SimpleDateFormat("MMM d • h:mm a", Locale.getDefault()).format(Date(expense.occurredAtMillis))
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("expense_card_${expense.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = expense.category.take(2).uppercase(),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = expense.merchant,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isRecurringDetected) {
                        Icon(
                            imageVector = Icons.Filled.Repeat,
                            contentDescription = "Recurring",
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    if (expense.needsReview) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                text = "REVIEW",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                Text(
                    text = "${expense.category} • ${expense.source} • $dateStr",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!expense.splitSummary.isNullOrBlank()) {
                    Text(
                        text = expense.splitSummary,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
            }

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = MoneyFormatter.formatMinor(expense.amountMinor, origCurrency, grouping),
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold
                )
                if (origCurrency != baseCurrency) {
                    Text(
                        text = "≈ ${MoneyFormatter.formatMinor(expense.amountBaseMinor, baseCurrency, grouping)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun RecordingPulseDot() {
    val pulseTransition = rememberInfiniteTransition(label = "micPulse")
    val scale by pulseTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.2f,
        animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
        label = "micScale"
    )
    Box(
        modifier = Modifier
            .size(12.dp)
            .scale(scale)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.error)
    )
}
