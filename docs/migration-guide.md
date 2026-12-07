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
