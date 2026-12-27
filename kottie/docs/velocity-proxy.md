# Velocity / proxy (2.8.2)

## Surface

| API | Role |
|-----|------|
| `ProxyService` | Players, servers, transfer, kick, broadcast |
| `ProxyPresenceSink` | Host pushes login/switch/server list |
| `InMemoryProxyService` | Default + test implementation |
| `VelocityHostBridge` | One-shot proxy plugin wiring |
| `VelocityEventBridge` | Login/disconnect → Kottie events |
| `PluginChannelPacketBridge` | Shared (now in `kottie-packets`) |

## Host sketch

```kotlin
val bridge = VelocityHostBridge.create(
  proxyExecutor = { r -> server.scheduler.buildTask(plugin, r).schedule() },
  isProxyThread = { /* event loop */ true },
  transfer = { id, name ->
    val player = server.getPlayer(id).orElse(null) ?: return@create TransferResult.PLAYER_OFFLINE
    val target = server.getServer(name).orElse(null) ?: return@create TransferResult.SERVER_UNKNOWN
    player.createConnectionRequest(target).fireAndForget()
    TransferResult.ACCEPTED
  }
)
val runtime = bridge.startRuntime()
// PostLogin: bridge.onLogin(...); eventBridge.onPlayerLogin(...)
// ServerConnected: bridge.onServerSwitch(...)
```

## Honest limits

Still no compile-time Velocity dependency. No full BungeeCord adapter (API is proxy-neutral; Bungee host can implement the same lambdas).
