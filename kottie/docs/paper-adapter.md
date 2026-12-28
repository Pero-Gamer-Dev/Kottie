# Paper adapter (2.8.9)

Platform APIs stay out of `kottie-api` / `kottie-core`. The adapter exposes lambda-based host services.

## Host-backed services

| Class | Capability |
|-------|------------|
| `PaperPlayerService` | PLAYERS |
| `PaperWorldService` | WORLDS |
| `PaperInventoryService` | INVENTORIES |

## Wiring

```kotlin
val services = PaperHostServicesFactory.create(
  listOnlinePlayers = { Bukkit.getOnlinePlayers().map { it.toHostView() } },
  playerById = { id -> Bukkit.getPlayer(id)?.toHostView() },
  playerByName = { n -> Bukkit.getPlayerExact(n)?.toHostView() },
  teleport = { id, loc -> /* schedule + teleport */ true },
  listWorlds = { Bukkit.getWorlds().map { it.toHostView() } },
  worldByName = { Bukkit.getWorld(it)?.toHostView() },
  worldByUid = { Bukkit.getWorld(it)?.toHostView() },
  inventorySnapshot = { id -> Bukkit.getPlayer(id)?.inventory?.toSnapshot() },
  applyInventory = { id, snap -> /* apply */ true }
)

val bridge = PaperHostBridge.create(
  mainThreadExecutor = { Bukkit.getScheduler().runTask(plugin, it) },
  isPrimaryThread = { Bukkit.isPrimaryThread() },
  sendMessage = { id, msg -> Bukkit.getPlayer(id)?.sendMessage(msg) },
  hasPermission = { id, p -> Bukkit.getPlayer(id)?.hasPermission(p) == true }
)
val runtime = bridge.startRuntime(services)
```

Threading: all Bukkit calls must run on the host scheduler / region thread as required by Paper/Folia.
