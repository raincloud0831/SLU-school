package com.slu.campus.online

import com.slu.campus.FakeQzxyRemoteForTests
import com.slu.campus.sampleShowerDevice
import com.slu.campus.online.ble.BleClient
import com.slu.campus.online.ble.BleConnectResult
import com.slu.campus.online.ble.BleDeviceState
import com.slu.campus.online.ble.BleFrame
import com.slu.campus.online.ble.BleOpenOutcome
import com.slu.campus.online.ble.BleSettleOutcome
import com.slu.campus.online.ble.BleShowerController
import com.slu.campus.online.ble.BleSignBuilder
import com.slu.campus.online.ble.BleStateParser
import com.slu.campus.online.ble.BleStoredSession
import com.slu.campus.online.ble.BleUploadResult
import com.slu.campus.online.ble.KlcxkjCrypto
import com.slu.campus.online.ble.MacFormat
import kotlinx.coroutines.runBlocking
import org.bouncycastle.crypto.engines.AESEngine
import org.bouncycastle.crypto.params.KeyParameter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

private class FakeBleClient : BleClient {
    override var isReady: Boolean = false
    var connectResult: BleConnectResult = BleConnectResult.Ready
    val queryStates = ArrayDeque<BleDeviceState>()
    var writeRateResult: Boolean = true
    var closeResult: Boolean = true
    var collectPayload: ByteArray? = null
    var writeBackResult: Boolean = true
    var connectCalls = 0
    var disconnectCalls = 0
    var queryCalls = 0
    var writeRateCalls = 0
    var closeCalls = 0
    var collectCalls = 0
    var writeBackCalls = 0
    var lastDownData: ByteArray? = null
    var lastWriteBack: ByteArray? = null

    override suspend fun connect(mac: String, timeoutMs: Long): BleConnectResult {
        connectCalls++
        if (connectResult is BleConnectResult.Ready) isReady = true
        return connectResult
    }

    override fun disconnect() {
        disconnectCalls++
        isReady = false
    }

    override suspend fun query(timeoutMs: Long): BleDeviceState? {
        queryCalls++
        return queryStates.removeFirstOrNull()
    }

    override suspend fun writeRate(downData: ByteArray, timeoutMs: Long): Boolean {
        writeRateCalls++
        lastDownData = downData
        return writeRateResult
    }

    override suspend fun closeValve(timeoutMs: Long): Boolean {
        closeCalls++
        return closeResult
    }

    override suspend fun collect(timeoutMs: Long): ByteArray? {
        collectCalls++
        return collectPayload
    }

    override suspend fun writeBack(data: ByteArray, timeoutMs: Long): Boolean {
        writeBackCalls++
        lastWriteBack = data
        return writeBackResult
    }
}

class BleProtocolTest {
    private val qzxySession = QzxySession("SESSION", "uid", "aid", "pid", "13800001111")
    private val showerDevice = sampleShowerDevice().copy(
        isBle = true,
        bigTypeId = 4,
        smallTypeId = 1,
        deviceId = 3145,
    )

    @Test
    fun `frame encodes wire hex and verifies crc`() {
        val frame = BleFrame.build(0x23, byteArrayOf(0))
        assertEquals("60000480230000A316", BleFrame.toHex(frame))
        val wire = BleFrame.toWire(frame)
        assertEquals("#60000480230000A316\n", String(wire, Charsets.US_ASCII))
        val parsed = BleFrame.parseWire(wire)
        assertArrayEquals(frame, parsed)
        assertEquals(0x23, BleFrame.cmdOf(parsed!!))
        assertEquals(0.toByte(), BleFrame.payloadOf(parsed)!![0])

        val corrupt = wire.copyOf()
        corrupt[2] = 'F'.code.toByte()
        assertNull(BleFrame.parseWire(corrupt))
        assertFalse(BleFrame.verify(byteArrayOf(0x60, 0, 0)))
    }

