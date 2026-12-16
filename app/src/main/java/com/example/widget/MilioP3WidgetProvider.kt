package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.view.View
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.model.TransportState
import com.example.playback.MediaControlCommand
import com.example.playback.MediaPlaybackService
import com.example.ui.theme.DEFAULT_HIGHLIGHT_COLOR_ARGB
import java.io.File
import java.util.concurrent.Executors

data class WidgetPlaybackState(
    val hasTrack: Boolean = false,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val albumArtPath: String? = null,
    val isPlaying: Boolean = false,
    val isTransitioning: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val highlightColorArgb: Int = DEFAULT_HIGHLIGHT_COLOR_ARGB
)

class MilioP3WidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        if (appWidgetIds.isEmpty()) return
        val appContext = context.applicationContext
        val state = readPersistedState(appContext)
        updateWidgetsAsync(appContext, appWidgetManager, appWidgetIds, state)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        val appContext = context.applicationContext
        when (action) {
            ACTION_WIDGET_PLAY_PAUSE -> handleTransportAction(
                context = appContext,
                command = MediaControlCommand.TogglePlayPause,
                fallbackExtra = EXTRA_WIDGET_AUTO_TOGGLE_PLAY
            )
            ACTION_WIDGET_NEXT -> handleTransportAction(
                context = appContext,
                command = MediaControlCommand.SkipNext,
                fallbackExtra = EXTRA_WIDGET_OPEN_NOW_PLAYING
            )
            ACTION_WIDGET_PREV -> handleTransportAction(
                context = appContext,
                command = MediaControlCommand.SkipPrevious,
                fallbackExtra = EXTRA_WIDGET_OPEN_NOW_PLAYING
            )
        }
    }

    private fun handleTransportAction(
        context: Context,
        command: MediaControlCommand,
        fallbackExtra: String
    ) {
        if (MediaPlaybackService.dispatchControlCommand(command)) {
            return
        }
        // App process is cold or not actively collecting commands — open MainActivity gracefully
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(fallbackExtra, true)
        }
        runCatching { context.startActivity(launchIntent) }
    }

    companion object {
        const val EXTRA_WIDGET_OPEN_NOW_PLAYING = "com.example.widget.EXTRA_OPEN_NOW_PLAYING"
        const val EXTRA_WIDGET_AUTO_TOGGLE_PLAY = "com.example.widget.EXTRA_AUTO_TOGGLE_PLAY"

        private const val ACTION_WIDGET_PLAY_PAUSE = "com.example.widget.ACTION_PLAY_PAUSE"
        private const val ACTION_WIDGET_NEXT = "com.example.widget.ACTION_NEXT"
        private const val ACTION_WIDGET_PREV = "com.example.widget.ACTION_PREV"

        private const val PREFS_NAME = "miliop3_widget_state"
        private const val KEY_HAS_TRACK = "has_track"
        private const val KEY_TITLE = "title"
        private const val KEY_ARTIST = "artist"
        private const val KEY_ALBUM = "album"
        private const val KEY_ART_PATH = "art_path"
        private const val KEY_IS_PLAYING = "is_playing"
        private const val KEY_IS_TRANSITIONING = "is_transitioning"
        private const val KEY_POSITION_MS = "position_ms"
        private const val KEY_DURATION_MS = "duration_ms"
        private const val KEY_HIGHLIGHT_ARGB = "highlight_argb"

        private val widgetExecutor = Executors.newSingleThreadExecutor()

        @Volatile
        private var cachedArtKey: String? = null

        @Volatile
        private var cachedArtBitmap: Bitmap? = null

        fun syncFromPlayer(
            context: Context,
            title: String?,
            artist: String?,
            album: String?,
            albumArtPath: String?,
            transportState: TransportState,
            positionMs: Long,
            durationMs: Long,
            highlightColorArgb: Int
        ) {
            val appContext = context.applicationContext
            val hasTrack = !title.isNullOrBlank()
            val state = WidgetPlaybackState(
                hasTrack = hasTrack,
                title = title.orEmpty(),
                artist = artist.orEmpty(),
                album = album.orEmpty(),
                albumArtPath = albumArtPath,
                isPlaying = transportState == TransportState.PLAYING,
                isTransitioning = transportState == TransportState.TRANSITIONING,
                positionMs = positionMs.coerceAtLeast(0L),
                durationMs = durationMs.coerceAtLeast(0L),
                highlightColorArgb = highlightColorArgb
            )
            persistState(appContext, state)

            val manager = AppWidgetManager.getInstance(appContext)
            val component = ComponentName(appContext, MilioP3WidgetProvider::class.java)
            val widgetIds = manager.getAppWidgetIds(component)
            if (widgetIds.isEmpty()) return

            updateWidgetsAsync(appContext, manager, widgetIds, state)
        }

        private fun persistState(context: Context, state: WidgetPlaybackState) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_HAS_TRACK, state.hasTrack)
                .putString(KEY_TITLE, state.title)
                .putString(KEY_ARTIST, state.artist)
                .putString(KEY_ALBUM, state.album)
                .putString(KEY_ART_PATH, state.albumArtPath)
                .putBoolean(KEY_IS_PLAYING, state.isPlaying)
                .putBoolean(KEY_IS_TRANSITIONING, state.isTransitioning)
                .putLong(KEY_POSITION_MS, state.positionMs)
                .putLong(KEY_DURATION_MS, state.durationMs)
                .putInt(KEY_HIGHLIGHT_ARGB, state.highlightColorArgb)
                .apply()
        }

        private fun readPersistedState(context: Context): WidgetPlaybackState {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return WidgetPlaybackState(
                hasTrack = prefs.getBoolean(KEY_HAS_TRACK, false),
                title = prefs.getString(KEY_TITLE, "").orEmpty(),
                artist = prefs.getString(KEY_ARTIST, "").orEmpty(),
                album = prefs.getString(KEY_ALBUM, "").orEmpty(),
                albumArtPath = prefs.getString(KEY_ART_PATH, null),
                isPlaying = prefs.getBoolean(KEY_IS_PLAYING, false),
                isTransitioning = prefs.getBoolean(KEY_IS_TRANSITIONING, false),
                positionMs = prefs.getLong(KEY_POSITION_MS, 0L),
                durationMs = prefs.getLong(KEY_DURATION_MS, 0L),
                highlightColorArgb = prefs.getInt(KEY_HIGHLIGHT_ARGB, DEFAULT_HIGHLIGHT_COLOR_ARGB)
            )
        }

        private fun updateWidgetsAsync(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetIds: IntArray,
            state: WidgetPlaybackState
        ) {
            widgetExecutor.execute {
                val views = buildRemoteViews(context, state)
                for (widgetId in appWidgetIds) {
                    runCatching { appWidgetManager.updateAppWidget(widgetId, views) }
                }
            }
        }

        private fun buildRemoteViews(
            context: Context,
            state: WidgetPlaybackState
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_miliop3_player)

            val accentColor = state.highlightColorArgb
            val labelAccentColor = liftAccentForLegibility(accentColor)
            views.setInt(R.id.widget_accent_bar, "setBackgroundColor", accentColor)
            views.setTextColor(R.id.widget_status_label, labelAccentColor)

            if (state.hasTrack) {
                val kicker = when {
                    state.isPlaying -> "NOW PLAYING"
                    state.isTransitioning -> "LOADING TRACK"
                    else -> "PAUSED · MILIOP3"
                }
                val subtitle = if (state.album.isNotBlank() && state.album != "Local Library") {
                    "${state.artist} · ${state.album}"
                } else {
                    state.artist.ifBlank { context.getString(R.string.widget_idle_subtitle) }
                }
                views.setTextViewText(R.id.widget_status_label, kicker)
                views.setTextViewText(R.id.widget_track_title, state.title)
                views.setTextViewText(R.id.widget_track_subtitle, subtitle)

                val artwork = loadWidgetArtwork(context, state.albumArtPath, fallbackToAppIcon = false)
                if (artwork != null) {
                    views.setImageViewBitmap(R.id.widget_album_art, artwork)
                } else {
                    views.setImageViewResource(R.id.widget_album_art, R.drawable.ic_miliop3_app_icon)
                }

                val isPlayActive = state.isPlaying || state.isTransitioning
                views.setImageViewResource(
                    R.id.widget_btn_play_pause,
                    if (isPlayActive) R.drawable.ic_notif_pause else R.drawable.ic_notif_play
                )
                views.setContentDescription(
                    R.id.widget_btn_play_pause,
                    context.getString(if (isPlayActive) R.string.cd_pause else R.string.cd_play)
                )

                val progressPermille = if (state.durationMs > 0L) {
                    ((state.positionMs.toDouble() / state.durationMs.toDouble()) * 1000.0)
                        .toInt()
                        .coerceIn(0, 1000)
                } else {
                    0
                }
                views.setViewVisibility(R.id.widget_progress, View.VISIBLE)
                views.setProgressBar(R.id.widget_progress, 1000, progressPermille, false)
            } else {
                views.setTextViewText(R.id.widget_status_label, context.getString(R.string.widget_idle_kicker))
                views.setTextViewText(R.id.widget_track_title, context.getString(R.string.widget_idle_title))
                views.setTextViewText(R.id.widget_track_subtitle, context.getString(R.string.widget_idle_subtitle))

                val iconBitmap = loadWidgetArtwork(context, null, fallbackToAppIcon = true)
                if (iconBitmap != null) {
                    views.setImageViewBitmap(R.id.widget_album_art, iconBitmap)
                } else {
                    views.setImageViewResource(R.id.widget_album_art, R.drawable.ic_miliop3_app_icon)
                }

                views.setImageViewResource(R.id.widget_btn_play_pause, R.drawable.ic_notif_play)
                views.setContentDescription(R.id.widget_btn_play_pause, context.getString(R.string.cd_play))
                views.setViewVisibility(R.id.widget_progress, View.INVISIBLE)
            }

            // Open app (and Now Playing if a track is loaded) when tapping cover or track metadata
            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_WIDGET_OPEN_NOW_PLAYING, state.hasTrack)
            }
            val openAppPending = PendingIntent.getActivity(
                context,
                401,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_album_art, openAppPending)
            views.setOnClickPendingIntent(R.id.widget_text_area, openAppPending)

            // Transport controls
            views.setOnClickPendingIntent(
                R.id.widget_btn_prev,
                buildBroadcastPendingIntent(context, ACTION_WIDGET_PREV, 402)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_play_pause,
                buildBroadcastPendingIntent(context, ACTION_WIDGET_PLAY_PAUSE, 403)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_next,
                buildBroadcastPendingIntent(context, ACTION_WIDGET_NEXT, 404)
            )

            return views
        }

        private fun buildBroadcastPendingIntent(
            context: Context,
            action: String,
            requestCode: Int
        ): PendingIntent {
            val intent = Intent(context, MilioP3WidgetProvider::class.java).apply {
                this.action = action
            }
            return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        /**
         * Slightly lifts dark half-brightness accents for tiny uppercase widget status text
         * so it remains legible over the dark obsidian card while preserving the exact hue.
         */
        private fun liftAccentForLegibility(argb: Int): Int {
            val r = Color.red(argb)
            val g = Color.green(argb)
            val b = Color.blue(argb)
            val liftedR = (r + ((240 - r) * 0.34f)).toInt().coerceIn(0, 255)
            val liftedG = (g + ((244 - g) * 0.34f)).toInt().coerceIn(0, 255)
            val liftedB = (b + ((250 - b) * 0.34f)).toInt().coerceIn(0, 255)
            return Color.rgb(liftedR, liftedG, liftedB)
        }

        private fun loadWidgetArtwork(
            context: Context,
            artPath: String?,
            fallbackToAppIcon: Boolean
        ): Bitmap? {
            val cacheKey = when {
                !artPath.isNullOrBlank() -> "file:$artPath"
                fallbackToAppIcon -> "res:app_icon"
                else -> "res:fallback_vinyl"
            }
            val existing = cachedArtBitmap
            if (cachedArtKey == cacheKey && existing != null && !existing.isRecycled) {
                return existing
            }

            val raw = runCatching {
                when {
                    !artPath.isNullOrBlank() && File(artPath).exists() -> decodeSampledFile(artPath, 192)
                    fallbackToAppIcon -> decodeSampledResource(context, R.drawable.ic_miliop3_app_icon, 192)
                    else -> decodeSampledResource(context, R.drawable.img_album_fallback_1797030734400, 192)
                }
            }.getOrNull() ?: return null

            val rounded = cropSquareRounded(raw, targetPx = 162, cornerRadiusPx = 10f)
            if (rounded !== raw) {
                raw.recycle()
            }
            cachedArtKey = cacheKey
            cachedArtBitmap = rounded
            return rounded
        }

        private fun cropSquareRounded(source: Bitmap, targetPx: Int, cornerRadiusPx: Float): Bitmap {
            val out = Bitmap.createBitmap(targetPx, targetPx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val rectF = RectF(0f, 0f, targetPx.toFloat(), targetPx.toFloat())
            canvas.drawRoundRect(rectF, cornerRadiusPx, cornerRadiusPx, paint)

            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            val side = minOf(source.width, source.height)
            val srcLeft = (source.width - side) / 2
            val srcTop = (source.height - side) / 2
            val srcRect = Rect(srcLeft, srcTop, srcLeft + side, srcTop + side)
            val dstRect = Rect(0, 0, targetPx, targetPx)
            canvas.drawBitmap(source, srcRect, dstRect, paint)
            return out
        }

        private fun decodeSampledFile(path: String, reqSize: Int): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, reqSize)
            }
            return BitmapFactory.decodeFile(path, opts)
        }

        private fun decodeSampledResource(context: Context, resId: Int, reqSize: Int): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeResource(context.resources, resId, bounds)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, reqSize)
            }
            return BitmapFactory.decodeResource(context.resources, resId, opts)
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
    }
}
