package com.personal.shizukuvibetoggle.ui

import android.app.Application
import android.content.pm.PackageManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.personal.shizukuvibetoggle.data.AndroidSystemSettingsAccessor
import com.personal.shizukuvibetoggle.data.VibePrefsStore
import com.personal.shizukuvibetoggle.domain.HybridSettingsGateway
import com.personal.shizukuvibetoggle.domain.SafeSettingsController
import com.personal.shizukuvibetoggle.domain.SettingsDiffEngine
import com.personal.shizukuvibetoggle.model.AutomationRule
import com.personal.shizukuvibetoggle.model.ExecutionLogEntry
import com.personal.shizukuvibetoggle.model.OriginalValueBackup
import com.personal.shizukuvibetoggle.model.RuleAction
import com.personal.shizukuvibetoggle.model.SettingDiffEntry
import com.personal.shizukuvibetoggle.model.SettingsNamespace
import com.personal.shizukuvibetoggle.model.SettingsSnapshot
import com.personal.shizukuvibetoggle.model.ShizukuStatus
import com.personal.shizukuvibetoggle.model.SnapshotSettingEntry
import com.personal.shizukuvibetoggle.model.TargetSettingConfig
import com.personal.shizukuvibetoggle.model.WriteMethodMode
import com.personal.shizukuvibetoggle.schedule.RuleGuardEvaluator
import com.personal.shizukuvibetoggle.schedule.ScheduleTimeCalculator
import com.personal.shizukuvibetoggle.schedule.VibeAlarmScheduler
import com.personal.shizukuvibetoggle.shizuku.ShizukuSettingsGateway
import com.personal.shizukuvibetoggle.tile.VibeQuickTileService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

enum class AppTab(val label: String) {
    SCAN("キー特定"),
    TOGGLE("切替・タイル"),
    SCHEDULE("自動切替"),
}

