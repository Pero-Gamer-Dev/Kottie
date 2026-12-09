# Server API surface (2.8.4)

## Connection pipeline

```kotlin
kottie.connections.addLast("negotiate") { ctx ->
  if (ctx.stage == PipelineStage.PROTOCOL_NEGOTIATE) {
    val result = kottie.protocolNegotiator.negotiate(...)
    if (result.result == NegotiationResult.OUTDATED_CLIENT) ctx.cancel()
  }
}
kottie.connections.fire(PipelineContext(connection, PipelineStage.LOGIN))
```

## Protocol negotiation

`ProtocolNegotiator` / `RangeProtocolNegotiator` — engine supplies real protocol numbers.

## Player sessions

`PlayerSession` + `PlayerSessionService` — locale, view distance, brand, location, attribute bag.

## Chunks / world access

`ChunkPos`, `ChunkService`, `WorldAccess` — load/unload requests, get/set block type ids.

## Command map parity

`CommandManager` (= `CommandMap`): `knownCommands()`, `parse()`, `tabComplete()`, `UNKNOWN` result.

Engines wire the pipeline and world access to real protocol/chunk systems.
