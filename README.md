# Kottie 3.0.1

Kotlin-first Minecraft server API / framework.

**Stability & Integration Release** — correctness, lifecycle safety, deterministic behaviour, and documentation accuracy.

## Highlights (3.0.1)

- **EventBus**: observation handlers run inline on `emit` (deterministic); cancellation and fatal JVM errors propagate; KDoc matches implementation
- **Plugin loader**: directory + JAR classloaders; transactional reload (old plugin preserved on failure); resource cleanup always runs; deterministic dependency order
- **Descriptors**: bounded input, duplicate-key rejection, validated IDs/versions
- **Network framing**: canonical v1 layout (2-byte string lengths, 4-byte payload length); strict decoder rejects trailing bytes; configurable payload limits enforced
- **Redis**: transactional connect; single reconnect owner (`ReconnectableRedisTransport`); terminal `close()` distinct from disconnect; bridge default `autoReconnect=false`
- **Runtime / hosts**: Paper and Velocity bridges inject messenger/permissions/proxy in PAPER/VELOCITY mode (not TEST)
- **Bootstrap**: transactional startup with reverse-order rollback; TPS validation
- **Resource registry**: OPEN → CLOSING → CLOSED; registration after close rejected

## Build

```bash
chmod +x gradlew
./gradlew assemble :kottie-testkit:test --no-daemon --stacktrace
```

Requires **JDK 17+** (CI matrix: 17 and 21).

## Coordinates

```kotlin
implementation("io.kottie:kottie-api:3.0.1")
implementation("io.kottie:kottie-core:3.0.1")
```

Repository: https://github.com/Pero-Gamer-Dev/Kottie

## Known limitations

- Host adapters are **callback-based** integration kits — not automatic native Paper/Velocity plugins
- Redis Pub/Sub is **at-most-once**, non-durable
- Storage module is an SPI; no built-in JDBC/MySQL provider ships in this release
- Descriptor parser supports key:value and block lists (not full YAML 1.1)

## License

MIT
