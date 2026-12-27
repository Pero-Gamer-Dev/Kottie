# Changelog

## 3.0.1 — Stability & Integration (2026-12-27)

### Fixed (P0)
- **EventBus** observation contract aligned with inline delivery; removed unused SharedFlow; `CancellationException` and fatal JVM errors no longer swallowed (K301-01, K301-02, K301-03)
- **Plugin loader** creates classloaders for directory plugins; transactional reload; disable always cleans resources; failed enable rolls back resources (K301-04..07)
- **Descriptors** bounds, duplicate keys, ID/version validation (K301-12, K301-13)
- **Network codec** consistent length fields, trailing-byte rejection, typed `ProtocolException`, enforced max payload (K301-14..16)

### Fixed (P1)
- Redis transactional connect, single reconnect owner, terminal close (K301-17..21)
- Paper/Velocity bridges inject host services and use PAPER/VELOCITY mode (K301-22..24)
- Capability registry reflects injected providers (K301-25)
- Resource registry state machine; bootstrap transactional start + config validation (K301-26..28)
- POM URL and README synchronized with 3.0.1 (K301-30)

### Compatibility
- Public API signatures preserved where practical
- Network frame v1 corrected to documented layout (treated as internal-only for this release)
- Observation delivery KDoc corrected to match 3.0.0 runtime behaviour

---

## 2.0.1

### Fixed
- Kotlin compile: `ComponentKey` as data class (vararg + `@JvmField`)
- CI: executable wrapper, Temurin + Gradle cache, stacktraces on failure
- Gradle: `pluginManagement`, examples aggregate project, Java 17 release flags

## 2.0.0

- Public API freeze for designed scope
- Paper + Velocity host adapters, cluster, storage, ECS queries, full module set
- MIT license, release checklist docs

## 2.1.0

### Added
- NamespacedRedisTransport
- ReconnectableRedisTransport
- LettuceWiring host sketch (docs)
- Microbench helper + smoke test

## 2.2.0

### Fixed
- Inconsistent JVM target on JDK 21 runners (Java 21 vs Kotlin 17) via toolchain 17

### Added
- FileSystemVersionedRepository (optimistic concurrency on disk)

## 2.3.0

### Added
- PluginChannelPacketBridge (plugin messaging → PacketBus)
- PluginMessagePayload
- docs/plugin-channels.md

## 2.4.0

### Added
- CommandManager / DefaultCommandManager
- PermissionService / DefaultPermissionService
- Messenger / RecordingMessenger
- ServiceRegistry / DefaultServiceRegistry
- RegionScheduler / FallbackRegionScheduler
- Kottie facade exposes commands, permissions, messenger, services, regions

## 2.5.0

### Added
- PlayerService / PlayerView / GameMode
- WorldService / WorldView / LocationSnapshot
- InventoryService / ItemStackSnapshot / InventorySnapshot
- In-memory implementations wired to KottieRuntime

## 2.6.0

### Added
- ScoreboardService / BossBarService / TitleService
- PluginLoader / DefaultPluginLoader (dependency-ordered lifecycle)
- In-memory / recording implementations on KottieRuntime

## 2.6.1

### Fixed
- JVM target consistency on JDK 21 CI (Java + Kotlin both release/target 17)
- Gradle CI stability (no parallel, limited workers, in-process Kotlin, no toolchain provision)
- CI uploads test reports on failure

## 2.7.0

### Added
- Adventure-style TextComponent API (no Adventure dependency)
- PluginLoader.discover, parseDescriptor, factories, loadBefore, failureReason
- HostBridgeBundle / ComponentMessenger
- PaperHostBridge production wiring helper

## 2.8.0

### Added
- MenuService / Menu / MenuClickContext (inventory UI)
- EntityRegionBridge + RegionScheduler entity APIs
- DefaultMenuService, enhanced FallbackRegionScheduler
- Kottie.menus and Kottie.entityRegions

### Breaking
- None

## 2.8.1

### Added
- PluginLoader.loadFromDirectory / loadFromPath / readDescriptorFrom / reload
- LoadedPlugin.sourcePath
- DefaultPluginLoader jar URLClassLoader + dataFolderRoot
- Built-in main-class instance factory

## 2.8.2

### Added
- ProxyService / ProxyPlayerSnapshot / RegisteredServerSnapshot / TransferResult
- InMemoryProxyService, VelocityHostBridge
- Kottie.proxy

