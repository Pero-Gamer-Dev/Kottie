package io.kottie.network

import io.kottie.api.network.NetworkMessage
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets

/**
 * Compact binary framing for [NetworkMessage] over Redis pub/sub.
 *
 * Canonical layout (version 1) — Kottie 3.0.1:
 * - 1 byte frame version
 * - 2 bytes channel length + channel UTF-8
 * - 2 bytes idempotencyKey length + key UTF-8
 * - 2 bytes schemaId length + schemaId UTF-8
 * - 4 bytes schemaVersion (signed int)
 * - 8 bytes sentAtEpochMs
 * - 4 bytes payload length (unsigned via Int, max enforced) + payload
 *
 * Encoder and decoder agree on every field width. Trailing bytes are rejected.
 * Per-field string limit: 65_535. Payload limit is configurable (default 512_000).
 */
object NetworkMessageCodec {
    const val FRAME_VERSION: Byte = 1
    const val MAX_FIELD_BYTES: Int = 0xFFFF
    const val DEFAULT_MAX_PAYLOAD_BYTES: Int = 512_000
    private const val MIN_FRAME_SIZE: Int = 1 + 2 + 2 + 2 + 4 + 8 + 4 // empty strings + empty payload

    class ProtocolException(message: String, cause: Throwable? = null) :
        RuntimeException(message, cause)

    fun encode(
        message: NetworkMessage,
        maxPayloadBytes: Int = DEFAULT_MAX_PAYLOAD_BYTES
    ): ByteArray {
        val channel = message.channel.toByteArray(StandardCharsets.UTF_8)
        val key = message.idempotencyKey.toByteArray(StandardCharsets.UTF_8)
        val schema = message.schemaId.toByteArray(StandardCharsets.UTF_8)
        require(channel.size <= MAX_FIELD_BYTES) { "channel field too large" }
        require(key.size <= MAX_FIELD_BYTES) { "idempotencyKey field too large" }
        require(schema.size <= MAX_FIELD_BYTES) { "schemaId field too large" }
        require(message.payload.size <= maxPayloadBytes) {
            "payload exceeds maxPayloadBytes ($maxPayloadBytes): ${message.payload.size}"
        }
        val size = 1 + 2 + channel.size + 2 + key.size + 2 + schema.size + 4 + 8 + 4 + message.payload.size
        val buf = ByteBuffer.allocate(size)
        buf.put(FRAME_VERSION)
        putShortBytes(buf, channel)
        putShortBytes(buf, key)
        putShortBytes(buf, schema)
        buf.putInt(message.schemaVersion)
        buf.putLong(message.sentAtEpochMs)
        buf.putInt(message.payload.size)
        buf.put(message.payload)
        return buf.array()
    }

    fun decode(
        bytes: ByteArray,
        maxPayloadBytes: Int = DEFAULT_MAX_PAYLOAD_BYTES
    ): NetworkMessage {
        if (bytes.size < MIN_FRAME_SIZE) {
            throw ProtocolException("frame too short: ${bytes.size} < $MIN_FRAME_SIZE")
        }
        val buf = ByteBuffer.wrap(bytes)
        try {
            val ver = buf.get()
            if (ver != FRAME_VERSION) {
                throw ProtocolException("unsupported frame version $ver")
            }
            val channel = getString(buf)
            val key = getString(buf)
            val schema = getString(buf)
            if (buf.remaining() < 4 + 8 + 4) {
                throw ProtocolException("truncated frame after header strings")
            }
            val schemaVersion = buf.int
            val sentAt = buf.long
            val payloadLen = buf.int
            if (payloadLen < 0) {
                throw ProtocolException("negative payload length: $payloadLen")
            }
            if (payloadLen > maxPayloadBytes) {
                throw ProtocolException(
                    "payload length $payloadLen exceeds maxPayloadBytes $maxPayloadBytes"
                )
            }
            if (buf.remaining() < payloadLen) {
                throw ProtocolException(
                    "truncated payload: need $payloadLen bytes, have ${buf.remaining()}"
                )
            }
            val payload = ByteArray(payloadLen)
            buf.get(payload)
            if (buf.remaining() != 0) {
                throw ProtocolException("trailing bytes after frame: ${buf.remaining()}")
            }
            return NetworkMessage(
                channel = channel,
                payload = payload,
                idempotencyKey = key,
                schemaId = schema,
                schemaVersion = schemaVersion,
                sentAtEpochMs = sentAt
            )
        } catch (e: ProtocolException) {
            throw e
        } catch (e: Exception) {
            throw ProtocolException("malformed frame: ${e.message}", e)
        }
    }

    private fun putShortBytes(buf: ByteBuffer, data: ByteArray) {
        buf.putShort(data.size.toShort())
        buf.put(data)
    }

    private fun getBytes(buf: ByteBuffer): ByteArray {
        if (buf.remaining() < 2) throw ProtocolException("truncated length field")
        val len = buf.short.toInt() and 0xFFFF
        if (buf.remaining() < len) {
            throw ProtocolException("truncated field: need $len bytes, have ${buf.remaining()}")
        }
        val data = ByteArray(len)
        buf.get(data)
        return data
    }

    private fun getString(buf: ByteBuffer): String =
        getBytes(buf).toString(StandardCharsets.UTF_8)
}
