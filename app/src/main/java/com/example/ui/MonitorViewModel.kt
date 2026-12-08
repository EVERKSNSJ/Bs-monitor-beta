package com.example.ui

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.BsMonitorApplication
import com.example.BuildConfig
import com.example.data.MonitorRepository
import com.example.data.local.CheckLogEntity
import com.example.data.model.AppTheme
import com.example.data.model.ClashConnectionUiState
import com.example.data.model.ClashSwitchRule
import com.example.data.model.ClashSwitchTarget
import com.example.data.model.MonitorLiveState
import com.example.data.model.MonitorSettings
import com.example.data.model.ReleaseUpdateInfo
import com.example.data.model.UpdateCheckUiState
import com.example.network.ClashAutoSwitchController
import com.example.network.ClashMiApiClient
import com.example.network.DirectProbeEngine
import com.example.network.GitHubUpdateChecker
import com.example.network.NetworkInspector
import com.example.service.MonitoringService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MonitorViewModel(
    application: Application,
    private val repository: MonitorRepository,
    private val probeEngine: DirectProbeEngine,
    private val clashApiClient: ClashMiApiClient,
    private val clashSwitchController: ClashAutoSwitchController,
    private val networkInspector: NetworkInspector,
    private val updateChecker: GitHubUpdateChecker,
) : AndroidViewModel(application) {

    val liveState: StateFlow<MonitorLiveState> = repository.liveState

    val settings: StateFlow<MonitorSettings> = repository.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = MonitorSettings(),
    )

    val recentLogs: StateFlow<List<CheckLogEntity>> = repository.recentLogsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
    )

    private val _updateState = MutableStateFlow<UpdateCheckUiState>(UpdateCheckUiState.Idle)
    val updateState: StateFlow<UpdateCheckUiState> = _updateState.asStateFlow()

    private val _activeUpdatePrompt = MutableStateFlow<ReleaseUpdateInfo?>(null)
    val activeUpdatePrompt: StateFlow<ReleaseUpdateInfo?> = _activeUpdatePrompt.asStateFlow()

    private val _clashConnectionState = MutableStateFlow<ClashConnectionUiState>(ClashConnectionUiState.Idle)
    val clashConnectionState: StateFlow<ClashConnectionUiState> = _clashConnectionState.asStateFlow()

    private val _isTestingClashSwitch = MutableStateFlow(false)
    val isTestingClashSwitch: StateFlow<Boolean> = _isTestingClashSwitch.asStateFlow()

    private var didAutoCheckUpdates = false

    private val uiNetworkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = refreshNetworkSnapshot()
        override fun onLost(network: Network) = refreshNetworkSnapshot()
        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) =
            refreshNetworkSnapshot()
    }

    init {
        refreshNetworkSnapshot()
        networkInspector.registerNetworkCallback(uiNetworkCallback)
        runInitialUpdateCheckIfEnabled()
    }

    private fun runInitialUpdateCheckIfEnabled() {
        if (didAutoCheckUpdates) return
        didAutoCheckUpdates = true
        viewModelScope.launch {
            val currentSettings = repository.settingsFlow.first()
            if (currentSettings.autoCheckUpdates) {
                checkForUpdates(manual = false)
            }
        }
    }

    fun checkForUpdates(manual: Boolean) {
        viewModelScope.launch {
            if (manual) {
                _updateState.value = UpdateCheckUiState.Checking
            }
            val currentSettings = repository.settingsFlow.first()
            when (val result = updateChecker.fetchLatestRelease()) {
                is GitHubUpdateChecker.FetchResult.Success -> {
                    val release = result.release
                    val isNewer = GitHubUpdateChecker.isRemoteVersionNewer(
                        currentVersion = BuildConfig.VERSION_NAME,
                        remoteTag = release.tagName,
                    )
                    val skipKey = GitHubUpdateChecker.releaseSkipKey(release)
                    val isSkipped = currentSettings.skippedUpdateTag == skipKey

                    if (isNewer && (manual || !isSkipped)) {
                        _updateState.value = UpdateCheckUiState.Available(release)
                        _activeUpdatePrompt.value = release
                    } else {
                        if (manual) {
                            _updateState.value = UpdateCheckUiState.UpToDate
                        }
                    }
                }
                GitHubUpdateChecker.FetchResult.NoReleasesYet -> {
                    if (manual) {
                        _updateState.value = UpdateCheckUiState.UpToDate
                    }
                }
                is GitHubUpdateChecker.FetchResult.Failure -> {
                    if (manual) {
                        _updateState.value = UpdateCheckUiState.Error(result.reason)
                    }
                }
            }
        }
    }

    fun skipUpdate(release: ReleaseUpdateInfo) {
        _activeUpdatePrompt.value = null
        _updateState.value = UpdateCheckUiState.Idle
        viewModelScope.launch {
            repository.updateSkippedUpdateTag(GitHubUpdateChecker.releaseSkipKey(release))
        }
    }

    fun dismissUpdatePrompt() {
        _activeUpdatePrompt.value = null
    }

    fun refreshNetworkSnapshot() {
        repository.updateNetworkSnapshot(networkInspector.currentSnapshot())
    }

    fun startMonitoring() {
        MonitoringService.start(getApplication())
    }

    fun stopMonitoring() {
        MonitoringService.stop(getApplication())
    }

    fun checkNow() {
        if (liveState.value.isServiceRunning) {
            MonitoringService.checkNow(getApplication())
        } else {
            viewModelScope.launch {
                repository.updateNetworkSnapshot(networkInspector.currentSnapshot())
                repository.setCheckingNow(true)
                val currentSettings = repository.settingsFlow.first()
                val result = probeEngine.runProbe(currentSettings)
                repository.recordProbeResult(result)
                val switchEvent = clashSwitchController.onProbeResult(result, currentSettings.clash)
                if (switchEvent != null) {
                    repository.recordClashSwitchEvent(switchEvent)
                }
                repository.updateNetworkSnapshot(networkInspector.currentSnapshot())
            }
        }
    }

    fun updateTargetHost(host: String) {
        viewModelScope.launch {
            repository.updateTargetHost(host)
            if (liveState.value.isServiceRunning) {
                MonitoringService.checkNow(getApplication())
            }
        }
    }

    fun updateBaselineHost(host: String) {
        viewModelScope.launch {
            repository.updateBaselineHost(host)
            if (liveState.value.isServiceRunning) {
                MonitoringService.checkNow(getApplication())
            }
        }
    }

    fun updateIntervalSeconds(seconds: Int) {
        viewModelScope.launch {
            repository.updateIntervalSeconds(seconds)
            if (liveState.value.isServiceRunning) {
                MonitoringService.checkNow(getApplication())
            }
        }
    }

    fun updateTimeoutSeconds(seconds: Int) {
        viewModelScope.launch {
            repository.updateTimeoutSeconds(seconds)
        }
    }

    fun updateMobileOnly(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateMobileOnly(enabled)
            if (liveState.value.isServiceRunning) {
                MonitoringService.checkNow(getApplication())
            }
        }
    }

    fun updateAutoStartOnBoot(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateAutoStartOnBoot(enabled)
        }
    }

    fun updateLoggingEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateLoggingEnabled(enabled)
        }
    }

    fun updateAppTheme(theme: AppTheme) {
        viewModelScope.launch {
            repository.updateAppTheme(theme)
        }
    }

    fun updateAutoCheckUpdates(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateAutoCheckUpdates(enabled)
        }
    }

    fun updateClashEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateClashEnabled(enabled)
            clashSwitchController.resetState()
        }
    }

    fun saveClashConnection(apiUrl: String, secret: String) {
        viewModelScope.launch {
            repository.updateClashConnection(apiUrl, secret)
            clashSwitchController.resetState()
        }
    }

    fun fetchClashGroups(apiUrl: String, secret: String) {
        viewModelScope.launch {
            repository.updateClashConnection(apiUrl, secret)
            _clashConnectionState.value = ClashConnectionUiState.Loading
            when (val res = clashApiClient.fetchVersionAndGroups(apiUrl, secret)) {
                is ClashMiApiClient.FetchGroupsResult.Success -> {
                    _clashConnectionState.value = ClashConnectionUiState.Connected(
                        coreVersion = res.coreVersion,
                        groups = res.groups,
                    )
                }
                is ClashMiApiClient.FetchGroupsResult.Failure -> {
                    _clashConnectionState.value = ClashConnectionUiState.Error(res.reason)
                }
            }
        }
    }

    fun updateClashDebounceCount(count: Int) {
        viewModelScope.launch {
            repository.updateClashDebounceCount(count)
            clashSwitchController.resetState()
        }
    }

    fun updateClashCloseConnections(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateClashCloseConnections(enabled)
        }
    }

    fun updateClashSwitchNormalOnWifi(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateClashSwitchNormalOnWifi(enabled)
        }
    }

    fun addOrUpdateClashRule(rule: ClashSwitchRule) {
        if (!rule.isValid()) return
        viewModelScope.launch {
            val current = repository.settingsFlow.first().clash.rules
            val updated = current
                .filterNot { it.groupName.equals(rule.groupName, ignoreCase = true) } + rule
            repository.updateClashRules(updated)
            clashSwitchController.resetState()
        }
    }

    fun removeClashRule(groupName: String) {
        viewModelScope.launch {
            val current = repository.settingsFlow.first().clash.rules
            val updated = current.filterNot { it.groupName.equals(groupName, ignoreCase = true) }
            repository.updateClashRules(updated)
            clashSwitchController.resetState()
        }
    }

    fun testClashSwitch(target: ClashSwitchTarget) {
        viewModelScope.launch {
            _isTestingClashSwitch.value = true
            try {
                val clashSettings = repository.settingsFlow.first().clash
                val event = clashSwitchController.triggerManualSwitch(clashSettings, target)
                repository.recordClashSwitchEvent(event)
            } finally {
                _isTestingClashSwitch.value = false
            }
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            repository.clearHistory()
        }
    }

    override fun onCleared() {
        networkInspector.unregisterNetworkCallback(uiNetworkCallback)
        super.onCleared()
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as BsMonitorApplication
                val container = app.container
                MonitorViewModel(
                    application = app,
                    repository = container.repository,
                    probeEngine = container.probeEngine,
                    clashApiClient = container.clashApiClient,
                    clashSwitchController = container.clashSwitchController,
                    networkInspector = container.networkInspector,
                    updateChecker = container.updateChecker,
                )
            }
        }
    }
}
