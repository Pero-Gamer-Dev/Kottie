# Menus & Folia bridges (2.8)

## Inventory UI / menus

```kotlin
val menu = kottie.menus.create("warps", Text.text("Warps"), size = 27)
menu.setItem(13, ItemStackSnapshot(ItemType("minecraft:ender_pearl"), displayName = "Spawn"))
menu.onClick { ctx ->
  if (ctx.slot == 13) {
    ctx.cancel()
    ctx.close()
    // teleport...
  }
}
kottie.menus.open(playerId, menu)

// Host InventoryClickEvent:
kottie.menus.handleClick(playerId, slot, MenuClickType.LEFT)
```

In-memory service tracks open menus; hosts must open a real chest inventory and forward clicks.

## Folia region + entity

| API | Role |
|-----|------|
| `regions.execute / runDelayed` | Location-owned region |
| `regions.executeForEntity` | Entity-owned region |
| `regions.runAtFixedRateForEntity` | Repeating entity task |
| `entityRegions.bind / unbind` | Host updates affinity |
| `entityRegions.teleport` | Destination-region teleport request |

Default runtime: `entityRegions` is the same object as `regions` (`FallbackRegionScheduler`).
On Folia, host should replace with native region/entity schedulers.

## Breaking changes

**None** in 2.8.0. New facade properties: `menus`, `entityRegions`.
