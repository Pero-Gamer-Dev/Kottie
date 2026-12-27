# Kottie

**A Kotlin-first API and framework for Minecraft Java Edition servers.**

Kottie provides modular server APIs for building Minecraft plugins and server integrations. Its component-based entity model works alongside services for events, scheduling, configuration, storage, networking, and host integration.

Kottie is designed to be composed from modules rather than requiring a single monolithic server implementation. The current project version is **3.0.1** and supports **JDK 17 and JDK 21**.

## Features

- **Entity components and queries** — build entities from registered components and query by component requirements.
- **Server APIs** — access players, worlds, inventories, menus, permissions, commands, messaging, and other services through API interfaces.
- **Events and scheduling** — subscribe to events and use server- or region-aware scheduling APIs.
- **Plugin lifecycle and loading** — manage plugin lifecycle, resources, descriptors, and reloads.
- **Configuration** — load typed configuration and observe updates.
- **Serialization and storage** — use structured payload codecs and storage interfaces, with in-memory and filesystem implementations in the project.
- **Networking and clustering** — use packet and plugin-channel abstractions, Redis transports, and cluster messaging.
- **Host integration** — integrate with Paper and Velocity through adapter APIs.
- **Coroutines** — use Kotlin coroutine support for asynchronous plugin work.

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
- Gradle Wrapper (included)

The project explicitly targets Java 17 bytecode, so applications and plugins can run on JDK 17 or JDK 21.

## Build and test

```bash
./gradlew assemble :kottie-testkit:test --no-daemon
```

The test suite is in `kottie-testkit`. The example modules are compile-time samples, not published artifacts.

## Add Kottie to a plugin

Kottie artifacts use the `io.kottie` group and project version `3.0.1`. The project does not configure a public Maven repository for consumers by default. To build and publish artifacts locally:

```bash
./gradlew publishToMavenLocal
```

Then add Maven Local and the API dependency to your plugin project:

```kotlin
repositories {
    mavenLocal()
    mavenCentral()
}

dependencies {
    compileOnly("io.kottie:kottie-api:3.0.1")
}
```

Include additional Kottie modules when your integration needs them. To publish to an external Maven repository, see [Publishing](docs/publishing.md).

## Example

This example subscribes to player joins and attaches a component. The subscription should be closed when the plugin is disabled.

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

See the [Kotlin example](examples/kotlin-plugin/src/main/kotlin/MyCustomPlugin.kt) for plugin lifecycle, component queries, coroutine tasks, and optional cluster/config usage. The [Java example](examples/java-plugin/src/main/java/example/JavaExamplePlugin.java) demonstrates Java interoperability.

## Behavior and limitations

- Event observation handlers run inline when an event is emitted; events are not automatically dispatched asynchronously.
- Paper and Velocity adapters are callback-based integration kits, not standalone native server plugins.
- Redis Pub/Sub is at-most-once and non-durable.
- Storage is an SPI; this release does not include a JDBC or MySQL provider.
- The descriptor parser supports `key: value` fields and block lists, not the full YAML 1.1 specification.
- Coroutines are available for asynchronous work, but they do not make blocking operations non-blocking automatically.

## Documentation

- [Documentation index](docs/INDEX.md)
- [Changelog](docs/CHANGELOG.md)
- [Migration guide](docs/migration-guide.md)
- [Kotlin and Java examples](examples/README.md)
- [3.0.1 release notes](docs/releases/3.0.1.md)

## License

Kottie is distributed under the [MIT License](LICENSE).
