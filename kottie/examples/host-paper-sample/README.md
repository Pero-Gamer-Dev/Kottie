# Minimal Paper host wiring (callback kit)

This is **not** a complete Paper plugin module (no Bukkit compile dependency in-tree).
Your Paper plugin should:

1. Construct `PaperHostBridge.create(mainThreadExecutor, isPrimaryThread, sendMessage, broadcast, hasPermission, ...)`
2. Optionally build `PaperHostServices` for players/worlds/inventories
3. Call `bridge.startRuntime(hostServices)` or `bridge.startRuntime()`
4. Forward lifecycle: enable → startRuntime; disable → `runtime.onDisable(...)`
5. Forward events you care about via `PaperEventBridge` helpers
6. Register plugin messaging channels via `bridge.packetBridge`

See `PaperHostBridge` KDoc for the full callback list.
