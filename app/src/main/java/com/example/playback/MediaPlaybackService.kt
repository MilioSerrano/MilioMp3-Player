package com.example.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.VolumeProvider
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.model.TransportState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface MediaControlCommand {
    data object Play : MediaControlCommand
    data object Pause : MediaControlCommand
    data object TogglePlayPause : MediaControlCommand
    data object SkipNext : MediaControlCommand
    data object SkipPrevious : MediaControlCommand
    data class SeekTo(val positionMs: Long) : MediaControlCommand
    data class AdjustRemoteVolume(val deltaSteps: Int) : MediaControlCommand
    data class SetRemoteVolume(val percent: Int) : MediaControlCommand
    data object ToggleRemoteMute : MediaControlCommand
    data object Stop : MediaControlCommand
}

data class MediaSessionSnapshot(
    val title: String,
    val artist: String,
    val album: String,
    val albumArtPath: String?,
    val transportState: TransportState,
    val positionMs: Long,
    val durationMs: Long,
    val isRemotePlayback: Boolean = false,
    val remoteVolumePercent: Int = 35
)

class MediaPlaybackService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var wakeLock: PowerManager.WakeLock? = null
    private var mediaSession: MediaSession? = null
    private var remoteVolumeProvider: VolumeProvider? = null
    private var isUsingRemoteVolume = false
    private var isForegroundActive = false
    private var noisyReceiverRegistered = false

    private var cachedArtKey: String? = null
    private var cachedArtBitmap: Bitmap? = null
    private var lastNotificationFingerprint: String? = null

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                _controlCommands.tryEmit(MediaControlCommand.Pause)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isServiceRunning = true
        createNotificationChannel()
        initMediaSession()
        registerNoisyReceiver()
        observeSnapshotUpdates()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY_PAUSE -> {
                _controlCommands.tryEmit(MediaControlCommand.TogglePlayPause)
                return START_STICKY
            }
            ACTION_NEXT -> {
                _controlCommands.tryEmit(MediaControlCommand.SkipNext)
                return START_STICKY
            }
            ACTION_PREV -> {
                _controlCommands.tryEmit(MediaControlCommand.SkipPrevious)
                return START_STICKY
            }
            ACTION_STOP -> {
                _controlCommands.tryEmit(MediaControlCommand.Stop)
                stopServiceCleanly()
                return START_NOT_STICKY
            }
            ACTION_START_SESSION, null -> {
                acquireWakeLock()
                val snapshot = currentSnapshot.value ?: MediaSessionSnapshot(
                    title = "M.P3 Player",
                    artist = "Local Library",
                    album = "",
                    albumArtPath = null,
                    transportState = TransportState.TRANSITIONING,
                    positionMs = 0L,
                    durationMs = 0L
                )
                applySnapshotToMediaSessionAndNotification(snapshot, forceStartForeground = true)
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        isServiceRunning = false
        isForegroundActive = false
        unregisterNoisyReceiver()
        serviceScope.cancel()
        runCatching {
            mediaSession?.isActive = false
            mediaSession?.release()
        }
        mediaSession = null
        remoteVolumeProvider = null
        isUsingRemoteVolume = false
        releaseWakeLock()
        super.onDestroy()
    }

    private fun stopServiceCleanly() {
        isForegroundActive = false
        runCatching { mediaSession?.isActive = false }
        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun registerNoisyReceiver() {
        if (noisyReceiverRegistered) return
        val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        runCatching {
            ContextCompat.registerReceiver(
                this,
                becomingNoisyReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            noisyReceiverRegistered = true
        }
    }

    private fun unregisterNoisyReceiver() {
        if (!noisyReceiverRegistered) return
        runCatching { unregisterReceiver(becomingNoisyReceiver) }
        noisyReceiverRegistered = false
    }

    private fun initMediaSession() {
        val session = MediaSession(this, "AudioDeckMediaSession").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    _controlCommands.tryEmit(MediaControlCommand.Play)
                }

                override fun onPause() {
                    _controlCommands.tryEmit(MediaControlCommand.Pause)
                }

                override fun onSkipToNext() {
                    _controlCommands.tryEmit(MediaControlCommand.SkipNext)
                }

                override fun onSkipToPrevious() {
                    _controlCommands.tryEmit(MediaControlCommand.SkipPrevious)
                }

                override fun onSeekTo(pos: Long) {
                    _controlCommands.tryEmit(MediaControlCommand.SeekTo(pos))
                }

                override fun onStop() {
                    _controlCommands.tryEmit(MediaControlCommand.Stop)
                }
            })
            isActive = true
        }
        mediaSession = session
    }

    private fun observeSnapshotUpdates() {
        serviceScope.launch {
            currentSnapshot.collect { snapshot ->
                if (snapshot != null && isForegroundActive) {
                    applySnapshotToMediaSessionAndNotification(snapshot, forceStartForeground = false)
                }
            }
        }
    }

    private fun applySnapshotToMediaSessionAndNotification(
        snapshot: MediaSessionSnapshot,
        forceStartForeground: Boolean
    ) {
        val session = mediaSession ?: return

        val pbState = when (snapshot.transportState) {
            TransportState.PLAYING -> PlaybackState.STATE_PLAYING
            TransportState.PAUSED_PLAYBACK -> PlaybackState.STATE_PAUSED
            TransportState.TRANSITIONING -> PlaybackState.STATE_BUFFERING
            TransportState.STOPPED, TransportState.UNKNOWN -> PlaybackState.STATE_STOPPED
        }
        val playbackSpeed = if (snapshot.transportState == TransportState.PLAYING) 1.0f else 0.0f
        val supportedActions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_SEEK_TO or
            PlaybackState.ACTION_STOP

        val stateBuilder = PlaybackState.Builder()
            .setActions(supportedActions)
            .setState(pbState, snapshot.positionMs.coerceAtLeast(0L), playbackSpeed)
        session.setPlaybackState(stateBuilder.build())
        session.isActive = true

        // Link hardware volume buttons to Sonos via MediaSession remote VolumeProvider
        syncMediaSessionVolumeRouting(session, snapshot)

        if (snapshot.transportState == TransportState.PLAYING) {
            acquireWakeLock()
        } else {
            releaseWakeLock()
        }

        val fingerprint = "${snapshot.title}|${snapshot.artist}|${snapshot.album}|" +
            "${snapshot.albumArtPath}|${snapshot.transportState}|${snapshot.durationMs}|${snapshot.isRemotePlayback}"

        if (!forceStartForeground && fingerprint == lastNotificationFingerprint) {
            return
        }
        lastNotificationFingerprint = fingerprint

        serviceScope.launch {
            val artBitmap = loadScaledArtwork(snapshot.albumArtPath)

            val metadataBuilder = MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, snapshot.title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, snapshot.artist)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, snapshot.album)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, snapshot.durationMs.coerceAtLeast(0L))

            if (artBitmap != null) {
                metadataBuilder.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, artBitmap)
            }
            session.setMetadata(metadataBuilder.build())

            val notification = buildMediaNotification(snapshot, artBitmap, session)
            if (forceStartForeground || !isForegroundActive) {
                isForegroundActive = true
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
            } else {
                val nm = getSystemService(NotificationManager::class.java)
                nm?.notify(NOTIFICATION_ID, notification)
            }
        }
    }

    private fun syncMediaSessionVolumeRouting(
        session: MediaSession,
        snapshot: MediaSessionSnapshot
    ) {
        val targetVol = snapshot.remoteVolumePercent.coerceIn(0, 100)
        if (snapshot.isRemotePlayback) {
            if (!isUsingRemoteVolume || remoteVolumeProvider == null) {
                val provider = object : VolumeProvider(
                    VOLUME_CONTROL_ABSOLUTE,
                    100,
                    targetVol
                ) {
                    override fun onAdjustVolume(direction: Int) {
                        when {
                            direction > 0 -> _controlCommands.tryEmit(MediaControlCommand.AdjustRemoteVolume(+1))
                            direction < 0 -> _controlCommands.tryEmit(MediaControlCommand.AdjustRemoteVolume(-1))
                        }
                    }

                    override fun onSetVolumeTo(volume: Int) {
                        _controlCommands.tryEmit(MediaControlCommand.SetRemoteVolume(volume.coerceIn(0, 100)))
                    }
                }
                remoteVolumeProvider = provider
                isUsingRemoteVolume = true
                runCatching { session.setPlaybackToRemote(provider) }
            } else {
                val provider = remoteVolumeProvider
                if (provider != null && provider.currentVolume != targetVol) {
                    runCatching { provider.currentVolume = targetVol }
                }
            }
        } else if (isUsingRemoteVolume) {
            isUsingRemoteVolume = false
            remoteVolumeProvider = null
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            runCatching { session.setPlaybackToLocal(attrs) }
        }
    }

    private suspend fun loadScaledArtwork(artPath: String?): Bitmap? {
        val key = artPath ?: "fallback_default"
        if (cachedArtKey == key && cachedArtBitmap != null && !cachedArtBitmap!!.isRecycled) {
            return cachedArtBitmap
        }
        val decoded = withContext(Dispatchers.IO) {
            runCatching {
                if (!artPath.isNullOrBlank() && File(artPath).exists()) {
                    decodeSampledFile(artPath, 384)
                } else {
                    decodeSampledResource(R.drawable.img_album_fallback_1797030734400, 384)
                }
            }.getOrNull()
        }
        cachedArtKey = key
        cachedArtBitmap = decoded
        return decoded
    }

    private fun decodeSampledFile(path: String, reqSize: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, reqSize)
        }
        return BitmapFactory.decodeFile(path, opts)
    }

    private fun decodeSampledResource(resId: Int, reqSize: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeResource(resources, resId, bounds)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, reqSize)
        }
        return BitmapFactory.decodeResource(resources, resId, opts)
    }

    private fun computeSampleSize(width: Int, height: Int, reqSize: Int): Int {
        var sample = 1
        if (width > reqSize || height > reqSize) {
            val halfW = width / 2
            val halfH = height / 2
            while ((halfW / sample) >= reqSize && (halfH / sample) >= reqSize) {
                sample *= 2
            }
        }
        return sample.coerceAtLeast(1)
    }

    private fun buildMediaNotification(
        snapshot: MediaSessionSnapshot,
        artBitmap: Bitmap?,
        session: MediaSession
    ): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            10,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val isPlaying = snapshot.transportState == TransportState.PLAYING ||
            snapshot.transportState == TransportState.TRANSITIONING

        val prevAction = buildServiceAction(R.drawable.ic_notif_prev, "Previous", ACTION_PREV, 11)
        val playPauseAction = buildServiceAction(
            iconRes = if (isPlaying) R.drawable.ic_notif_pause else R.drawable.ic_notif_play,
            label = if (isPlaying) "Pause" else "Play",
            action = ACTION_PLAY_PAUSE,
            requestCode = 12
        )
        val nextAction = buildServiceAction(R.drawable.ic_notif_next, "Next", ACTION_NEXT, 13)

        val stopPending = PendingIntent.getService(
            this,
            16,
            Intent(this, MediaPlaybackService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val mediaStyle = Notification.MediaStyle()
            .setMediaSession(session.sessionToken)
            .setShowActionsInCompactView(0, 1, 2)

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        val subtitle = if (snapshot.album.isNotBlank() && snapshot.album != "Local Library") {
            "${snapshot.artist} · ${snapshot.album}"
        } else {
            snapshot.artist
        }

        builder
            .setSmallIcon(R.drawable.ic_notif_cast)
            .setContentTitle(snapshot.title)
            .setContentText(subtitle)
            .setContentIntent(openPending)
            .setDeleteIntent(stopPending)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setOngoing(isPlaying)
            .setStyle(mediaStyle)
            .addAction(prevAction)
            .addAction(playPauseAction)
            .addAction(nextAction)

        if (artBitmap != null) {
            builder.setLargeIcon(artBitmap)
        }

        return builder.build()
    }

    private fun buildServiceAction(
        iconRes: Int,
        label: String,
        action: String,
        requestCode: Int
    ): Notification.Action {
        val intent = Intent(this, MediaPlaybackService::class.java).apply {
            this.action = action
        }
        val pending = PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Action.Builder(
            Icon.createWithResource(this, iconRes),
            label,
            pending
        ).build()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld != true) {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AudioDeck::PlaybackWakeLock")?.apply {
                setReferenceCounted(false)
                acquire(6 * 60 * 60 * 1000L)
            }
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val CHANNEL_ID = "audiodeck_playback_channel"
        private const val NOTIFICATION_ID = 4829

        private const val ACTION_START_SESSION = "com.example.playback.START_SESSION"
        private const val ACTION_PLAY_PAUSE = "com.example.playback.PLAY_PAUSE"
        private const val ACTION_NEXT = "com.example.playback.NEXT"
        private const val ACTION_PREV = "com.example.playback.PREV"
        private const val ACTION_STOP = "com.example.playback.STOP"

        @Volatile
        private var isServiceRunning = false

        @Volatile
        var isSonosRemoteActive: Boolean = false

        private val currentSnapshot = MutableStateFlow<MediaSessionSnapshot?>(null)

        private val _controlCommands = MutableSharedFlow<MediaControlCommand>(extraBufferCapacity = 16)
        val controlCommands: SharedFlow<MediaControlCommand> = _controlCommands.asSharedFlow()

        fun hasCommandCollectors(): Boolean = _controlCommands.subscriptionCount.value > 0

        fun dispatchControlCommand(command: MediaControlCommand): Boolean {
            if (!hasCommandCollectors()) return false
            return _controlCommands.tryEmit(command)
        }

        fun startOrUpdate(context: Context, snapshot: MediaSessionSnapshot) {
            currentSnapshot.value = snapshot
            if (!isServiceRunning) {
                val intent = Intent(context, MediaPlaybackService::class.java).apply {
                    action = ACTION_START_SESSION
                }
                runCatching {
                    ContextCompat.startForegroundService(context, intent)
                }
            }
        }

        fun updateIfRunning(snapshot: MediaSessionSnapshot) {
            if (isServiceRunning) {
                currentSnapshot.value = snapshot
            }
        }

        fun stop(context: Context) {
            currentSnapshot.value = null
            if (isServiceRunning) {
                val intent = Intent(context, MediaPlaybackService::class.java).apply {
                    action = ACTION_STOP
                }
                runCatching {
                    context.stopService(intent)
                }
            }
        }
    }
}
