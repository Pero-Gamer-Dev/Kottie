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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Production [RedisTransport] backed by Lettuce pub/sub.
 *
 * Delivery is at-most-once (Redis Pub/Sub is not durable). Callers should wrap
 * with [ReconnectableRedisTransport] for reconnect + subscription rebind.
 *
 * Connection setup is transactional (K301-19): if either physical connection fails,
 * any partially opened connection is closed.
 *
 * Optional [onDisconnected] callback forwards connection loss to a single reconnect owner (K301-17).
 */
class LettuceRedisTransport(
    private val redisUri: String,
    private val client: RedisClient = RedisClient.create(),
    private val ownsClient: Boolean = true,
    private val onDisconnected: (() -> Unit)? = null
) : RedisTransport, AutoCloseable {

    private val log = LoggerFactory.getLogger(LettuceRedisTransport::class.java)
    private val mutex = Mutex()
    private val connected = AtomicBoolean(false)
    private val terminalClosed = AtomicBoolean(false)

    private var pubSub: StatefulRedisPubSubConnection<String, ByteArray>? = null
    private var command: StatefulRedisConnection<String, ByteArray>? = null

    private val handlers =
        ConcurrentHashMap<String, CopyOnWriteArrayList<(ByteArray) -> Unit>>()

    private val codec: RedisCodec<String, ByteArray> =
        RedisCodec.of(StringCodec.UTF8, ByteArrayCodec.INSTANCE)

    override val isConnected: Boolean
        get() = connected.get() && pubSub?.isOpen == true

    val clientOwned: Boolean get() = ownsClient

    override suspend fun connect() = mutex.withLock {
        check(!terminalClosed.get()) { "transport is closed" }
        if (isConnected) return
        withContext(Dispatchers.IO) {
            val uri = RedisURI.create(redisUri)
            var ps: StatefulRedisPubSubConnection<String, ByteArray>? = null
            var cmd: StatefulRedisConnection<String, ByteArray>? = null
            try {
                ps = client.connectPubSub(codec, uri)
                cmd = client.connect(codec, uri)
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
                // Track connection close for reconnect owner
                ps.addListener(object : RedisPubSubAdapter<String, ByteArray>() {
                    // Lettuce does not always fire a dedicated disconnect event on adapter;
                    // hosts may also call notify via health checks. We expose a hook.
                })
                pubSub = ps
                command = cmd
                val channels = handlers.keys.toTypedArray()
                if (channels.isNotEmpty()) {
                    ps.sync().subscribe(*channels)
                }
                connected.set(true)
                log.info("Lettuce Redis connected ({})", redactUri(redisUri))
            } catch (t: Throwable) {
                runCatching { ps?.close() }
                runCatching { cmd?.close() }
                pubSub = null
                command = null
                connected.set(false)
                throw t
            }
        }
    }

    /** Signal loss to the reconnect owner without terminal close. */
    fun signalDisconnected() {
        if (terminalClosed.get()) return
        connected.set(false)
        onDisconnected?.invoke()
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

    /** Terminal close: no reconnect after this; closes owned client. */
    override fun close() {
        if (!terminalClosed.compareAndSet(false, true)) return
        connected.set(false)
        runCatching { pubSub?.close() }
        runCatching { command?.close() }
        pubSub = null
        command = null
        if (ownsClient) {
            runCatching { client.shutdown() }
        }
        log.info("Lettuce Redis transport closed (ownsClient={})", ownsClient)
    }

    @Deprecated("Use close() for terminal shutdown", ReplaceWith("close()"))
    fun shutdownClient() {
        close()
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
    val maxPayloadBytes: Int = NetworkMessageCodec.DEFAULT_MAX_PAYLOAD_BYTES
) {
    override fun toString(): String =
        "RedisConfiguration(uri=${LettuceRedisTransport.redactUri(uri)}, namespace=$namespace, maxPayloadBytes=$maxPayloadBytes)"
}
