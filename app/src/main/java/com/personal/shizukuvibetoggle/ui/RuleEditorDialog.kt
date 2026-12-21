package com.personal.shizukuvibetoggle.ui

import android.app.TimePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.personal.shizukuvibetoggle.model.AutomationRule
import com.personal.shizukuvibetoggle.model.ChargingCondition
import com.personal.shizukuvibetoggle.model.RuleAction
import com.personal.shizukuvibetoggle.model.RuleGuardConfig
import com.personal.shizukuvibetoggle.model.ScreenCondition
import com.personal.shizukuvibetoggle.model.WifiCondition
import com.personal.shizukuvibetoggle.schedule.ScheduleTimeCalculator

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RuleEditorDialog(
    initialRule: AutomationRule?,
    hasLocationPermission: Boolean,
    onRequestLocationPermission: () -> Unit,
    onProbeCurrentSsid: () -> String?,
    onDismiss: () -> Unit,
    onSave: (AutomationRule) -> Unit,
) {
    val context = LocalContext.current
    val base = initialRule ?: AutomationRule(
        name = "",
        enabled = true,
        action = RuleAction.APPLY_OFF,
        hour = 23,
        minute = 0,
        repeatDays = AutomationRule.ALL_DAYS,
    )

    var name by remember(base.id) { mutableStateOf(base.name) }
    var action by remember(base.id) { mutableStateOf(base.action) }
    var hour by remember(base.id) { mutableIntStateOf(base.hour) }
    var minute by remember(base.id) { mutableIntStateOf(base.minute) }
    var repeatDays by remember(base.id) { mutableStateOf(base.repeatDays) }

    var chargingCondition by remember(base.id) { mutableStateOf(base.guard.chargingCondition) }
    var wifiCondition by remember(base.id) { mutableStateOf(base.guard.wifiCondition) }
    var requiredSsid by remember(base.id) { mutableStateOf(base.guard.requiredSsid) }
    var screenCondition by remember(base.id) { mutableStateOf(base.guard.screenCondition) }
    var requireDeviceStill by remember(base.id) { mutableStateOf(base.guard.requireDeviceStill) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initialRule == null) "自動化ルールを追加" else "自動化ルールを編集",
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("ルール名 (任意・例: 就寝バイブOFF)") },
                )

                // Action selection
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "実行アクション",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        RuleAction.entries.forEach { item ->
                            FilterChip(
                                selected = action == item,
                                onClick = { action = item },
                                label = { Text(item.label) },
                            )
                        }
                    }
                }

                // Time selection
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "実行時刻",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    OutlinedButton(
                        onClick = {
                            TimePickerDialog(
                                context,
                                { _, h, m ->
                                    hour = h
                                    minute = m
                                },
                                hour,
                                minute,
                                true,
                            ).show()
                        },
                    ) {
                        Icon(Icons.Rounded.AccessTime, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = ScheduleTimeCalculator.formatHourMinute(hour, minute),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                // Repeat presets & weekday chips
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "繰り返し設定",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        FilterChip(
                            selected = repeatDays.isEmpty(),
                            onClick = { repeatDays = emptySet() },
                            label = { Text("単発") },
                        )
                        FilterChip(
                            selected = repeatDays == AutomationRule.ALL_DAYS,
                            onClick = { repeatDays = AutomationRule.ALL_DAYS },
                            label = { Text("毎日") },
                        )
                        FilterChip(
                            selected = repeatDays == AutomationRule.WEEKDAYS,
                            onClick = { repeatDays = AutomationRule.WEEKDAYS },
                            label = { Text("平日") },
                        )
                        FilterChip(
                            selected = repeatDays == AutomationRule.WEEKENDS,
                            onClick = { repeatDays = AutomationRule.WEEKENDS },
                            label = { Text("週末") },
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        (1..7).forEach { isoDay ->
                            val selected = isoDay in repeatDays
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    repeatDays = if (selected) {
                                        repeatDays - isoDay
                                    } else {
                                        repeatDays + isoDay
                                    }
                                },
                                label = { Text(AutomationRule.dayLabel(isoDay)) },
                            )
                        }
                    }
                }

                HorizontalDivider()

                Text(
                    text = "実行ガード条件（すべて一致した時のみ実行）",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )

                // Charging condition
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("充電状態", style = MaterialTheme.typography.labelSmall)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        ChargingCondition.entries.forEach { cond ->
                            FilterChip(
                                selected = chargingCondition == cond,
                                onClick = { chargingCondition = cond },
                                label = { Text(cond.label) },
                            )
                        }
                    }
                }

                // Wi-Fi condition
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Wi-Fi 接続状態", style = MaterialTheme.typography.labelSmall)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        WifiCondition.entries.forEach { cond ->
                            FilterChip(
                                selected = wifiCondition == cond,
                                onClick = { wifiCondition = cond },
                                label = { Text(cond.label) },
                            )
                        }
                    }
                }

                // Optional SSID
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = requiredSsid,
                        onValueChange = { requiredSsid = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("指定 Wi-Fi SSID (任意・空欄なら指定なし)") },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!hasLocationPermission) {
                            OutlinedButton(onClick = onRequestLocationPermission) {
                                Text("位置情報権限を許可")
                            }
                        } else {
                            OutlinedButton(
                                onClick = {
                                    onProbeCurrentSsid()?.let { ssid -> requiredSsid = ssid }
                                },
                            ) {
                                Icon(Icons.Rounded.Wifi, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("現在のSSIDを入力")
                            }
                        }
                    }
                }

                // Screen condition
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("画面状態", style = MaterialTheme.typography.labelSmall)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        ScreenCondition.entries.forEach { cond ->
                            FilterChip(
                                selected = screenCondition == cond,
                                onClick = { screenCondition = cond },
                                label = { Text(cond.label) },
                            )
                        }
                    }
                }

                // Stillness condition
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "静止判定 (単発センサー計測)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "実行直前に約1.8秒だけ加速度を確認し、歩行・電車内での誤作動を防止",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = requireDeviceStill,
                        onCheckedChange = { requireDeviceStill = it },
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val saved = base.copy(
                        name = name.trim(),
                        action = action,
                        hour = hour,
                        minute = minute,
                        repeatDays = repeatDays,
                        guard = RuleGuardConfig(
                            chargingCondition = chargingCondition,
                            wifiCondition = wifiCondition,
                            requiredSsid = requiredSsid.trim(),
                            screenCondition = screenCondition,
                            requireDeviceStill = requireDeviceStill,
                        ),
                    )
                    onSave(saved)
                },
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("キャンセル")
            }
        },
    )
}
