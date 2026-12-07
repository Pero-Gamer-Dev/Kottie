package io.kottie.core.service

import io.kottie.api.service.CapabilityRegistry
import io.kottie.api.service.CapabilityState
import io.kottie.api.service.CapabilityStatus
import io.kottie.api.service.KottieCapability
import java.util.concurrent.ConcurrentHashMap

class DefaultCapabilityRegistry : CapabilityRegistry {
    private val map = ConcurrentHashMap<KottieCapability, CapabilityStatus>()

    fun set(status: CapabilityStatus) {
        map[status.capability] = status
    }

    fun set(
        capability: KottieCapability,
        state: CapabilityState,
        provider: String? = null,
        reason: String? = null
    ) {
        map[capability] = CapabilityStatus(capability, state, provider, reason)
    }

    override fun status(capability: KottieCapability): CapabilityStatus =
        map[capability] ?: CapabilityStatus(
            capability,
            CapabilityState.UNAVAILABLE,
            reason = "not registered"
        )

    override fun all(): Collection<CapabilityStatus> {
        val known = KottieCapability.entries.map { status(it) }
        return known
    }

    companion object {
        /** Explicit test/in-memory mode: capabilities backed by in-memory providers. */
        fun forTestMode(): DefaultCapabilityRegistry {
            val r = DefaultCapabilityRegistry()
            KottieCapability.entries.forEach { cap ->
                r.set(
                    cap,
                    CapabilityState.AVAILABLE,
                    provider = "in-memory",
                    reason = "test mode"
                )
            }
            r.set(
                KottieCapability.REDIS_NETWORKING,
                CapabilityState.UNAVAILABLE,
                reason = "no Redis transport configured"
            )
            return r
        }
    }
}
