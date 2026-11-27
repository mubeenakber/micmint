package com.example.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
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

class VoiceRecorderManager {

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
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

    @SuppressLint("MissingPermission")
    fun startRecording(): Result<Unit> {
        cancelRecordingSync(asyncRelease = false)
        return try {
            val (record, sampleRate, bufferBytes) = createAudioRecord()
                ?: return Result.failure(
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

            val maxPcmBytes = sampleRate * 2 * MAX_RECORDING_SECONDS
            captureJob = scope.launch {
                val readBuffer = ShortArray((bufferBytes / 2).coerceAtLeast(512))
                val byteChunk = ByteArray(readBuffer.size * 2)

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
                                pcmStream.write(byteChunk, 0, toWrite)
                            }
                        }
                    } else if (readCount < 0) {
                        Log.w(TAG, "AudioRecord read returned code $readCount")
                        break
                    }
                }
            }

            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start AudioRecord", e)
            cancelRecording()
            Result.failure(
                IllegalStateException(
                    e.localizedMessage ?: "Unable to access microphone for recording.",
                    e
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
            withTimeoutOrNull(1_000L) { activeJob?.join() }
            activeJob?.cancel()
            releaseRecordSafely(activeRecord)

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
        } catch (e: Exception) {
            Log.e(TAG, "Failed to finalize audio recording", e)
            Result.failure(e)
        }
    }

    fun cancelRecording() {
        cancelRecordingSync(asyncRelease = true)
    }

    private fun cancelRecordingSync(asyncRelease: Boolean) {
        recordingActive.set(false)
        val activeJob = captureJob
        val activeRecord = audioRecord
        captureJob = null
        audioRecord = null
        latestAmplitude = 0.08f

        activeJob?.cancel()
        synchronized(streamLock) {
            pcmStream.reset()
        }

        if (activeRecord != null) {
            if (asyncRelease) {
                scope.launch { releaseRecordSafely(activeRecord) }
            } else {
                releaseRecordSafely(activeRecord)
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
    }

    @SuppressLint("MissingPermission")
    private fun createAudioRecord(): Triple<AudioRecord, Int, Int>? {
        val rates = listOf(PREFERRED_SAMPLE_RATE, FALLBACK_SAMPLE_RATE, 8_000)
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
                    MediaRecorder.AudioSource.MIC,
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