### Changed
- PluginChannelPacketBridge moved to kottie-packets (Paper typealiases retained)

## 2.8.3

### Added
- Server / ServerBootstrap / ServerBootstrapConfig / TickService
- ServerEngine SPI, StandaloneServerEngine
- DefaultServerBootstrap, DefaultServer, EngineServerAdapter
- docs/server-software.md — building server software on Kottie

## 2.8.4

### Added
- Protocol negotiation SPI
- Connection pipeline SPI
- PlayerSession / PlayerSessionService
- ChunkService / WorldAccess
- Command map parity (parse, tabComplete, knownCommands, UNKNOWN)

### Changed
- CommandResult.UNKNOWN for missing commands

## 2.8.5

### Fixed
- Protocol negotiation unreachable SWITCH branch; explicit policies
- Connection pipeline silently swallowing handler exceptions

### Added
- ProtocolCompatibilityMode / ProtocolNegotiationPolicy
- PipelineFailure / PipelineOutcome / fireDetailed
- KottieYamlDescriptorParser (block lists)
- CapabilityRegistry on Kottie
- PluginResourceRegistry API
- Hard-dependency enable checks

### Deferred
- Lettuce Redis production transport
- Full runtime service builder
- Live Paper player/world provider auto-wiring

## 2.8.6

### Fixed
- kottie-adapter-paper now depends on kottie-core so PaperHostBridge can resolve KottieRuntime and FallbackRegionScheduler

## 2.8.7

### Added
- KottieRuntime.builder() / RuntimeMode / RuntimeServiceOverrides
- Injectable host services without silent fake capability claims
- DefaultCapabilityRegistry modes: TEST, STANDALONE, PAPER, VELOCITY
- PluginResourceRegistryImpl

## 2.8.8

### Added
- LettuceRedisTransport (production Redis Pub/Sub)
- RedisConfiguration, LettuceWiring.productionTransport
- PaperPlayerService / HostPlayerView

### Notes
- Redis delivery remains at-most-once
- lettuce-core is a dependency of kottie-network

## 2.8.9

### Added
- PaperWorldService, PaperInventoryService
- PaperHostServices / PaperHostServicesFactory
- PaperHostBridge.startRuntime(PaperHostServices)

## 2.9.0

### Added
- VelocityPresenceTracker (idempotent presence, reconcile, stale expire)
- VelocityHostBridge.startRuntimeWithProxy()
- LoadedPlugin.resources closed on plugin disable

## 2.9.1

### Fixed
- DefaultCommandManager smart-cast on cross-module CommandContext.senderId

## 2.9.2

### Fixed
- Cross-module smart cast on CommandContext.senderId (DefaultCommandManager)
- Deprecated ThreadDeath checks removed from pipeline and resource registry
- kottie-adapter-paper depends on kottie-core (PaperHostBridge symbols)

## 2.9.3

### Fixed
- FileSystemRepository.save returns Unit (Files.move Path was leaking through withContext expression body)

## 2.9.4

### Fixed
- examples/kotlin-plugin: null-safe ConfigService.observe() before collect

## 2.9.5

### Fixed
- PaperHostServicesTest: typed MutableList for inventory contents (Nothing? inference)
- PlatformServicesTest: file-level PlatformMarker (local interfaces illegal)
- PluginChannelPacketBridgeTest: import packets types; OutboundSink nested on real class

## 2.9.6

### Fixed
- Flaky region/scheduler tests (latches + in-memory region runs to completion)
- PacketBus matches handlers by PacketType.id
- ServiceRegistry priority re-sort without relying on COWAL in-place sort

## 2.9.7

### Fixed
- DefaultComponentRegistry: reject same-id ComponentKey conflicts (data-class equality was masking them)
- DefaultServerBootstrap.stop: call Server.shutdown so isRunning becomes false

## 2.9.8

### Fixed
- DefaultServerBootstrap.stop marks Server.isRunning=false before plugin teardown
- ServerBootstrapTest: clearer post-stop asserts + longer tick wait (JDK 21 CI)

## 3.0.0

### Fixed
- Observation events: handlers invoked on emit (fixes flaky subscription delivery race with SharedFlow replay=0)
- EventEngineTest no longer depends on fixed delays for delivery

### Release
- First 3.x line from the 2.9.x foundation
