# Kottie 2.9.0

Velocity **presence hardening** + plugin **resource cleanup** on disable.

## New in 2.9.0

- `VelocityPresenceTracker` — idempotent login/quit/switch, `reconcilePlayers`, stale expire
- `VelocityHostBridge.startRuntimeWithProxy()` injects proxy into runtime (VELOCITY mode)
- `LoadedPlugin.resources` — `PluginResourceRegistry` closed on disable

## Build

```bash
chmod +x gradlew
./gradlew assemble :kottie-testkit:test --no-daemon --stacktrace
```

## License

MIT
