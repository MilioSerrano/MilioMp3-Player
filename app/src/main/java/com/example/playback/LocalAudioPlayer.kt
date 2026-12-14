package com.example.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import com.example.model.TransportState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

class LocalAudioPlayer(context: Context) {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val audioAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    private var mediaPlayer: MediaPlayer? = null
    private var isPrepared = false
    private var resumeOnFocusGain = false
    private var focusRequest: AudioFocusRequest? = null
    private var lastNonZeroVolumePercent: Int = 50

    private val _transportState = MutableStateFlow(TransportState.STOPPED)
    val transportState: StateFlow<TransportState> = _transportState.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private val _trackCompleted = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val trackCompleted: SharedFlow<Unit> = _trackCompleted.asSharedFlow()

    private val _playbackErrors = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val playbackErrors: SharedFlow<String> = _playbackErrors.asSharedFlow()

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                mediaPlayer?.setVolume(1.0f, 1.0f)
                if (resumeOnFocusGain && isPrepared) {
                    resumeOnFocusGain = false
                    startInternal()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                resumeOnFocusGain = false
                pauseInternal(abandonFocus = false)
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                if (_transportState.value == TransportState.PLAYING) {
                    resumeOnFocusGain = true
                    pauseInternal(abandonFocus = false)
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                if (_transportState.value == TransportState.PLAYING) {
                    mediaPlayer?.setVolume(0.25f, 0.25f)
                }
            }
        }
    }

    fun playUri(
        uri: Uri,
        fallbackDurationMs: Long = 0L,
        headers: Map<String, String> = emptyMap()
    ) {
        releasePlayerOnly()
        isPrepared = false
        resumeOnFocusGain = false
        _positionMs.value = 0L
        _durationMs.value = fallbackDurationMs
        _transportState.value = TransportState.TRANSITIONING

        val player = MediaPlayer()
        mediaPlayer = player

        try {
            player.setAudioAttributes(audioAttributes)
            player.setWakeMode(appContext, PowerManager.PARTIAL_WAKE_LOCK)
            val isNetworkUri = uri.scheme.equals("http", ignoreCase = true) ||
                uri.scheme.equals("https", ignoreCase = true)
            when {
                uri.scheme.equals("file", ignoreCase = true) && !uri.path.isNullOrBlank() -> {
                    player.setDataSource(uri.path!!)
                }
                isNetworkUri || headers.isNotEmpty() -> {
                    player.setDataSource(appContext, uri, headers)
                }
                else -> {
                    player.setDataSource(appContext, uri)
                }
            }

            player.setOnPreparedListener { mp ->
                if (mp !== mediaPlayer) return@setOnPreparedListener
                isPrepared = true
                val exactDuration = mp.duration.toLong()
                if (exactDuration > 0L) {
                    _durationMs.value = exactDuration
                }
                if (requestAudioFocus()) {
                    mp.setVolume(1.0f, 1.0f)
                    mp.start()
                    _transportState.value = TransportState.PLAYING
                } else {
                    _transportState.value = TransportState.PAUSED_PLAYBACK
                }
            }

            player.setOnCompletionListener { mp ->
                if (mp !== mediaPlayer) return@setOnCompletionListener
                _positionMs.value = _durationMs.value
                _trackCompleted.tryEmit(Unit)
            }

            player.setOnErrorListener { mp, _, _ ->
                if (mp !== mediaPlayer) return@setOnErrorListener true
                releasePlayerOnly()
                abandonAudioFocus()
                _transportState.value = TransportState.STOPPED
                _positionMs.value = 0L
                _playbackErrors.tryEmit("Unable to play this audio file.")
                true
            }

            player.prepareAsync()
        } catch (e: Exception) {
            releasePlayerOnly()
            abandonAudioFocus()
            _transportState.value = TransportState.STOPPED
            _positionMs.value = 0L
            _playbackErrors.tryEmit("Could not open audio file: ${e.localizedMessage ?: "access error"}")
        }
    }

    fun pause() {
        resumeOnFocusGain = false
        pauseInternal(abandonFocus = false)
    }

    fun resume(): Boolean {
        val player = mediaPlayer ?: return false
        if (!isPrepared) return false
        if (!requestAudioFocus()) return false
        player.setVolume(1.0f, 1.0f)
        startInternal()
        return true
    }

    fun seekTo(positionMs: Long) {
        val player = mediaPlayer ?: return
        if (!isPrepared) return
        val maxDuration = _durationMs.value.takeIf { it > 0L } ?: player.duration.toLong().coerceAtLeast(0L)
        val clamped = positionMs.coerceIn(0L, maxDuration.coerceAtLeast(0L))
        runCatching {
            player.seekTo(clamped.toInt())
            _positionMs.value = clamped
        }
    }

    fun stop() {
        resumeOnFocusGain = false
        releasePlayerOnly()
        abandonAudioFocus()
        _transportState.value = TransportState.STOPPED
        _positionMs.value = 0L
    }

    fun pollCurrentPosition(): Long {
        val player = mediaPlayer ?: return _positionMs.value
        if (!isPrepared) return _positionMs.value
        val current = runCatching { player.currentPosition.toLong() }.getOrDefault(_positionMs.value)
        val duration = runCatching { player.duration.toLong() }.getOrDefault(_durationMs.value)
        if (duration > 0L && duration != _durationMs.value) {
            _durationMs.value = duration
        }
        val clamped = current.coerceAtLeast(0L)
        _positionMs.value = clamped
        return clamped
    }

    fun hasLoadedMedia(): Boolean = mediaPlayer != null && isPrepared

    fun getDeviceVolumePercent(): Int {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, max)
        val percent = ((current.toFloat() / max.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
        if (percent > 0) {
            lastNonZeroVolumePercent = percent
        }
        return percent
    }

    fun isDeviceMuted(): Boolean {
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        return current == 0 || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
            audioManager.isStreamMute(AudioManager.STREAM_MUSIC))
    }

    fun setDeviceVolumePercent(percent: Int): Int {
        val clamped = percent.coerceIn(0, 100)
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val targetIndex = ((clamped / 100f) * max).roundToInt().coerceIn(0, max)
        runCatching {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetIndex, 0)
        }
        if (clamped > 0) {
            lastNonZeroVolumePercent = clamped
        }
        return getDeviceVolumePercent()
    }

    fun toggleDeviceMute(): Pair<Int, Boolean> {
        val currentlyMuted = isDeviceMuted()
        if (currentlyMuted) {
            val restore = lastNonZeroVolumePercent.coerceIn(15, 100)
            val actual = setDeviceVolumePercent(restore)
            return actual to (actual == 0)
        } else {
            val currentPercent = getDeviceVolumePercent()
            if (currentPercent > 0) {
                lastNonZeroVolumePercent = currentPercent
            }
            setDeviceVolumePercent(0)
            return 0 to true
        }
    }

    fun release() {
        stop()
    }

    private fun startInternal() {
        val player = mediaPlayer ?: return
        runCatching {
            if (!player.isPlaying) {
                player.start()
            }
            _transportState.value = TransportState.PLAYING
        }
    }

    private fun pauseInternal(abandonFocus: Boolean) {
        val player = mediaPlayer
        if (player != null && isPrepared) {
            runCatching {
                if (player.isPlaying) {
                    player.pause()
                }
                _positionMs.value = player.currentPosition.toLong().coerceAtLeast(0L)
            }
            _transportState.value = TransportState.PAUSED_PLAYBACK
        }
        if (abandonFocus) {
            abandonAudioFocus()
        }
    }

    private fun releasePlayerOnly() {
        val existing = mediaPlayer
        mediaPlayer = null
        isPrepared = false
        if (existing != null) {
            runCatching { existing.setOnPreparedListener(null) }
            runCatching { existing.setOnCompletionListener(null) }
            runCatching { existing.setOnErrorListener(null) }
            runCatching {
                if (existing.isPlaying) existing.stop()
            }
            runCatching { existing.reset() }
            runCatching { existing.release() }
        }
    }

    private fun requestAudioFocus(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(audioAttributes)
                .setAcceptsDelayedFocusGain(false)
                .setOnAudioFocusChangeListener(focusChangeListener)
                .build()
                .also { focusRequest = it }
            audioManager.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                focusChangeListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
    }

    private fun abandonAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { req ->
                runCatching { audioManager.abandonAudioFocusRequest(req) }
            }
        } else {
            @Suppress("DEPRECATION")
            runCatching { audioManager.abandonAudioFocus(focusChangeListener) }
        }
    }
}
