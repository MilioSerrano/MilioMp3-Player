package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.LocalTrack
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

fun isIronMaidenArtist(artist: String?): Boolean {
    return artist?.trim()?.contains("iron maiden", ignoreCase = true) == true
}

data class MaidenTrackInsight(
    val eraTitle: String,
    val eddieForm: String,
    val songSpotlight: String,
    val liveShout: String
)

object IronMaidenLoreCatalog {
    private val stageShouts = listOf(
        "UP THE IRONS!",
        "SCREAM FOR ME!",
        "SIX SIX SIX — THE NUMBER OF THE BEAST!",
        "FEAR OF THE DARK!",
        "EDDIE LIVES!"
    )

    fun shoutForPulse(pulseCount: Int): String {
        return stageShouts[pulseCount.mod(stageShouts.size)]
    }

    fun insightFor(track: LocalTrack): MaidenTrackInsight {
        val title = track.title.lowercase()
        val album = track.album.lowercase()
        val year = track.year

        val eraAndEddie: Pair<String, String> = when {
            album.contains("iron maiden") || year == 1980 ->
                "Di'Anno Era · 1980" to "Punk Alley Eddie"
            album.contains("killers") || year == 1981 ->
                "Di'Anno Era · 1981" to "Hatchet Killers Eddie"
            album.contains("number of the beast") || year == 1982 ->
                "Golden Era · 1982" to "Puppetmaster Eddie"
            album.contains("piece of mind") || year == 1983 ->
                "Golden Era · 1983" to "Asylum Lobotomy Eddie"
            album.contains("powerslave") || year == 1984 ->
                "Golden Era · 1984" to "Pharaoh Monument Eddie"
            album.contains("live after death") || year == 1985 ->
                "World Slavery Tour · 1985" to "Lightning Graveyard Eddie"
            album.contains("somewhere in time") || year == 1986 ->
                "Synth-Metal Era · 1986" to "Cyborg Bounty Hunter Eddie"
            album.contains("seventh son") || year == 1988 ->
                "Golden Era · 1988" to "Clairvoyant Ice Eddie"
            album.contains("no prayer") || year == 1990 ->
                "90s Heavy Era · 1990" to "Grave-Risen Eddie"
            album.contains("fear of the dark") || year == 1992 ->
                "90s Heavy Era · 1992" to "Tree-Spirit Eddie"
            album.contains("x factor") || album.contains("virtual xi") || year in 1995..1998 ->
                "Blaze Bayley Era" to "Cyber-Chair Eddie"
            album.contains("brave new world") || year == 2000 ->
                "Six-Piece Reunion · 2000" to "Wicker Cloud Eddie"
            album.contains("dance of death") || album.contains("matter of life") || year in 2003..2006 ->
                "Reunion Era · 2003–2006" to "Reaper & Tank Eddie"
            album.contains("final frontier") || year == 2010 ->
                "Modern Prog Era · 2010" to "Alien Frontier Eddie"
            album.contains("book of souls") || year == 2015 ->
                "Modern Prog Era · 2015" to "Mayan Shaman Eddie"
            album.contains("senjutsu") || year == 2021 ->
                "Modern Prog Era · 2021" to "Samurai Shogun Eddie"
            else ->
                "Up The Irons Archive" to "Classic Stage Eddie"
        }

        val spotlight: String = when {
            title.contains("transylvania") ->
                "Steve Harris's ferocious 1980 instrumental showcase—twin guitars by Dave Murray and Dennis Stratton trade rapid-fire melodies without a single vocal line."
            title.contains("revelations") ->
                "Written solo by Bruce Dickinson for Piece of Mind (1983), opening with G.K. Chesterton's hymn before locking into a heavy, theatrical mid-tempo stomp."
            title.contains("run silent") ->
                "Inspired by the 1958 submarine warfare film, this No Prayer for the Dying (1990) deep cut pairs Steve Harris's creeping bass tension with Janick Gers's debut album riffs."
            title.contains("trooper") ->
                "Anchored by Steve Harris's signature galloping bassline and Adrian Smith/Dave Murray's harmonized twin-guitar charge inspired by the Charge of the Light Brigade."
            title.contains("hallowed") ->
                "Widely hailed as Iron Maiden's crowning live epic—a dramatic progression from solemn bells to a soaring dual-lead finale."
            title.contains("aces high") ->
                "Blistering Battle of Britain opener from Powerslave (1984), traditionally prefaced live by Winston Churchill's iconic 1940 speech."
            title.contains("fear of the dark") ->
                "One of metal's loudest arena sing-alongs—shifting from haunting clean arpeggios into an explosive crowd-chanted gallop."
            title.contains("number of the beast") ->
                "Opens with Barry Clayton's chilling Revelation narration before Bruce Dickinson's legendary 14-second scream ignites the riff."
            title.contains("run to the hills") ->
                "The breakout 1982 single built on Nicko/Clive's thunderous tom gallop and one of rock's most recognizable choruses."
            title.contains("2 minutes") || title.contains("two minutes") ->
                "Adrian Smith and Bruce Dickinson's Cold War anthem inspired by the Doomsday Clock ticking toward nuclear midnight."
            title.contains("wasted years") ->
                "Adrian Smith's shimmering, synth-guitar opener from Somewhere in Time (1986) reflecting on life on the World Slavery Tour."
            title.contains("phantom") ->
                "Steve Harris's 7-minute prog-metal blueprint from 1980—packed with tempo twists and the iconic interlocking guitar breakdown."
            title.contains("powerslave") ->
                "Egyptian-scale riffs and mournful harmonic leads cast Bruce Dickinson as a pharaoh confronting mortality."
            title.contains("rime of the ancient") ->
                "Iron Maiden's 13-minute Coleridge masterpiece—from creaking ship-hull ambience to a towering dual-guitar climax."
            title.contains("flight of icarus") ->
                "The band's first US rock radio hit—a swaggering mid-tempo myth retelling from Piece of Mind (1983)."
            title.contains("wrathchild") ->
                "Raw East London bass-first swagger from Killers (1981), anchored by Steve Harris's unmistakable clanking P-Bass intro."
            else ->
                "East London twin-guitar firepower & Steve Harris's relentless galloping bass—crafted for maximum volume in Eddie's crimson stage deck."
        }

        val shout = when {
            title.contains("transylvania") -> "EAST LONDON 1980 — UP THE IRONS!"
            title.contains("revelations") -> "PIECE OF MIND — SCREAM FOR ME!"
            title.contains("run silent") -> "DIVE DEEP — UP THE IRONS!"
            else -> "UP THE IRONS!"
        }

        return MaidenTrackInsight(
            eraTitle = eraAndEddie.first,
            eddieForm = eraAndEddie.second,
            songSpotlight = spotlight,
            liveShout = shout
        )
    }
}

