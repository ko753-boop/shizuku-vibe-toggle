package com.personal.shizukuvibetoggle.tile

import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.personal.shizukuvibetoggle.data.AndroidSystemSettingsAccessor
import com.personal.shizukuvibetoggle.data.VibePrefsStore
import com.personal.shizukuvibetoggle.domain.HybridSettingsGateway
import com.personal.shizukuvibetoggle.domain.SafeSettingsController
import com.personal.shizukuvibetoggle.model.SettingsNamespace
import com.personal.shizukuvibetoggle.model.TargetSettingConfig
import com.personal.shizukuvibetoggle.model.WriteMethodMode
import com.personal.shizukuvibetoggle.shizuku.ShizukuSettingsGateway
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Quick Settings Tile providing 1-tap toggle for the saved system vibration key.
 * Supports direct WRITE_SETTINGS (no Shizuku required when permitted) and Shizuku fallback.
 */
class VibeQuickTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val isBusy = AtomicBoolean(false)

    override fun onStartListening() {
        super.onStartListening()
        refreshTileState()
    }

    override fun onClick() {
        super.onClick()
        if (!isBusy.compareAndSet(false, true)) return

        val store = VibePrefsStore(applicationContext)
        val config = store.getTargetConfig()
        if (!config.isConfigured()) {
            applyTileVisual(Tile.STATE_UNAVAILABLE, "アプリでキー設定")
            isBusy.set(false)
            return
        }

        applyTileVisual(qsTile?.state ?: Tile.STATE_INACTIVE, "切替中...")

        scope.launch {
            val shizukuGateway = ShizukuSettingsGateway(applicationContext)
            try {
                val directAccessor = AndroidSystemSettingsAccessor(applicationContext)
                val hybridGateway = HybridSettingsGateway(
                    directAccessor = directAccessor,
                    shizukuGateway = shizukuGateway,
                    modeProvider = store::getWriteMethodMode,
                )
                val controller = SafeSettingsController(hybridGateway, store)
                val result = controller.toggleTarget(config)
                result.fold(
                    onSuccess = { outcome ->
                        store.saveLastKnownValue(outcome.appliedValue)
                        val isOn = outcome.appliedAsOn == true
                        applyTileVisual(
                            state = if (isOn) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE,
                            subtitle = if (isOn) "ON (${outcome.appliedValue})" else "OFF (${outcome.appliedValue})",
                        )
                    },
                    onFailure = { error ->
                        applyTileVisual(
                            state = Tile.STATE_UNAVAILABLE,
                            subtitle = compactError(error.message),
                        )
                    },
                )
            } finally {
                shizukuGateway.releaseConnection()
                isBusy.set(false)
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun refreshTileState() {
        val store = VibePrefsStore(applicationContext)
        val config = store.getTargetConfig()
        if (!config.isConfigured()) {
            applyTileVisual(Tile.STATE_UNAVAILABLE, "キー未設定")
            return
        }

        // Immediately display cached state while refreshing live value
        renderValueState(config, store.getLastKnownValue())

        scope.launch {
            val directAccessor = AndroidSystemSettingsAccessor(applicationContext)
            val shizukuGateway = ShizukuSettingsGateway(applicationContext)
            val mode = store.getWriteMethodMode()

            val canUseDirect = config.namespace == SettingsNamespace.SYSTEM &&
                mode != WriteMethodMode.SHIZUKU_ONLY &&
                directAccessor.canWriteSystemSettings()

            val hybridGateway = HybridSettingsGateway(
                directAccessor = directAccessor,
                shizukuGateway = shizukuGateway,
                modeProvider = { mode },
            )

            try {
                if (!canUseDirect && mode != WriteMethodMode.SYSTEM_ONLY) {
                    val status = shizukuGateway.awaitBinderReady(timeoutMs = 1500L)
                    if (!status.isBinderAlive) {
                        applyTileVisual(Tile.STATE_UNAVAILABLE, "Shizuku未起動")
                        return@launch
                    }
                    if (!status.isPermissionGranted) {
                        applyTileVisual(Tile.STATE_UNAVAILABLE, "Shizuku未許可")
                        return@launch
                    }
                } else if (mode == WriteMethodMode.SYSTEM_ONLY && !canUseDirect) {
                    applyTileVisual(Tile.STATE_UNAVAILABLE, "標準権限未許可")
                    return@launch
                }

                val currentResult = hybridGateway.getValue(config.namespace, config.key.trim())
                currentResult.fold(
                    onSuccess = { currentValue ->
                        store.saveLastKnownValue(currentValue)
                        renderValueState(config, currentValue)
                    },
                    onFailure = { err ->
                        applyTileVisual(Tile.STATE_UNAVAILABLE, compactError(err.message))
                    },
                )
            } finally {
                shizukuGateway.releaseConnection()
            }
        }
    }

    private fun renderValueState(config: TargetSettingConfig, currentValue: String?) {
        when (config.isCurrentlyOn(currentValue)) {
            true -> applyTileVisual(Tile.STATE_ACTIVE, "ON ($currentValue)")
            false -> applyTileVisual(Tile.STATE_INACTIVE, "OFF ($currentValue)")
            null -> {
                val sub = if (currentValue == null) "タップで切替" else "値: $currentValue"
                applyTileVisual(Tile.STATE_INACTIVE, sub)
            }
        }
    }

    private fun applyTileVisual(state: Int, subtitle: String) {
        val tile = qsTile ?: return
        tile.state = state
        tile.label = getString(com.personal.shizukuvibetoggle.R.string.tile_label)
        tile.subtitle = subtitle
        tile.updateTile()
    }

    private fun compactError(message: String?): String = when {
        message == null -> "エラー"
        message.contains("WRITE_SETTINGS") -> "標準権限未許可"
        message.contains("未起動") -> "Shizuku未起動"
        message.contains("未許可") -> "Shizuku未許可"
        else -> "切替失敗"
    }

    companion object {
        fun requestTileUpdate(context: Context) {
            runCatching {
                requestListeningState(
                    context.applicationContext,
                    ComponentName(context.applicationContext, VibeQuickTileService::class.java),
                )
            }
        }
    }
}
