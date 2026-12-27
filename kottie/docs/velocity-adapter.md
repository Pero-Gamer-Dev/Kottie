# Velocity adapter (2.9.0)

## Presence

```kotlin
bridge.onLogin(id, name, "lobby")
bridge.onServerSwitch(id, "game")
bridge.onDisconnect(id)
// After plugin enable / periodic:
bridge.reconcile(onlineSnapshots)
```

Duplicate login/disconnect callbacks are idempotent. Prefer reconcile on startup so already-connected players are tracked.

## Runtime

```kotlin
val runtime = bridge.startRuntimeWithProxy()
// runtime.proxy === bridge.proxyService
```

Velocity does **not** advertise WORLDS/INVENTORIES capabilities.
