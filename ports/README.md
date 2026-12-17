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

## Optional integrations

The integration tables for [1.20.x](#minecraft-120-to-1206), [1.17–1.19.4](#older-versions), [1.21.x](#minecraft-121-to-12111) and [26.x](#minecraft-261-through-264) show which integration hooks the build includes. **None** means the mod builds without either hook. **No build** means there is no Village Management JAR for that loader and game version. Install optional mods separately.

For adapters that use [integrations.gradle](optional/integrations.gradle), check the adapter's Gradle conditions before reading [support.tsv](optional/support.tsv). The script selects hooks by Minecraft version and loader. A filename in the table does not establish runtime compatibility. Some earlier adapters configure hooks directly.

### Minecraft 1.20 to 1.20.6

Use Java 17 through 1.20.4 and Java 21 for 1.20.5 and 1.20.6. Get the [1.20.x release](https://github.com/influx34/village-management/releases/tag/v2.8.0-mc1.20.x) or the [separate Fabric 1.20.1 release](https://github.com/influx34/village-management/releases/tag/v2.8.0). NeoForge 47.1.106 uses the Forge 1.20.1 JAR.

| Minecraft | Fabric | Forge | NeoForge |
| --- | --- | --- | --- |
| 1.20 | Jade + Carry On | Jade + Carry On | No build |
| 1.20.1 | Jade + Carry On | Jade + Carry On | Jade + Carry On |
| 1.20.2 | Jade | Jade | Jade |
| 1.20.3 | Jade | Jade | None |
| 1.20.4 | Jade + Carry On | Jade + Carry On | Jade + Carry On |
| 1.20.5 | Jade | No build | Jade |
| 1.20.6 | Jade + Carry On | None | Jade + Carry On |

**Reported checks.** Dedicated-server checks covered world creation, saving and reloading, registration, coin storage, merchant pricing and sales. Client rendering, live multiplayer and third-party combinations still need broader testing.

## Economy

The tables under `economy` list merchant prices in whole coins, production routes and fuel inputs for each supported version. The 1.20.1 builds share the root resources. These tables cover vanilla items. Third-party items keep their own namespaces.

## Older versions

[Village Management 2.8.0 for Minecraft 1.17–1.19.4](https://github.com/influx34/village-management/releases/tag/v2.8.0-mc1.17-1.19.4) uses Java 17. [Fabric](fabric-pre120/README.md) covers every release in this range and requires the matching Fabric API. Forge covers [1.17.1 through 1.18.2](forge-pre119/README.md) and [1.19 through 1.19.4](forge-pre120/README.md). Install only the JAR for your exact version and loader. Never open a newer world in an older Minecraft version.

| Minecraft | Fabric | Forge | NeoForge |
| --- | --- | --- | --- |
| 1.17 | None | No build | No build |
| 1.17.1 | Jade | Jade + Carry On | No build |
| 1.18, 1.18.1 | None | Jade | No build |
| 1.18.2 | Jade | Jade + Carry On | No build |
| 1.19 | None | Jade | No build |
| 1.19.1 | Jade | Jade | No build |
| 1.19.2, 1.19.3, 1.19.4 | Jade + Carry On | Jade + Carry On | No build |

**Forge 1.19 only.** Use Jade 7.3.0 for tooltips. Jade 8.9.2 requires a newer Forge loader than the 41.1.0 build used here.

Fabric 1.17 and 1.17.1 use the same earlier Fabric adapter and Java 17. Use Fabric API 0.36.0+1.17 for 1.17 or 0.46.1+1.17 for 1.17.1. Vanilla hopper protection is active. These builds omit the Fabric Transfer API hook.

## Fabric with Java 21

For [1.20.5 and 1.20.6](fabric-components/README.md) and [1.21 and 1.21.1](fabric-121/README.md), use Gradle 8.7 and Java 21. Each module has its own instructions and Fabric API versions. The 1.21 builds read enchantments from the running world's registry. Test on a separate save before upgrading an existing world.

For the updated villager clothing renderer on Fabric 1.21 and 1.21.1, use the [2.8.0 release](https://github.com/influx34/village-management/releases/tag/v2.8.0-mc1.21.x).

For [1.21.2 and 1.21.3](fabric-1212/README.md), use Gradle 8.10.2 and Java 21. This adapter uses the new villager render state and ingredient format.

For [1.21.4](fabric-1214/README.md), use Gradle 8.11.1 and Java 21. This build includes the new item model definitions.

For [1.21.5](fabric-1215/README.md), use Gradle 8.12.1 and Java 21. The adapter handles the revised saved data and registry APIs, including older worker tools and inventory data.

For [1.21.6 through 1.21.8](fabric-1216/README.md), use Gradle 8.12.1 and Java 21. The new storage adapter preserves worker equipment, merchant stock and inventory slots across restarts.

The [1.21.9 and 1.21.10 adapter](fabric-1219/README.md) uses Gradle 8.14.3. The [1.21.11 adapter](fabric-12111/README.md) uses Gradle 9.2.1. Both run on Java 21 and use Minecraft's newer input events and deferred entity rendering.

## Minecraft 1.21 to 1.21.11

Use Java 21 and the [matching 2.8.0 JAR](https://github.com/influx34/village-management/releases/tag/v2.8.0-mc1.21.x) on the server and every client. Fabric requires the corresponding Fabric API and the [minimum Fabric Loader version for your game](../README.md#minecraft-121-to-12111).

| Minecraft | Fabric | Forge | NeoForge |
| --- | --- | --- | --- |
| 1.21 | Jade + Carry On | None | Jade + Carry On |
| 1.21.1 | Jade + Carry On | Carry On | Jade + Carry On |
| 1.21.2 | Jade | No build | Jade |
| 1.21.3–1.21.11 | Jade + Carry On | Carry On | Jade + Carry On |

**Dedicated-server startup failures.** Omit Jade 16.0.0 on Fabric 1.21.2, Jade 16.0.1 on NeoForge 1.21.2 and Carry On on Forge 1.21.3. These combinations tried to load client classes during server startup.

## Additional Forge and NeoForge builds

The [NeoForge adapter for 1.20.5 and 1.20.6](neo-components/README.md) uses Java 21 and the matching NeoForge server libraries. Minecraft 1.20.5 was tested with NeoForge 20.5.21-beta.

The [Forge 1.20.6](forge-components/README.md) and [NeoForge 1.21 and 1.21.1](neo-121/README.md) adapters use Java 21 and Gradle 8.7. Follow each module's instructions for the game libraries. Only the mod JAR belongs in the mods directory.

For [Forge 1.21 and 1.21.1](forge-121/README.md), [Forge 1.21.3 and 1.21.4](forge-1213/README.md) and [NeoForge 1.21.2 through 1.21.4](neo-1212/README.md), use Java 21 and Gradle 8.7. Starting with 1.21.2, villager outfits and work animations use the new render state. Select a file built for your exact Minecraft version and loader.

The Minecraft 1.21.5 builds for [Forge](forge-1215/README.md) and [NeoForge](neo-1215/README.md) use Java 21, Gradle 8.7 and the shared 1.21.5 adapter. Each module registers the chunk tickets for fishing and villager recall with its own loader.

The 1.21.6 through 1.21.8 builds use Java 21 and Gradle 8.7. The [Forge adapter](forge-1216/README.md) uses per-event listeners. The [NeoForge adapter](neo-1216/README.md) selects the packet sender for each Minecraft release at build time.

For 1.21.9 through 1.21.11, see [Forge](forge-1219/README.md), [NeoForge 1.21.9 and 1.21.10](neo-1219/README.md) and [NeoForge 1.21.11](neo-12111/README.md). NeoForge item transfers check the current chest assignment even when a pipe obtained its connection before the assignment.

## Minecraft 26.1 through 26.4

Use Java 25. Install the same JAR on the server and all clients. Choose the exact game version from the [Fabric release](https://github.com/influx34/village-management/releases/tag/v2.8.0-fabric-26.1-26.4) or the [Forge and NeoForge release](https://github.com/influx34/village-management/releases/tag/v2.8.0-forge-neoforge-26.1-26.4). Fabric requires Fabric Loader 0.20.1 or later and the matching Fabric API.

| Minecraft | Fabric | Forge | NeoForge |
| --- | --- | --- | --- |
| 26.1, 26.1.1 | Jade + Carry On | None | None |
| 26.1.2, 26.2, 26.3 | Jade + Carry On | Carry On | Jade + Carry On |
| 26.4 | Jade | None | Jade |

**Forge and NeoForge 26.1 and 26.1.1.** Use the base mod alone. The optional mod versions tested required newer loader APIs. Although the TSV lists entries for both versions, the [Forge](forge-261/build.gradle) and [NeoForge](neo-261/build.gradle) adapters for the 26.1 series apply the integration script only on 26.1.2.

**Reported tests.** The [release notes in the main README](../README.md#fabric-26x) report Carry On testing on Fabric through 26.3. Dedicated-server checks alone cannot verify client rendering, live multiplayer or every optional mod combination. Back up your world and test the exact combination on a copy.

### Minecraft 26.1, 26.1.1 and 26.1.2

See the build instructions for [Fabric](fabric-261/README.md), [Forge](forge-261/README.md) and [NeoForge](neo-261/README.md). These versions use the game clock for shift changes and the local environment to determine where villagers can sleep and where farmers can place water.

### Minecraft 26.2, 26.3 and 26.4

See the build instructions for [Fabric](fabric-262/README.md), [Forge](forge-262/README.md) and [NeoForge](neo-262/README.md). The 26.3 and 26.4 ports use the new loot modifier format to preserve the Town Hall Desk's identity when it is mined. The desk name and internal mod ID remain compatible with the other versions.

These builds include the village professions, municipal desk, currency and trading systems.
