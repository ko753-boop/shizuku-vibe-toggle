package com.personal.shizukuvibetoggle.tile

import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.personal.shizukuvibetoggle.data.VibePrefsStore
import com.personal.shizukuvibetoggle.domain.SafeSettingsController
import com.personal.shizukuvibetoggle.model.TargetSettingConfig
import com.personal.shizukuvibetoggle.shizuku.ShizukuSettingsGateway
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Quick Settings Tile providing 1-tap toggle for the saved system vibration key via Shizuku.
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
            try {
                val gateway = ShizukuSettingsGateway(applicationContext)
                val controller = SafeSettingsController(gateway, store)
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

        // Immediately display cached state while refreshing from Shizuku
        renderValueState(config, store.getLastKnownValue())

        scope.launch {
            val gateway = ShizukuSettingsGateway(applicationContext)
            val status = gateway.awaitBinderReady(timeoutMs = 1500L)
            if (!status.isBinderAlive) {
                applyTileVisual(Tile.STATE_UNAVAILABLE, "Shizuku未起動")
                return@launch
            }
            if (!status.isPermissionGranted) {
                applyTileVisual(Tile.STATE_UNAVAILABLE, "Shizuku未許可")
                return@launch
            }
            val currentResult = gateway.getValue(config.namespace, config.key.trim())
            currentResult.fold(
                onSuccess = { currentValue ->
                    store.saveLastKnownValue(currentValue)
                    renderValueState(config, currentValue)
                },
                onFailure = { err ->
                    applyTileVisual(Tile.STATE_UNAVAILABLE, compactError(err.message))
                },
            )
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
