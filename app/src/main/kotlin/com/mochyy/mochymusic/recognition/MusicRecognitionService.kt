// MusicRecognitionService.kt

package com.mochyy.mochymusic.recognition

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import com.music.shazamkit.Shazam
import com.music.shazamkit.models.RecognitionStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.ByteOrder

object MusicRecognitionService {

    private const val RECORDING_SAMPLE_RATE = 44100
    private const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
    private const val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT

    private const val RECORDING_DURATION_MS = 6500L
    private val recognitionMutex = Mutex()

    private val _recognitionStatus = MutableStateFlow<RecognitionStatus>(RecognitionStatus.Ready)
    val recognitionStatus: StateFlow<RecognitionStatus> = _recognitionStatus.asStateFlow()

    fun hasRecordPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    suspend fun recognize(context: Context): RecognitionStatus = recognitionMutex.withLock { withContext(Dispatchers.IO) {
        if (!hasRecordPermission(context)) {
            return@withContext RecognitionStatus.Error("Microphone permission not granted")
        }

        _recognitionStatus.value = RecognitionStatus.Listening

        try {

            val decodedAudio = recordAudio(context)

            _recognitionStatus.value = RecognitionStatus.Processing

            val first = recognizeSegment(decodedAudio, 0, 4200)
            val result = if (first.exceptionOrNull()?.message?.contains("No match", ignoreCase = true) == true) {
                recognizeSegment(decodedAudio, 1300, 5200)
            } else first

            result.fold(
                onSuccess = { recognitionResult ->
                    _recognitionStatus.value = RecognitionStatus.Success(recognitionResult)
                },
                onFailure = { error ->
                    val message = error.message ?: "Unknown error"
                    _recognitionStatus.value = if (message.contains("No match", ignoreCase = true)) {
                        RecognitionStatus.NoMatch("No matches found. Try again with clearer audio.")
                    } else {
                        RecognitionStatus.Error(message)
                    }
                }
            )

            _recognitionStatus.value
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            _recognitionStatus.value = RecognitionStatus.Error(e.message ?: "Recognition failed")
            _recognitionStatus.value
        }
    } }

    private suspend fun recognizeSegment(audio: DecodedAudio, startMs: Int, durationMs: Int): Result<com.music.shazamkit.models.RecognitionResult> {
        val start = ((startMs.toLong() * audio.sampleRate / 1000) * 2).toInt().coerceAtMost(audio.data.size)
        val end = (start + ((durationMs.toLong() * audio.sampleRate / 1000) * 2).toInt()).coerceAtMost(audio.data.size)
        val decoded = audio.copy(data = audio.data.copyOfRange(start, end))
        val resampled = AudioResampler.resample(decoded, VibraSignature.REQUIRED_SAMPLE_RATE).getOrThrow()
        require(resampled.channelCount == 1 && resampled.sampleRate == VibraSignature.REQUIRED_SAMPLE_RATE &&
            resampled.pcmEncoding == AUDIO_FORMAT && ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN &&
            resampled.data.isNotEmpty() && resampled.data.size % 2 == 0)
        val signature = VibraSignature.fromI16(resampled.data)
        return Shazam.recognize(signature, (resampled.data.size / 2) * 1000L / VibraSignature.REQUIRED_SAMPLE_RATE)
    }

    @SuppressLint("MissingPermission")
    private suspend fun recordAudio(context: Context): DecodedAudio = withContext(Dispatchers.IO) {
        val audioManager = context.getSystemService(AudioManager::class.java)
        val source = if (audioManager?.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true") {
            MediaRecorder.AudioSource.UNPROCESSED
        } else MediaRecorder.AudioSource.MIC
        val candidates = listOf(source, MediaRecorder.AudioSource.MIC).distinct().flatMap { candidateSource ->
            listOf(RECORDING_SAMPLE_RATE, 16000).map { rate -> candidateSource to rate }
        }
        val selected = candidates.firstNotNullOfOrNull { (candidateSource, rate) ->
            val size = AudioRecord.getMinBufferSize(rate, CHANNEL_CONFIG, AUDIO_FORMAT)
            if (size <= 0) null else runCatching {
                AudioRecord(candidateSource, rate, CHANNEL_CONFIG, AUDIO_FORMAT, size.coerceAtLeast(4096))
            }.getOrNull()?.let { recorder ->
                if (recorder.state == AudioRecord.STATE_INITIALIZED) Triple(rate, size.coerceAtLeast(4096), recorder)
                else { recorder.release(); null }
            }
        } ?: error("Microphone configuration is unavailable")
        val (sampleRate, bufferSize, audioRecord) = selected

        val outputStream = ByteArrayOutputStream()
        val buffer = ByteArray(bufferSize)
        val startTime = System.currentTimeMillis()

        try {
            if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
                error("Microphone is unavailable")
            }
            audioRecord.startRecording()
            require(audioRecord.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "Microphone is busy" }

            while (System.currentTimeMillis() - startTime < RECORDING_DURATION_MS && isActive) {
                val bytesRead = audioRecord.read(buffer, 0, bufferSize)
                if (bytesRead < 0) break
                if (bytesRead > 0) {
                    outputStream.write(buffer, 0, bytesRead)
                }
            }
        } finally {
            runCatching { audioRecord.stop() }
            audioRecord.release()
        }

        val data = outputStream.toByteArray()
        require(data.isNotEmpty()) { "No audio captured" }
        DecodedAudio(data, 1, sampleRate, AUDIO_FORMAT)
    }

    fun reset() {
        _recognitionStatus.value = RecognitionStatus.Ready
    }
}
