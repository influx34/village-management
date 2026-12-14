# Compatibility builds

The root build targets Fabric 1.20.1. Each adapter compiles the shared code for a single Minecraft release. Use the repository's Gradle wrapper with Java 17 for the following targets and run one build at a time.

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

Fabric 1.17 and 1.17.1 use the same earlier Fabric adapter and Java 17. Use Fabric API 0.36.0+1.17 for 1.17 or 0.46.1+1.17 for 1.17.1. Vanilla hopper protection is active. These builds omit the Fabric Transfer API hook.

## Fabric with Java 21

For [1.20.5 and 1.20.6](fabric-components/README.md) and [1.21 and 1.21.1](fabric-121/README.md), use Gradle 8.7 and Java 21. Each module has its own instructions and Fabric API versions. The 1.21 builds read enchantments from the running world's registry. Test on a separate save before upgrading an existing world.

For **Fabric 1.21 and 1.21.1**, use beta.2 or newer for the updated villager clothing renderer. The correction applies only to these two Fabric builds.

For [1.21.2 and 1.21.3](fabric-1212/README.md), use Gradle 8.10.2 and Java 21. This adapter uses the new villager render state and ingredient format.

For [1.21.4](fabric-1214/README.md), use Gradle 8.11.1 and Java 21. This build includes the new item model definitions.

For [1.21.5](fabric-1215/README.md), use Gradle 8.12.1 and Java 21. The adapter handles the revised saved data and registry APIs, including older worker tools and inventory data.

For [1.21.6 through 1.21.8](fabric-1216/README.md), use Gradle 8.12.1 and Java 21. The new storage adapter preserves worker equipment, merchant stock and inventory slots across restarts.

The [1.21.9 and 1.21.10 adapter](fabric-1219/README.md) uses Gradle 8.14.3. The [1.21.11 adapter](fabric-12111/README.md) uses Gradle 9.2.1. Both run on Java 21 and use Minecraft's newer input events and deferred entity rendering.

## Additional Forge and NeoForge builds

The [Forge adapter for Minecraft 1.17.1 and 1.18.x](forge-pre119/README.md) uses Java 17. The [NeoForge adapter for 1.20.5 and 1.20.6](neo-components/README.md) uses Java 21 and the matching NeoForge server libraries. Minecraft 1.20.5 was tested with NeoForge 20.5.21-beta.

The [Forge 1.20.6](forge-components/README.md) and [NeoForge 1.21 and 1.21.1](neo-121/README.md) adapters use Java 21 and Gradle 8.7. Follow each module's instructions for the game libraries. Only the mod JAR belongs in the mods directory.

For [Forge 1.21 and 1.21.1](forge-121/README.md), [Forge 1.21.3 and 1.21.4](forge-1213/README.md) and [NeoForge 1.21.2 through 1.21.4](neo-1212/README.md), use Java 21 and Gradle 8.7. Starting with 1.21.2, villager outfits and work animations use the new render state. Select a file built for your exact Minecraft version and loader.

The Minecraft 1.21.5 builds for [Forge](forge-1215/README.md) and [NeoForge](neo-1215/README.md) use Java 21, Gradle 8.7 and the shared 1.21.5 adapter. Each module registers the chunk tickets for fishing and villager recall with its own loader.

The 1.21.6 through 1.21.8 builds use Java 21 and Gradle 8.7. The [Forge adapter](forge-1216/README.md) uses per-event listeners. The [NeoForge adapter](neo-1216/README.md) selects the packet sender for each Minecraft release at build time.

For 1.21.9 through 1.21.11, see [Forge](forge-1219/README.md), [NeoForge 1.21.9 and 1.21.10](neo-1219/README.md) and [NeoForge 1.21.11](neo-12111/README.md). NeoForge item transfers check the current chest assignment even when a pipe obtained its connection before the assignment.

## Minecraft 26.1, 26.1.1 and 26.1.2

Use Java 25 and the loader that matches your JAR. See the build instructions for [Fabric](fabric-261/README.md), [Forge](forge-261/README.md) and [NeoForge](neo-261/README.md). These versions use the game clock for shift changes and the local environment to determine where villagers can sleep and where farmers can place water.

## Minecraft 26.2, 26.3 and 26.4

Use Java 25. See the build instructions for [Fabric](fabric-262/README.md), [Forge](forge-262/README.md) and [NeoForge](neo-262/README.md). The 26.3 and 26.4 ports use the new loot modifier format to preserve the Town Hall Desk's identity when it is mined. The desk name and internal mod ID remain compatible with the other versions.

These builds include the village professions, municipal desk, currency and trading systems. They omit the optional Jade and Carry On integrations. The dedicated server checks leave client rendering, real multiplayer sessions and third-party mod compatibility to be tested separately.
