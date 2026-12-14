# Compatibility builds

The root build targets Fabric 1.20.1. Each adapter compiles the shared code for a single Minecraft release. Use the repository's Gradle wrapper with Java 17 and run one build at a time.

| Minecraft | Fabric API | Forge | NeoForge |
| --- | --- | --- | --- |
| 1.20 | 0.83.0 | 46.0.14 | — |
| 1.20.1 | 0.91.0 | 47.4.10 | 47.1.106, same JAR as Forge |
| 1.20.2 | 0.91.6 | 48.1.0 | 20.2.93 |
| 1.20.3 | 0.91.1 | 49.0.2 | 20.3.8-beta |
| 1.20.4 | 0.91.1 | 49.2.13 | 20.4.253 |

## Build examples

```sh
./gradlew -p ports/fabric-legacy -Pmc=1.20.4 build
./gradlew -p ports/forge-1.20.1 build
./gradlew -p ports/forge-legacy -Pmc=1.20.4 build
```

For NeoForge 20.2 through 20.4, follow the [NeoForge setup guide](forge-legacy/README.md#neoforge). The original Forge and NeoForge 1.20.1 loaders use the same build. On Windows, use `.\gradlew.bat` instead of `./gradlew`.

The Fabric adapters for 1.20 and 1.20.4 include hooks for Jade and Carry On. The 1.20.2 and 1.20.3 Fabric adapters include Jade hooks only. The Forge adapters for 1.20 and 1.20.1 include both hooks. Other Forge and NeoForge 20.x adapters omit those integrations. Optional mod combinations have not been exhaustively tested.

## Economy

The tables under `economy` list merchant prices in whole coins, production routes and fuel inputs for each supported version. The 1.20.1 builds share the root resources. These tables cover vanilla items. Third-party items keep their own namespaces.

## Older versions

The [1.18 and 1.19 betas](https://github.com/influx34/village-management/releases/tag/v2.8.0-beta.1-mc1.18-1.19) use Java 17. All five 1.19 releases have Fabric and Forge builds. The three 1.18 releases in this group use Fabric. The Fabric builds require the corresponding Fabric API. Only install one loader's file.

See the [earlier Fabric](fabric-pre120/README.md) and [Forge 1.19](forge-pre120/README.md) build instructions. Additional targets in the Gradle scripts are experimental until their release files are available. Never load a world from a newer Minecraft version into an older version.
