package com.slu.campus.online.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.util.UUID

/**
 * Android GATT transport for KLCXKJ water meters (service FF00, notify FF01, write FF02).
 * All Bluetooth permission checks happen in the UI before this class is used.
 */
@SuppressLint("MissingPermission")
class AndroidBleClient(context: Context) : BleClient {
    private companion object {
        val SERVICE_UUID: UUID = UUID.fromString("0000FF00-0000-1000-8000-00805F9B34FB")
        val NOTIFY_UUID: UUID = UUID.fromString("0000FF01-0000-1000-8000-00805F9B34FB")
        val WRITE_UUID: UUID = UUID.fromString("0000FF02-0000-1000-8000-00805F9B34FB")
        val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

        const val CHUNK = 20
        const val CHUNK_GAP_MS = 20L
        const val CMD_QUERY = 0x23
        const val CMD_RATE = 0x21
        const val CMD_CLOSE = 0x22
        const val CMD_COLLECT = 0x85
        const val CMD_WRITE_BACK = 0x86
        const val ACK_OK = 0x80
        const val ACK_ALREADY_CLOSED = 0x81
    }

    private val appContext = context.applicationContext
    private val adapter: BluetoothAdapter? =
        (appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    @Volatile
    private var gatt: BluetoothGatt? = null
    @Volatile
    private var writeChar: BluetoothGattCharacteristic? = null
    @Volatile
    private var ready = false
    @Volatile
    private var activeMac: String? = null
    @Volatile
    private var sawNoService = false

    private val incoming = Channel<Pair<Int, ByteArray>>(Channel.UNLIMITED)
    private val rxBuf = ByteArrayOutputStream()
    @Volatile
    private var notifySignal: CompletableDeferred<Boolean>? = null
    @Volatile
    private var writeSignal: CompletableDeferred<Boolean>? = null

    override val isReady: Boolean get() = ready
    override val connectedMac: String? get() = if (ready) activeMac else null

    val isBluetoothOn: Boolean get() = runCatching { adapter?.isEnabled == true }.getOrDefault(false)

    private fun normalizeMac(raw: String): String? {
        val plain = MacFormat.normalize(raw) ?: return null
        return plain.chunked(2).joinToString(":")
    }

    override suspend fun connect(mac: String, timeoutMs: Long): BleConnectResult {
        val a = adapter ?: return BleConnectResult.Failed("本机没有蓝牙适配器")
        if (!isBluetoothOn) return BleConnectResult.Failed("蓝牙未开启，请先开启手机蓝牙")
        val normalized = normalizeMac(mac) ?: return BleConnectResult.Failed("设备地址无效")
        val device: BluetoothDevice = try {
            a.getRemoteDevice(normalized)
        } catch (_: Throwable) {
            return BleConnectResult.Failed("设备地址无效")
        }
        disconnect()
        ready = false
        activeMac = null
        sawNoService = false
        val targetPlainMac = MacFormat.normalize(mac)
        val notifyDone = CompletableDeferred<Boolean>()
        notifySignal = notifyDone
        return try {
            withTimeout(timeoutMs) {
                gatt = device.connectGatt(appContext, false, callback, BluetoothDevice.TRANSPORT_LE)
                if (notifyDone.await()) {
                    activeMac = targetPlainMac
                    BleConnectResult.Ready
                } else if (sawNoService) {
                    BleConnectResult.NoService
                } else {
                    BleConnectResult.Failed("连接中断")
                }
            }
        } catch (_: TimeoutCancellationException) {
            if (sawNoService) BleConnectResult.NoService
            else BleConnectResult.Failed("连接超时，请靠近设备后重试")
        } catch (e: CancellationException) {
            throw e
        } catch (_: SecurityException) {
            BleConnectResult.Failed("缺少蓝牙权限，请授权后重试")
        } catch (_: Throwable) {
            BleConnectResult.Failed("蓝牙连接异常")
        } finally {
            notifySignal = null
            if (sawNoService || !ready) disconnect()
        }
    }

    override fun disconnect() {
        ready = false
        activeMac = null
        val previous = gatt
        gatt = null
        writeChar = null
        runCatching { previous?.disconnect() }
        runCatching { previous?.close() }
        synchronized(rxBuf) { rxBuf.reset() }
        notifySignal?.takeIf { !it.isCompleted }?.complete(false)
        writeSignal?.takeIf { !it.isCompleted }?.complete(false)
        drainIncoming()
    }

    private suspend fun sendAndAwait(
        cmd: Int,
        data: ByteArray = ByteArray(0),
        replyCmd: Int = cmd,
        timeoutMs: Long = 8_000L,
    ): ByteArray? {
        if (!ready) return null
        drainIncoming()
        if (!write(BleFrame.cmdToWire(cmd, data))) return null
        return try {
            withTimeout(timeoutMs) {
                while (true) {
                    val (got, payload) = incoming.receive()
                    if (got == replyCmd) return@withTimeout payload
                }
                @Suppress("UNREACHABLE_CODE")
                null
            }
        } catch (_: TimeoutCancellationException) {
            null
        }
    }

    override suspend fun query(timeoutMs: Long): BleDeviceState? {
        val payload = sendAndAwait(
            cmd = CMD_QUERY,
            data = BleStateParser.requestData(),
            timeoutMs = timeoutMs,
        ) ?: return null
        return BleStateParser.parse(payload)
    }

    override suspend fun writeRate(downData: ByteArray, timeoutMs: Long): Boolean {
        val payload = sendAndAwait(CMD_RATE, downData, timeoutMs = timeoutMs) ?: return false
        return payload.isNotEmpty() && (payload[0].toInt() and 0xFF) == ACK_OK
    }

    override suspend fun closeValve(timeoutMs: Long): Boolean {
        val payload = sendAndAwait(CMD_CLOSE, byteArrayOf(0), timeoutMs = timeoutMs) ?: return false
        if (payload.isEmpty()) return false
        val code = payload[0].toInt() and 0xFF
        return code == ACK_OK || code == ACK_ALREADY_CLOSED
    }

    override suspend fun collect(timeoutMs: Long): ByteArray? =
        sendAndAwait(CMD_COLLECT, byteArrayOf(0), timeoutMs = timeoutMs)

    override suspend fun writeBack(data: ByteArray, timeoutMs: Long): Boolean {
        val payload = sendAndAwait(CMD_WRITE_BACK, data, timeoutMs = timeoutMs) ?: return false
        return payload.isNotEmpty() && (payload[0].toInt() and 0xFF) == ACK_OK
    }

    private fun drainIncoming() {
        while (incoming.tryReceive().isSuccess) {
            // Drain stale frames (for example unsolicited 0x22/0x85 pushes from a previous session).
        }
    }

    private suspend fun write(wire: ByteArray): Boolean {
        val c = writeChar ?: return false
        val g = gatt ?: return false
        var offset = 0
        while (offset < wire.size) {
            val len = minOf(CHUNK, wire.size - offset)
            val chunk = wire.copyOfRange(offset, offset + len)
            val signal = CompletableDeferred<Boolean>()
            writeSignal = signal
            val accepted = try {
                writeChunk(g, c, chunk)
            } catch (e: CancellationException) {
                writeSignal = null
                throw e
            } catch (_: SecurityException) {
                writeSignal = null
                return false
            } catch (_: Throwable) {
                writeSignal = null
                return false
            }
            if (!accepted) {
                writeSignal = null
                return false
            }
            val ok = try {
                withTimeout(3_000L) { signal.await() }
            } catch (_: TimeoutCancellationException) {
                writeSignal = null
                return false
            }
            writeSignal = null
            if (!ok) return false
            offset += len
            if (offset < wire.size) delay(CHUNK_GAP_MS)
        }
        return true
    }

    private fun writeChunk(g: BluetoothGatt, c: BluetoothGattCharacteristic, chunk: ByteArray): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeCharacteristic(c, chunk, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) ==
                BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            c.value = chunk
            @Suppress("DEPRECATION")
            c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            @Suppress("DEPRECATION")
            g.writeCharacteristic(c)
        }
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (g !== gatt) return
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> runCatching { g.discoverServices() }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    ready = false
                    activeMac = null
                    notifySignal?.takeIf { !it.isCompleted }?.complete(false)
                    writeSignal?.takeIf { !it.isCompleted }?.complete(false)
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (g !== gatt) return
            if (status != BluetoothGatt.GATT_SUCCESS) {
                notifySignal?.takeIf { !it.isCompleted }?.complete(false)
                return
            }
            val service = g.getService(SERVICE_UUID)
            val notify = service?.getCharacteristic(NOTIFY_UUID)
            val write = service?.getCharacteristic(WRITE_UUID)
            if (service == null || notify == null || write == null) {
                sawNoService = true
                notifySignal?.takeIf { !it.isCompleted }?.complete(false)
                return
            }
            writeChar = write
            runCatching { g.setCharacteristicNotification(notify, true) }
            val cccd = notify.getDescriptor(CCCD_UUID)
            if (cccd == null) {
                notifySignal?.takeIf { !it.isCompleted }?.complete(false)
                return
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    g.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                } else {
                    @Suppress("DEPRECATION")
                    cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    @Suppress("DEPRECATION")
                    g.writeDescriptor(cccd)
                }
            }.onFailure {
                notifySignal?.takeIf { !it.isCompleted }?.complete(false)
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            if (g !== gatt) return
            val ok = status == BluetoothGatt.GATT_SUCCESS
            ready = ok
            notifySignal?.takeIf { !it.isCompleted }?.complete(ok)
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            if (g !== gatt) return
            writeSignal?.takeIf { !it.isCompleted }?.complete(status == BluetoothGatt.GATT_SUCCESS)
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            if (g !== gatt) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
            @Suppress("DEPRECATION")
            val bytes = characteristic.value ?: return
            appendAndDispatch(bytes)
        }

        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            if (g !== gatt) return
            appendAndDispatch(value)
        }
    }

    private fun appendAndDispatch(bytes: ByteArray) {
        val frames = mutableListOf<ByteArray>()
        synchronized(rxBuf) {
            rxBuf.write(bytes)
            val all = rxBuf.toByteArray()
            var start = 0
            for (i in all.indices) {
                if ((all[i].toInt() and 0xFF) == BleFrame.WIRE_END) {
                    frames += all.copyOfRange(start, i + 1)
                    start = i + 1
                }
            }
            rxBuf.reset()
            if (start < all.size) rxBuf.write(all, start, all.size - start)
        }
        for (wire in frames) {
            val frame = BleFrame.parseWire(wire) ?: continue
            val cmd = BleFrame.cmdOf(frame)
            val payload = BleFrame.payloadOf(frame) ?: ByteArray(0)
            incoming.trySend(cmd to payload)
        }
    }
}

