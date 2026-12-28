package io.kottie.testkit

import io.kottie.api.network.NetworkMessage
import io.kottie.network.NetworkMessageCodec
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/**
 * Acceptance tests for K301-14..16 network framing.
 */
class Stability301CodecTest {

    @Test
    fun `round trip empty and non-empty payload`() {
        val messages = listOf(
            NetworkMessage("ch", byteArrayOf(), "key", "schema", 1, 1000L),
            NetworkMessage("chat", "hello".encodeToByteArray(), "id-1", "msg", 2, 42L)
        )
        for (m in messages) {
            val encoded = NetworkMessageCodec.encode(m)
            val decoded = NetworkMessageCodec.decode(encoded)
            assertEquals(m.channel, decoded.channel)
            assertEquals(m.idempotencyKey, decoded.idempotencyKey)
            assertEquals(m.schemaId, decoded.schemaId)
            assertEquals(m.schemaVersion, decoded.schemaVersion)
            assertEquals(m.sentAtEpochMs, decoded.sentAtEpochMs)
            assertArrayEquals(m.payload, decoded.payload)
        }
    }

    @Test
    fun `payload length uses 4 bytes and frame size is exact`() {
        val payload = ByteArray(1000) { it.toByte() }
        val m = NetworkMessage("c", payload, "k", "s", 0, 1L)
        val bytes = NetworkMessageCodec.encode(m)
        // version(1) + 3*(2+len) for c,k,s + 4 schemaVer + 8 ts + 4 payloadLen + payload
        val expected = 1 + (2 + 1) + (2 + 1) + (2 + 1) + 4 + 8 + 4 + 1000
        assertEquals(expected, bytes.size)
    }

    @Test
    fun `trailing bytes are rejected`() {
        val m = NetworkMessage("c", "x".encodeToByteArray(), "k", "s", 0, 1L)
        val encoded = NetworkMessageCodec.encode(m)
        val withJunk = encoded + byteArrayOf(0x00, 0x01)
        assertThrows<NetworkMessageCodec.ProtocolException> {
            NetworkMessageCodec.decode(withJunk)
        }
    }

    @Test
    fun `truncated frame rejected`() {
        assertThrows<NetworkMessageCodec.ProtocolException> {
            NetworkMessageCodec.decode(byteArrayOf(1, 0, 0))
        }
    }

    @Test
    fun `unknown version rejected`() {
        val m = NetworkMessage("c", byteArrayOf(), "k", "s", 0, 1L)
        val encoded = NetworkMessageCodec.encode(m)
        encoded[0] = 99
        assertThrows<NetworkMessageCodec.ProtocolException> {
            NetworkMessageCodec.decode(encoded)
        }
    }

    @Test
    fun `max payload enforced on encode and decode`() {
        val big = ByteArray(100) { 1 }
        assertThrows<IllegalArgumentException> {
            NetworkMessageCodec.encode(
                NetworkMessage("c", big, "k", "s", 0, 1L),
                maxPayloadBytes = 50
            )
        }
        val ok = NetworkMessageCodec.encode(
            NetworkMessage("c", ByteArray(10), "k", "s", 0, 1L),
            maxPayloadBytes = 50
        )
        // craft oversized length in payload field
        assertThrows<NetworkMessageCodec.ProtocolException> {
            NetworkMessageCodec.decode(ok, maxPayloadBytes = 5)
        }
    }

    @Test
    fun `golden vector offsets for minimal message`() {
        val m = NetworkMessage(
            channel = "a",
            payload = byteArrayOf(0xAA.toByte()),
            idempotencyKey = "b",
            schemaId = "c",
            schemaVersion = 7,
            sentAtEpochMs = 99L
        )
        val bytes = NetworkMessageCodec.encode(m)
        assertEquals(1, bytes[0].toInt()) // version
        // channel len = 1 at offset 1-2
        assertEquals(0, bytes[1].toInt())
        assertEquals(1, bytes[2].toInt() and 0xFF)
        assertEquals('a'.code.toByte(), bytes[3])
    }
}
