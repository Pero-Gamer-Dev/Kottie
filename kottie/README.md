# Kottie 3.0.0

Kotlin-first Minecraft server API / framework.

## Highlights

- Reliable **observation event delivery** (handlers run on emit; no SharedFlow race)
- Runtime builder, host-backed Paper/Velocity services
- Lettuce Redis transport, ECS, plugin loader, server bootstrap SPI
- CI on **JDK 17 and 21**

## Build

```bash
chmod +x gradlew
bash gradlew assemble :kottie-testkit:test --no-daemon --stacktrace
```

## License

MIT
