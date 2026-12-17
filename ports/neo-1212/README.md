# Village Management for NeoForge 1.21.2 through 1.21.4

[Download Village Management on CurseForge](https://www.curseforge.com/minecraft/mc-mods/village-management). Choose the file for your Minecraft version and loader.

Use Java 21 on both the client and server. The mod is compiled for one game version at a time.

| Minecraft | NeoForge build | Shared game adapters | Worker tool rendering |
| --- | --- | --- | --- |
| 1.21.2 | 21.2.1-beta | `../fabric-1212` | Item renderer |
| 1.21.3 | 21.3.100 | `../fabric-1212` | Item renderer |
| 1.21.4 | 21.4.161 | `../fabric-1214` | Item model resolver and render state |

## Build

From this directory, use the following inputs.

1. Install the matching official NeoForge server in a separate build folder using `java -jar neoforge-<version>-installer.jar --installServer`. Gradle reads its `libraries` directory. The server can stay offline.
2. Prepare the Mojang-named client and GLFW dependency using the corresponding shared adapter's instructions. For 1.21.2 and 1.21.3 use Gradle 8.10.2 with `gradle -p ../fabric-1212 --max-workers=1 -Pmc=1.21.2 compileJava`, substituting the actual game version. For 1.21.4 use Gradle 8.11.1 with `gradle -p ../fabric-1214 --max-workers=1 -Pmc=1.21.4 compileJava`.
3. Build the NeoForge project with Gradle 8.7. If this build uses a different Gradle user home, append `-PnamedCache=/path/to/adapter/gradle-home/caches`. The optional `-PnamedClient` property can point to the matching Mojang-named game JAR directly.

```sh
gradle --max-workers=1 --offline -Pmc=1.21.2 -PneoRuntime=/path/to/neoforge-21.2.1-beta build
gradle --max-workers=1 --offline -Pmc=1.21.3 -PneoRuntime=/path/to/neoforge-21.3.100 build
gradle --max-workers=1 --offline -Pmc=1.21.4 -PneoRuntime=/path/to/neoforge-21.4.161 build
```

The distributable mod is under `build/<game-version>/libs/`. Minecraft libraries, the temporary client API extract and loader dependencies are compile inputs only. The runtime uses NeoForge networking and game events without Fabric Loader or Fabric API.

Keep `../../src/main`, `../economy`, `../forge-legacy/src`, `../fabric-legacy/src/stem/java` and the selected game adapter alongside this project. The adapter provides stack migration, enchantments, worker visuals and target-specific transforms. Only the NeoForge packet codec is compiled. The build checks recipes, prices, mixins and the item model definitions introduced in 1.21.4.

## Scope
 Dedicated server tests and static checks of client rendering methods do not cover a real multiplayer login or the final appearance on screen. Test upgrades on a copy of any existing save.

## Optional integrations in 2.8.0

| Minecraft | Hooks included in the JAR |
| --- | --- |
| 1.21.2 | Jade |
| 1.21.3, 1.21.4 | Jade + Carry On |

[Optional hooks](../README.md#optional-integrations) require separately installed mods. Check compatibility with your exact game and loader versions.

**Compatibility note.** On dedicated servers running NeoForge 1.21.2, leave out Jade 16.0.1. It loads client classes during startup.

**2.8.0 release checks** — Automated server tests covered trades, prices, villager identities, coins and world reloads. Visual gameplay and live multiplayer were outside the test scope.
