package io.kottie.network

import io.lettuce.core.RedisClient
import io.lettuce.core.RedisURI
import io.lettuce.core.api.StatefulRedisConnection
import io.lettuce.core.codec.ByteArrayCodec
import io.lettuce.core.codec.RedisCodec
import io.lettuce.core.codec.StringCodec
import io.lettuce.core.pubsub.RedisPubSubAdapter
import io.lettuce.core.pubsub.StatefulRedisPubSubConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.future.await
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Production [RedisTransport] backed by Lettuce pub/sub.
 *
 * Delivery is at-most-once (Redis Pub/Sub is not durable). Callers should wrap
 * with [ReconnectableRedisTransport] for reconnect + subscription rebind.
 */
class LettuceRedisTransport(
    private val redisUri: String,
    private val client: RedisClient = RedisClient.create()
) : RedisTransport {

    private val log = LoggerFactory.getLogger(LettuceRedisTransport::class.java)
    private val mutex = Mutex()
    private val connected = AtomicBoolean(false)

    private var pubSub: StatefulRedisPubSubConnection<String, ByteArray>? = null
    private var command: StatefulRedisConnection<String, ByteArray>? = null

    private val handlers =
        ConcurrentHashMap<String, CopyOnWriteArrayList<(ByteArray) -> Unit>>()

    private val codec: RedisCodec<String, ByteArray> =
        RedisCodec.of(StringCodec.UTF8, ByteArrayCodec.INSTANCE)

    override val isConnected: Boolean
        get() = connected.get() && pubSub?.isOpen == true

    override suspend fun connect() = mutex.withLock {
        if (isConnected) return
        withContext(Dispatchers.IO) {
            val uri = RedisURI.create(redisUri)
            val ps = client.connectPubSub(codec, uri)
            val cmd = client.connect(codec, uri)
            ps.addListener(object : RedisPubSubAdapter<String, ByteArray>() {
                override fun message(channel: String, message: ByteArray) {
                    handlers[channel]?.forEach { h ->
                        try {
                            h(message)
                        } catch (t: Throwable) {
                            log.warn("Redis subscription handler failed on {}", channel, t)
                        }
                    }
                }
            })
            pubSub = ps
            command = cmd
            // resubscribe existing
            val channels = handlers.keys.toTypedArray()
            if (channels.isNotEmpty()) {
                ps.sync().subscribe(*channels)
            }
            connected.set(true)
            log.info("Lettuce Redis connected ({})", redactUri(redisUri))
        }
    }

    override suspend fun disconnect() = mutex.withLock {
        connected.set(false)
        withContext(Dispatchers.IO) {
            runCatching { pubSub?.close() }
            runCatching { command?.close() }
            pubSub = null
            command = null
        }
        log.info("Lettuce Redis disconnected")
    }

    override suspend fun publish(channel: String, payload: ByteArray) {
        check(isConnected) { "Redis not connected" }
        withContext(Dispatchers.IO) {
            val c = command ?: error("Redis command connection missing")
            c.async().publish(channel, payload).await()
        }
    }

    override fun subscribe(channel: String, handler: (ByteArray) -> Unit): AutoCloseable {
        val list = handlers.computeIfAbsent(channel) { CopyOnWriteArrayList() }
        list.add(handler)
        val ps = pubSub
        if (ps != null && connected.get()) {
            ps.async().subscribe(channel)
        }
        return AutoCloseable {
            list.remove(handler)
            if (list.isEmpty()) {
                handlers.remove(channel, list)
                if (ps != null && connected.get()) {
                    runCatching { ps.async().unsubscribe(channel) }
                }
            }
        }
    }

    fun shutdownClient() {
        runCatching { client.shutdown() }
    }

    companion object {
        fun redactUri(uri: String): String =
            uri.replace(Regex("://([^@/]+)@"), "://***@")
    }
}

/**
 * Configuration holder (no passwords in toString).
 */
data class RedisConfiguration(
    val uri: String,
    val namespace: String = "",
    val maxPayloadBytes: Int = 512_000
) {
    override fun toString(): String =
        "RedisConfiguration(uri=${LettuceRedisTransport.redactUri(uri)}, namespace=$namespace, maxPayloadBytes=$maxPayloadBytes)"
}
