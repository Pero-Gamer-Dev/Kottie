package io.kottie.api.service

/**
 * Advertised runtime capabilities so hosts cannot silently claim fake services.
 */
enum class KottieCapability {
    PLAYERS,
    WORLDS,
    INVENTORIES,
    REGIONAL_SCHEDULING,
    PROXY_PRESENCE,
    REDIS_NETWORKING,
    STORAGE,
    ECS,
    MENUS,
    COMMANDS
}

enum class CapabilityState {
    AVAILABLE,
    UNAVAILABLE,
    DEGRADED
}

data class CapabilityStatus(
    val capability: KottieCapability,
    val state: CapabilityState,
    val provider: String? = null,
    val reason: String? = null
)

interface CapabilityRegistry {
    fun status(capability: KottieCapability): CapabilityStatus
    fun all(): Collection<CapabilityStatus>
    fun isAvailable(capability: KottieCapability): Boolean =
        status(capability).state == CapabilityState.AVAILABLE
}
