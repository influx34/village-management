# Village Management for Fabric 1.21.2 and 1.21.3

[Download Village Management on CurseForge](https://www.curseforge.com/minecraft/mc-mods/village-management). Choose the file for your Minecraft version and loader.

Use Java 21, Gradle 8.10.2, Fabric Loom 1.8.13 and Fabric Loader 0.16.14.

| Minecraft | Fabric API |
| --- | --- |
| 1.21.2 | 0.106.1+1.21.2 |
| 1.21.3 | 0.114.1+1.21.3 |

Run the command for your target from this directory, using a separate Gradle user home.

```sh
gradle --max-workers=1 -Pmc=1.21.2 build
gradle --max-workers=1 -Pmc=1.21.3 build
```

The remapped JAR is in `build/<version>/libs/`. Keep the shared sources in `../../src/main`, `../economy` and `../fabric-legacy/src/stem/java` alongside this project. The build needs no previously compiled mod or local server installation.

## Changes for 1.21.2

- The client extracts a worker's role, task, tool, swing phase, handedness and skin before rendering. The extracted data contains no world or entity references.
- The mod assigns registry keys to blocks and items during construction. Crafting recipes use the simplified ingredient format.
- Mining and forestry use the inclusive upper height and section bounds introduced by this version.
- The librarian reads enchantments and levels from the server's dynamic registry.

Test upgrades on copies of existing worlds.

## Optional integrations in 2.8.0

| Minecraft | Hooks included in the JAR |
| --- | --- |
| 1.21.2 | Jade |
| 1.21.3 | Jade + Carry On |

[Optional hooks](../README.md#optional-integrations) require separately installed mods. Check compatibility with your exact game and loader versions.

**Compatibility note.** On dedicated servers running Fabric 1.21.2, leave out Jade 16.0.0. It loads client classes during startup.

**2.8.0 release checks** — Automated server tests covered trades, prices, villager identities, coins and world reloads. Visual gameplay and live multiplayer were outside the test scope.
