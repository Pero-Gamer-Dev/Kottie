# Text components, richer loader & host bridges (2.7)

## Adventure-style text (no Adventure dependency)

```kotlin
val msg = Text.builder("Welcome ")
  .color(NamedTextColor.GOLD)
  .bold()
  .append(Text.text(playerName, NamedTextColor.WHITE))
  .click(ClickAction.RUN_COMMAND, "/help")
  .hoverText("Open help")
  .build()

msg.plain()    // unstyled
msg.toLegacy() // §-codes (lossy)
```

Hosts map `TextComponent` → Adventure `Component` when available.

## Richer plugin loader

- `parseDescriptor` — key:value / plugin.yml-like text  
- `discover` + `PluginInstanceFactory` — create instance on enable  
- `loadBefore` edges in resolve order  
- `failureReason` on failed plugins  
- States: DISCOVERED → LOADED → ENABLED / DISABLED / FAILED  

Still **no** isolated classloader; host supplies classes/jars.

## PaperHostBridge

One-shot production wiring without Bukkit types in Kottie:

```kotlin
val bridge = PaperHostBridge.create(
  mainThreadExecutor = { Bukkit.getScheduler().runTask(plugin, it) },
  isPrimaryThread = { Bukkit.isPrimaryThread() },
  sendMessage = { id, msg -> Bukkit.getPlayer(id)?.sendMessage(msg) },
  hasPermission = { id, p -> Bukkit.getPlayer(id)?.hasPermission(p) == true },
)
val runtime = bridge.startRuntime()
bridge.packetBridge.registerChannel("kottie:sync")
```
