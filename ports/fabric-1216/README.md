# Village Management for Fabric 1.21.6, 1.21.7 and 1.21.8

[Download Village Management on CurseForge](https://www.curseforge.com/minecraft/mc-mods/village-management). Choose the file for your Minecraft version and loader.

Use Java 21, Gradle 8.12.1, Fabric Loom 1.10.5 and Fabric Loader 0.16.14.

| Minecraft | Fabric API |
| --- | --- |
| 1.21.6 | 0.128.2+1.21.6 |
| 1.21.7 | 0.129.0+1.21.7 |
| 1.21.8 | 0.129.0+1.21.8 |

Run the command for your target from this directory, using a separate Gradle user home.

```sh
gradle --max-workers=1 -Pmc=1.21.6 build
gradle --max-workers=1 -Pmc=1.21.7 build
gradle --max-workers=1 -Pmc=1.21.8 build
```

The remapped JAR is in `build/<version>/libs/`. Keep the shared sources in `../../src/main`, `../economy` and `../fabric-legacy/src/stem/java` alongside this project. The build needs no previously compiled mod or local server installation.

## Version-specific behavior

- The client extracts a worker's role, task, tool, swing phase, handedness and skin before rendering. The extracted data contains no world or entity references.
- The build verifies the target version's item definitions and models for coins, desks and legacy treasury blocks.
- The mod assigns registry keys to blocks and items during construction. Crafting recipes use the simplified ingredient format.
- Saved data uses codecs while keeping existing mod record names and UUIDs. Mixed NBT lists skip entries of unexpected types.
- Recall and fishing tickets are transient. Recalling two villagers from one chunk keeps it active until both recalls finish.
- The librarian reads enchantments and levels from the server's dynamic registry.

Test upgrades on copies of existing worlds.

## Optional integrations in 2.8.0

The build includes hooks for Jade and Carry On.

[Optional hooks](../README.md#optional-integrations) require separately installed mods. Check compatibility with your exact game and loader versions.

**2.8.0 release checks** — Automated server tests covered trades, prices, villager identities, coins and world reloads. Visual gameplay and live multiplayer were outside the test scope.
