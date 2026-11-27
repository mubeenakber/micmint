package com.example.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

private const val TAG = "VoiceRecorderManager"
private const val PREFERRED_SAMPLE_RATE = 16_000
private const val FALLBACK_SAMPLE_RATE = 44_100
private const val MAX_RECORDING_SECONDS = 60

data class RecordedAudio(
    val bytes: ByteArray,
    val mimeType: String,
    val durationMs: Long
)

class VoiceRecorderManager(
    private val appContext: Context
) {

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e(TAG, "Audio recorder coroutine error", throwable)
        recordingActive.set(false)
    }

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob() + exceptionHandler)
    private val recordingActive = AtomicBoolean(false)

    private var audioRecord: AudioRecord? = null
    private var captureJob: Job? = null
    private var activeSampleRate: Int = PREFERRED_SAMPLE_RATE
    private var startedAtMs: Long = 0L

    @Volatile
    private var latestAmplitude: Float = 0.08f

    private val pcmStream = ByteArrayOutputStream()
    private val streamLock = Any()

    val isRecording: Boolean
        get() = recordingActive.get()

    fun hasAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    suspend fun startRecording(): Result<Unit> = withContext(Dispatchers.IO) {
        if (!hasAudioPermission()) {
            return@withContext Result.failure(
                SecurityException("Microphone permission is required before recording audio.")
            )
        }

        // Wait cleanly for any previous session's AudioRecord.release() before opening a new one
        awaitStopPreviousSession()

        return@withContext try {
            val (record, sampleRate, bufferBytes) = createAudioRecord()
                ?: return@withContext Result.failure(
                    IllegalStateException("Microphone hardware is unavailable on this device.")
                )

            synchronized(streamLock) {
                pcmStream.reset()
            }
            activeSampleRate = sampleRate
            latestAmplitude = 0.08f
            startedAtMs = System.currentTimeMillis()
            audioRecord = record
            recordingActive.set(true)

            record.startRecording()
            if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                recordingActive.set(false)
                audioRecord = null
                releaseRecordSafely(record)
                return@withContext Result.failure(
                    IllegalStateException("Microphone could not start recording. Check if another app is using it.")
                )
            }

            val maxPcmBytes = sampleRate * 2 * MAX_RECORDING_SECONDS
            captureJob = scope.launch {
                val readBuffer = ShortArray((bufferBytes / 2).coerceAtLeast(512))
                val byteChunk = ByteArray(readBuffer.size * 2)

                try {
                    while (isActive && recordingActive.get()) {
                        val readCount = record.read(readBuffer, 0, readBuffer.size)
                        if (readCount > 0) {
                            var sumSquares = 0.0
                            for (i in 0 until readCount) {
                                val sample = readBuffer[i]
                                sumSquares += sample.toDouble() * sample.toDouble()
                                val byteIdx = i * 2
                                byteChunk[byteIdx] = (sample.toInt() and 0xFF).toByte()
                                byteChunk[byteIdx + 1] = ((sample.toInt() shr 8) and 0xFF).toByte()
                            }
                            val rms = sqrt(sumSquares / readCount).toFloat()
                            latestAmplitude = (rms / 6_000f).coerceIn(0.06f, 1f)

                            synchronized(streamLock) {
                                if (pcmStream.size() < maxPcmBytes) {
                                    val remaining = maxPcmBytes - pcmStream.size()
                                    val toWrite = (readCount * 2).coerceAtMost(remaining)
                                    if (toWrite > 0) {
                                        pcmStream.write(byteChunk, 0, toWrite)
                                    }
                                }
                            }
                        } else if (readCount < 0) {
                            Log.w(TAG, "AudioRecord read returned code $readCount")
                            break
                        }
                    }
                } catch (_: CancellationException) {
                    // Expected on cancel
                } catch (t: Throwable) {
                    Log.e(TAG, "AudioRecord read loop failed", t)
                    recordingActive.set(false)
                } finally {
                    releaseRecordSafely(record)
                }
            }

            Result.success(Unit)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to start AudioRecord", t)
            cancelRecording()
            Result.failure(
                IllegalStateException(
                    t.localizedMessage ?: "Unable to access microphone for recording.",
                    t
                )
            )
        }
    }

    /**
     * Returns normalized microphone RMS amplitude in 0.06f..1f for live waveform visualization.
     */
    fun readNormalizedAmplitude(): Float = latestAmplitude

    suspend fun stopAndReadAudio(): Result<RecordedAudio> = withContext(Dispatchers.IO) {
        val activeRecord = audioRecord
        val activeJob = captureJob
        val sampleRate = activeSampleRate
        val durationMs = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(0L)

        recordingActive.set(false)
        audioRecord = null
        captureJob = null

        if (activeRecord == null) {
            return@withContext Result.failure(IllegalStateException("No active voice recording found."))
        }

        try {
            // Unblock AudioRecord.read() safely; captureJob's finally block handles release()
            runCatching {
                if (activeRecord.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    activeRecord.stop()
                }
            }
            withTimeoutOrNull(1_200L) { activeJob?.join() }
            if (activeJob?.isActive == true) {
                activeJob.cancel()
                withTimeoutOrNull(300L) { activeJob.join() }
            }

            val pcmBytes = synchronized(streamLock) {
                val copy = pcmStream.toByteArray()
                pcmStream.reset()
                copy
            }

            val minRequiredBytes = (sampleRate * 2 * 3) / 10 // ~0.3 seconds of 16-bit mono audio
            if (pcmBytes.size < minRequiredBytes) {
                return@withContext Result.failure(
                    IllegalStateException("Recording was too short. Tap the mic and speak your expense clearly.")
                )
            }

            val wavBytes = buildWavBytes(pcmBytes, sampleRate)
            Result.success(
                RecordedAudio(
                    bytes = wavBytes,
                    mimeType = "audio/wav",
                    durationMs = durationMs
                )
            )
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to finalize audio recording", t)
            Result.failure(Exception(t.localizedMessage ?: "Failed to finalize audio recording.", t))
        }
    }

    fun cancelRecording() {
        stopPreviousSessionAsync()
    }

    private suspend fun awaitStopPreviousSession() {
        recordingActive.set(false)
        val activeJob = captureJob
        val activeRecord = audioRecord
        captureJob = null
        audioRecord = null
        latestAmplitude = 0.08f

        synchronized(streamLock) {
            pcmStream.reset()
        }

        if (activeRecord != null || activeJob != null) {
            runCatching {
                if (activeRecord?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    activeRecord.stop()
                }
            }
            withTimeoutOrNull(800L) { activeJob?.join() }
            if (activeJob?.isActive == true) {
                activeJob.cancel()
                withTimeoutOrNull(300L) { activeJob.join() }
            } else if (activeJob == null && activeRecord != null) {
                releaseRecordSafely(activeRecord)
            }
        }
    }

    private fun stopPreviousSessionAsync() {
        recordingActive.set(false)
        val activeJob = captureJob
        val activeRecord = audioRecord
        captureJob = null
        audioRecord = null
        latestAmplitude = 0.08f

        synchronized(streamLock) {
            pcmStream.reset()
        }

        if (activeRecord != null || activeJob != null) {
            scope.launch {
                runCatching {
                    if (activeRecord?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        activeRecord.stop()
                    }
                }
                withTimeoutOrNull(600L) { activeJob?.join() }
                if (activeJob?.isActive == true) {
                    activeJob.cancel()
                } else if (activeJob == null && activeRecord != null) {
                    releaseRecordSafely(activeRecord)
                }
            }
        }
    }

    private fun releaseRecordSafely(record: AudioRecord) {
        runCatching {
            if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                record.stop()
            }
        }.onFailure { Log.w(TAG, "AudioRecord stop warning: ${it.message}") }
        runCatching { record.release() }
            .onFailure { Log.w(TAG, "AudioRecord release warning: ${it.message}") }
    }

    @SuppressLint("MissingPermission")
    private fun createAudioRecord(): Triple<AudioRecord, Int, Int>? {
        val sources = listOf(
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.VOICE_RECOGNITION
        )
        val rates = listOf(PREFERRED_SAMPLE_RATE, FALLBACK_SAMPLE_RATE, 8_000)

        for (source in sources) {
            for (rate in rates) {
                val minBuf = AudioRecord.getMinBufferSize(
                    rate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                if (minBuf <= 0) continue
                val bufferBytes = (minBuf * 2).coerceAtLeast(rate / 5 * 2)
                val candidate = runCatching {
                    AudioRecord(
                        source,
                        rate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufferBytes
                    )
                }.getOrNull()

                if (candidate != null && candidate.state == AudioRecord.STATE_INITIALIZED) {
                    return Triple(candidate, rate, bufferBytes)
                }
                candidate?.let { runCatching { it.release() } }
            }
        }
        return null
    }

    companion object {
        internal fun buildWavBytes(pcmBytes: ByteArray, sampleRate: Int): ByteArray {
            val channels = 1
            val bitsPerSample = 16
            val byteRate = sampleRate * channels * bitsPerSample / 8
            val blockAlign = channels * bitsPerSample / 8
            val dataSize = pcmBytes.size
            val chunkSize = 36 + dataSize

            val buffer = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
            buffer.put("RIFF".toByteArray(Charsets.US_ASCII))
            buffer.putInt(chunkSize)
            buffer.put("WAVE".toByteArray(Charsets.US_ASCII))
            buffer.put("fmt ".toByteArray(Charsets.US_ASCII))
            buffer.putInt(16) // PCM subchunk size
            buffer.putShort(1.toShort()) // AudioFormat = 1 (PCM)
            buffer.putShort(channels.toShort())
            buffer.putInt(sampleRate)
            buffer.putInt(byteRate)
            buffer.putShort(blockAlign.toShort())
            buffer.putShort(bitsPerSample.toShort())
            buffer.put("data".toByteArray(Charsets.US_ASCII))
            buffer.putInt(dataSize)
            buffer.put(pcmBytes)
            return buffer.array()
        }
    }
}
