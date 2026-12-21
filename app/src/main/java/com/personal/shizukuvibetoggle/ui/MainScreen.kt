package com.personal.shizukuvibetoggle.ui

import android.os.Build
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AddToHomeScreen
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.personal.shizukuvibetoggle.domain.SettingsDiffEngine
import com.personal.shizukuvibetoggle.model.AutomationRule
import com.personal.shizukuvibetoggle.model.DiffChangeType
import com.personal.shizukuvibetoggle.model.ExecutionLogEntry
import com.personal.shizukuvibetoggle.model.OriginalValueBackup
import com.personal.shizukuvibetoggle.model.SettingDiffEntry
import com.personal.shizukuvibetoggle.model.SettingsNamespace
import com.personal.shizukuvibetoggle.model.ShizukuStatus
import com.personal.shizukuvibetoggle.model.SnapshotSettingEntry
import com.personal.shizukuvibetoggle.model.WriteMethodMode
import com.personal.shizukuvibetoggle.schedule.ScheduleTimeCalculator

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    uiState: MainUiState,
    onSelectTab: (AppTab) -> Unit,
    onRefreshStatus: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onOpenShizukuApp: () -> Unit,
    onGrantWriteSecureSettingsViaShizuku: () -> Unit,
    onRunDirectWriteVerification: () -> Unit,
    onRequestLocationPermission: () -> Unit,
    onProbeCurrentSsid: () -> String?,
    onOpenSoundSettings: () -> Unit,
    onRequestAddQuickTile: () -> Unit,
    onOpenExactAlarmSettings: () -> Unit,
    onCaptureSnapshot: (Int) -> Unit,
    onClearSnapshots: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onNamespaceFilterChange: (SettingsNamespace?) -> Unit,
    onShowAllSnapshotEntriesChange: (Boolean) -> Unit,
    onAdoptDiffEntry: (SettingDiffEntry) -> Unit,
    onAdoptSnapshotEntry: (SnapshotSettingEntry) -> Unit,
    onWriteMethodModeChange: (WriteMethodMode) -> Unit,
    onEditNamespaceChange: (SettingsNamespace) -> Unit,
    onEditKeyChange: (String) -> Unit,
    onEditOnValueChange: (String) -> Unit,
    onEditOffValueChange: (String) -> Unit,
    onSwapOnOffValues: () -> Unit,
    onSaveTargetConfig: () -> Unit,
    onRefreshCurrentValue: () -> Unit,
    onToggleSavedTarget: () -> Unit,
    onApplyExplicitMode: (Boolean) -> Unit,
    onRestoreOriginalBackup: () -> Unit,
    onCaptureManualBackup: () -> Unit,
    onClearExecutionLogs: () -> Unit,
    onUpsertAutomationRule: (AutomationRule) -> Unit,
    onSetAutomationRuleEnabled: (String, Boolean) -> Unit,
    onDeleteAutomationRule: (String) -> Unit,
    onConsumeSnackbar: () -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.snackbarMessage) {
        val message = uiState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        onConsumeSnackbar()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "システムバイブ切替",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "WRITE_SECURE_SETTINGS / Shizuku・完全オフライン",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onRefreshStatus) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "ステータス再確認",
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (uiState.isBusy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                uiState.busyMessage?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }

            // Always-visible top connection & permission status card
            ConnectionStatusCard(
                status = uiState.shizukuStatus,
                hasWriteSecureSettings = uiState.hasWriteSecureSettings,
                isBusy = uiState.isBusy,
                onRequestPermission = onRequestShizukuPermission,
                onOpenShizukuApp = onOpenShizukuApp,
                onGrantWriteSecureSettings = onGrantWriteSecureSettingsViaShizuku,
                onRefresh = onRefreshStatus,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )

            // Always-visible safety backup banner when a backup exists
            uiState.originalBackup?.let { backup ->
                OriginalBackupBanner(
                    backup = backup,
                    enabled = uiState.canRestoreBackup,
                    onRestore = onRestoreOriginalBackup,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            PrimaryTabRow(selectedTabIndex = uiState.selectedTab.ordinal) {
                AppTab.entries.forEach { tab ->
                    Tab(
                        selected = uiState.selectedTab == tab,
                        onClick = { onSelectTab(tab) },
                        text = {
                            Text(
                                text = tab.label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }

            when (uiState.selectedTab) {
                AppTab.SCAN -> DiffScanTab(
                    uiState = uiState,
                    onOpenSoundSettings = onOpenSoundSettings,
                    onCaptureSnapshot = onCaptureSnapshot,
                    onClearSnapshots = onClearSnapshots,
                    onSearchQueryChange = onSearchQueryChange,
                    onNamespaceFilterChange = onNamespaceFilterChange,
                    onShowAllSnapshotEntriesChange = onShowAllSnapshotEntriesChange,
                    onAdoptDiffEntry = onAdoptDiffEntry,
                    onAdoptSnapshotEntry = onAdoptSnapshotEntry,
                )

                AppTab.TOGGLE -> ToggleTileTab(
                    uiState = uiState,
                    onWriteMethodModeChange = onWriteMethodModeChange,
                    onGrantWriteSecureSettings = onGrantWriteSecureSettingsViaShizuku,
                    onRunDirectWriteVerification = onRunDirectWriteVerification,
                    onEditNamespaceChange = onEditNamespaceChange,
                    onEditKeyChange = onEditKeyChange,
                    onEditOnValueChange = onEditOnValueChange,
                    onEditOffValueChange = onEditOffValueChange,
                    onSwapOnOffValues = onSwapOnOffValues,
                    onSaveTargetConfig = onSaveTargetConfig,
                    onRefreshCurrentValue = onRefreshCurrentValue,
                    onToggleSavedTarget = onToggleSavedTarget,
                    onApplyExplicitMode = onApplyExplicitMode,
                    onCaptureManualBackup = onCaptureManualBackup,
                    onRestoreOriginalBackup = onRestoreOriginalBackup,
                    onClearExecutionLogs = onClearExecutionLogs,
                    onRequestAddQuickTile = onRequestAddQuickTile,
                )

                AppTab.SCHEDULE -> AutomationRulesTab(
                    uiState = uiState,
                    onOpenExactAlarmSettings = onOpenExactAlarmSettings,
                    onRequestLocationPermission = onRequestLocationPermission,
                    onProbeCurrentSsid = onProbeCurrentSsid,
                    onUpsertRule = onUpsertAutomationRule,
                    onSetRuleEnabled = onSetAutomationRuleEnabled,
                    onDeleteRule = onDeleteAutomationRule,
                    onClearExecutionLogs = onClearExecutionLogs,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConnectionStatusCard(
    status: ShizukuStatus,
    hasWriteSecureSettings: Boolean,
    isBusy: Boolean,
    onRequestPermission: () -> Unit,
    onOpenShizukuApp: () -> Unit,
    onGrantWriteSecureSettings: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isAnyReady = hasWriteSecureSettings || status.isReady
    val containerColor = when {
        hasWriteSecureSettings || status.isReady -> MaterialTheme.colorScheme.tertiaryContainer
        status.isBinderAlive -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.errorContainer
    }
    val contentColor = when {
        hasWriteSecureSettings || status.isReady -> MaterialTheme.colorScheme.onTertiaryContainer
        status.isBinderAlive -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onErrorContainer
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = if (isAnyReady) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "接続・権限ステータス",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
                if (status.isBinderAlive) {
                    Text(
                        text = status.privilegeLabel,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                StatusPill(
                    label = "Shizuku",
                    value = if (status.isBinderAlive) "実行中" else "未起動",
                )
                StatusPill(
                    label = "Shizuku権限",
                    value = if (status.isPermissionGranted) "あり" else "なし",
                )
                StatusPill(
                    label = "WRITE_SECURE_SETTINGS",
                    value = if (hasWriteSecureSettings) "許可済" else "未許可",
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (!status.isBinderAlive) {
                    if (status.isShizukuInstalled) {
                        Button(
                            onClick = onOpenShizukuApp,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Shizukuを開く")
                        }
                    }
                    OutlinedButton(
                        onClick = onRefresh,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text("再確認")
                    }
                } else if (!status.isPermissionGranted) {
                    Button(
                        onClick = onRequestPermission,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Rounded.Security, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Shizuku 権限をリクエスト")
                    }
                }

                if (status.isReady && !hasWriteSecureSettings) {
                    Button(
                        onClick = onGrantWriteSecureSettings,
                        enabled = !isBusy,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Rounded.AdminPanelSettings, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Shizukuで WRITE_SECURE_SETTINGS を自分に付与")
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusPill(label: String, value: String) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun OriginalBackupBanner(
    backup: OriginalValueBackup,
    enabled: Boolean,
    onRestore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "元値バックアップ (${backup.namespace.cliName}/${backup.key})",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "変更前の値: ${backup.originalValue ?: "(未設定)"}",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                )
            }
            Spacer(Modifier.width(8.dp))
            FilledTonalButton(
                onClick = onRestore,
                enabled = enabled,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Icon(Icons.Rounded.Restore, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("元に戻す")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DiffScanTab(
    uiState: MainUiState,
    onOpenSoundSettings: () -> Unit,
    onCaptureSnapshot: (Int) -> Unit,
    onClearSnapshots: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onNamespaceFilterChange: (SettingsNamespace?) -> Unit,
    onShowAllSnapshotEntriesChange: (Boolean) -> Unit,
    onAdoptDiffEntry: (SettingDiffEntry) -> Unit,
    onAdoptSnapshotEntry: (SnapshotSettingEntry) -> Unit,
) {
    val canRunShizuku = uiState.shizukuStatus.isReady && !uiState.isBusy
    val hasBothSnapshots = uiState.snapshot1 != null && uiState.snapshot2 != null

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "システムバイブ設定キー差分スキャン",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "①1回目スキャン → ②端末の「音とバイブ」でシステムバイブをON→OFF(または強度変更) → ③2回目スキャン で変化した内部キーだけを特定できます（差分スキャンは Shizuku を使用します）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = { onCaptureSnapshot(1) },
                            enabled = canRunShizuku,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("① 1回目スキャン")
                        }
                        Button(
                            onClick = { onCaptureSnapshot(2) },
                            enabled = canRunShizuku,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("③ 2回目スキャン")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(onClick = onOpenSoundSettings) {
                            Icon(Icons.Rounded.Tune, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("② 音とバイブ設定を開く")
                        }
                        if (uiState.snapshot1 != null || uiState.snapshot2 != null) {
                            TextButton(onClick = onClearSnapshots) {
                                Icon(Icons.Rounded.DeleteOutline, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("クリア")
                            }
                        }
                    }

                    HorizontalDivider()

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val s1Text = uiState.snapshot1?.let {
                            "取得済 (${ScheduleTimeCalculator.formatEpochDateTime(it.capturedAtEpochMs)} / ${it.totalCount}件)"
                        } ?: "未取得"
                        val s2Text = uiState.snapshot2?.let {
                            "取得済 (${ScheduleTimeCalculator.formatEpochDateTime(it.capturedAtEpochMs)} / ${it.totalCount}件)"
                        } ?: "未取得"
                        Text(
                            text = "1回目: $s1Text",
                            style = MaterialTheme.typography.labelSmall,
                        )
                        Text(
                            text = "2回目: $s2Text",
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
        }

        // Search & filter card
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = uiState.searchQuery,
                        onValueChange = onSearchQueryChange,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("検索フィルタ (例: vib / haptic / touch)") },
                        leadingIcon = { Icon(Icons.Rounded.Search, null) },
                        trailingIcon = {
                            if (uiState.searchQuery.isNotEmpty()) {
                                IconButton(onClick = { onSearchQueryChange("") }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "検索クリア")
                                }
                            }
                        },
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SettingsDiffEngine.DEFAULT_FILTER_CHIPS.forEach { (queryValue, label) ->
                            FilterChip(
                                selected = uiState.searchQuery == queryValue,
                                onClick = {
                                    onSearchQueryChange(
                                        if (uiState.searchQuery == queryValue) "" else queryValue,
                                    )
                                },
                                label = { Text(label) },
                            )
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        FilterChip(
                            selected = uiState.namespaceFilter == null,
                            onClick = { onNamespaceFilterChange(null) },
                            label = { Text("全領域") },
                        )
                        SettingsNamespace.entries.forEach { ns ->
                            FilterChip(
                                selected = uiState.namespaceFilter == ns,
                                onClick = {
                                    onNamespaceFilterChange(
                                        if (uiState.namespaceFilter == ns) null else ns,
                                    )
                                },
                                label = { Text(ns.label) },
                            )
                        }
                    }

                    if (uiState.snapshot1 != null || uiState.snapshot2 != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = !uiState.showAllSnapshotEntries,
                                onClick = { onShowAllSnapshotEntriesChange(false) },
                                label = { Text("差分のみ (${uiState.filteredDiffs.size})") },
                            )
                            FilterChip(
                                selected = uiState.showAllSnapshotEntries,
                                onClick = { onShowAllSnapshotEntriesChange(true) },
                                label = { Text("全キー検索 (${uiState.filteredSnapshotEntries.size})") },
                            )
                        }
                    }
                }
            }
        }

        // Results
        if (!uiState.showAllSnapshotEntries) {
            if (!hasBothSnapshots) {
                item {
                    EmptyHintCard(
                        title = "差分はまだありません",
                        body = "1回目スキャン後、端末の設定でシステムバイブを切り替えてから2回目スキャンを実行してください。1回目スキャン後に「全キー検索」へ切り替えてキー候補を直接探すこともできます。",
                    )
                }
            } else if (uiState.filteredDiffs.isEmpty()) {
                item {
                    EmptyHintCard(
                        title = if (uiState.allDiffs.isEmpty()) "差分が検出されませんでした" else "フィルタ条件に一致する差分がありません",
                        body = if (uiState.allDiffs.isEmpty()) {
                            "1回目と2回目で system / secure / global に変化がありませんでした。システムバイブの設定を変更した後に2回目スキャンを再実行してください。"
                        } else {
                            "全差分は ${uiState.allDiffs.size}件あります。検索フィルタをクリアするとすべての差分を確認できます。"
                        },
                    )
                }
            } else {
                items(
                    items = uiState.filteredDiffs,
                    key = { "${it.namespace.cliName}:${it.key}" },
                ) { entry ->
                    DiffEntryCard(
                        entry = entry,
                        onAdopt = { onAdoptDiffEntry(entry) },
                    )
                }
            }
        } else {
            if (uiState.filteredSnapshotEntries.isEmpty()) {
                item {
                    EmptyHintCard(
                        title = "一致するキーがありません",
                        body = "スナップショットを取得した上で、vib / haptic / touch などで絞り込んでください。",
                    )
                }
            } else {
                items(
                    items = uiState.filteredSnapshotEntries,
                    key = { "snap:${it.namespace.cliName}:${it.key}" },
                ) { entry ->
                    SnapshotEntryCard(
                        entry = entry,
                        onAdopt = { onAdoptSnapshotEntry(entry) },
                    )
                }
            }
        }
    }
}

@Composable
private fun DiffEntryCard(
    entry: SettingDiffEntry,
    onAdopt: () -> Unit,
) {
    val badgeColor = when (entry.changeType) {
        DiffChangeType.MODIFIED -> MaterialTheme.colorScheme.primaryContainer
        DiffChangeType.ADDED -> MaterialTheme.colorScheme.tertiaryContainer
        DiffChangeType.REMOVED -> MaterialTheme.colorScheme.errorContainer
    }

    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        shape = MaterialTheme.shapes.extraSmall,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Text(
                            text = entry.namespace.cliName,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    Surface(
                        shape = MaterialTheme.shapes.extraSmall,
                        color = badgeColor,
                    ) {
                        Text(
                            text = entry.changeType.label,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                AssistChip(
                    onClick = onAdopt,
                    label = { Text("切替キーに採用") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.CompareArrows,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                )
            }

            Text(
                text = entry.key,
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
            )

            Text(
                text = "${entry.beforeValue ?: "(なし)"}  →  ${entry.afterValue ?: "(なし)"}",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun SnapshotEntryCard(
    entry: SnapshotSettingEntry,
    onAdopt: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "${entry.namespace.cliName} / ${entry.key}",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "値: ${entry.value.ifEmpty { "(空)" }}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = onAdopt) {
                Text("採用")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ToggleTileTab(
    uiState: MainUiState,
    onWriteMethodModeChange: (WriteMethodMode) -> Unit,
    onGrantWriteSecureSettings: () -> Unit,
    onRunDirectWriteVerification: () -> Unit,
    onEditNamespaceChange: (SettingsNamespace) -> Unit,
    onEditKeyChange: (String) -> Unit,
    onEditOnValueChange: (String) -> Unit,
    onEditOffValueChange: (String) -> Unit,
    onSwapOnOffValues: () -> Unit,
    onSaveTargetConfig: () -> Unit,
    onRefreshCurrentValue: () -> Unit,
    onToggleSavedTarget: () -> Unit,
    onApplyExplicitMode: (Boolean) -> Unit,
    onCaptureManualBackup: () -> Unit,
    onRestoreOriginalBackup: () -> Unit,
    onClearExecutionLogs: () -> Unit,
    onRequestAddQuickTile: () -> Unit,
) {
    val canOperate = uiState.canOperateSavedTarget
    val canRead = uiState.canReadSavedTarget
    val isCurrentlyOn = uiState.savedTarget.isCurrentlyOn(uiState.currentLiveValue)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Write method mode & WRITE_SECURE_SETTINGS self-grant card
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "書込方式 (WRITE_SECURE_SETTINGS / Shizuku)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        WriteMethodMode.entries.forEach { mode ->
                            FilterChip(
                                selected = uiState.writeMethodMode == mode,
                                onClick = { onWriteMethodModeChange(mode) },
                                label = { Text(mode.shortLabel) },
                            )
                        }
                    }

                    Text(
                        text = uiState.writeMethodMode.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    if (uiState.shizukuStatus.isReady) {
                        Button(
                            onClick = onGrantWriteSecureSettings,
                            enabled = !uiState.isBusy,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Rounded.AdminPanelSettings, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (uiState.hasWriteSecureSettings) {
                                    "WRITE_SECURE_SETTINGS 再付与 & 直接書込テスト"
                                } else {
                                    "Shizukuで WRITE_SECURE_SETTINGS を自分に付与"
                                },
                            )
                        }
                    }

                    if (uiState.hasWriteSecureSettings) {
                        FilledTonalButton(
                            onClick = onRunDirectWriteVerification,
                            enabled = !uiState.isBusy,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("WRITE_SECURE_SETTINGS 直接書込テスト (Shizuku不要)")
                        }
                        Text(
                            text = "✓ WRITE_SECURE_SETTINGS 許可済み — 手動切替・クイック設定タイル・自動切替は Shizuku 未起動でも動作します。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary,
                            fontWeight = FontWeight.Medium,
                        )
                    } else if (!uiState.shizukuStatus.isReady) {
                        Text(
                            text = "※ WRITE_SECURE_SETTINGS を付与するには、Shizuku を1回起動して上のボタンから付与するか、PC から adb shell pm grant を実行してください。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    uiState.selfGrantTestSummary?.let { summary ->
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = summary,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }
                }
            }
        }

        // 1-tap toggle test card
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Rounded.Vibration, null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                text = "手動テスト切替",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        IconButton(
                            onClick = onRefreshCurrentValue,
                            enabled = canRead,
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "現在値を再読込")
                        }
                    }

                    if (!uiState.savedTarget.isConfigured()) {
                        Text(
                            text = "切替ターゲットが未設定です。下のフォームまたは「キー特定」タブから設定を保存してください。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = "${uiState.savedTarget.namespace.cliName} / ${uiState.savedTarget.key}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                )
                                val stateLabel = when (isCurrentlyOn) {
                                    true -> "現在: ON (${uiState.currentLiveValue})"
                                    false -> "現在: OFF (${uiState.currentLiveValue})"
                                    null -> "現在値: ${uiState.currentLiveValue ?: "(未取得 / 未設定)"}"
                                }
                                Text(
                                    text = stateLabel,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "ON値: ${uiState.savedTarget.onValue}  /  OFF値: ${uiState.savedTarget.offValue}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                        }

                        if (!canOperate && !uiState.isBusy) {
                            Text(
                                text = when (uiState.writeMethodMode) {
                                    WriteMethodMode.WRITE_SECURE_SETTINGS_ONLY ->
                                        "※ WRITE_SECURE_SETTINGS が未許可です。Shizukuで付与するか、書込方式を「自動 / Shizukuのみ」へ切り替えてください。"
                                    WriteMethodMode.SHIZUKU_ONLY ->
                                        "※ Shizuku を起動・許可すると切替できます。"
                                    WriteMethodMode.AUTO ->
                                        "※ WRITE_SECURE_SETTINGS または Shizuku 権限を許可すると切替できます。"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }

                        Button(
                            onClick = onToggleSavedTarget,
                            enabled = canOperate,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                        ) {
                            Text(
                                text = when (isCurrentlyOn) {
                                    true -> "1タップで OFF (${uiState.savedTarget.offValue}) に切替"
                                    false -> "1タップで ON (${uiState.savedTarget.onValue}) に切替"
                                    null -> "1タップで ON/OFF 切替"
                                },
                                fontWeight = FontWeight.Bold,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilledTonalButton(
                                onClick = { onApplyExplicitMode(true) },
                                enabled = canOperate,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("ON値 (${uiState.savedTarget.onValue})")
                            }
                            FilledTonalButton(
                                onClick = { onApplyExplicitMode(false) },
                                enabled = canOperate,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("OFF値 (${uiState.savedTarget.offValue})")
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = onCaptureManualBackup,
                                enabled = canRead,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.History, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("現在値を元値保存")
                            }
                            OutlinedButton(
                                onClick = onRestoreOriginalBackup,
                                enabled = uiState.canRestoreBackup,
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error,
                                ),
                            ) {
                                Icon(Icons.Rounded.Restore, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("元値へ復元")
                            }
                        }
                    }
                }
            }
        }

        // Execution & error diagnostic log card
        if (uiState.executionLogs.isNotEmpty()) {
            item {
                ExecutionLogCard(
                    logs = uiState.executionLogs,
                    onClear = onClearExecutionLogs,
                )
            }
        }

        // Target key config editor card
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "切替対象キーの設定",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SettingsNamespace.entries.forEach { ns ->
                            FilterChip(
                                selected = uiState.editNamespace == ns,
                                onClick = { onEditNamespaceChange(ns) },
                                label = { Text(ns.label) },
                            )
                        }
                    }

                    OutlinedTextField(
                        value = uiState.editKey,
                        onValueChange = onEditKeyChange,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("設定キー名 (例: VIB_FEEDBACK_MAGNITUDE)") },
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = uiState.editOnValue,
                            onValueChange = onEditOnValueChange,
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            label = { Text("ON時の値") },
                        )
                        IconButton(onClick = onSwapOnOffValues) {
                            Icon(Icons.Rounded.SwapHoriz, contentDescription = "ONとOFFの値を入替")
                        }
                        OutlinedTextField(
                            value = uiState.editOffValue,
                            onValueChange = onEditOffValueChange,
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            label = { Text("OFF時の値") },
                        )
                    }

                    Button(
                        onClick = onSaveTargetConfig,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("設定を保存")
                    }
                }
            }
        }

        // Quick Settings Tile card
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "クイック設定パネル (タイル)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "保存済みのキーを通知パネルのクイック設定タイル「システムバイブ」から1タップで ON/OFF 切替できます。WRITE_SECURE_SETTINGS 許可時は Shizuku 未起動でも動作します。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        FilledTonalButton(
                            onClick = onRequestAddQuickTile,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.AddToHomeScreen, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("クイック設定パネルにタイルを追加")
                        }
                    } else {
                        Text(
                            text = "通知パネルの編集画面から「システムバイブ」タイルをドラッグして追加してください。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AutomationRulesTab(
    uiState: MainUiState,
    onOpenExactAlarmSettings: () -> Unit,
    onRequestLocationPermission: () -> Unit,
    onProbeCurrentSsid: () -> String?,
    onUpsertRule: (AutomationRule) -> Unit,
    onSetRuleEnabled: (String, Boolean) -> Unit,
    onDeleteRule: (String) -> Unit,
    onClearExecutionLogs: () -> Unit,
) {
    var showEditor by remember { mutableStateOf(false) }
    var editingRule by remember { mutableStateOf<AutomationRule?>(null) }

    if (showEditor) {
        RuleEditorDialog(
            initialRule = editingRule,
            hasLocationPermission = uiState.hasLocationPermission,
            onRequestLocationPermission = onRequestLocationPermission,
            onProbeCurrentSsid = onProbeCurrentSsid,
            onDismiss = { showEditor = false },
            onSave = { saved ->
                onUpsertRule(saved)
                showEditor = false
            },
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "複数ルール自動切替（ガード条件対応）",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "24時間常駐サービスは使わず、AlarmManager のイベント起動のみで複数ルール（曜日リピート・充電/Wi-Fi/SSID/画面消灯/静止ガード条件付き）を実行します。端末再起動後も自動で再予約されます。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Button(
                        onClick = {
                            editingRule = null
                            showEditor = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("新しいルールを追加")
                    }

                    if (!uiState.savedTarget.isConfigured()) {
                        Text(
                            text = "※ ON値/OFF値ルールを実行するには、先に「切替・タイル」タブで対象キーを保存してください。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    if (!uiState.canScheduleExactAlarms && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        OutlinedButton(
                            onClick = onOpenExactAlarmSettings,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("正確なアラーム権限を許可する（推奨）")
                        }
                    }
                }
            }
        }

        if (uiState.automationRules.isEmpty()) {
            item {
                EmptyHintCard(
                    title = "自動化ルールはまだありません",
                    body = "「新しいルールを追加」から、就寝時バイブOFF（毎日 23:00・充電中のみ・画面消灯中のみ等）や起床時バイブON などの複数ルールを作成できます。",
                )
            }
        } else {
            items(
                items = uiState.automationRules,
                key = { it.id },
            ) { rule ->
                AutomationRuleCard(
                    rule = rule,
                    onToggleEnabled = { enabled -> onSetRuleEnabled(rule.id, enabled) },
                    onEdit = {
                        editingRule = rule
                        showEditor = true
                    },
                    onDelete = { onDeleteRule(rule.id) },
                )
            }
        }

        if (uiState.executionLogs.isNotEmpty()) {
            item {
                ExecutionLogCard(
                    logs = uiState.executionLogs,
                    onClear = onClearExecutionLogs,
                    title = "実行・スキップ・エラーログ",
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AutomationRuleCard(
    rule: AutomationRule,
    onToggleEnabled: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val guardTags = rule.guard.summaryLabels()

    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = ScheduleTimeCalculator.formatHourMinute(rule.hour, rule.minute),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Surface(
                            shape = MaterialTheme.shapes.extraSmall,
                            color = MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Text(
                                text = rule.action.label,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Text(
                        text = "${rule.displayName()} ・ ${rule.repeatSummary()}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                }

                Switch(
                    checked = rule.enabled,
                    onCheckedChange = onToggleEnabled,
                )
            }

            if (guardTags.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    guardTags.forEach { tag ->
                        Surface(
                            shape = MaterialTheme.shapes.extraSmall,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Text(
                                text = tag,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = "ガード条件: なし（時刻どおり実行）",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            val nextText = if (rule.enabled && rule.nextTriggerAtEpochMs != null) {
                "次回予約: ${ScheduleTimeCalculator.formatEpochDateTimeWithDay(rule.nextTriggerAtEpochMs)}"
            } else {
                "無効"
            }
            Text(
                text = nextText,
                style = MaterialTheme.typography.labelMedium,
                color = if (rule.enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (rule.enabled) FontWeight.Bold else FontWeight.Normal,
            )

            rule.lastRunSummary?.let { summary ->
                Text(
                    text = "前回: $summary",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onEdit) {
                    Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("編集")
                }
                TextButton(
                    onClick = onDelete,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Icon(Icons.Rounded.DeleteOutline, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("削除")
                }
            }
        }
    }
}

@Composable
private fun ExecutionLogCard(
    logs: List<ExecutionLogEntry>,
    onClear: () -> Unit,
    title: String = "実行・エラー詳細ログ",
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "$title (${logs.size}件)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                TextButton(
                    onClick = onClear,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text("クリア")
                }
            }

            logs.take(8).forEach { entry ->
                val time = ScheduleTimeCalculator.formatEpochDateTime(entry.timestampEpochMs)
                val prefix = if (entry.isError) "ERR" else "OK"
                val textColor = if (entry.isError) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
                Text(
                    text = "[$time][$prefix][${entry.backendLabel}] ${entry.message}",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = textColor,
                )
            }
        }
    }
}

@Composable
private fun EmptyHintCard(
    title: String,
    body: String,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
