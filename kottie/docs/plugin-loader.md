# Plugin loader (2.8.1)

## Capabilities

| Feature | Support |
|---------|---------|
| `plugin.kottie` / `plugin.yml` / `kottie-plugin.properties` | Yes |
| Load from directory of jars + folders | Yes |
| Per-jar `URLClassLoader` | Yes (parent = app CL) |
| Data folders under root | Yes |
| Depend / softDepend / loadBefore | Yes |
| Main class no-arg instantiation | Yes |
| Custom `PluginInstanceFactory` | Yes |
| Reload from `sourcePath` | Yes |
| Paper-style isolated PluginClassLoader | **No** |

## Descriptor example (`plugin.kottie`)

```
id: economy
name: Economy
version: 1.2.0
main: com.example.EconomyPlugin
depend: core
softdepend: vault
loadbefore: shop
authors: Alice, Bob
api-version: 2.8
```

## Usage

```kotlin
val loader = DefaultPluginLoader(dataFolderRoot = Path.of("plugins-data"))
val report = loader.loadFromDirectory(Path.of("plugins"))
loader.enableAll()
// ...
loader.disableAll()
```

On `KottieRuntime`, use `kottie.plugins` (same API).
