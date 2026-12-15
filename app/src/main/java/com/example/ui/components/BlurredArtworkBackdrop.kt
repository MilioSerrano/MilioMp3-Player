package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val FALLBACK_BACKDROP_CACHE_KEY = "__fallback_backdrop__"
private const val MAX_CACHED_BACKDROPS = 16

private val blurredBackdropCacheLock = Any()
private val blurredBackdropCache = object : LinkedHashMap<String, ImageBitmap>(MAX_CACHED_BACKDROPS + 1, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean {
        return size > MAX_CACHED_BACKDROPS
    }
}

private fun backdropCacheKey(albumArtPath: String?): String {
    return albumArtPath?.takeIf { it.isNotBlank() } ?: FALLBACK_BACKDROP_CACHE_KEY
}

private fun getCachedBlurredBackdrop(albumArtPath: String?): ImageBitmap? {
    val key = backdropCacheKey(albumArtPath)
    return synchronized(blurredBackdropCacheLock) { blurredBackdropCache[key] }
}

private fun putCachedBlurredBackdrop(albumArtPath: String?, bitmap: ImageBitmap) {
    val key = backdropCacheKey(albumArtPath)
    synchronized(blurredBackdropCacheLock) {
        blurredBackdropCache[key] = bitmap
    }
}

/**
 * Pre-warms the off-thread blurred artwork bitmap so opening Now Playing renders
 * the rich backdrop immediately on Frame 0 with zero black flash or slide-up pop.
 */
suspend fun prewarmBlurredBackdrop(context: Context, albumArtPath: String?) {
    if (getCachedBlurredBackdrop(albumArtPath) != null) return
    val bitmap = withContext(Dispatchers.Default) {
        loadBlurredArtBitmap(context, albumArtPath)
    } ?: return
    putCachedBlurredBackdrop(albumArtPath, bitmap)
}

/**
 * Full-bleed blurred album artwork backdrop with a vivid, fluid dual-layer
 * ambient drift effect while playing. Pre-blurs and caches a compact bitmap off
 * the main thread so rich color pools slide and animate at full frame rate
 * without per-frame RenderEffect blur overhead or edge clipping glitches.
 */
@Composable
fun BlurredArtworkBackdrop(
    albumArtPath: String?,
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val bgVoid = MaterialTheme.colorScheme.background
    val cachedInitial = remember(albumArtPath) { getCachedBlurredBackdrop(albumArtPath) }

    val blurredBitmap by produceState<ImageBitmap?>(initialValue = cachedInitial, key1 = albumArtPath) {
        val existing = getCachedBlurredBackdrop(albumArtPath)
        if (existing != null) {
            value = existing
            return@produceState
        }
        val loaded = withContext(Dispatchers.Default) {
            loadBlurredArtBitmap(context, albumArtPath)
        }
        if (loaded != null) {
            putCachedBlurredBackdrop(albumArtPath, loaded)
            value = loaded
        }
    }

    val vividColorFilter = remember {
        ColorFilter.colorMatrix(
            ColorMatrix().apply { setToSaturation(1.38f) }
        )
    }

    val motionIntensity by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = spring(stiffness = 70f),
        label = "backdrop_motion_intensity"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "ambient_art_motion")
    val orbitAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 10500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ambient_orbit_angle"
    )
    val breathPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ambient_breath_phase"
    )

    val waveA = (sin(breathPhase) + 1f) * 0.5f
    val waveB = (cos(breathPhase) + 1f) * 0.5f

    val primaryScale = 1.24f + (0.16f * waveA * motionIntensity)
    val primaryRotation = sin(orbitAngle) * 11f * motionIntensity
    val primaryShiftX = cos(orbitAngle) * 72f * motionIntensity
    val primaryShiftY = sin(orbitAngle * 2f) * 48f * motionIntensity
    val primaryAlpha = 0.72f + (0.20f * motionIntensity)

    val secondaryScale = 1.38f + (0.22f * waveB * motionIntensity)
    val secondaryRotation = 180f - (cos(orbitAngle) * 22f * motionIntensity)
    val secondaryShiftX = -sin(orbitAngle) * 96f * motionIntensity
    val secondaryShiftY = cos(orbitAngle) * 76f * motionIntensity
    val secondaryAlpha = 0.16f + ((0.20f + 0.22f * waveB) * motionIntensity)

    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .background(bgVoid)
    ) {
        Crossfade(
            targetState = blurredBitmap,
            animationSpec = tween(durationMillis = 480),
            label = "blurred_backdrop_crossfade"
        ) { bitmap ->
            if (bitmap != null) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Base luminous pre-blurred cover layer
                    Image(
                        bitmap = bitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.High,
                        colorFilter = vividColorFilter,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = primaryScale
                                scaleY = primaryScale
                                rotationZ = primaryRotation
                                translationX = primaryShiftX
                                translationY = primaryShiftY
                                alpha = primaryAlpha
                            }
                    )

                    // Counter-drifting inverted cover veil — fluid ambient shimmer while playing
                    Image(
                        bitmap = bitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.High,
                        colorFilter = vividColorFilter,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = secondaryScale
                                scaleY = secondaryScale
                                rotationZ = secondaryRotation
                                translationX = secondaryShiftX
                                translationY = secondaryShiftY
                                alpha = secondaryAlpha
                            }
                    )
                }
            }
        }

        // Balanced contrast scrim — lets the vivid blurred cover glow through while keeping text legible
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to bgVoid.copy(alpha = 0.20f),
                        0.34f to bgVoid.copy(alpha = 0.16f),
                        0.62f to bgVoid.copy(alpha = 0.56f),
                        1.0f to bgVoid.copy(alpha = 0.84f)
                    )
                )
        )
    }
}

