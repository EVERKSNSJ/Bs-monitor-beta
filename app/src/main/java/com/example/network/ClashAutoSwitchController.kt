package com.example.network

import com.example.data.model.ClashAutoSwitchSettings
import com.example.data.model.ClashLastSwitchEvent
import com.example.data.model.ClashSwitchTarget
import com.example.data.model.ProbeResult
import com.example.data.model.WhitelistStatus
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Coordinates debounced automatic proxy group switching in Clash Mi / Mihomo
 * based on incoming direct probe results.
 */
class ClashAutoSwitchController(
    private val apiClient: ClashMiApiClient,
) {
    private val mutex = Mutex()

    private var lastAppliedTarget: ClashSwitchTarget? = null
    private var pendingTarget: ClashSwitchTarget? = null
    private var consecutivePendingCount: Int = 0

    suspend fun onProbeResult(
        result: ProbeResult,
        clashSettings: ClashAutoSwitchSettings,
    ): ClashLastSwitchEvent? = mutex.withLock {
        if (!clashSettings.enabled || clashSettings.rules.none { it.isValid() }) {
            return@withLock null
        }

        val desiredTarget = mapStatusToTarget(result.status, clashSettings)
        if (desiredTarget == null) {
            // Do not flip during total internet blackout or transient states
            pendingTarget = null
            consecutivePendingCount = 0
            return@withLock null
        }

        if (desiredTarget == lastAppliedTarget) {
            pendingTarget = null
            consecutivePendingCount = 0
            return@withLock null
        }

        if (desiredTarget == pendingTarget) {
            consecutivePendingCount++
        } else {
            pendingTarget = desiredTarget
            consecutivePendingCount = 1
        }

        // Switching back to NORMAL on Wi-Fi should happen immediately without waiting N intervals
        val requiredStreak = if (result.status == WhitelistStatus.WIFI_STANDBY) {
            1
        } else {
            clashSettings.debounceCount.coerceIn(1, 5)
        }

        if (consecutivePendingCount < requiredStreak) {
            return@withLock null
        }

        val event = apiClient.applyRules(clashSettings, desiredTarget)
        if (event.success) {
            lastAppliedTarget = desiredTarget
            pendingTarget = null
            consecutivePendingCount = 0
        }
        return@withLock event
    }

    suspend fun triggerManualSwitch(
        clashSettings: ClashAutoSwitchSettings,
        target: ClashSwitchTarget,
    ): ClashLastSwitchEvent = mutex.withLock {
        val event = apiClient.applyRules(clashSettings, target)
        if (event.success) {
            lastAppliedTarget = target
            pendingTarget = null
            consecutivePendingCount = 0
        }
        event
    }

    suspend fun resetState() = mutex.withLock {
        lastAppliedTarget = null
        pendingTarget = null
        consecutivePendingCount = 0
    }

    companion object {
        fun mapStatusToTarget(
            status: WhitelistStatus,
            settings: ClashAutoSwitchSettings,
        ): ClashSwitchTarget? = when (status) {
            WhitelistStatus.WHITELIST_ACTIVE -> ClashSwitchTarget.WHITELIST
            WhitelistStatus.NO_WHITELIST -> ClashSwitchTarget.NORMAL
            WhitelistStatus.WIFI_STANDBY -> if (settings.switchToNormalOnWifi) {
                ClashSwitchTarget.NORMAL
            } else {
                null
            }
            WhitelistStatus.INTERNET_DOWN,
            WhitelistStatus.NO_NETWORK,
            WhitelistStatus.CHECKING,
            WhitelistStatus.IDLE -> null
        }
    }
}
