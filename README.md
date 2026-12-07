# Kottie 2.8.5

**Codename:** Foundation — stability and architecture completion.

## Highlights

- Correct **protocol negotiation** policies
- **Connection pipeline** failures logged + policy-controlled (`fireDetailed`)
- **YAML block-list** plugin descriptors
- **Hard-dependency** enable order enforced
- **Capability registry** (explicit test vs unavailable Redis, etc.)

## Not claimed

Standalone Minecraft server, full Lettuce bundle, or Paper replacement.

## Build

```bash
chmod +x gradlew
./gradlew assemble :kottie-testkit:test --no-daemon --stacktrace
```

## License

MIT
