# Village Management for Fabric 1.21 and 1.21.1

[Download Village Management on CurseForge](https://www.curseforge.com/minecraft/mc-mods/village-management). Choose the file for your Minecraft version and loader.

Village Management 2.8.0 uses the packed color argument for villager clothing on both versions. The remapped client method signatures and profession layer invocation were checked against the game classes. Full in-game visual testing is still pending.

Use Java 21, Gradle 8.7, Fabric Loom 1.6.12 and Fabric Loader 0.16.14.

| Minecraft | Fabric API |
| --- | --- |
| 1.21 | 0.102.0+1.21 |
| 1.21.1 | 0.116.19+1.21.1 |

From this directory, run the command for the desired version with a separate Gradle user home.

```sh
gradle --max-workers=1 -Pmc=1.21 build
gradle --max-workers=1 -Pmc=1.21.1 build
```

The remapped JAR is in `build/<version>/libs/`. Keep the shared sources in `../../src/main`, `../economy` and `../fabric-legacy/src/stem/java` alongside this project. The build uses those source files and the selected version's catalog. It requires no previously built mod or local server installation.

## Changes for 1.21

- The librarian reads enchantments and levels from the running server's registry. The index is cleared when that server stops.
- The resource task uses singular data pack directories. Town Hall Desk loot preserves its ID in custom data.
- Item storage uses the world's registry context. The data fixer interprets unversioned legacy item records with an uppercase `Count` as 1.20.1 stacks.

Test upgrades on copies of existing worlds.

## Optional integrations in 2.8.0

The build includes hooks for Jade and Carry On.

[Optional hooks](../README.md#optional-integrations) require separately installed mods. Check compatibility with your exact game and loader versions.

**2.8.0 release checks** — Automated server tests covered trades, prices, villager identities, coins and world reloads. Visual gameplay and live multiplayer were outside the test scope.
