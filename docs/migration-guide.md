## Migrating to 3.0.1

- Re-read EventBus KDoc: observation is inline on emit.
- Network codec: ensure clients tolerate corrected v1 framing (payload length is 4 bytes).
- Plugin reload failures no longer leave you without the previous plugin.
- Paper/Velocity: call bridge `startRuntime*` helpers so production mode is selected.
- Resource registry: do not register after plugin disable/closeAll.

# Migration 2.8.4 → 2.8.5

## Protocol

- Prefer `ProtocolNegotiationPolicy` with explicit mode.
- `SWITCH` only when `allowProtocolSwitch = true`.

## Pipeline

- Handler exceptions are no longer swallowed.
- Use `fireDetailed` for outcomes; `fire` still returns Boolean success.

## Plugins

- YAML `depend:` block lists work.
- Hard dependencies must be **ENABLED** before dependents can enable.
- Invalid `main` class names fail validation.

## Capabilities

- Check `kottie.capabilities.isAvailable(...)` before assuming host features.
