# Redis network (2.8.8)

## Stack

```
RedisNetworkBridge
  → ReconnectableRedisTransport
    → NamespacedRedisTransport
      → LettuceRedisTransport   (production)
      → InMemoryRedisTransport  (tests)
```

## Lettuce

```kotlin
val transport = LettuceWiring.productionTransport(
  uri = "redis://localhost:6379/0",
  namespace = "prod",
  scope = runtime.scope
)
```

### Guarantees

- Pub/Sub is **at-most-once**, non-durable
- Reconnect is single-flight via `ReconnectableRedisTransport`
- Subscriptions rebind after reconnect
- Credentials redacted in logs (`LettuceRedisTransport.redactUri`)

### Not provided

- Exactly-once delivery
- Persistent queues
- TLS helper beyond what is in the Redis URI

`kottie-network` depends on `lettuce-core`. Apps that only need in-memory transport still pull Lettuce transitively unless you shade/exclude.
