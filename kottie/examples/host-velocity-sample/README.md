# Minimal Velocity host wiring (callback kit)

1. `VelocityHostBridge.create(proxyExecutor, isProxyThread, transfer, disconnect, sendMessage, broadcast)`
2. `bridge.startRuntimeWithProxy()` so messenger + proxy presence are injected
3. On login/disconnect/server-switch call `bridge.onLogin` / `onDisconnect` / `onServerSwitch`
4. On enable, `bridge.reconcile(onlinePlayers)`
5. On disable, disconnect runtime and stop forwarding

See `VelocityHostBridge` KDoc.
