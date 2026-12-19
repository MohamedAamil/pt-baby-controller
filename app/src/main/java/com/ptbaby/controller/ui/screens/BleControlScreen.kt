package com.ptbaby.controller.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ptbaby.controller.ble.PtBabyBleConstants
import com.ptbaby.controller.data.BleConnectionState
import com.ptbaby.controller.ui.MainViewModel
import com.ptbaby.controller.ui.theme.MidnightCard
import com.ptbaby.controller.ui.theme.MidnightCardHigh
import com.ptbaby.controller.ui.theme.MoonGold
import com.ptbaby.controller.ui.theme.SageOk
import com.ptbaby.controller.ui.theme.SkySoft
import com.ptbaby.controller.ui.theme.SoftRose
import com.ptbaby.controller.ui.theme.TextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BleControlScreen(
    viewModel: MainViewModel,
    onRequestBlePermissions: () -> Unit,
    onOpenBluetoothSettings: () -> Unit
) {
    val bleState by viewModel.bleState.collectAsStateWithLifecycle()
    val deviceLabel by viewModel.bleDeviceLabel.collectAsStateWithLifecycle()
    val discovered by viewModel.bleDiscovered.collectAsStateWithLifecycle()
    val logs by viewModel.bleLogs.collectAsStateWithLifecycle()
    val presets by viewModel.presets.collectAsStateWithLifecycle()

    var selectedCharUuid by remember {
        mutableStateOf(PtBabyBleConstants.WRITABLE_CHARS.first().first)
    }
    var hexInput by remember { mutableStateOf("") }
    var presetLabel by remember { mutableStateOf("") }
    var showGuide by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(Modifier.height(8.dp))
            Text(
                text = "PT-BABY app (BLE)",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Inspect notifications & send saved swing control packets",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }

        // Connection Status Card
        item {
            val stateColor = when (bleState) {
                BleConnectionState.READY -> SageOk
                BleConnectionState.SCANNING,
                BleConnectionState.CONNECTING,
                BleConnectionState.CONNECTED,
                BleConnectionState.DISCOVERING_SERVICES -> SkySoft
                BleConnectionState.DISCONNECTED -> TextSecondary
            }
            val stateText = when (bleState) {
                BleConnectionState.DISCONNECTED -> "Disconnected"
                BleConnectionState.SCANNING -> "Scanning for PT-BABY app..."
                BleConnectionState.CONNECTING -> "Connecting..."
                BleConnectionState.CONNECTED -> "Connected (service pending)"
                BleConnectionState.DISCOVERING_SERVICES -> "Discovering GATT services..."
                BleConnectionState.READY -> "Ready — listening on notify chars"
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MidnightCard),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = when (bleState) {
                                BleConnectionState.READY -> Icons.Rounded.BluetoothConnected
                                BleConnectionState.SCANNING -> Icons.Rounded.BluetoothSearching
                                else -> Icons.Rounded.Bluetooth
                            },
                            contentDescription = null,
                            tint = stateColor,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stateText,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = stateColor
                            )
                            Text(
                                text = deviceLabel.ifBlank {
                                    "Default: ${PtBabyBleConstants.BLE_DEVICE_NAME} (${PtBabyBleConstants.BLE_DEVICE_ADDRESS})"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                        IconButton(onClick = onOpenBluetoothSettings) {
                            Icon(Icons.Rounded.Settings, contentDescription = "BT Settings", tint = MoonGold)
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (bleState == BleConnectionState.DISCONNECTED) {
                            Button(
                                onClick = {
                                    if (viewModel.bleManager.hasBlePermissions()) {
                                        viewModel.connectBlePreferred()
                                    } else {
                                        onRequestBlePermissions()
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Scan & Connect")
                            }
                        } else {
                            OutlinedButton(
                                onClick = { viewModel.bleManager.disconnect() },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Disconnect")
                            }
                        }
                    }

                    if (discovered.isNotEmpty() && bleState != BleConnectionState.READY) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Nearby BLE devices:",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                        Spacer(Modifier.height(4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            discovered.forEach { (addr, name) ->
                                FilterChip(
                                    selected = false,
                                    onClick = { viewModel.connectBleAddress(addr) },
                                    label = { Text("$name (${addr.takeLast(5)})") }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Saved Quick-Action Presets
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MidnightCard),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "Saved Command Presets (${presets.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(6.dp))
                    if (presets.isEmpty()) {
                        Text(
                            text = "No saved commands yet. Save verified hex packets below once captured from the official PT-Baby app.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            presets.forEach { preset ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MidnightCardHigh)
                                        .padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp)
                                ) {
                                    TextButton(
                                        onClick = {
                                            viewModel.bleManager.writeHex(
                                                preset.characteristicUuid,
                                                preset.hexPayload
                                            )
                                        },
                                        enabled = bleState == BleConnectionState.READY
                                    ) {
                                        Column {
                                            Text(
                                                text = preset.label,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MoonGold
                                            )
                                            Text(
                                                text = preset.hexPayload,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontFamily = FontFamily.Monospace,
                                                color = TextSecondary
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { viewModel.removeBlePreset(preset.id) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = "Delete preset",
                                            tint = TextSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Custom Hex Sender & Preset Saver
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MidnightCard),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "Send Raw Hex Packet",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PtBabyBleConstants.WRITABLE_CHARS.forEach { (uuid, label) ->
                            FilterChip(
                                selected = selectedCharUuid == uuid,
                                onClick = { selectedCharUuid = uuid },
                                label = { Text(label) }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = hexInput,
                        onValueChange = { hexInput = it },
                        label = { Text("Hex bytes (e.g. 00 01 02 00 00)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = presetLabel,
                        onValueChange = { presetLabel = it },
                        label = { Text("Optional preset label (e.g. Speed 2)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { viewModel.bleManager.writeHex(selectedCharUuid, hexInput) },
                            enabled = bleState == BleConnectionState.READY && hexInput.isNotBlank(),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Send")
                        }
                        FilledTonalButton(
                            onClick = {
                                val errFree = PtBabyBleConstants.parseHex(hexInput) != null
                                if (errFree && presetLabel.isNotBlank()) {
                                    viewModel.saveBlePreset(presetLabel, selectedCharUuid, hexInput)
                                    presetLabel = ""
                                }
                            },
                            enabled = presetLabel.isNotBlank() && PtBabyBleConstants.parseHex(hexInput) != null,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save Preset")
                        }
                    }
                }
            }
        }

        // Collapsible Protocol Capture Guide
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MidnightCard),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Info, contentDescription = null, tint = SkySoft, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "How to map swing buttons",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        IconButton(onClick = { showGuide = !showGuide }) {
                            Icon(
                                if (showGuide) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = "Toggle guide"
                            )
                        }
                    }
                    if (showGuide) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "No commands are guessed or hardcoded for safety. To map your swing's exact speed/timer buttons:\n" +
                                "1. Enable Developer Options → Enable Bluetooth HCI snoop log on Android.\n" +
                                "2. Open the official PT-Baby app and tap each button once (Speed 1–5, Timer, Power).\n" +
                                "3. Disable the log, grab the bugreport/btsnoop file, and open it in Wireshark.\n" +
                                "4. Filter for writes to UUID 7772e5db or 49535343-4c8a, then save those hex bytes as presets above.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }
        }

        // Live BLE Packet Log Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Live Packet Log (${logs.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                if (logs.isNotEmpty()) {
                    TextButton(onClick = { viewModel.bleManager.clearLogs() }) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Clear")
                    }
                }
            }
        }

        if (logs.isEmpty()) {
            item {
                Text(
                    text = "Connect to PT-BABY app to inspect incoming status packets (e.g. 00 01 02 00 00).",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        } else {
            items(logs.asReversed()) { entry ->
                val badgeColor = when (entry.direction) {
                    "RX" -> SageOk
                    "TX" -> MoonGold
                    "ERR" -> SoftRose
                    else -> SkySoft
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MidnightCard)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${entry.direction} • ${entry.characteristic}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = badgeColor
                        )
                        Text(
                            text = entry.timestamp,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = TextSecondary
                        )
                    }
                    Text(
                        text = entry.message,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}
