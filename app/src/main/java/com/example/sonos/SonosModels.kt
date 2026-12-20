package com.example.sonos

import com.example.model.TransportState

enum class SonosGeneration(val badgeLabel: String) {
    S1("S1"),
    S2("S2")
}

data class SonosSpeaker(
    val id: String, // RINCON UUID (e.g. RINCON_000E58XXXXXX01400)
    val ip: String,
    val port: Int = 1400,
    val roomName: String,
    val modelName: String,
    val modelNumber: String = "",
    val softwareVersion: String = "",
    val generation: SonosGeneration,
    val householdId: String = "",
    val coordinatorId: String = id,
    val volumePercent: Int = 35,
    val isMuted: Boolean = false,
    val isManual: Boolean = false,
    val isInvisible: Boolean = false
) {
    val controlBaseUrl: String
        get() = "http://$ip:$port"
}

data class SonosPositionSnapshot(
    val transportState: TransportState,
    val positionMs: Long,
    val durationMs: Long,
    val trackUri: String = ""
)

data class SonosBridgeSnapshot(
    val transportState: TransportState = TransportState.STOPPED,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val masterVolumePercent: Int = 35,
    val isMuted: Boolean = false,
    val isHybridS1S2Active: Boolean = false,
    val activeS1CoordinatorId: String? = null,
    val activeS2CoordinatorId: String? = null,
    val lastDriftMs: Long = 0L
)
