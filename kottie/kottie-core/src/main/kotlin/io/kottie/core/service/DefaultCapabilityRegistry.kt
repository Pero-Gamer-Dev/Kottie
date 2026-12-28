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

    override fun all(): Collection<CapabilityStatus> =
        KottieCapability.entries.map { status(it) }

    companion object {
        fun forTestMode(): DefaultCapabilityRegistry {
            val r = DefaultCapabilityRegistry()
            KottieCapability.entries.forEach { cap ->
                r.set(cap, CapabilityState.AVAILABLE, provider = "in-memory", reason = "test mode")
            }
            r.set(KottieCapability.REDIS_NETWORKING, CapabilityState.UNAVAILABLE, reason = "no Redis transport configured")
            return r
        }

        fun forStandaloneMode(): DefaultCapabilityRegistry {
            val r = DefaultCapabilityRegistry()
            KottieCapability.entries.forEach { cap ->
                r.set(cap, CapabilityState.UNAVAILABLE, reason = "not configured in STANDALONE mode")
            }
            r.set(KottieCapability.ECS, CapabilityState.AVAILABLE, provider = "kottie-ecs-runtime")
            r.set(KottieCapability.COMMANDS, CapabilityState.AVAILABLE, provider = "DefaultCommandManager")
            return r
        }

        fun forPaperHostMode(): DefaultCapabilityRegistry {
            val r = DefaultCapabilityRegistry()
            KottieCapability.entries.forEach { cap ->
                r.set(cap, CapabilityState.UNAVAILABLE, reason = "awaiting Paper host provider")
            }
            r.set(KottieCapability.ECS, CapabilityState.AVAILABLE, provider = "kottie-ecs-runtime")
            r.set(KottieCapability.COMMANDS, CapabilityState.AVAILABLE, provider = "DefaultCommandManager")
            r.set(KottieCapability.REGIONAL_SCHEDULING, CapabilityState.DEGRADED, reason = "fallback region scheduler until Folia wired")
            return r
        }

        fun forVelocityHostMode(): DefaultCapabilityRegistry {
            val r = DefaultCapabilityRegistry()
            KottieCapability.entries.forEach { cap ->
                r.set(cap, CapabilityState.UNAVAILABLE, reason = "not applicable or awaiting Velocity provider")
            }
            r.set(KottieCapability.PROXY_PRESENCE, CapabilityState.UNAVAILABLE, reason = "awaiting Velocity host provider")
            r.set(KottieCapability.COMMANDS, CapabilityState.AVAILABLE, provider = "DefaultCommandManager")
            r.set(KottieCapability.ECS, CapabilityState.AVAILABLE, provider = "kottie-ecs-runtime")
            // Worlds/inventories stay UNAVAILABLE on proxy
            return r
        }
    }
}
