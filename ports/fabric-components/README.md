# Village Management for Fabric 1.20.5 and 1.20.6

[Download Village Management on CurseForge](https://www.curseforge.com/minecraft/mc-mods/village-management). Choose the file for your Minecraft version and loader.

These builds use Java 21, Gradle 8.7, Loom 1.6.12 and Fabric Loader 0.15.11.

| Minecraft | Fabric API used for testing |
| --- | --- |
| 1.20.5 | 0.97.8+1.20.5 |
| 1.20.6 | 0.100.8+1.20.6 |

From this directory, use a fresh Gradle user home and a single worker. Each invocation produces the build for one exact game version.

```sh
gradle --max-workers=1 -Pmc=1.20.5 build
gradle --max-workers=1 -Pmc=1.20.6 build
```

The remapped mod is in `build/<version>/libs/`. Keep the repository's shared `../../src/main`, `../economy` and `../fabric-legacy/src/stem/java` sources alongside this project. This build does not rely on another port's compiled binaries. The Gradle scripts adapt a generated source copy and verify the target-specific catalog, production costs, mod metadata, mixins and recipes inside the remapped JAR.

## Data components

The port uses the game’s component-aware item format, typed Fabric networking and registry-aware save methods. Unversioned legacy item stacks in mod-owned records with the old `Count` field go through Minecraft's item data fixer using the 1.20.1 data version. Town Hall Desk drops carry the desk ID through custom data.

The game must still be tested with copies of existing worlds before upgrading a live save.

## Optional integrations in 2.8.0

| Minecraft | Hooks included in the JAR |
| --- | --- |
| 1.20.5 | Jade |
| 1.20.6 | Jade + Carry On |

[Optional hooks](../README.md#optional-integrations) require separately installed mods. Check compatibility with your exact game and loader versions.

**2.8.0 release checks** — Dedicated-server tests covered fresh worlds, saves, restarts, villager data and trading. Client visuals were outside the test scope.