    @Test
    fun `state parser handles long and short layouts`() {
        val long = ByteArray(31).also {
            it[0] = 0x80.toByte()
            it[19] = 0x10
            it[24] = 0x1A
            it[25] = 0x2B
            it[26] = 0x3C
            it[27] = 0x4D
            it[28] = 1
            it[29] = 4
            it[30] = 5
        }
        val state = BleStateParser.parse(long)!!
        assertEquals("10", state.protocolType)
        assertEquals("1A2B3C4D", state.randomNumber)
        assertEquals(1, state.state)
        assertEquals(4, state.devType)
        assertEquals(5, state.a1)

        val short = ByteArray(28).also {
            it[0] = 0x80.toByte()
            it[19] = 0
            it[21] = 0xA1.toByte()
            it[22] = 0xB2.toByte()
            it[23] = 4
            it[24] = 5
        }
        val shortState = BleStateParser.parse(short)!!
        assertEquals("", shortState.protocolType)
        assertEquals("A1B2", shortState.randomNumber)
        assertEquals(0, shortState.state)
        assertFalse(BleStateParser.parse(ByteArray(20)).let { it != null })
        assertNull(BleStateParser.parse(ByteArray(20)))
        assertTrue(shortState.idle)
    }

    @Test
    fun `bluetooth signatures match fixed nested md5 vectors`() {
        assertEquals(
            "544df778b58619ecd5fccc2f76673f9a",
            BleSignBuilder.signRateOrder("SESSION", "13800001111", "1001", "0", "1A2B3C4D"),
        )
        assertEquals(
            "cfd4393ab539c9a5a3dbf415d8c340db",
            BleSignBuilder.signUpload("SESSION", "13800001111", "80010203"),
        )
        assertEquals(
            "fdc476fb2a850fff595aa48b5ac3bbd0",
            BleSignBuilder.signFail("SESSION", "13800001111", "20261219170000"),
        )
        assertEquals("0405", BleSignBuilder.macType(4, 5))
        assertNull(BleSignBuilder.signUpload("", "13800001111", "00"))
    }

    @Test
    fun `mac format converts broadcast and ledger addresses only at top two bits`() {
        assertEquals("C0158304D300", MacFormat.connectAddressFor("00158304D300"))
        assertEquals("00158304d300", MacFormat.publicAddressOf("C0158304D300")!!.lowercase())
        assertNull(MacFormat.publicAddressOf("00158304D300"))
        assertEquals(listOf("C0158304D300", "00158304d300"), MacFormat.lookupVariants("C0:15:83:04:D3:00"))
        assertEquals(listOf("AABBCCDDEEFF", "2abbccddeeff"), MacFormat.lookupVariants("AA:BB:CC:DD:EE:FF"))
        assertNull(MacFormat.normalize("not-a-mac"))
    }

    @Test
    fun `device writeback decrypts aes ecb clData`() {
        val plain = "prefix-80010203".toByteArray(Charsets.US_ASCII)
        val padded = ByteArray(16)
        plain.copyInto(padded)
        for (i in plain.size until 16) padded[i] = (16 - plain.size).toByte()
        val engine = AESEngine.newInstance()
        engine.init(true, KeyParameter("20210118klcx@002".toByteArray(Charsets.US_ASCII)))
        val encrypted = ByteArray(16)
        engine.processBlock(padded, 0, encrypted, 0)
        val clData = Base64.getEncoder().encodeToString(encrypted)
        assertEquals("80010203", KlcxkjCrypto.extractWriteBackHex(clData))
        assertNull(KlcxkjCrypto.extractWriteBackHex(""))
    }

