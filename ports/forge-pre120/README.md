# Village Management for Forge 1.19.x

[Download Village Management on CurseForge](https://www.curseforge.com/minecraft/mc-mods/village-management). Choose the file for your Minecraft version and loader.

Run Gradle 8.1 on a Java 17 JDK from the repository root. The first build downloads Minecraft, the official Mojang mappings and the selected Forge development files.

```sh
gradle -p ports/forge-pre120 -Pmc=1.19.4 build
```

Change `-Pmc` to build a separate JAR for each game version. The output is under `ports/forge-pre120/build/<minecraft>/libs/`. Install the matching release JAR on both the client and server.

| Minecraft | Forge build target |
| --- | --- |
| 1.19.4 | 45.4.5 |
| 1.19.3 | 44.1.23 |
| 1.19.2 | 43.5.2 |
| 1.19.1 | 42.0.9 |
| 1.19 | 41.1.0 |

The build reads gameplay sources from `src/main`, Forge bindings from `ports/forge-legacy/src/main`, and older Minecraft helpers from `ports/fabric-pre120/src`. Keep these alongside `ports/economy` when building. Generated Java sources stay in the selected version's build directory. The resulting mod uses Forge without Fabric API.

Each build checks its Minecraft version, mod version, mixin classes, recipes and the game-specific pricing, production and furnace tables in the packaged JAR. Test upgrades on a copy of your world.

## Optional integrations in 2.8.0

| Minecraft | Hooks included in the JAR |
| --- | --- |
| 1.19, 1.19.1 | Jade |
| 1.19.2, 1.19.3, 1.19.4 | Jade + Carry On |

[Optional hooks](../README.md#optional-integrations) require separately installed mods. Check compatibility with your exact game and loader versions.

**Compatibility note.** For Forge 1.19 (41.1.0), use Jade 7.3.0. Jade 8.9.2 requires a newer Forge loader.

**2.8.0 release checks** — Dedicated-server tests covered fresh worlds, saves, restarts, villager data and trading. Automated client checks did not cover visual gameplay or manual Carry On interactions.
