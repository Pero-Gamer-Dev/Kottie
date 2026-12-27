package io.kottie.server

import io.kottie.api.scheduler.ServerScheduler

/**
 * Contract that a concrete server integration must implement.
 *
 * Two common shapes:
 * 1. **Host adapter** — Paper/Velocity plugin embeds Kottie ([io.kottie.adapter.paper]).
 * 2. **Engine adapter** — Greenfield server software implements [ServerEngine] and
 *    exposes a [ServerAdapter] so [io.kottie.core.KottieRuntime] can start.
 *
 * The public plugin API never depends on a specific server implementation.
 */
interface ServerAdapter {
    val scheduler: ServerScheduler
    val serverName: String
    val supportedVersions: Set<String>

    fun initialize()
    fun shutdown()
}