data class NearbyBleDevice(
    val name: String,
    val macAddress: String,
    val rssi: Int,
) {
    val normalizedMac: String get() = MacFormat.normalize(macAddress) ?: macAddress
    val displayName: String
        get() = if (name.contains("KLCXKJ-Water", ignoreCase = true)) "校园热水器" else name.ifBlank { "校园热水器" }
}

/** Discovers devices whose advertised name contains KLCXKJ-Water; server lookup still authorizes binding. */
@SuppressLint("MissingPermission")
class BleScanner(
    context: Context,
    private val onDeviceFound: (NearbyBleDevice) -> Unit,
    private val onFinished: () -> Unit,
    private val onError: (String) -> Unit,
) {
    private val manager = context.applicationContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val handler = Handler(Looper.getMainLooper())
    private var callback: ScanCallback? = null
    private var scanner: android.bluetooth.le.BluetoothLeScanner? = null
    private var timeout: Runnable? = null

    fun start(timeoutMs: Long = 8_000L) {
        stop()
        try {
            val adapter = manager?.adapter
            if (adapter == null) {
                onError("此设备不支持蓝牙，可使用扫码绑定")
                return
            }
            if (!adapter.isEnabled) {
                onError("请先开启手机蓝牙，或直接扫码绑定")
                return
            }
            val ble = adapter.bluetoothLeScanner
            if (ble == null) {
                onError("蓝牙扫描暂不可用，请重试或扫码绑定")
                return
            }
            scanner = ble
            val session = object : ScanCallback() {
                override fun onScanResult(callbackType: Int, result: ScanResult) {
                    handler.post {
                        if (callback !== this) return@post
                        try {
                            val name = result.scanRecord?.deviceName ?: result.device.name ?: return@post
                            val address = result.device.address ?: return@post
                            if (name.contains("KLCXKJ-Water", ignoreCase = true) && MacFormat.normalize(address) != null) {
                                onDeviceFound(NearbyBleDevice(name, address, result.rssi))
                            }
                        } catch (_: SecurityException) {
                            stop()
                            onError("缺少附近设备权限，请授权后重试")
                        }
                    }
                }

                override fun onScanFailed(errorCode: Int) {
                    handler.post {
                        if (callback !== this) return@post
                        stop()
                        onError("蓝牙扫描失败（$errorCode），请稍后重试或扫码绑定")
                    }
                }
            }
            callback = session
            val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
            ble.startScan(null, settings, session)
            timeout = Runnable {
                if (callback !== session) return@Runnable
                stop()
                onFinished()
            }.also { handler.postDelayed(it, timeoutMs) }
        } catch (_: SecurityException) {
            stop()
            onError("请允许附近设备/蓝牙权限后重试")
        } catch (_: IllegalStateException) {
            stop()
            onError("蓝牙状态发生变化，请开启蓝牙后重试")
        }
    }

    fun stop() {
        timeout?.let(handler::removeCallbacks)
        timeout = null
        val previous = callback
        callback = null
        if (previous != null) runCatching { scanner?.stopScan(previous) }
        scanner = null
    }
}
