package com.qareeb.mesh.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

data class RecordedVoiceClip(
    val file: File,
    val durationMs: Long
)

data class AudioEngineState(
    val isRecording: Boolean = false,
    val recordingDurationMs: Long = 0L,
    val recordingLevel: Float = 0f,
    val playingMessageId: String? = null
)

/**
 * Push-to-Talk (Walkie-Talkie) AAC voice recorder & instant auto-player.
 * Uses 16 kHz / 24 kbps mono AAC-LC (~3 KB/sec) for fast, low-bandwidth Nearby transmission.
 */
class PttAudioEngine(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val voiceDir: File = File(context.filesDir, "voice_clips").apply { mkdirs() }

    private var recorder: MediaRecorder? = null
    private var activeRecordingFile: File? = null
    private var recordingStartedAt: Long = 0L
    private var meterJob: Job? = null

    private var player: MediaPlayer? = null

    private val _state = MutableStateFlow(AudioEngineState())
    val state: StateFlow<AudioEngineState> = _state.asStateFlow()

    fun createIncomingAudioFile(packetId: String): File =
        File(voiceDir, "in_${packetId}.m4a")

    @Suppress("DEPRECATION")
    fun startRecording(onMaxDurationReached: () -> Unit = {}): Boolean {
        stopPlayback()
        if (_state.value.isRecording) return false

        val outFile = File(voiceDir, "ptt_${UUID.randomUUID()}.m4a")
        return try {
            val mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                MediaRecorder()
            }
            mediaRecorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(16_000)
                setAudioEncodingBitRate(24_000)
                setAudioChannels(1)
                setMaxDuration(MAX_CLIP_DURATION_MS)
                setOutputFile(outFile.absolutePath)
                setOnInfoListener { _, what, _ ->
                    if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) {
                        onMaxDurationReached()
                    }
                }
                prepare()
                start()
            }
            recorder = mediaRecorder
            activeRecordingFile = outFile
            recordingStartedAt = System.currentTimeMillis()
            _state.value = _state.value.copy(
                isRecording = true,
                recordingDurationMs = 0L,
                recordingLevel = 0f
            )
            startMeterLoop()
            true
        } catch (_: Exception) {
            cleanupRecorder(deleteFile = true)
            false
        }
    }

    fun stopRecording(): RecordedVoiceClip? {
        if (!_state.value.isRecording) return null
        val duration = System.currentTimeMillis() - recordingStartedAt
        val file = activeRecordingFile
        return try {
            recorder?.stop()
            cleanupRecorder(deleteFile = false)
            if (file != null && file.exists() && duration >= MIN_CLIP_DURATION_MS && file.length() > 0L) {
                RecordedVoiceClip(file = file, durationMs = duration)
            } else {
                file?.delete()
                null
            }
        } catch (_: Exception) {
            cleanupRecorder(deleteFile = true)
            null
        }
    }

    fun cancelRecording() {
        runCatching { recorder?.stop() }
        cleanupRecorder(deleteFile = true)
    }

    fun playVoiceFile(filePath: String, messageId: String) {
        val file = File(filePath)
        if (!file.exists()) return

        if (_state.value.playingMessageId == messageId) {
            stopPlayback()
            return
        }
        stopPlayback()

        try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(file.absolutePath)
                setOnCompletionListener {
                    stopPlayback()
                }
                setOnErrorListener { _, _, _ ->
                    stopPlayback()
                    true
                }
                prepare()
                start()
            }
            player = mp
            _state.value = _state.value.copy(playingMessageId = messageId)
        } catch (_: Exception) {
            stopPlayback()
        }
    }

    fun stopPlayback() {
        runCatching {
            player?.stop()
            player?.release()
        }
        player = null
        if (_state.value.playingMessageId != null) {
            _state.value = _state.value.copy(playingMessageId = null)
        }
    }

    private fun startMeterLoop() {
        meterJob?.cancel()
        meterJob = scope.launch {
            while (isActive && _state.value.isRecording) {
                val amp = runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)
                val normalized = (amp / 18_000f).coerceIn(0f, 1f)
                val elapsed = System.currentTimeMillis() - recordingStartedAt
                _state.value = _state.value.copy(
                    recordingDurationMs = elapsed,
                    recordingLevel = normalized
                )
                delay(80L)
            }
        }
    }

    private fun cleanupRecorder(deleteFile: Boolean) {
        meterJob?.cancel()
        meterJob = null
        runCatching { recorder?.reset() }
        runCatching { recorder?.release() }
        recorder = null
        if (deleteFile) {
            activeRecordingFile?.delete()
        }
        activeRecordingFile = null
        _state.value = _state.value.copy(
            isRecording = false,
            recordingDurationMs = 0L,
            recordingLevel = 0f
        )
    }

    companion object {
        const val MIN_CLIP_DURATION_MS = 350L
        const val MAX_CLIP_DURATION_MS = 30_000
    }
}