private fun loadBlurredArtBitmap(context: Context, albumArtPath: String?): ImageBitmap? {
    return runCatching {
        val decoded: Bitmap? = if (!albumArtPath.isNullOrBlank() && File(albumArtPath).exists()) {
            decodeSampledFile(albumArtPath, targetSize = 144)
        } else {
            decodeSampledResource(context, R.drawable.img_album_fallback_1797030734400, targetSize = 144)
        }
        val source = decoded ?: return null
        val sized = Bitmap.createScaledBitmap(source, 112, 112, true)
        if (sized !== source) {
            source.recycle()
        }
        val blurred = fastBoxBlur(sized, radius = 10, passes = 3)
        sized.recycle()
        blurred.asImageBitmap()
    }.getOrNull()
}

private fun decodeSampledFile(path: String, targetSize: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    val opts = BitmapFactory.Options().apply {
        inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, targetSize)
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    return BitmapFactory.decodeFile(path, opts)
}

private fun decodeSampledResource(context: Context, resId: Int, targetSize: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeResource(context.resources, resId, bounds)
    val opts = BitmapFactory.Options().apply {
        inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, targetSize)
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    return BitmapFactory.decodeResource(context.resources, resId, opts)
}

private fun computeSampleSize(width: Int, height: Int, targetSize: Int): Int {
    if (width <= 0 || height <= 0) return 1
    var sample = 1
    while ((width / sample) > targetSize * 2 && (height / sample) > targetSize * 2) {
        sample *= 2
    }
    return sample
}

private fun fastBoxBlur(source: Bitmap, radius: Int, passes: Int): Bitmap {
    val w = source.width
    val h = source.height
    val pixels = IntArray(w * h)
    val temp = IntArray(w * h)
    source.getPixels(pixels, 0, w, 0, 0, w, h)
    val window = radius * 2 + 1

    repeat(passes) {
        // Horizontal pass
        for (y in 0 until h) {
            val rowOffset = y * w
            var rSum = 0
            var gSum = 0
            var bSum = 0
            for (k in -radius..radius) {
                val px = pixels[rowOffset + k.coerceIn(0, w - 1)]
                rSum += (px ushr 16) and 0xFF
                gSum += (px ushr 8) and 0xFF
                bSum += px and 0xFF
            }
            for (x in 0 until w) {
                temp[rowOffset + x] = (0xFF shl 24) or
                    ((rSum / window) shl 16) or
                    ((gSum / window) shl 8) or
                    (bSum / window)
                val removePx = pixels[rowOffset + (x - radius).coerceIn(0, w - 1)]
                val addPx = pixels[rowOffset + (x + radius + 1).coerceIn(0, w - 1)]
                rSum += ((addPx ushr 16) and 0xFF) - ((removePx ushr 16) and 0xFF)
                gSum += ((addPx ushr 8) and 0xFF) - ((removePx ushr 8) and 0xFF)
                bSum += (addPx and 0xFF) - (removePx and 0xFF)
            }
        }
        // Vertical pass
        for (x in 0 until w) {
            var rSum = 0
            var gSum = 0
            var bSum = 0
            for (k in -radius..radius) {
                val px = temp[k.coerceIn(0, h - 1) * w + x]
                rSum += (px ushr 16) and 0xFF
                gSum += (px ushr 8) and 0xFF
                bSum += px and 0xFF
            }
            for (y in 0 until h) {
                pixels[y * w + x] = (0xFF shl 24) or
                    ((rSum / window) shl 16) or
                    ((gSum / window) shl 8) or
                    (bSum / window)
                val removePx = temp[(y - radius).coerceIn(0, h - 1) * w + x]
                val addPx = temp[(y + radius + 1).coerceIn(0, h - 1) * w + x]
                rSum += ((addPx ushr 16) and 0xFF) - ((removePx ushr 16) and 0xFF)
                gSum += ((addPx ushr 8) and 0xFF) - ((removePx ushr 8) and 0xFF)
                bSum += (addPx and 0xFF) - (removePx and 0xFF)
            }
        }
    }

    return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
        setPixels(pixels, 0, w, 0, 0, w, h)
    }
}
