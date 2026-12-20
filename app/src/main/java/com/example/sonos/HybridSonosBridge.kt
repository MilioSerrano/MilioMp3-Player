package com.example.sonos

import android.util.Log
import com.example.model.LocalTrack
import com.example.model.TransportState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.abs

/**
 * Coordinates unified playback across Sonos S1 speakers, Sonos S2 speakers, or a Hybrid S1 + S2
 * cross-generation group!
 *
 * - Same-generation speakers are grouped natively via `x-rincon:<coordinatorId>` for hardware sync.
 * - When speakers from BOTH S1 and S2 are selected, this bridge streams the exact same
 *   [LocalHttpAudioServer] URL to both the S1 coordinator and S2 coordinator in parallel, applies
 *   the user's tunable S1 <-> S2 start offset, mirrors all transport/seek/volume commands across
 *   both households, and monitors drift to keep S1 and S2 aligned seamlessly.
 */
class HybridSonosBridge(
    private val soapClient: SonosSoapClient,
    private val audioServer: LocalHttpAudioServer
) {
    private val tag = "HybridSonosBridge"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val commandMutex = Mutex()

    private val _snapshot = MutableStateFlow(SonosBridgeSnapshot())
    val snapshot: StateFlow<SonosBridgeSnapshot> = _snapshot.asStateFlow()

    private val _trackCompleted = MutableSharedFlow<Unit>(extraBufferCapacity = 2)
    val trackCompleted: SharedFlow<Unit> = _trackCompleted.asSharedFlow()

    private val _bridgeErrors = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val bridgeErrors: SharedFlow<String> = _bridgeErrors.asSharedFlow()

    private var activeSpeakers: List<SonosSpeaker> = emptyList()
    private var s1Coordinator: SonosSpeaker? = null
    private var s2Coordinator: SonosSpeaker? = null
    private var activeStreamUrl: String? = null
    private var currentTrack: LocalTrack? = null
    private var hybridSyncOffsetMs: Int = 0
    private var hasObservedPlayingOnCurrentTrack = false
    private var lastObservedPositionMs = 0L
    private var lastDriftCorrectionTimeMs = 0L
    private var pollingJob: Job? = null

    private fun activeCoordinators(): List<SonosSpeaker> =
        listOfNotNull(s1Coordinator, s2Coordinator)

    fun hasLoadedMedia(): Boolean = currentTrack != null && activeCoordinators().isNotEmpty()

    fun setHybridSyncOffsetMs(offsetMs: Int) {
        hybridSyncOffsetMs = offsetMs.coerceIn(-500, 500)
    }

    /**
     * Reconfigures native S1 & S2 groups for the newly selected speaker set.
     * Returns true if at least one coordinator is ready.
     */
    suspend fun configureGroup(selectedSpeakers: List<SonosSpeaker>): Boolean = commandMutex.withLock {
        if (selectedSpeakers.isEmpty()) {
            stopInternal()
            activeSpeakers = emptyList()
            s1Coordinator = null
            s2Coordinator = null
            updateBridgeMetadata()
            return@withLock false
        }

        val s1List = selectedSpeakers.filter { it.generation == SonosGeneration.S1 }
        val s2List = selectedSpeakers.filter { it.generation == SonosGeneration.S2 }

        val newS1Coord = s1List.firstOrNull { it.id == s1Coordinator?.id }
            ?: s1List.firstOrNull { it.coordinatorId == it.id }
            ?: s1List.firstOrNull()
        val newS2Coord = s2List.firstOrNull { it.id == s2Coordinator?.id }
            ?: s2List.firstOrNull { it.coordinatorId == it.id }
            ?: s2List.firstOrNull()

        // Any previously active speakers that were deselected are ungrouped & paused cleanly
        val newIds = selectedSpeakers.map { it.id }.toSet()
        val removedSpeakers = activeSpeakers.filter { it.id !in newIds }

        coroutineScope {
            // Detach deselected speakers cleanly
            removedSpeakers.map { removed ->
                async {
                    runCatching {
                        soapClient.becomeStandaloneCoordinator(removed)
                        soapClient.pause(removed)
                    }
                }
            }.awaitAll()

            // Ensure coordinators are standalone group leaders first
            listOfNotNull(newS1Coord, newS2Coord).map { coord ->
                async {
                    if (coord.coordinatorId != coord.id) {
                        soapClient.becomeStandaloneCoordinator(coord)
                    }
                }
            }.awaitAll()

            // Bind S1 members natively to S1 coordinator, and S2 members natively to S2 coordinator
            val joinJobs = mutableListOf<kotlinx.coroutines.Deferred<Boolean>>()
            if (newS1Coord != null) {
                s1List.filter { it.id != newS1Coord.id }.forEach { member ->
                    joinJobs.add(async { soapClient.joinCoordinator(member, newS1Coord.id) })
                }
            }
            if (newS2Coord != null) {
                s2List.filter { it.id != newS2Coord.id }.forEach { member ->
                    joinJobs.add(async { soapClient.joinCoordinator(member, newS2Coord.id) })
                }
            }
            joinJobs.awaitAll()
        }

        activeSpeakers = selectedSpeakers
        s1Coordinator = newS1Coord
        s2Coordinator = newS2Coord

        val avgVol = selectedSpeakers.map { it.volumePercent }.average().toInt().coerceIn(0, 100)
        val allMuted = selectedSpeakers.all { it.isMuted }
        _snapshot.update {
            it.copy(
                masterVolumePercent = avgVol,
                isMuted = allMuted,
                isHybridS1S2Active = newS1Coord != null && newS2Coord != null,
                activeS1CoordinatorId = newS1Coord?.id,
                activeS2CoordinatorId = newS2Coord?.id
            )
        }
        true
    }

    /**
     * Streams [track] to all active Sonos coordinators (single speaker, native group, or Hybrid S1+S2).
     */
    suspend fun playTrack(
        track: LocalTrack,
        selectedSpeakers: List<SonosSpeaker>,
        startPositionMs: Long = 0L
    ): Boolean = commandMutex.withLock {
        if (selectedSpeakers.isEmpty()) {
            _bridgeErrors.tryEmit("Select at least one Sonos speaker first.")
            return@withLock false
        }

        // Reconfigure speaker groups if selection changed
        if (selectedSpeakers.map { it.id }.toSet() != activeSpeakers.map { it.id }.toSet() ||
            activeCoordinators().isEmpty()
        ) {
            val configured = configureGroupUnlocked(selectedSpeakers)
            if (!configured) return@withLock false
        }

        val primaryPeerIp = (s2Coordinator ?: s1Coordinator ?: selectedSpeakers.firstOrNull())?.ip
        // Pre-warm NAS session/URL before Sonos S1 & S2 simultaneously fetch /stream/<token>
        val nasReady = audioServer.prewarmTrack(track)
        if (!nasReady) {
            _bridgeErrors.tryEmit("Unable to reach NAS for Sonos streaming. Check NAS credentials in Settings.")
            return@withLock false
        }

        val served = audioServer.registerTrack(track, preferredPeerIp = primaryPeerIp)
        if (served == null) {
            _bridgeErrors.tryEmit("Connect to Wi-Fi so M.P3 Player can stream to your Sonos speakers.")
            return@withLock false
        }

        stopPolling()
        currentTrack = track
        activeStreamUrl = served.streamUrl
        hasObservedPlayingOnCurrentTrack = false
        lastObservedPositionMs = startPositionMs.coerceAtLeast(0L)
        lastDriftCorrectionTimeMs = System.currentTimeMillis()

        _snapshot.update {
            it.copy(
                transportState = TransportState.TRANSITIONING,
                positionMs = startPositionMs.coerceAtLeast(0L),
                durationMs = track.durationMs,
                isHybridS1S2Active = s1Coordinator != null && s2Coordinator != null,
                activeS1CoordinatorId = s1Coordinator?.id,
                activeS2CoordinatorId = s2Coordinator?.id
            )
        }

        val coordinators = activeCoordinators()
        // 1. Pre-load URI & metadata concurrently on both S1 and S2 coordinators
        val uriResults = coroutineScope {
            coordinators.map { coord ->
                async {
                    coord to soapClient.setAvTransportUri(
                        speaker = coord,
                        streamUrl = served.streamUrl,
                        track = track,
                        albumArtUrl = served.albumArtUrl,
                        mimeType = served.mimeType
                    )
                }
            }.awaitAll()
        }

        val readyCoordinators = uriResults.filter { it.second.success }.map { it.first }
        if (readyCoordinators.isEmpty()) {
            _snapshot.update { it.copy(transportState = TransportState.STOPPED) }
            val detail = uriResults.firstNotNullOfOrNull { it.second.errorSummary }
            _bridgeErrors.tryEmit(detail ?: "Unable to reach Sonos speakers on Wi-Fi. Try rescanning.")
            return@withLock false
        }

        // 2. Trigger synchronized Play across S1 and S2 (honoring user sync offset if Hybrid)
        val playResult = launchSynchronizedPlay(readyCoordinators)
        if (!playResult.first) {
            _snapshot.update { it.copy(transportState = TransportState.STOPPED) }
            _bridgeErrors.tryEmit(
                playResult.second ?: "Sonos refused playback start. Check speaker network connection."
            )
            return@withLock false
        }

        // 3. If handing off mid-track from phone, seek both coordinators cleanly
        if (startPositionMs >= 2000L) {
            delay(320L)
            coroutineScope {
                readyCoordinators.map { coord ->
                    async { soapClient.seek(coord, startPositionMs) }
                }.awaitAll()
            }
        }

        _snapshot.update {
            it.copy(
                transportState = TransportState.PLAYING,
                positionMs = startPositionMs.coerceAtLeast(0L),
                durationMs = track.durationMs
            )
        }
        startPolling()
        true
    }

    suspend fun pause() = commandMutex.withLock {
        val coords = activeCoordinators()
        if (coords.isEmpty()) return@withLock
        coroutineScope {
            coords.map { coord -> async { soapClient.pause(coord) } }.awaitAll()
        }
        _snapshot.update { it.copy(transportState = TransportState.PAUSED_PLAYBACK) }
    }

    suspend fun resume() = commandMutex.withLock {
        val coords = activeCoordinators()
        if (coords.isEmpty()) return@withLock
        val (ok, err) = launchSynchronizedPlay(coords)
        if (ok) {
            _snapshot.update { it.copy(transportState = TransportState.PLAYING) }
            startPolling()
        } else if (!err.isNullOrBlank()) {
            _bridgeErrors.tryEmit(err)
        }
    }

    suspend fun seekTo(positionMs: Long) = commandMutex.withLock {
        val coords = activeCoordinators()
        if (coords.isEmpty()) return@withLock
        val clamped = positionMs.coerceAtLeast(0L)
        coroutineScope {
            coords.map { coord -> async { soapClient.seek(coord, clamped) } }.awaitAll()
        }
        lastObservedPositionMs = clamped
        lastDriftCorrectionTimeMs = System.currentTimeMillis()
        _snapshot.update { it.copy(positionMs = clamped) }
    }

    /**
     * Re-aligns S1 and S2 immediately to the primary coordinator's live playback position.
     */
    suspend fun resyncHybridNow(): Boolean = commandMutex.withLock {
        val s1 = s1Coordinator ?: return@withLock false
        val s2 = s2Coordinator ?: return@withLock false
        val primaryPos = soapClient.getPositionSnapshot(s2)
            ?: soapClient.getPositionSnapshot(s1)
            ?: return@withLock false
        val targetPos = (primaryPos.positionMs + 400L).coerceAtLeast(0L)
        coroutineScope {
            val s2Job = async {
                if (hybridSyncOffsetMs < 0) delay(abs(hybridSyncOffsetMs).toLong())
                soapClient.seek(s2, targetPos)
            }
            val s1Job = async {
                if (hybridSyncOffsetMs > 0) delay(hybridSyncOffsetMs.toLong())
                soapClient.seek(s1, targetPos)
            }
            s2Job.await()
            s1Job.await()
        }
        lastDriftCorrectionTimeMs = System.currentTimeMillis()
        _snapshot.update { it.copy(lastDriftMs = 0L) }
        true
    }

    suspend fun stop() = commandMutex.withLock {
        stopInternal()
    }

    suspend fun setMasterVolume(percent: Int): List<SonosSpeaker> = commandMutex.withLock {
        val target = percent.coerceIn(0, 100)
        val speakers = activeSpeakers
        if (speakers.isEmpty()) return@withLock emptyList()

        val updated = coroutineScope {
            speakers.map { speaker ->
                async {
                    soapClient.setVolume(speaker, target)
                    if (target > 0 && speaker.isMuted) {
                        soapClient.setMute(speaker, false)
                    }
                    speaker.copy(volumePercent = target, isMuted = target == 0)
                }
            }.awaitAll()
        }
        activeSpeakers = updated
        _snapshot.update {
            it.copy(masterVolumePercent = target, isMuted = target == 0)
        }
        updated
    }

    suspend fun toggleMasterMute(): List<SonosSpeaker> = commandMutex.withLock {
        val speakers = activeSpeakers
        if (speakers.isEmpty()) return@withLock emptyList()
        val nextMuted = !_snapshot.value.isMuted
        val updated = coroutineScope {
            speakers.map { speaker ->
                async {
                    soapClient.setMute(speaker, nextMuted)
                    speaker.copy(isMuted = nextMuted)
                }
            }.awaitAll()
        }
        activeSpeakers = updated
        _snapshot.update { it.copy(isMuted = nextMuted) }
        updated
    }

    suspend fun setSpeakerVolume(speaker: SonosSpeaker, percent: Int): SonosSpeaker {
        val target = percent.coerceIn(0, 100)
        soapClient.setVolume(speaker, target)
        val updated = speaker.copy(volumePercent = target, isMuted = target == 0 && speaker.isMuted)
        activeSpeakers = activeSpeakers.map { if (it.id == updated.id) updated else it }
        if (activeSpeakers.isNotEmpty()) {
            val avg = activeSpeakers.map { it.volumePercent }.average().toInt().coerceIn(0, 100)
            _snapshot.update { it.copy(masterVolumePercent = avg) }
        }
        return updated
    }

    suspend fun toggleSpeakerMute(speaker: SonosSpeaker): SonosSpeaker {
        val nextMuted = !speaker.isMuted
        soapClient.setMute(speaker, nextMuted)
        val updated = speaker.copy(isMuted = nextMuted)
        activeSpeakers = activeSpeakers.map { if (it.id == updated.id) updated else it }
        if (activeSpeakers.isNotEmpty()) {
            _snapshot.update { it.copy(isMuted = activeSpeakers.all { sp -> sp.isMuted }) }
        }
        return updated
    }

    fun release() {
        stopPolling()
        audioServer.stop()
        scope.cancel()
    }

    // -------------------------------------------------------------------------
    // Internal Helpers
    // -------------------------------------------------------------------------

    private suspend fun configureGroupUnlocked(selectedSpeakers: List<SonosSpeaker>): Boolean {
        val s1List = selectedSpeakers.filter { it.generation == SonosGeneration.S1 }
        val s2List = selectedSpeakers.filter { it.generation == SonosGeneration.S2 }

        val newS1Coord = s1List.firstOrNull { it.id == s1Coordinator?.id }
            ?: s1List.firstOrNull { it.coordinatorId == it.id }
            ?: s1List.firstOrNull()
        val newS2Coord = s2List.firstOrNull { it.id == s2Coordinator?.id }
            ?: s2List.firstOrNull { it.coordinatorId == it.id }
            ?: s2List.firstOrNull()

        coroutineScope {
            listOfNotNull(newS1Coord, newS2Coord).map { coord ->
                async {
                    if (coord.coordinatorId != coord.id) {
                        soapClient.becomeStandaloneCoordinator(coord)
                    }
                }
            }.awaitAll()

            val joins = mutableListOf<kotlinx.coroutines.Deferred<Boolean>>()
            if (newS1Coord != null) {
                s1List.filter { it.id != newS1Coord.id }.forEach { member ->
                    joins.add(async { soapClient.joinCoordinator(member, newS1Coord.id) })
                }
            }
            if (newS2Coord != null) {
                s2List.filter { it.id != newS2Coord.id }.forEach { member ->
                    joins.add(async { soapClient.joinCoordinator(member, newS2Coord.id) })
                }
            }
            joins.awaitAll()
        }

        activeSpeakers = selectedSpeakers
        s1Coordinator = newS1Coord
        s2Coordinator = newS2Coord
        updateBridgeMetadata()
        return newS1Coord != null || newS2Coord != null
    }

    private suspend fun launchSynchronizedPlay(coordinators: List<SonosSpeaker>): Pair<Boolean, String?> {
        val s1 = coordinators.firstOrNull { it.generation == SonosGeneration.S1 }
        val s2 = coordinators.firstOrNull { it.generation == SonosGeneration.S2 }

        return if (s1 != null && s2 != null) {
            coroutineScope {
                val s2Job = async {
                    if (hybridSyncOffsetMs < 0) delay(abs(hybridSyncOffsetMs).toLong())
                    soapClient.play(s2)
                }
                val s1Job = async {
                    if (hybridSyncOffsetMs > 0) delay(hybridSyncOffsetMs.toLong())
                    soapClient.play(s1)
                }
                val r1 = s1Job.await()
                val r2 = s2Job.await()
                val ok = r1.success || r2.success
                val err = if (ok) null else (r1.errorSummary ?: r2.errorSummary)
                ok to err
            }
        } else {
            val single = coordinators.firstOrNull() ?: return false to null
            val res = soapClient.play(single)
            res.success to res.errorSummary
        }
    }

    private suspend fun stopInternal() {
        stopPolling()
        val coords = activeCoordinators()
        if (coords.isNotEmpty()) {
            coroutineScope {
                coords.map { coord -> async { soapClient.stop(coord) } }.awaitAll()
            }
        }
        hasObservedPlayingOnCurrentTrack = false
        lastObservedPositionMs = 0L
        _snapshot.update {
            it.copy(
                transportState = TransportState.STOPPED,
                positionMs = 0L,
                lastDriftMs = 0L
            )
        }
    }

    private fun updateBridgeMetadata() {
        val avgVol = if (activeSpeakers.isNotEmpty()) {
            activeSpeakers.map { it.volumePercent }.average().toInt().coerceIn(0, 100)
        } else {
            _snapshot.value.masterVolumePercent
        }
        _snapshot.update {
            it.copy(
                masterVolumePercent = avgVol,
                isMuted = activeSpeakers.isNotEmpty() && activeSpeakers.all { sp -> sp.isMuted },
                isHybridS1S2Active = s1Coordinator != null && s2Coordinator != null,
                activeS1CoordinatorId = s1Coordinator?.id,
                activeS2CoordinatorId = s2Coordinator?.id
            )
        }
    }

    private fun startPolling() {
        pollingJob?.cancel()
        pollingJob = scope.launch {
            var tick = 0
            while (isActive) {
                delay(1000L)
                tick++
                val primary = s2Coordinator ?: s1Coordinator ?: break
                val secondary = if (s2Coordinator != null && s1Coordinator != null) s1Coordinator else null

                val primarySnap = soapClient.getPositionSnapshot(primary) ?: continue
                val effectiveDuration = if (primarySnap.durationMs > 0L) {
                    primarySnap.durationMs
                } else {
                    currentTrack?.durationMs ?: _snapshot.value.durationMs
                }

                if (primarySnap.transportState == TransportState.PLAYING) {
                    hasObservedPlayingOnCurrentTrack = true
                    if (primarySnap.positionMs > 0L) {
                        lastObservedPositionMs = primarySnap.positionMs
                    }
                }

                // Detect natural track completion on Sonos to advance MilioP3's queue
                if (hasObservedPlayingOnCurrentTrack &&
                    primarySnap.transportState == TransportState.STOPPED &&
                    (lastObservedPositionMs >= 4000L ||
                        (effectiveDuration > 0L && lastObservedPositionMs >= effectiveDuration - 6000L))
                ) {
                    hasObservedPlayingOnCurrentTrack = false
                    _snapshot.update {
                        it.copy(
                            transportState = TransportState.STOPPED,
                            positionMs = effectiveDuration
                        )
                    }
                    _trackCompleted.tryEmit(Unit)
                    break
                }

                _snapshot.update {
                    it.copy(
                        transportState = primarySnap.transportState,
                        positionMs = primarySnap.positionMs,
                        durationMs = effectiveDuration
                    )
                }

                // Gentle S1 <-> S2 drift check every 5 seconds while both are playing
                if (secondary != null && tick % 5 == 0 && primarySnap.transportState == TransportState.PLAYING) {
                    val secSnap = soapClient.getPositionSnapshot(secondary)
                    if (secSnap != null && secSnap.transportState == TransportState.PLAYING) {
                        val driftMs = primarySnap.positionMs - secSnap.positionMs
                        _snapshot.update { it.copy(lastDriftMs = driftMs) }
                        val now = System.currentTimeMillis()
                        if (abs(driftMs) >= 1500L && now - lastDriftCorrectionTimeMs >= 15_000L) {
                            lastDriftCorrectionTimeMs = now
                            Log.d(tag, "Re-aligning S1/S2 drift (${driftMs}ms) -> seeking ${secondary.roomName}")
                            runCatching {
                                soapClient.seek(secondary, (primarySnap.positionMs + 300L).coerceAtLeast(0L))
                            }
                        }
                    }
                }
            }
        }
    }

    private fun stopPolling() {
        pollingJob?.cancel()
        pollingJob = null
    }
}
