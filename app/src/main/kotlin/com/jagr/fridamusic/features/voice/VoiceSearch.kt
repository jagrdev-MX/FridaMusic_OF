package com.jagr.fridamusic.features.voice

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.theme.CircleShape
import java.util.Locale

enum class VoiceStatus { Idle, Starting, Listening, Processing }

data class VoiceSearchSession(
    val status: VoiceStatus,
    val message: Int?,
    val partial: String,
    val start: () -> Unit,
    val finish: () -> Unit,
    val cancel: () -> Unit,
)

@Composable
fun rememberVoiceSearch(onFinal: (String) -> Unit): VoiceSearchSession {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val lifecycle = LocalLifecycleOwner.current
    val latestFinal by rememberUpdatedState(onFinal)
    var recognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    var status by remember { mutableStateOf(VoiceStatus.Idle) }
    var message by remember { mutableStateOf<Int?>(null) }
    var partial by remember { mutableStateOf("") }
    var accepting by remember { mutableStateOf(false) }
    var pendingPermission by remember { mutableStateOf(false) }
    var generation by remember { mutableIntStateOf(0) }

    fun cancel() {
        generation++
        pendingPermission = false
        accepting = false
        recognizer?.cancel()
        recognizer?.destroy()
        recognizer = null
        status = VoiceStatus.Idle
        message = null
        partial = ""
    }

    fun begin() {
        if (status != VoiceStatus.Idle) return
        message = null
        partial = ""
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            message = R.string.voice_unavailable
            return
        }
        try {
            val currentGeneration = ++generation
            val engine = SpeechRecognizer.createSpeechRecognizer(context).also { recognizer = it }
            engine.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    if (accepting && currentGeneration == generation) {
                        status = VoiceStatus.Listening
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    }
                }
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() {
                    if (accepting && currentGeneration == generation) status = VoiceStatus.Processing
                }
                override fun onError(error: Int) {
                    if (!accepting || currentGeneration != generation) return
                    accepting = false
                    status = VoiceStatus.Idle
                    recognizer = null
                    engine.destroy()
                    partial = ""
                    message = when (error) {
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> R.string.voice_permission
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> R.string.voice_network_error
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> R.string.voice_busy
                        else -> R.string.voice_error
                    }
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                }
                override fun onResults(results: Bundle?) {
                    if (!accepting || currentGeneration != generation) return
                    accepting = false
                    status = VoiceStatus.Idle
                    recognizer = null
                    engine.destroy()
                    val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull { it.isNotBlank() }?.trim().orEmpty()
                    if (spoken.isNotEmpty()) {
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        latestFinal(spoken)
                    } else message = R.string.voice_error
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    if (accepting && currentGeneration == generation) {
                        partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull().orEmpty()
                    }
                }
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            accepting = true
            status = VoiceStatus.Starting
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            engine.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            })
        } catch (_: Exception) {
            accepting = false
            recognizer?.destroy()
            recognizer = null
            status = VoiceStatus.Idle
            message = R.string.voice_unavailable
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (pendingPermission) {
            pendingPermission = false
            if (granted) begin() else message = R.string.voice_permission
        }
    }
    val start = {
        if (status == VoiceStatus.Idle) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) begin()
            else {
                pendingPermission = true
                permission.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }
    val finish = {
        if (status == VoiceStatus.Listening && accepting) {
            status = VoiceStatus.Processing
            runCatching { recognizer?.stopListening() }.onFailure {
                cancel()
                message = R.string.voice_error
            }
        }
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) cancel()
        }
        lifecycle.lifecycle.addObserver(observer)
        onDispose {
            lifecycle.lifecycle.removeObserver(observer)
            cancel()
        }
    }
    return VoiceSearchSession(status, message, partial, start, finish, ::cancel)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceSearchSheet(session: VoiceSearchSession, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = { session.cancel(); onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().heightIn(min = 380.dp).padding(horizontal = 28.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                Locale.getDefault().getDisplayName(Locale.getDefault()),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    stringResource(
                        when (session.status) {
                            VoiceStatus.Listening -> R.string.voice_listening
                            VoiceStatus.Processing -> R.string.voice_processing
                            VoiceStatus.Idle, VoiceStatus.Starting -> R.string.voice_search
                        }
                    ),
                    style = MaterialTheme.typography.headlineMedium,
                )
                if (session.partial.isNotBlank()) {
                    Spacer(Modifier.height(14.dp))
                    Text(session.partial, style = MaterialTheme.typography.titleMedium)
                }
                session.message?.let { message ->
                    Spacer(Modifier.height(14.dp))
                    Text(stringResource(message), color = MaterialTheme.colorScheme.error)
                }
            }
            Box(contentAlignment = Alignment.Center) {
                if (session.status != VoiceStatus.Idle) {
                    CircularProgressIndicator(Modifier.size(100.dp), strokeWidth = 2.dp)
                }
                Box(
                    modifier = Modifier.size(88.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .clickable {
                            when (session.status) {
                                VoiceStatus.Idle -> session.start()
                                VoiceStatus.Listening -> session.finish()
                                VoiceStatus.Starting, VoiceStatus.Processing -> Unit
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                Icon(
                    painterResource(R.drawable.mic),
                    stringResource(if (session.status == VoiceStatus.Listening) R.string.voice_finish else R.string.voice_search),
                    Modifier.size(34.dp),
                )
                }
            }
            TextButton(onClick = { session.cancel(); onDismiss() }) {
                Text(stringResource(R.string.cancel))
            }
        }
    }
}
