# Village Management for NeoForge 1.20.5 and 1.20.6

[Download Village Management on CurseForge](https://www.curseforge.com/minecraft/mc-mods/village-management). Choose the file for your Minecraft version and loader.

Use a matching game and loader on both sides of the connection. These builds require Java 21.

| Minecraft | NeoForge build | Java | Gradle |
| --- | --- | --- | --- |
| 1.20.5 | 20.5.21-beta | 21 | 8.7 |
| 1.20.6 | 20.6.144 | 21 | 8.7 |

## Building from this directory

1. Install the corresponding official NeoForge server distribution into a separate build directory using `java -jar neoforge-<version>-installer.jar --installServer`. The build reads its `libraries` directory. The server does not need to be running.
2. Prepare a Mojang-named client for the same game version. Running `gradle -p ../fabric-components --max-workers=1 -Pmc=1.20.6 compileJava` in the same Gradle user home prepares this cache and the GLFW dependency. Replace the game version in both commands when building 1.20.5.
3. Build the NeoForge JAR. Set `-PnamedCache` to the other Gradle user's `caches` directory if you used a separate cache. You can also specify the path to the matching mapped game JAR with `-PnamedClient`.

```sh
gradle --offline --max-workers=1 -Pmc=1.20.6 -PneoRuntime=/path/to/neoforge-20.6.144 build
gradle --offline --max-workers=1 -Pmc=1.20.5 -PneoRuntime=/path/to/neoforge-20.5.21-beta build
```

The distributable file is under `build/<game-version>/libs/`. The client API extract and game libraries are compile inputs only. The resulting mod runs on NeoForge without Fabric Loader or Fabric API.

The project adapts generated copies from `../../src/main`, `../forge-legacy/src`, `../fabric-components` and `../fabric-legacy/src/stem/java`. Keep `../economy` alongside those sources. The build checks the target metadata, mixin list, recipes and pricing tables in the final JAR.

## Scope

The NeoForge bindings use typed play payloads and NeoForge event registration. Legacy mod-owned item stacks go through Minecraft's item data fixer, and the desk ID travels with drops as a custom data component. Test upgrades on copies of existing saves.

## Optional integrations in 2.8.0

| Minecraft | Hooks included in the JAR |
| --- | --- |
| 1.20.5 | Jade |
| 1.20.6 | Jade + Carry On |

[Optional hooks](../README.md#optional-integrations) require separately installed mods. Check compatibility with your exact game and loader versions.

**2.8.0 release checks** — Dedicated-server tests covered fresh worlds, saves, restarts, villager data and trading. Client visuals were outside the test scope.
