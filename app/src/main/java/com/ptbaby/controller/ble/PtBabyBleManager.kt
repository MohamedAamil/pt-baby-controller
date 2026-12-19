package com.ptbaby.controller.ble

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.ptbaby.controller.ble.PtBabyBleConstants.toPrettyHex
import com.ptbaby.controller.ble.PtBabyBleConstants.toPrintableAscii
import com.ptbaby.controller.data.BleConnectionState
import com.ptbaby.controller.data.BleLogEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import java.util.UUID

class PtBabyBleManager(context: Context) {

    private val appContext = context.applicationContext
    private val bluetoothManager =
        appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter?
        get() = bluetoothManager?.adapter

    private val mainHandler = Handler(Looper.getMainLooper())
    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    private var gatt: BluetoothGatt? = null
    private var scanCallback: ScanCallback? = null
    private var scanningStopRunnable: Runnable? = null
    private val descriptorQueue = ArrayDeque<BluetoothGattDescriptor>()
    private var isWritingDescriptor = false
    private val charMap = mutableMapOf<UUID, BluetoothGattCharacteristic>()

    private val _connectionState = MutableStateFlow(BleConnectionState.DISCONNECTED)
    val connectionState: StateFlow<BleConnectionState> = _connectionState.asStateFlow()

    private val _connectedDeviceLabel = MutableStateFlow("")
    val connectedDeviceLabel: StateFlow<String> = _connectedDeviceLabel.asStateFlow()

    private val _discoveredDevices = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    val discoveredDevices: StateFlow<List<Pair<String, String>>> = _discoveredDevices.asStateFlow()

    private val _logs = MutableStateFlow<List<BleLogEntry>>(emptyList())
    val logs: StateFlow<List<BleLogEntry>> = _logs.asStateFlow()

