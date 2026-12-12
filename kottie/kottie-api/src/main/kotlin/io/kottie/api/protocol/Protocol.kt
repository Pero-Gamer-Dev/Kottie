package io.kottie.api.protocol

/**
 * Protocol version negotiation (engine fills real Minecraft protocol numbers).
 */
data class ProtocolVersion(
    val number: Int,
    val name: String = "unknown"
) : Comparable<ProtocolVersion> {
    override fun compareTo(other: ProtocolVersion): Int = number.compareTo(other.number)
}

data class ProtocolRange(
    val min: ProtocolVersion,
    val max: ProtocolVersion
) {
    init {
        require(min.number <= max.number) {
            "invalid protocol range: min=${min.number} > max=${max.number}"
        }
    }

    fun contains(version: ProtocolVersion): Boolean =
        version.number in min.number..max.number

    fun contains(number: Int): Boolean = number in min.number..max.number
}

enum class NegotiationResult {
    ACCEPTED,
    SWITCH,
    OUTDATED_CLIENT,
    OUTDATED_SERVER,
    REJECTED
}

/**
 * How the server chooses among supported protocol numbers.
 *
 * [SELECT_SUPPORTED] may return [NegotiationResult.SWITCH] only when
 * [ProtocolNegotiationPolicy.allowProtocolSwitch] is true (engine can translate).
 */
enum class ProtocolCompatibilityMode {
    /** Client number must equal [ProtocolNegotiationPolicy.preferred] (or max if null). */
    EXACT_ONLY,
    /** Any client number inside the inclusive supported range is accepted as-is. */
    ACCEPT_RANGE,
    /**
     * Prefer an exact match; otherwise select [ProtocolNegotiationPolicy.preferred]
     * (or max) when switch is allowed.
     */
    SELECT_SUPPORTED
}

data class ProtocolNegotiationPolicy(
    val mode: ProtocolCompatibilityMode = ProtocolCompatibilityMode.ACCEPT_RANGE,
    val preferred: ProtocolVersion? = null,
    /**
     * When true, [ProtocolCompatibilityMode.SELECT_SUPPORTED] may return SWITCH
     * with a different selected version. Engines without translation must leave this false.
     */
    val allowProtocolSwitch: Boolean = false
)

data class NegotiationRequest(
    val clientVersion: ProtocolVersion,
    val clientBrand: String? = null,
    val hostname: String? = null
)

data class NegotiatedSession(
    val result: NegotiationResult,
    val selected: ProtocolVersion?,
    val message: String? = null
)

interface ProtocolNegotiator {
    val supported: ProtocolRange
    val policy: ProtocolNegotiationPolicy

    fun negotiate(request: NegotiationRequest): NegotiatedSession
}

/**
 * Range-based negotiator with explicit policy (no unreachable branches).
 */
class RangeProtocolNegotiator(
    override val supported: ProtocolRange,
    override val policy: ProtocolNegotiationPolicy = ProtocolNegotiationPolicy()
) : ProtocolNegotiator {

    init {
        policy.preferred?.let { pref ->
            require(supported.contains(pref)) {
                "preferred protocol ${pref.number} outside supported range " +
                    "[${supported.min.number}, ${supported.max.number}]"
            }
        }
    }

    private val preferredOrMax: ProtocolVersion =
        policy.preferred ?: supported.max

    override fun negotiate(request: NegotiationRequest): NegotiatedSession {
        val client = request.clientVersion
        return when (policy.mode) {
            ProtocolCompatibilityMode.EXACT_ONLY -> {
                if (client.number == preferredOrMax.number) {
                    NegotiatedSession(NegotiationResult.ACCEPTED, client)
                } else {
                    NegotiatedSession(
                        NegotiationResult.REJECTED,
                        null,
                        "exact protocol ${preferredOrMax.number} required (client=${client.number})"
                    )
                }
            }

            ProtocolCompatibilityMode.ACCEPT_RANGE -> {
                when {
                    supported.contains(client) ->
                        NegotiatedSession(NegotiationResult.ACCEPTED, client)
                    client.number < supported.min.number ->
                        NegotiatedSession(
                            NegotiationResult.OUTDATED_CLIENT,
                            null,
                            "client protocol ${client.number} < min ${supported.min.number}"
                        )
                    else ->
                        NegotiatedSession(
                            NegotiationResult.OUTDATED_SERVER,
                            null,
                            "client protocol ${client.number} > max ${supported.max.number}"
                        )
                }
            }

            ProtocolCompatibilityMode.SELECT_SUPPORTED -> {
                when {
                    supported.contains(client) && client.number == preferredOrMax.number ->
                        NegotiatedSession(NegotiationResult.ACCEPTED, client)
                    supported.contains(client) && !policy.allowProtocolSwitch ->
                        // Accept client as-is when inside range and switch disabled
                        NegotiatedSession(NegotiationResult.ACCEPTED, client)
                    supported.contains(client) && policy.allowProtocolSwitch ->
                        NegotiatedSession(
                            NegotiationResult.SWITCH,
                            preferredOrMax,
                            "selected protocol ${preferredOrMax.number}"
                        )
                    client.number < supported.min.number ->
                        NegotiatedSession(
                            NegotiationResult.OUTDATED_CLIENT,
                            null,
                            "client protocol ${client.number} < min ${supported.min.number}"
                        )
                    client.number > supported.max.number ->
                        NegotiatedSession(
                            NegotiationResult.OUTDATED_SERVER,
                            null,
                            "client protocol ${client.number} > max ${supported.max.number}"
                        )
                    else ->
                        NegotiatedSession(
                            NegotiationResult.REJECTED,
                            null,
                            "no compatible protocol for client ${client.number}"
                        )
                }
            }
        }
    }
}
