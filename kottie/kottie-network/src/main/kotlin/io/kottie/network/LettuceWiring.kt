package io.kottie.network

import kotlinx.coroutines.CoroutineScope

/**
 * Preferred production stack:
 *
 * ```kotlin
 * val lettuce = LettuceRedisTransport("redis://localhost:6379/0")
 * val transport = ReconnectableRedisTransport(
 *     NamespacedRedisTransport(lettuce, "prod"),
 *     scope
 * )
 * // connection listener → transport.notifyDisconnected()
 * ```
 *
 * Guarantees: Redis Pub/Sub is **at-most-once**, non-durable. Use idempotency keys
 * at [RedisNetworkBridge] / message layer.
 */
object LettuceWiring {
    fun productionTransport(
        uri: String,
        namespace: String,
        scope: CoroutineScope
    ): RedisTransport =
        ReconnectableRedisTransport(
            NamespacedRedisTransport(LettuceRedisTransport(uri), namespace),
            scope
        )
}