/**
 * Animated crimson arena spotlights & electric pulse layered over the Now Playing backdrop
 * whenever an Iron Maiden track is active.
 */
@Composable
fun IronMaidenStageBackdropOverlay(
    isPlaying: Boolean,
    lightningFlashProgress: Float,
    modifier: Modifier = Modifier
) {
    val primaryCrimson = MaterialTheme.colorScheme.primary
    val stageGold = MaterialTheme.colorScheme.tertiary

    val activeLevel by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0.25f,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "maiden_stage_active_level"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "maiden_stage_lights")
    val sweepPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "maiden_stage_sweep"
    )
    val emberPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "maiden_ember_pulse"
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        // Left & right sweeping crimson stage beams from top truss
        val leftBeamTargetX = w * (0.34f + 0.16f * sin(sweepPhase))
        val rightBeamTargetX = w * (0.66f + 0.16f * cos(sweepPhase * 1.1f))
        val beamAlpha = (0.14f + 0.08f * ((sin(emberPhase) + 1f) * 0.5f)) * activeLevel

        val leftPath = Path().apply {
            moveTo(w * 0.08f, 0f)
            lineTo(w * 0.22f, 0f)
            lineTo(leftBeamTargetX + w * 0.22f, h * 0.72f)
            lineTo(leftBeamTargetX - w * 0.18f, h * 0.72f)
            close()
        }
        drawPath(
            path = leftPath,
            brush = Brush.verticalGradient(
                0.0f to primaryCrimson.copy(alpha = beamAlpha),
                0.65f to primaryCrimson.copy(alpha = beamAlpha * 0.35f),
                1.0f to Color.Transparent,
                startY = 0f,
                endY = h * 0.72f
            )
        )

        val rightPath = Path().apply {
            moveTo(w * 0.78f, 0f)
            lineTo(w * 0.92f, 0f)
            lineTo(rightBeamTargetX + w * 0.18f, h * 0.72f)
            lineTo(rightBeamTargetX - w * 0.22f, h * 0.72f)
            close()
        }
        drawPath(
            path = rightPath,
            brush = Brush.verticalGradient(
                0.0f to primaryCrimson.copy(alpha = beamAlpha * 0.9f),
                0.65f to stageGold.copy(alpha = beamAlpha * 0.24f),
                1.0f to Color.Transparent,
                startY = 0f,
                endY = h * 0.72f
            )
        )

        // Subtle crimson glow halo behind the upper-center album art deck
        drawCircle(
            brush = Brush.radialGradient(
                0.0f to primaryCrimson.copy(alpha = 0.20f * activeLevel),
                0.6f to primaryCrimson.copy(alpha = 0.06f * activeLevel),
                1.0f to Color.Transparent,
                center = Offset(w * 0.5f, h * 0.32f),
                radius = w * 0.72f
            ),
            radius = w * 0.72f,
            center = Offset(w * 0.5f, h * 0.32f)
        )

        // Interactive "UP THE IRONS!" lightning flash pulse when logo is tapped
        if (lightningFlashProgress > 0.01f) {
            drawRect(
                brush = Brush.radialGradient(
                    0.0f to primaryCrimson.copy(alpha = 0.42f * lightningFlashProgress),
                    0.7f to primaryCrimson.copy(alpha = 0.16f * lightningFlashProgress),
                    1.0f to Color.Transparent,
                    center = Offset(w * 0.5f, h * 0.35f),
                    radius = maxOf(w, h) * 0.85f
                )
            )
        }
    }
}

