# Runtime builder (2.8.7)

```kotlin
KottieRuntime.builder()
  .mode(RuntimeMode.PAPER)
  .adapter(adapter)
  .service(players)
  .service(worlds)
  .diagnostics(sink)
  .start()
```

Unset services keep in-memory defaults, but **capability state** depends on mode:

- **TEST** — in-memory marked AVAILABLE (except Redis)
- **PAPER/VELOCITY** — host features UNAVAILABLE until you inject a provider
- Injecting a service marks that capability AVAILABLE with the provider name

`KottieRuntime.start()` remains the simple test path (TEST-equivalent defaults).