data class MainUiState(
    val selectedTab: AppTab = AppTab.SCAN,
    val shizukuStatus: ShizukuStatus = ShizukuStatus(),
    val hasWriteSecureSettings: Boolean = false,
    val hasLocationPermission: Boolean = false,
    val writeMethodMode: WriteMethodMode = WriteMethodMode.AUTO,
    val selfGrantTestSummary: String? = null,
    val isBusy: Boolean = false,
    val busyMessage: String? = null,
    val snackbarMessage: String? = null,
    val executionLogs: List<ExecutionLogEntry> = emptyList(),

    // Snapshot & diff scanner
    val snapshot1: SettingsSnapshot? = null,
    val snapshot2: SettingsSnapshot? = null,
    val allDiffs: List<SettingDiffEntry> = emptyList(),
    val filteredDiffs: List<SettingDiffEntry> = emptyList(),
    val filteredSnapshotEntries: List<SnapshotSettingEntry> = emptyList(),
    val showAllSnapshotEntries: Boolean = false,
    val searchQuery: String = "",
    val namespaceFilter: SettingsNamespace? = null,

    // Target config & live value
    val savedTarget: TargetSettingConfig = TargetSettingConfig(),
    val editNamespace: SettingsNamespace = SettingsNamespace.SYSTEM,
    val editKey: String = "",
    val editOnValue: String = "1",
    val editOffValue: String = "0",
    val currentLiveValue: String? = null,
    val hasFetchedLiveValue: Boolean = false,

    // Backup safety
    val originalBackup: OriginalValueBackup? = null,

    // Multi-rule automation
    val automationRules: List<AutomationRule> = emptyList(),
    val canScheduleExactAlarms: Boolean = true,
) {
    fun canWriteAnyNamespace(): Boolean = when (writeMethodMode) {
        WriteMethodMode.AUTO -> hasWriteSecureSettings || shizukuStatus.isReady
        WriteMethodMode.WRITE_SECURE_SETTINGS_ONLY -> hasWriteSecureSettings
        WriteMethodMode.SHIZUKU_ONLY -> shizukuStatus.isReady
    }

    fun canReadAnyNamespace(): Boolean = when (writeMethodMode) {
        WriteMethodMode.AUTO -> true
        WriteMethodMode.WRITE_SECURE_SETTINGS_ONLY -> true
        WriteMethodMode.SHIZUKU_ONLY -> shizukuStatus.isReady
    }

    val canOperateSavedTarget: Boolean
        get() = !isBusy && savedTarget.isConfigured() && canWriteAnyNamespace()

    val canReadSavedTarget: Boolean
        get() = !isBusy && savedTarget.isConfigured() && canReadAnyNamespace()

    val canRestoreBackup: Boolean
        get() = !isBusy && originalBackup != null && canWriteAnyNamespace()
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val store = VibePrefsStore(application)
    private val directAccessor = AndroidSystemSettingsAccessor(application)
    private val shizukuGateway = ShizukuSettingsGateway(application)
    private val hybridGateway = HybridSettingsGateway(
        directAccessor = directAccessor,
        shizukuGateway = shizukuGateway,
        modeProvider = { _uiState.value.writeMethodMode },
    )
    private val controller = SafeSettingsController(hybridGateway, store)
    private val scheduler = VibeAlarmScheduler(application)

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var hasAutoRequestedPermission = false

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshShizukuStatus(allowAutoRequest = true)
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        shizukuGateway.releaseConnectionAsync()
        refreshShizukuStatus(allowAutoRequest = false)
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == ShizukuSettingsGateway.REQUEST_CODE_SHIZUKU) {
                refreshShizukuStatus(allowAutoRequest = false)
                val granted = grantResult == PackageManager.PERMISSION_GRANTED
                postMessage(
                    if (granted) "Shizuku 権限が許可されました" else "Shizuku 権限が拒否されました",
                )
                if (granted) {
                    refreshCurrentLiveValue(silent = true)
                }
            }
        }

    init {
        loadPersistedState()
        runCatching {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionResultListener)
        }
        refreshShizukuStatus(allowAutoRequest = true)
    }

    override fun onCleared() {
        shizukuGateway.releaseConnectionAsync()
        runCatching {
            Shizuku.removeBinderReceivedListener(binderReceivedListener)
            Shizuku.removeBinderDeadListener(binderDeadListener)
            Shizuku.removeRequestPermissionResultListener(permissionResultListener)
        }
        super.onCleared()
    }

    fun onResume() {
        val rules = store.getAutomationRules()
        val backup = store.getBackup()
        val logs = store.getExecutionLogs()
        val hasSecurePerm = directAccessor.hasWriteSecureSettings()
        val hasLocation = RuleGuardEvaluator.isLocationPermissionGranted(getApplication())
        val mode = store.getWriteMethodMode()
        _uiState.update {
            it.copy(
                automationRules = rules,
                originalBackup = backup,
                executionLogs = logs,
                hasWriteSecureSettings = hasSecurePerm,
                hasLocationPermission = hasLocation,
                writeMethodMode = mode,
                canScheduleExactAlarms = scheduler.canScheduleExactAlarms(),
            )
        }
        refreshShizukuStatus(allowAutoRequest = false)
        if (_uiState.value.canReadSavedTarget) {
            refreshCurrentLiveValue(silent = true)
        }
    }

    fun onStop() {
        shizukuGateway.releaseConnectionAsync()
    }

    fun onLocationPermissionResult(granted: Boolean) {
        _uiState.update { it.copy(hasLocationPermission = granted) }
        postMessage(
            if (granted) "位置情報権限が許可されました（Wi-Fi SSID判定が有効です）"
            else "位置情報権限が拒否されました（SSID指定条件は判定できません）",
        )
    }

    fun probeCurrentSsid(): String? {
        val probe = RuleGuardEvaluator.probeWifiSsid(getApplication())
        return when {
            !probe.wifiConnected -> {
                postMessage("現在 Wi-Fi に接続されていません")
                null
            }
            !probe.locationPermissionGranted -> {
                postMessage("SSID の取得には位置情報権限が必要です")
                null
            }
            probe.ssid == null -> {
                postMessage("SSID を取得できませんでした（端末の位置情報サービスONを確認してください）")
                null
            }
            else -> {
                postMessage("現在の SSID「${probe.ssid}」を取得しました")
                probe.ssid
            }
        }
    }

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun clearExecutionLogs() {
        store.clearExecutionLogs()
        _uiState.update { it.copy(executionLogs = emptyList()) }
    }

    fun updateWriteMethodMode(mode: WriteMethodMode) {
        store.saveWriteMethodMode(mode)
        VibeQuickTileService.requestTileUpdate(getApplication())
        _uiState.update {
            it.copy(
                writeMethodMode = mode,
                hasWriteSecureSettings = directAccessor.hasWriteSecureSettings(),
            )
        }
        postMessage("書込方式を「${mode.shortLabel}」に変更しました")
        if (_uiState.value.canReadSavedTarget) {
            refreshCurrentLiveValue(silent = true)
        }
    }

    fun refreshShizukuStatus(allowAutoRequest: Boolean = false) {
        val status = shizukuGateway.queryStatus()
        val hasSecurePerm = directAccessor.hasWriteSecureSettings()
        val hasLocation = RuleGuardEvaluator.isLocationPermissionGranted(getApplication())
        _uiState.update {
            it.copy(
                shizukuStatus = status,
                hasWriteSecureSettings = hasSecurePerm,
                hasLocationPermission = hasLocation,
            )
        }

        if (allowAutoRequest && status.isBinderAlive && !status.isPermissionGranted && !hasAutoRequestedPermission) {
            hasAutoRequestedPermission = true
            shizukuGateway.requestPermission()
        } else if (_uiState.value.canReadSavedTarget && !_uiState.value.hasFetchedLiveValue) {
            refreshCurrentLiveValue(silent = true)
        }
    }

    fun requestShizukuPermission() {
        val status = shizukuGateway.queryStatus()
        _uiState.update { it.copy(shizukuStatus = status) }
        if (!status.isBinderAlive) {
            postMessage("Shizuku が起動していません。先に Shizuku を起動してください。")
            return
        }
        if (status.isPermissionGranted) {
            postMessage("Shizuku 権限はすでに許可されています")
            return
        }
        hasAutoRequestedPermission = true
        val launched = shizukuGateway.requestPermission()
        if (!launched) {
            postMessage("Shizuku 権限リクエストの起動に失敗しました（Shizuku v11以降が必要です）")
        }
    }

    /**
     * Uses Shizuku once to run `pm grant <pkg> android.permission.WRITE_SECURE_SETTINGS`,
     * then verifies the permission and runs a non-destructive direct-write test.
     */
    fun grantWriteSecureSettingsViaShizuku() {
        runBusy("Shizuku で WRITE_SECURE_SETTINGS を付与中...") {
            val grantResult = shizukuGateway.grantWriteSecureSettings()
            val grantedNow = directAccessor.hasWriteSecureSettings()
            _uiState.update { it.copy(hasWriteSecureSettings = grantedNow) }
            VibeQuickTileService.requestTileUpdate(getApplication())

            grantResult.fold(
                onSuccess = {
                    val grantLine = if (grantedNow) {
                        "pm grant 成功: WRITE_SECURE_SETTINGS が許可されました"
                    } else {
                        "pm grant は終了コード0でしたが、checkSelfPermission は未許可のままです"
                    }

                    val testLine = if (grantedNow) {
                        runNonDestructiveDirectWriteTest()
                    } else {
                        "直接書込テスト: スキップ（権限未反映）"
                    }

                    val combined = "$grantLine / $testLine"
                    val isErr = !grantedNow || testLine.contains("失敗")
                    _uiState.update { it.copy(selfGrantTestSummary = combined) }
                    appendLog(isError = isErr, backend = "自己権限付与", message = combined)
                    postMessage(combined)
                },
                onFailure = { err ->
                    val detail = formatDetailedError(err)
                    val msg = "pm grant 失敗: $detail"
                    _uiState.update { it.copy(selfGrantTestSummary = msg) }
                    appendLog(isError = true, backend = "自己権限付与", message = msg)
                    postMessage(msg)
                },
            )
        }
    }

    /**
     * Runs a safe non-destructive direct-write test using WRITE_SECURE_SETTINGS
     * (re-writes the current live value without altering user's vibration state).
     */
    fun runDirectWriteVerificationOnly() {
        runBusy("WRITE_SECURE_SETTINGS 直接書込テスト中...") {
            val grantedNow = directAccessor.hasWriteSecureSettings()
            _uiState.update { it.copy(hasWriteSecureSettings = grantedNow) }
            val resultText = if (!grantedNow) {
                "直接書込テスト失敗: WRITE_SECURE_SETTINGS が未許可です"
            } else {
                runNonDestructiveDirectWriteTest()
            }
            val isErr = resultText.contains("失敗")
            _uiState.update { it.copy(selfGrantTestSummary = resultText) }
            appendLog(isError = isErr, backend = "WRITE_SECURE_SETTINGS", message = resultText)
            postMessage(resultText)
        }
    }

    private fun runNonDestructiveDirectWriteTest(): String {
        val target = _uiState.value.savedTarget
        val testNamespace = if (target.isConfigured()) target.namespace else SettingsNamespace.SYSTEM
        val testKey = if (target.isConfigured()) target.key else DEFAULT_TEST_KEY

        val currentVal = directAccessor.getValue(testNamespace, testKey).getOrElse { err ->
            return "直接読取テスト失敗 (${testNamespace.cliName}/$testKey): ${formatDetailedError(err)}"
        }
        val valueToWrite = currentVal ?: if (target.isConfigured()) target.onValue else "2"
        val putResult = directAccessor.putValue(testNamespace, testKey, valueToWrite)
        return putResult.fold(
            onSuccess = {
                "直接書込テスト成功 (${testNamespace.cliName}/$testKey = $valueToWrite / Shizuku不要で動作可能)"
            },
            onFailure = { err ->
                "直接書込テスト失敗 (${testNamespace.cliName}/$testKey = $valueToWrite): ${formatDetailedError(err)}"
            },
        )
    }

    // --- Snapshot & Diff Scanner ---

    fun captureSnapshot(slot: Int) {
        runBusy("スナップショット${slot}回目を取得中...") {
            val result = hybridGateway.listAll()
            result.fold(
                onSuccess = { snapshot ->
                    withContext(Dispatchers.IO) {
                        store.saveSnapshot(slot, snapshot)
                    }
                    _uiState.update { state ->
                        val s1 = if (slot == 1) snapshot else state.snapshot1
                        val s2 = if (slot == 2) snapshot else state.snapshot2
                        recomputeScannerViews(
                            state.copy(
                                snapshot1 = s1,
                                snapshot2 = s2,
                                showAllSnapshotEntries = if (s1 != null && s2 != null) false else state.showAllSnapshotEntries,
                            ),
                        )
                    }
                    val count = snapshot.totalCount
                    val diffHint = if (slot == 2 && _uiState.value.snapshot1 != null) {
                        " / 差分 ${_uiState.value.allDiffs.size}件"
                    } else {
                        ""
                    }
                    val msg = "スナップショット${slot}回目を保存しました（${count}件$diffHint）"
                    appendLog(isError = false, backend = "Shizuku", message = msg)
                    postMessage(msg)
                },
                onFailure = { error ->
                    refreshShizukuStatus(allowAutoRequest = false)
                    val detail = formatDetailedError(error)
                    appendLog(isError = true, backend = "Shizuku", message = "スキャン失敗: $detail")
                    postMessage(detail)
                },
            )
        }
    }

    fun clearSnapshots() {
        viewModelScope.launch(Dispatchers.IO) {
            store.clearSnapshots()
        }
        _uiState.update { state ->
            state.copy(
                snapshot1 = null,
                snapshot2 = null,
                allDiffs = emptyList(),
                filteredDiffs = emptyList(),
                filteredSnapshotEntries = emptyList(),
                showAllSnapshotEntries = false,
            )
        }
        postMessage("スナップショットをクリアしました")
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { state ->
            recomputeScannerViews(state.copy(searchQuery = query))
        }
    }

    fun updateNamespaceFilter(namespace: SettingsNamespace?) {
        _uiState.update { state ->
            recomputeScannerViews(state.copy(namespaceFilter = namespace))
        }
    }

    fun setShowAllSnapshotEntries(showAll: Boolean) {
        _uiState.update { state ->
            recomputeScannerViews(state.copy(showAllSnapshotEntries = showAll))
        }
    }

    fun adoptDiffEntry(entry: SettingDiffEntry) {
        val suggestedOn = entry.beforeValue?.takeIf { it.isNotBlank() } ?: "1"
        val suggestedOff = entry.afterValue?.takeIf { it.isNotBlank() } ?: "0"
        val newConfig = TargetSettingConfig(
            namespace = entry.namespace,
            key = entry.key,
            onValue = suggestedOn,
            offValue = suggestedOff,
        )
        store.saveTargetConfig(newConfig)
        VibeQuickTileService.requestTileUpdate(getApplication())

        _uiState.update {
            it.copy(
                savedTarget = newConfig,
                editNamespace = newConfig.namespace,
                editKey = newConfig.key,
                editOnValue = newConfig.onValue,
                editOffValue = newConfig.offValue,
                selectedTab = AppTab.TOGGLE,
            )
        }
        postMessage("${entry.namespace.cliName}/${entry.key} を切替ターゲットに保存しました")
        refreshCurrentLiveValue(silent = true)
    }

    fun adoptSnapshotEntry(entry: SnapshotSettingEntry) {
        val currentVal = entry.value.ifBlank { "1" }
        val alternateOff = if (currentVal == "0") "1" else "0"
        val newConfig = TargetSettingConfig(
            namespace = entry.namespace,
            key = entry.key,
            onValue = currentVal,
            offValue = alternateOff,
        )
        store.saveTargetConfig(newConfig)
        VibeQuickTileService.requestTileUpdate(getApplication())

        _uiState.update {
            it.copy(
                savedTarget = newConfig,
                editNamespace = newConfig.namespace,
                editKey = newConfig.key,
                editOnValue = newConfig.onValue,
                editOffValue = newConfig.offValue,
                selectedTab = AppTab.TOGGLE,
            )
        }
        postMessage("${entry.namespace.cliName}/${entry.key} を切替ターゲットに保存しました")
        refreshCurrentLiveValue(silent = true)
    }

    // --- Target Config & Manual Toggle ---

    fun updateEditNamespace(namespace: SettingsNamespace) {
        _uiState.update { it.copy(editNamespace = namespace) }
    }

    fun updateEditKey(key: String) {
        _uiState.update { it.copy(editKey = key) }
    }

    fun updateEditOnValue(value: String) {
        _uiState.update { it.copy(editOnValue = value) }
    }

    fun updateEditOffValue(value: String) {
        _uiState.update { it.copy(editOffValue = value) }
    }

    fun swapOnOffValues() {
        _uiState.update {
            it.copy(
                editOnValue = it.editOffValue,
                editOffValue = it.editOnValue,
            )
        }
    }

    fun saveTargetConfig() {
        val state = _uiState.value
        val config = TargetSettingConfig(
            namespace = state.editNamespace,
            key = state.editKey.trim(),
            onValue = state.editOnValue.trim(),
            offValue = state.editOffValue.trim(),
        )
        if (!config.isConfigured()) {
            postMessage("キー名・ON時の値・OFF時の値をすべて入力してください")
            return
        }
        if (config.key.any { it.isWhitespace() }) {
            postMessage("キー名に空白は含められません")
            return
        }
        store.saveTargetConfig(config)
        VibeQuickTileService.requestTileUpdate(getApplication())
        _uiState.update {
            it.copy(
                savedTarget = config,
                editKey = config.key,
                editOnValue = config.onValue,
                editOffValue = config.offValue,
            )
        }
        postMessage("切替ターゲットを保存しました（タイルにも反映）")
        refreshCurrentLiveValue(silent = true)
    }

    fun refreshCurrentLiveValue(silent: Boolean = false) {
        val target = _uiState.value.savedTarget
        if (!target.isConfigured()) {
            if (!silent) postMessage("先に切替ターゲットを保存してください")
            return
        }
        viewModelScope.launch {
            val result = hybridGateway.getValue(target.namespace, target.key)
            result.fold(
                onSuccess = { value ->
                    store.saveLastKnownValue(value)
                    VibeQuickTileService.requestTileUpdate(getApplication())
                    val backend = hybridGateway.lastExecutionSummary() ?: "-"
                    _uiState.update {
                        it.copy(
                            currentLiveValue = value,
                            hasFetchedLiveValue = true,
                        )
                    }
                    if (!silent) {
                        val msg = "現在値: ${value ?: "(未設定)"} [$backend]"
                        appendLog(isError = false, backend = backend, message = msg)
                        postMessage(msg)
                    }
                },
                onFailure = { error ->
                    if (!silent) {
                        refreshShizukuStatus(allowAutoRequest = false)
                        val detail = formatDetailedError(error)
                        appendLog(
                            isError = true,
                            backend = _uiState.value.writeMethodMode.shortLabel,
                            message = "現在値取得失敗: $detail",
                        )
                        postMessage(detail)
                    }
                },
            )
        }
    }

    fun toggleSavedTarget() {
        val target = _uiState.value.savedTarget
        if (!target.isConfigured()) {
            postMessage("先に切替ターゲットを保存してください")
            return
        }
        runBusy("設定を切り替え中...") {
            val result = controller.toggleTarget(target)
            result.fold(
                onSuccess = { outcome ->
                    store.saveLastKnownValue(outcome.appliedValue)
                    VibeQuickTileService.requestTileUpdate(getApplication())
                    _uiState.update {
                        it.copy(
                            currentLiveValue = outcome.appliedValue,
                            hasFetchedLiveValue = true,
                            originalBackup = outcome.backup ?: store.getBackup(),
                        )
                    }
                    appendLog(
                        isError = false,
                        backend = outcome.backendSummary ?: "-",
                        message = outcome.message,
                    )
                    postMessage(outcome.message)
                },
                onFailure = { error ->
                    refreshShizukuStatus(allowAutoRequest = false)
                    val detail = formatDetailedError(error)
                    appendLog(
                        isError = true,
                        backend = _uiState.value.writeMethodMode.shortLabel,
                        message = "切替失敗: $detail",
                    )
                    postMessage(detail)
                },
            )
        }
    }

    fun applyExplicitMode(applyOn: Boolean) {
        val target = _uiState.value.savedTarget
        if (!target.isConfigured()) {
            postMessage("先に切替ターゲットを保存してください")
            return
        }
        val value = if (applyOn) target.onValue else target.offValue
        val label = if (applyOn) "ON" else "OFF"
        runBusy("${label}値を適用中...") {
            val result = controller.applyValue(
                namespace = target.namespace,
                key = target.key,
                newValue = value,
                appliedAsOn = applyOn,
            )
            result.fold(
                onSuccess = { outcome ->
                    store.saveLastKnownValue(outcome.appliedValue)
                    VibeQuickTileService.requestTileUpdate(getApplication())
                    _uiState.update {
                        it.copy(
                            currentLiveValue = outcome.appliedValue,
                            hasFetchedLiveValue = true,
                            originalBackup = outcome.backup ?: store.getBackup(),
                        )
                    }
                    appendLog(
                        isError = false,
                        backend = outcome.backendSummary ?: "-",
                        message = outcome.message,
                    )
                    postMessage(outcome.message)
                },
                onFailure = { error ->
                    refreshShizukuStatus(allowAutoRequest = false)
                    val detail = formatDetailedError(error)
                    appendLog(
                        isError = true,
                        backend = _uiState.value.writeMethodMode.shortLabel,
                        message = "${label}値適用失敗: $detail",
                    )
                    postMessage(detail)
                },
            )
        }
    }

    fun restoreOriginalBackup() {
        runBusy("元の値へ復元中...") {
            val result = controller.restoreOriginal()
            result.fold(
                onSuccess = { outcome ->
                    store.saveLastKnownValue(outcome.appliedValue)
                    VibeQuickTileService.requestTileUpdate(getApplication())
                    _uiState.update {
                        it.copy(
                            currentLiveValue = outcome.appliedValue,
                            hasFetchedLiveValue = true,
                            originalBackup = store.getBackup(),
                        )
                    }
                    appendLog(
                        isError = false,
                        backend = outcome.backendSummary ?: "-",
                        message = outcome.message,
                    )
                    postMessage(outcome.message)
                },
                onFailure = { error ->
                    refreshShizukuStatus(allowAutoRequest = false)
                    val detail = formatDetailedError(error)
                    appendLog(
                        isError = true,
                        backend = _uiState.value.writeMethodMode.shortLabel,
                        message = "復元失敗: $detail",
                    )
                    postMessage(detail)
                },
            )
        }
    }

    fun captureManualBackupForCurrentTarget() {
        val target = _uiState.value.savedTarget
        if (!target.isConfigured()) {
            postMessage("先に切替ターゲットを保存してください")
            return
        }
        runBusy("現在値を元値としてバックアップ中...") {
            val result = hybridGateway.getValue(target.namespace, target.key)
            result.fold(
                onSuccess = { value ->
                    val backup = OriginalValueBackup(
                        namespace = target.namespace,
                        key = target.key,
                        originalValue = value,
                        backedUpAtEpochMs = System.currentTimeMillis(),
                    )
                    store.saveBackup(backup)
                    store.saveLastKnownValue(value)
                    val backend = hybridGateway.lastExecutionSummary() ?: "-"
                    _uiState.update {
                        it.copy(
                            originalBackup = backup,
                            currentLiveValue = value,
                            hasFetchedLiveValue = true,
                        )
                    }
                    val msg = "元の値をバックアップしました: ${value ?: "(未設定)"} [$backend]"
                    appendLog(isError = false, backend = backend, message = msg)
                    postMessage(msg)
                },
                onFailure = { error ->
                    val detail = formatDetailedError(error)
                    appendLog(
                        isError = true,
                        backend = _uiState.value.writeMethodMode.shortLabel,
                        message = "元値保存失敗: $detail",
                    )
                    postMessage(detail)
                },
            )
        }
    }

    // --- Multi-Rule Automation CRUD ---

    fun upsertAutomationRule(draft: AutomationRule) {
        val state = _uiState.value
        val needsTarget = draft.action != RuleAction.RESTORE_ORIGINAL
        if (draft.enabled && needsTarget && !state.savedTarget.isConfigured()) {
            postMessage("先に「切替・タイル」タブで対象キーとON/OFF値を保存してください")
            return
        }

        val normalized = draft.copy(
            name = draft.name.trim(),
            guard = draft.guard.copy(requiredSsid = draft.guard.requiredSsid.trim()),
        )

        val finalRule = if (normalized.enabled) {
            val scheduled = scheduler.scheduleRule(normalized)
            val timeText = ScheduleTimeCalculator.formatEpochDateTimeWithDay(scheduled.triggerAtEpochMs)
            val exactNote = if (scheduled.isExact) "" else "（正確なアラーム未許可のため概算時刻）"
            postMessage("ルール「${normalized.displayName()}」を $timeText に予約しました$exactNote")
            normalized.copy(nextTriggerAtEpochMs = scheduled.triggerAtEpochMs)
        } else {
            scheduler.cancelRule(normalized.id)
            postMessage("ルール「${normalized.displayName()}」を保存しました（無効）")
            normalized.copy(nextTriggerAtEpochMs = null)
        }

        val currentRules = store.getAutomationRules()
        val updatedRules = if (currentRules.any { it.id == finalRule.id }) {
            currentRules.map { if (it.id == finalRule.id) finalRule else it }
        } else {
            currentRules + finalRule
        }.sortedWith(compareBy<AutomationRule> { it.hour }.thenBy { it.minute })

        store.saveAutomationRules(updatedRules)
        _uiState.update {
            it.copy(
                automationRules = updatedRules,
                canScheduleExactAlarms = scheduler.canScheduleExactAlarms(),
            )
        }
    }

    fun setAutomationRuleEnabled(ruleId: String, enabled: Boolean) {
        val currentRules = store.getAutomationRules()
        val targetRule = currentRules.firstOrNull { it.id == ruleId } ?: return
        upsertAutomationRule(targetRule.copy(enabled = enabled))
    }

    fun deleteAutomationRule(ruleId: String) {
        val currentRules = store.getAutomationRules()
        val targetRule = currentRules.firstOrNull { it.id == ruleId } ?: return
        scheduler.cancelRule(ruleId)
        val updated = currentRules.filterNot { it.id == ruleId }
        store.saveAutomationRules(updated)
        _uiState.update { it.copy(automationRules = updated) }
        postMessage("ルール「${targetRule.displayName()}」を削除しました")
    }

    // --- Internal helpers ---

    private fun loadPersistedState() {
        val target = store.getTargetConfig()
        val backup = store.getBackup()
        val rules = store.getAutomationRules()
        val logs = store.getExecutionLogs()
        val lastKnown = store.getLastKnownValue()
        val mode = store.getWriteMethodMode()
        val hasSecurePerm = directAccessor.hasWriteSecureSettings()
        val hasLocation = RuleGuardEvaluator.isLocationPermissionGranted(getApplication())

        _uiState.update {
            it.copy(
                savedTarget = target,
                editNamespace = target.namespace,
                editKey = target.key,
                editOnValue = target.onValue,
                editOffValue = target.offValue,
                currentLiveValue = lastKnown,
                originalBackup = backup,
                automationRules = rules,
                executionLogs = logs,
                writeMethodMode = mode,
                hasWriteSecureSettings = hasSecurePerm,
                hasLocationPermission = hasLocation,
                canScheduleExactAlarms = scheduler.canScheduleExactAlarms(),
            )
        }

        viewModelScope.launch(Dispatchers.IO) {
            val s1 = store.loadSnapshot(1)
            val s2 = store.loadSnapshot(2)
            _uiState.update { state ->
                recomputeScannerViews(state.copy(snapshot1 = s1, snapshot2 = s2))
            }
        }
    }

    private fun recomputeScannerViews(state: MainUiState): MainUiState {
        val diffs = if (state.snapshot1 != null && state.snapshot2 != null) {
            SettingsDiffEngine.computeDiff(state.snapshot1, state.snapshot2)
        } else {
            emptyList()
        }
        val filteredDiffs = SettingsDiffEngine.filterDiff(
            entries = diffs,
            query = state.searchQuery,
            namespaceFilter = state.namespaceFilter,
        )
        val activeSnapshot = state.snapshot2 ?: state.snapshot1
        val filteredSnapshot = if (activeSnapshot != null) {
            SettingsDiffEngine.filterSnapshot(
                snapshot = activeSnapshot,
                query = state.searchQuery,
                namespaceFilter = state.namespaceFilter,
            ).take(MAX_SNAPSHOT_DISPLAY_COUNT)
        } else {
            emptyList()
        }

        return state.copy(
            allDiffs = diffs,
            filteredDiffs = filteredDiffs,
            filteredSnapshotEntries = filteredSnapshot,
        )
    }

    private fun runBusy(label: String, block: suspend () -> Unit) {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, busyMessage = label) }
            try {
                block()
            } finally {
                _uiState.update { it.copy(isBusy = false, busyMessage = null) }
            }
        }
    }

    private fun appendLog(isError: Boolean, backend: String, message: String) {
        val entry = ExecutionLogEntry(
            timestampEpochMs = System.currentTimeMillis(),
            isError = isError,
            backendLabel = backend,
            message = message,
        )
        val updated = store.appendExecutionLog(entry)
        _uiState.update { it.copy(executionLogs = updated) }
    }

    private fun formatDetailedError(error: Throwable): String {
        val base = error.message?.takeIf { it.isNotBlank() } ?: "(no message)"
        val cls = error.javaClass.simpleName
        return if (base.startsWith("$cls:")) base else "$cls: $base"
    }

    private fun postMessage(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    companion object {
        private const val MAX_SNAPSHOT_DISPLAY_COUNT = 200
        private const val DEFAULT_TEST_KEY = "VIB_FEEDBACK_MAGNITUDE"
    }
}
