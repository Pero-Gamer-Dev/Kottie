# Kottie

**A Kotlin-first API and framework for Minecraft Java Edition servers.**

Kottie provides modular server APIs for building Minecraft plugins and server integrations. Its component-based entity model works alongside services for events, scheduling, configuration, storage, networking, and host integration.

The current project version is **3.0.1** and supports **JDK 17 and JDK 21**.

## Features

- **Entity components and queries** — build entities from registered components and query entities by component requirements.
- **Server APIs** — access players, worlds, inventories, menus, permissions, commands, messaging, and other services through API interfaces.
- **Events and scheduling** — subscribe to server events and use server-aware or region-aware scheduling APIs.
- **Plugin lifecycle and loading** — manage plugin lifecycle, resources, descriptors, and transactional reloads.
- **Configuration** — load typed configuration and observe configuration updates.
- **Serialization and storage** — use structured payload codecs and storage interfaces, with in-memory and filesystem implementations.
- **Networking and clustering** — use packet and plugin-channel abstractions, Redis transports, and cluster messaging.
- **Host integration** — integrate with Paper and Velocity through callback-based adapter APIs.
- **Coroutines** — use Kotlin coroutine support for asynchronous plugin work.

## Stability and integration highlights

- **EventBus:** Observation handlers run inline during `emit`; cancellation and fatal JVM errors propagate instead of being swallowed.
- **Plugin loader:** Supports directory and JAR classloaders with transactional reload behavior, deterministic dependency ordering, and resource cleanup.
- **Descriptors:** Reject duplicate keys and validate plugin IDs and versions with bounded input handling.
- **Network framing:** Uses a canonical v1 layout with 2-byte string lengths and 4-byte payload lengths, strict trailing-byte rejection, and configurable payload limits.
- **Redis:** Uses transactional connections, a single reconnect owner, terminal connection closing, and an `autoReconnect=false` bridge default.
- **Host runtimes:** Paper and Velocity bridges inject messenger, permissions, and proxy services in host modes.
- **Bootstrap:** Performs transactional startup with reverse-order rollback and TPS validation.
- **Resource registry:** Supports `OPEN → CLOSING → CLOSED` transitions and rejects registration after closure.

## Project modules

| Area | Modules |
| --- | --- |
| API and runtime | `kottie-api`, `kottie-core`, `kottie-server-spi` |
| Entities and coroutines | `kottie-ecs-api`, `kottie-ecs-runtime`, `kottie-coroutines` |
| Configuration and data | `kottie-config`, `kottie-serialization`, `kottie-storage` |
| Messaging and networking | `kottie-packets`, `kottie-network`, `kottie-cluster` |
| Server integrations | `kottie-adapter-paper`, `kottie-adapter-velocity` |
| Tests and examples | `kottie-testkit`, `examples/kotlin-plugin`, `examples/java-plugin` |

## Requirements

- JDK 17 or JDK 21
- Gradle Wrapper, included in the repository

The project explicitly targets Java 17 bytecode and is tested with JDK 17 and JDK 21.

## Build and test

```bash
chmod +x gradlew
./gradlew assemble :kottie-testkit:test --no-daemon --stacktrace
```

The test suite is located in `kottie-testkit`. The example modules are compile-time samples and are not published artifacts.

## Add Kottie to a plugin

Kottie artifacts use the `io.kottie` group and project version `3.0.1`. The project does not configure a public Maven repository for consumers by default.

Publish the project to Maven Local:

```bash
./gradlew publishToMavenLocal
```

Add Maven Local to your plugin project:

```kotlin
repositories {
    mavenLocal()
    mavenCentral()
}

dependencies {
    compileOnly("io.kottie:kottie-api:3.0.1")
    compileOnly("io.kottie:kottie-core:3.0.1")
}
```

Include additional Kottie modules when your integration needs them:

```kotlin
dependencies {
    compileOnly("io.kottie:kottie-ecs-runtime:3.0.1")
    compileOnly("io.kottie:kottie-config:3.0.1")
    compileOnly("io.kottie:kottie-network:3.0.1")
}
```

For Maven publication configuration, see [Publishing](docs/publishing.md).

## Kotlin example

The following example subscribes to player join events and attaches an ECS component:

```kotlin
import io.kottie.api.Kottie
import io.kottie.api.ecs.components.ManaComponent
import io.kottie.api.event.player.PlayerJoinEvent
import io.kottie.api.event.subscribe

fun registerPlayerProfiles(kottie: Kottie): AutoCloseable =
    kottie.eventBus.subscribe<PlayerJoinEvent> { event ->
        kottie.scheduler.onServerThread {
            event.entity.set(
                ManaComponent.KEY,
                ManaComponent(maxMana = 100, currentMana = 100)
            )
        }
    }
```

Close the returned subscription during plugin shutdown.

See the [Kotlin plugin example](examples/kotlin-plugin/src/main/kotlin/MyCustomPlugin.kt) for plugin lifecycle, component queries, coroutine tasks, and optional cluster and configuration usage. The [Java plugin example](examples/java-plugin/src/main/java/example/JavaExamplePlugin.java) demonstrates Java interoperability.

## Java compatibility

The public API is Kotlin-first but uses Java-compatible JVM types and interfaces. Java plugins can consume Kottie APIs directly, although suspend functions remain Kotlin-first.

```java
import io.kottie.api.Kottie;
import io.kottie.api.ecs.components.ManaComponent;

public void attachMana(Kottie kottie) {
    kottie.getComponentRegistry().register(ManaComponent.KEY);
}
```

## Paper and Velocity integration

Paper and Velocity adapters are callback-based integration kits. They are not standalone native plugins.

Host integrations must provide the required host services and start the runtime in the appropriate host mode. The adapters can bridge scheduling, events, player and world services, messenger capabilities, permissions, proxy services, and plugin channels.

## Behavior and limitations

- Event observation handlers run inline when an event is emitted; they are not automatically dispatched asynchronously.
- Paper and Velocity adapters are callback-based integration kits, not standalone native server plugins.
- Redis Pub/Sub is at-most-once and non-durable.
- Storage is provided as an SPI; this release does not include a JDBC or MySQL provider.
- The descriptor parser supports `key:value` fields and block lists, but not the full YAML 1.1 specification.
- Coroutines provide asynchronous scheduling and Kotlin flow support, but do not automatically make blocking operations non-blocking.
- Packet and plugin-channel APIs provide integration points, not an automatic Minecraft packet implementation for every host.

## Documentation

- [Documentation index](docs/INDEX.md)
- [Changelog](docs/CHANGELOG.md)
- [Migration guide](docs/migration-guide.md)
- [Kotlin and Java examples](examples/README.md)
- [Paper adapter](docs/paper-adapter.md)
- [Velocity adapter](docs/velocity-adapter.md)
- [Network and Redis](docs/network-redis.md)
- [Storage](docs/storage.md)
- [Plugin loading](docs/plugin-loader.md)
- [Architecture](docs/architecture.md)
- [3.0.1 release notes](docs/releases/3.0.1.md)

## Contributing

Before submitting changes:

1. Make sure `./gradlew assemble :kottie-testkit:test --no-daemon --stacktrace` succeeds.
2. Run `./scripts/release-check.sh` when preparing release-related changes.
3. Keep public API changes, documentation, and behavior changes synchronized.
4. Add focused tests for fixed behavior or new functionality.

## License

Kottie is distributed under the [MIT License](LICENSE).