    fun hasBlePermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_SCAN) ==
                PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    fun isBluetoothEnabled(): Boolean = bluetoothAdapter?.isEnabled == true

    @SuppressLint("MissingPermission")
    fun scanAndConnect(preferredAddress: String = PtBabyBleConstants.BLE_DEVICE_ADDRESS) {
        if (!hasBlePermissions()) {
            appendLog("ERR", "ble", "Bluetooth permissions are not granted.")
            return
        }
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            appendLog("ERR", "ble", "Bluetooth is disabled on this phone.")
            return
        }

        // First try bonded device match for instant connection
        val bondedMatch = adapter.bondedDevices.firstOrNull {
            it.address.equals(preferredAddress, ignoreCase = true) ||
                it.name?.equals(PtBabyBleConstants.BLE_DEVICE_NAME, ignoreCase = true) == true
        }
        if (bondedMatch != null) {
            appendLog("INFO", "ble", "Found paired ${bondedMatch.name ?: "device"} (${bondedMatch.address}), connecting...")
            connectToDevice(bondedMatch)
            return
        }

        val scanner = adapter.bluetoothLeScanner
        if (scanner == null) {
            appendLog("ERR", "ble", "BLE scanner unavailable.")
            return
        }

        stopScan()
        _discoveredDevices.value = emptyList()
        _connectionState.value = BleConnectionState.SCANNING
        appendLog("INFO", "scan", "Scanning for PT-BABY app / service 03b80e5a...")

        val seen = linkedMapOf<String, String>()
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val device = result.device ?: return
                val addr = device.address ?: return
                val name = result.scanRecord?.deviceName ?: device.name.orEmpty()
                val hasTargetService = result.scanRecord?.serviceUuids?.any {
                    it.uuid == PtBabyBleConstants.SERVICE_UUID
                } == true
                val isMatch = addr.equals(preferredAddress, ignoreCase = true) ||
                    name.contains("pt-baby", ignoreCase = true) ||
                    hasTargetService

                if (isMatch || name.isNotBlank()) {
                    val label = name.ifBlank { "BLE Device" }
                    if (seen.put(addr, label) == null) {
                        _discoveredDevices.value = seen.entries.map { it.key to it.value }
                    }
                }

                if (isMatch) {
                    appendLog("INFO", "scan", "Matched $name ($addr), connecting...")
                    stopScan()
                    connectToDevice(device)
                }
            }

            override fun onScanFailed(errorCode: Int) {
                appendLog("ERR", "scan", "Scan failed (code=$errorCode)")
                _connectionState.value = BleConnectionState.DISCONNECTED
            }
        }
        scanCallback = cb

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        scanner.startScan(null, settings, cb)

        val stopper = Runnable {
            if (_connectionState.value == BleConnectionState.SCANNING) {
                stopScan()
                _connectionState.value = BleConnectionState.DISCONNECTED
                appendLog("INFO", "scan", "Scan finished.")
            }
        }
        scanningStopRunnable = stopper
        mainHandler.postDelayed(stopper, 10_000L)
    }

    @SuppressLint("MissingPermission")
    fun connectByAddress(address: String) {
        if (!hasBlePermissions()) {
            appendLog("ERR", "ble", "Bluetooth permissions are not granted.")
            return
        }
        val adapter = bluetoothAdapter ?: run {
            appendLog("ERR", "ble", "Bluetooth adapter unavailable.")
            return
        }
        stopScan()
        try {
            val device = adapter.getRemoteDevice(address.uppercase(Locale.US))
            connectToDevice(device)
        } catch (e: IllegalArgumentException) {
            appendLog("ERR", "ble", "Invalid Bluetooth address: $address")
        }
    }

    @SuppressLint("MissingPermission")
    private fun connectToDevice(device: BluetoothDevice) {
        disconnect()
        _connectionState.value = BleConnectionState.CONNECTING
        _connectedDeviceLabel.value = "${device.name ?: "PT-BABY app"} (${device.address})"
        gatt = device.connectGatt(appContext, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        scanningStopRunnable?.let { mainHandler.removeCallbacks(it) }
        scanningStopRunnable = null
        val cb = scanCallback ?: return
        scanCallback = null
        try {
            bluetoothAdapter?.bluetoothLeScanner?.stopScan(cb)
        } catch (_: Exception) {
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        stopScan()
        descriptorQueue.clear()
        isWritingDescriptor = false
        charMap.clear()
        gatt?.let {
            try {
                it.disconnect()
                it.close()
            } catch (_: Exception) {
            }
        }
        gatt = null
        _connectionState.value = BleConnectionState.DISCONNECTED
        _connectedDeviceLabel.value = ""
    }

    @SuppressLint("MissingPermission")
    fun writeHex(characteristicUuidString: String, hexInput: String): Boolean {
        if (!hasBlePermissions()) {
            appendLog("ERR", "tx", "Missing Bluetooth permissions.")
            return false
        }
        val currentGatt = gatt
        if (currentGatt == null || _connectionState.value != BleConnectionState.READY) {
            appendLog("ERR", "tx", "Not connected to BLE service.")
            return false
        }
        val bytes = PtBabyBleConstants.parseHex(hexInput)
        if (bytes == null) {
            appendLog("ERR", "tx", "Invalid hex payload: \"$hexInput\"")
            return false
        }
        val uuid = runCatching { UUID.fromString(characteristicUuidString) }.getOrNull()
        val ch = uuid?.let { charMap[it] }
        if (ch == null) {
            appendLog("ERR", "tx", "Characteristic not found: $characteristicUuidString")
            return false
        }

        val success = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            currentGatt.writeCharacteristic(
                ch,
                bytes,
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            ) == BluetoothGatt.GATT_SUCCESS
        } else {
            @Suppress("DEPRECATION")
            ch.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            @Suppress("DEPRECATION")
            ch.value = bytes
            @Suppress("DEPRECATION")
            currentGatt.writeCharacteristic(ch)
        }

        val short = PtBabyBleConstants.shortLabel(ch.uuid)
        if (success) {
            appendLog("TX", short, "${bytes.toPrettyHex()}  |  ${bytes.toPrintableAscii()}")
        } else {
            appendLog("ERR", short, "Write rejected for ${bytes.toPrettyHex()}")
        }
        return success
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }

    private fun appendLog(direction: String, characteristic: String, message: String) {
        val entry = BleLogEntry(
            timestamp = timeFormat.format(Date()),
            direction = direction,
            characteristic = characteristic,
            message = message
        )
        mainHandler.post {
            val updated = _logs.value + entry
            _logs.value = if (updated.size > 150) updated.takeLast(150) else updated
        }
    }

    @SuppressLint("MissingPermission")
    private fun enableNotify(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
        g.setCharacteristicNotification(characteristic, true)
        val cccd = characteristic.getDescriptor(PtBabyBleConstants.CCCD_UUID) ?: return
        descriptorQueue.add(cccd)
        processNextDescriptor(g)
    }

    @SuppressLint("MissingPermission")
    private fun processNextDescriptor(g: BluetoothGatt) {
        if (isWritingDescriptor) return
        val next = descriptorQueue.pollFirst() ?: run {
            _connectionState.value = BleConnectionState.READY
            appendLog("INFO", "ble", "Ready — listening for notifications.")
            return
        }
        isWritingDescriptor = true
        val ok = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeDescriptor(
                next,
                BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            ) == BluetoothGatt.GATT_SUCCESS
        } else {
            @Suppress("DEPRECATION")
            next.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            @Suppress("DEPRECATION")
            g.writeDescriptor(next)
        }
        if (!ok) {
            isWritingDescriptor = false
            appendLog("ERR", PtBabyBleConstants.shortLabel(next.characteristic.uuid), "Failed to enable notify")
            processNextDescriptor(g)
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                _connectionState.value = BleConnectionState.DISCOVERING_SERVICES
                appendLog("INFO", "ble", "Connected. Discovering GATT services...")
                g.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                descriptorQueue.clear()
                isWritingDescriptor = false
                charMap.clear()
                try {
                    g.close()
                } catch (_: Exception) {
                }
                if (gatt === g) gatt = null
                _connectionState.value = BleConnectionState.DISCONNECTED
                _connectedDeviceLabel.value = ""
                appendLog("INFO", "ble", "Disconnected (status=$status).")
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                appendLog("ERR", "ble", "Service discovery failed (status=$status).")
                _connectionState.value = BleConnectionState.CONNECTED
                return
            }
            charMap.clear()
            descriptorQueue.clear()
            isWritingDescriptor = false

            val service = g.getService(PtBabyBleConstants.SERVICE_UUID)
            if (service == null) {
                appendLog("ERR", "ble", "Service 03b80e5a not found on device.")
                _connectionState.value = BleConnectionState.CONNECTED
                return
            }

            service.characteristics.forEach { ch ->
                charMap[ch.uuid] = ch
                val props = ch.properties
                val canNotify = (props and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0
                appendLog(
                    "INFO",
                    PtBabyBleConstants.shortLabel(ch.uuid),
                    "Found characteristic (notify=$canNotify)"
                )
                if (canNotify) {
                    enableNotify(g, ch)
                }
            }
            if (descriptorQueue.isEmpty() && !isWritingDescriptor) {
                _connectionState.value = BleConnectionState.READY
            }
        }

        override fun onDescriptorWrite(
            g: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int
        ) {
            isWritingDescriptor = false
            val short = PtBabyBleConstants.shortLabel(descriptor.characteristic.uuid)
            if (status == BluetoothGatt.GATT_SUCCESS) {
                appendLog("INFO", short, "Notifications enabled.")
            } else {
                appendLog("ERR", short, "CCCD write failed (status=$status).")
            }
            processNextDescriptor(g)
        }

        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            appendLog(
                "RX",
                PtBabyBleConstants.shortLabel(characteristic.uuid),
                "${value.toPrettyHex()}  |  ${value.toPrintableAscii()}"
            )
        }

        @Deprecated("Deprecated in API 33")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            val value = characteristic.value ?: return
            appendLog(
                "RX",
                PtBabyBleConstants.shortLabel(characteristic.uuid),
                "${value.toPrettyHex()}  |  ${value.toPrintableAscii()}"
            )
        }

        override fun onCharacteristicWrite(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                appendLog(
                    "ERR",
                    PtBabyBleConstants.shortLabel(characteristic.uuid),
                    "Write callback error (status=$status)"
                )
            }
        }
    }
}
