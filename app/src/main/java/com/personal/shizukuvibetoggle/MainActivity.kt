package com.personal.shizukuvibetoggle

import android.Manifest
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.personal.shizukuvibetoggle.shizuku.ShizukuSettingsGateway
import com.personal.shizukuvibetoggle.tile.VibeQuickTileService
import com.personal.shizukuvibetoggle.ui.MainScreen
import com.personal.shizukuvibetoggle.ui.MainViewModel
import com.personal.shizukuvibetoggle.ui.theme.ShizukuVibeToggleTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.onLocationPermissionResult(granted)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            ShizukuVibeToggleTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()

                MainScreen(
                    uiState = uiState,
                    onSelectTab = viewModel::selectTab,
                    onRefreshStatus = { viewModel.refreshShizukuStatus(allowAutoRequest = false) },
                    onRequestShizukuPermission = viewModel::requestShizukuPermission,
                    onOpenShizukuApp = ::openShizukuApp,
                    onGrantWriteSecureSettingsViaShizuku = viewModel::grantWriteSecureSettingsViaShizuku,
                    onRunDirectWriteVerification = viewModel::runDirectWriteVerificationOnly,
                    onRequestLocationPermission = {
                        locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                    },
                    onProbeCurrentSsid = viewModel::probeCurrentSsid,
                    onOpenSoundSettings = ::openSoundSettings,
                    onRequestAddQuickTile = ::requestAddQuickSettingsTile,
                    onOpenExactAlarmSettings = ::openExactAlarmSettings,
                    onCaptureSnapshot = viewModel::captureSnapshot,
                    onClearSnapshots = viewModel::clearSnapshots,
                    onSearchQueryChange = viewModel::updateSearchQuery,
                    onNamespaceFilterChange = viewModel::updateNamespaceFilter,
                    onShowAllSnapshotEntriesChange = viewModel::setShowAllSnapshotEntries,
                    onAdoptDiffEntry = viewModel::adoptDiffEntry,
                    onAdoptSnapshotEntry = viewModel::adoptSnapshotEntry,
                    onWriteMethodModeChange = viewModel::updateWriteMethodMode,
                    onEditNamespaceChange = viewModel::updateEditNamespace,
                    onEditKeyChange = viewModel::updateEditKey,
                    onEditOnValueChange = viewModel::updateEditOnValue,
                    onEditOffValueChange = viewModel::updateEditOffValue,
                    onSwapOnOffValues = viewModel::swapOnOffValues,
                    onSaveTargetConfig = viewModel::saveTargetConfig,
                    onRefreshCurrentValue = { viewModel.refreshCurrentLiveValue(silent = false) },
                    onToggleSavedTarget = viewModel::toggleSavedTarget,
                    onApplyExplicitMode = viewModel::applyExplicitMode,
                    onRestoreOriginalBackup = viewModel::restoreOriginalBackup,
                    onCaptureManualBackup = viewModel::captureManualBackupForCurrentTarget,
                    onClearExecutionLogs = viewModel::clearExecutionLogs,
                    onUpsertAutomationRule = viewModel::upsertAutomationRule,
                    onSetAutomationRuleEnabled = viewModel::setAutomationRuleEnabled,
                    onDeleteAutomationRule = viewModel::deleteAutomationRule,
                    onConsumeSnackbar = viewModel::consumeSnackbar,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onResume()
    }

    override fun onStop() {
        viewModel.onStop()
        super.onStop()
    }

    private fun openShizukuApp() {
        val launchIntent = packageManager.getLaunchIntentForPackage(ShizukuSettingsGateway.SHIZUKU_PACKAGE)
        if (launchIntent != null) {
            startActivity(launchIntent)
        } else {
            Toast.makeText(this, "Shizuku アプリが見つかりません", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openSoundSettings() {
        runCatching {
            startActivity(Intent(Settings.ACTION_SOUND_SETTINGS))
        }.onFailure {
            runCatching { startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }
    }

    private fun openExactAlarmSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                startActivity(
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                        data = Uri.parse("package:$packageName")
                    },
                )
            }.onFailure {
                Toast.makeText(this, "アラーム設定画面を開けませんでした", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun requestAddQuickSettingsTile() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val statusBarManager = getSystemService(StatusBarManager::class.java) ?: return
        statusBarManager.requestAddTileService(
            ComponentName(this, VibeQuickTileService::class.java),
            getString(R.string.tile_label),
            Icon.createWithResource(this, R.drawable.ic_tile_vibe),
            mainExecutor,
        ) { resultCode ->
            val msg = when (resultCode) {
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                    "クイック設定タイルを追加しました"
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                    "クイック設定タイルはすでに追加済みです"
                else ->
                    "クイック設定タイルの追加がキャンセルされました"
            }
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }
    }
}
