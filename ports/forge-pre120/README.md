# Village Management for Forge 1.19.x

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

The build reads gameplay sources from `src/main`, Forge bindings from `ports/forge-legacy/src/main`, and older Minecraft helpers from `ports/fabric-pre120/src`. Keep these alongside `ports/economy` when building. Generated Java sources stay in the selected version's build directory. The resulting mod uses Forge without Fabric API. The optional Jade and Carry On hooks are omitted from this branch.

Each build checks its Minecraft version, mod version, mixin classes, recipes and the game-specific pricing, production and furnace tables in the packaged JAR. Test upgrades on a copy of your world.
