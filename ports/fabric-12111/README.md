# Village Management for Fabric 1.21.11

[Download Village Management on CurseForge](https://www.curseforge.com/minecraft/mc-mods/village-management). Choose the file for your Minecraft version and loader.

Use Java 21, Gradle 9.2.1, Fabric Loom 1.14.10 and Fabric Loader 0.18.3.

| Minecraft | Fabric API |
| --- | --- |
| 1.21.11 | 0.139.4+1.21.11 |

Run this command from this directory using a separate Gradle user home.

```sh
gradle --max-workers=1 -Pmc=1.21.11 build
```

The remapped JAR is in `build/<version>/libs/`. Keep the shared sources in `../../src/main`, `../economy` and `../fabric-legacy/src/stem/java` alongside this project. The build needs no previously compiled mod or local server installation.

## Version-specific behavior

- `winter.gradle` adapts Minecraft identifiers, villager and cattle packages, button rendering and the render type factory.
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
