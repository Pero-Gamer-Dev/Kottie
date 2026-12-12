# Building server software on Kottie (2.8.3)

Kottie is positioned like **Bukkit/Paper API**: a stable surface for plugins and tools.
**You** implement the engine (protocol, worlds, auth) — Kottie does not ship a full Minecraft server.

## Layers

```
Plugins / minigames / tooling
        ↓
io.kottie.api.*     (Server, Kottie, events, ECS, menus, …)
        ↓
io.kottie.core      (Runtime, DefaultServerBootstrap)
        ↓
ServerEngine SPI    (your process: Netty protocol, chunks, entities)
```

Compare:

| Bukkit ecosystem | Kottie |
|------------------|--------|
| Bukkit API | `io.kottie.api.*` |
| CraftBukkit | Your `ServerEngine` |
| Paper plugin | Kottie plugin via `PluginLoader` |
| Paper as host | Optional: `kottie-adapter-paper` embeds API on Paper |

## Minimal greenfield server

```kotlin
class MyEngine : ServerEngine {
  override val brand = "MyServer"
  override val engineVersion = "0.1"
  override fun start(config: ServerBootstrapConfig) { /* bind port, load world */ }
  override fun stop(reason: String) { /* save & close */ }
  override fun isPrimaryThread() = /* … */
  override fun tick() { /* simulate one tick */ }
  // …
}

fun main() {
  val bootstrap = DefaultServerBootstrap(
    MyEngine(),
    ServerBootstrapConfig(
      brand = "MyServer",
      minecraftVersions = setOf("1.21.1"),
      pluginsDirectory = Path.of("plugins"),
      dataDirectory = Path.of("data")
    )
  )
  val server = bootstrap.start()
  // …
  bootstrap.stop("bye")
}
```

Plugins only depend on `kottie-api` and use `Server` / `Kottie`.

## What 2.8.3 does **not** include

- Full protocol implementation
- Chunk/world format
- Authentication / encryption
- NMS / CraftBukkit compatibility layer

Those remain the engine author’s responsibility.