/**
 * Dedicated Iron Maiden tribute hub banner shown inside the Iron Maiden artist view,
 * featuring the official logo, Chronological Era Play, and Encore Setlist.
 */
@Composable
fun IronMaidenArtistHubBanner(
    trackCount: Int,
    albumCount: Int,
    logoPath: String? = null,
    isFavorite: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
    onPlayChronological: () -> Unit,
    onPlayEncoreSetlist: () -> Unit,
    modifier: Modifier = Modifier
) {
    var shoutPulseCount by remember { mutableIntStateOf(0) }
    var activeShout by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(shoutPulseCount) {
        if (shoutPulseCount > 0) {
            activeShout = IronMaidenLoreCatalog.shoutForPulse(shoutPulseCount - 1)
            delay(2200L)
            activeShout = null
        }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("iron_maiden_artist_hub_banner")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0.0f to MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
                        0.55f to MaterialTheme.colorScheme.surfaceContainer,
                        1.0f to MaterialTheme.colorScheme.surfaceContainerLow
                    )
                )
                .padding(14.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { shoutPulseCount++ }
                            .padding(vertical = 4.dp)
                            .testTag("iron_maiden_hub_logo_button"),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        ArtistWordmarkOrTitle(
                            artistName = "Iron Maiden",
                            logoPath = logoPath,
                            logoHeight = 44.dp,
                            maxLogoWidth = 260.dp,
                            textStyle = MaterialTheme.typography.headlineSmall,
                            textColor = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        onToggleFavorite?.let { toggleFav ->
                            IconButton(
                                onClick = toggleFav,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("iron_maiden_artist_favorite_button")
                            ) {
                                Icon(
                                    imageVector = if (isFavorite) {
                                        MetalHornsIcons.Filled
                                    } else {
                                        MetalHornsIcons.Outlined
                                    },
                                    contentDescription = stringResource(
                                        if (isFavorite) R.string.cd_favorite_remove
                                        else R.string.cd_favorite_add
                                    ),
                                    tint = if (isFavorite) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }

                        Surface(
                            onClick = { shoutPulseCount++ },
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("iron_maiden_up_the_irons_badge")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Bolt,
                                    contentDescription = stringResource(R.string.cd_up_the_irons),
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "UP THE IRONS",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = activeShout != null,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Text(
                        text = activeShout.orEmpty(),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }

                Text(
                    text = "$albumCount ${if (albumCount == 1) "ALBUM" else "ALBUMS"} · $trackCount ${if (trackCount == 1) "TRACK" else "TRACKS"} · EDWARDS STAGE MODE",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Special Playback Modes for Iron Maiden
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onPlayChronological,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minWidth = 1.dp, minHeight = 40.dp)
                            .testTag("iron_maiden_chronological_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.History,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Era Play",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1
                        )
                    }

                    OutlinedButton(
                        onClick = onPlayEncoreSetlist,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(0.85.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minWidth = 1.dp, minHeight = 40.dp)
                            .testTag("iron_maiden_encore_setlist_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Shuffle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Encore Setlist",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * Interactive "Eddie's Vault" lore & stage pulse panel displayed on Now Playing whenever
 * an Iron Maiden track is spinning.
 */
@Composable
fun IronMaidenNowPlayingPanel(
    track: LocalTrack,
    onTriggerStagePulse: () -> Unit,
    modifier: Modifier = Modifier
) {
    val insight = remember(track.id, track.title, track.album, track.year) {
        IronMaidenLoreCatalog.insightFor(track)
    }
    var isExpanded by remember { mutableStateOf(true) }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.80f),
        border = BorderStroke(0.9.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.58f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("iron_maiden_now_playing_panel")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { isExpanded = !isExpanded }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Bolt,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "EDDIE'S VAULT · ${insight.eraTitle.uppercase()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Icon(
                    imageVector = if (isExpanded) {
                        Icons.Filled.KeyboardArrowUp
                    } else {
                        Icons.Filled.KeyboardArrowDown
                    },
                    contentDescription = if (isExpanded) "Collapse Eddie's Vault" else "Expand Eddie's Vault",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }

            AnimatedVisibility(
                visible = isExpanded,
                enter = expandVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                exit = shrinkVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                            border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = "EDDIE: ${insight.eddieForm.uppercase()}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }

                        Surface(
                            onClick = onTriggerStagePulse,
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                            modifier = Modifier.testTag("now_playing_up_the_irons_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Bolt,
                                    contentDescription = stringResource(R.string.cd_up_the_irons),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = "UP THE IRONS",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    Text(
                        text = insight.songSpotlight,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f)
                    )
                }
            }
        }
    }
}