    @Test
    fun `open valve requests server rate packet and writes it to the device`() = runBlocking {
        val remote = FakeQzxyRemoteForTests()
        val ble = FakeBleClient()
        ble.queryStates.add(BleDeviceState("10", "1A2B3C4D", 0, 4, 5))
        val outcome = BleShowerController.openValve(ble, remote, showerDevice, qzxySession, null)
        assertTrue(outcome is BleOpenOutcome.Opened)
        val opened = outcome as BleOpenOutcome.Opened
        assertEquals("BLE-ORDER-1", opened.session.orderNo)
        assertEquals("10", opened.session.protocolType)
        assertEquals("1A2B3C4D", opened.session.randomNumber)
        assertEquals(1, remote.bluetoothRateCalls)
        assertEquals(1, ble.writeRateCalls)
        assertArrayEquals(byteArrayOf(0x80.toByte(), 1, 2, 3), ble.lastDownData)
    }

    @Test
    fun `open valve distinguishes no service and pending settlement`() = runBlocking {
        val remote = FakeQzxyRemoteForTests()
        val ble = FakeBleClient()
        ble.connectResult = BleConnectResult.NoService
        val noService = BleShowerController.openValve(ble, remote, showerDevice, qzxySession, null)
        assertTrue(noService is BleOpenOutcome.NotBleDevice)
        assertEquals(0, remote.bluetoothRateCalls)

        val pendingBle = FakeBleClient()
        pendingBle.queryStates.add(BleDeviceState("10", "1A2B3C4D", 3, 4, 5))
        pendingBle.collectPayload = ByteArray(42).also { it[0] = 0x80.toByte() }
        remote.bluetoothUploadResult = BleUploadResult(upMoneyRaw = 40)
        val recovered = BleShowerController.openValve(pendingBle, remote, showerDevice, qzxySession, null)
        assertTrue(recovered is BleOpenOutcome.Recovered)
        assertEquals(1, remote.bluetoothUploadCalls)
        assertEquals("80" + "00".repeat(41), remote.lastBleXfData)
        assertEquals(0, remote.bluetoothRateCalls)
    }

    @Test
    fun `close and settle reconnects collects uploads and writes back`() = runBlocking {
        val remote = FakeQzxyRemoteForTests()
        remote.bluetoothUploadResult = BleUploadResult(clData = null, upMoneyRaw = 40)
        val ble = FakeBleClient()
        ble.isReady = true
        ble.queryStates.add(BleDeviceState("10", "1A2B3C4D", 0, 4, 5))
        ble.collectPayload = ByteArray(42).also { it[0] = 0x80.toByte() }
        val stored = BleStoredSession(
            snCode = "SN-SHOWER-001",
            mac = "EABBCCDDEE01",
            protocolType = "10",
            randomNumber = "1A2B3C4D",
            consumeDate = "20261219170000",
            orderNo = "BLE-ORDER-1",
            startedAtMs = 1_000L,
        )
        val outcome = BleShowerController.closeAndSettle(ble, remote, stored, qzxySession)
        assertTrue(outcome is BleSettleOutcome.Completed)
        assertEquals(1, ble.closeCalls)
        assertTrue(ble.connectCalls >= 1)
        assertEquals(1, ble.collectCalls)
        assertEquals(1, remote.bluetoothUploadCalls)
        assertEquals("80" + "00".repeat(41), remote.lastBleXfData)
        assertEquals(0, remote.bluetoothFailCalls)
    }

    @Test
    fun `close failure reports failed order and never claims success`() = runBlocking {
        val remote = FakeQzxyRemoteForTests()
        val ble = FakeBleClient()
        ble.isReady = true
        ble.closeResult = false
        val stored = BleStoredSession(
            snCode = "SN-SHOWER-001",
            mac = "EABBCCDDEE01",
            protocolType = "10",
            randomNumber = "1A2B3C4D",
            consumeDate = "20261219170000",
            orderNo = "BLE-ORDER-1",
            startedAtMs = 1_000L,
        )
        val outcome = BleShowerController.closeAndSettle(ble, remote, stored, qzxySession)
        assertTrue(outcome is BleSettleOutcome.CloseFailed)
        assertEquals(1, remote.bluetoothFailCalls)
        assertEquals(0, remote.bluetoothUploadCalls)
    }
}
