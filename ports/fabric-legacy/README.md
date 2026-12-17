# Village Management for Fabric 1.20 through 1.20.4

[Download Village Management on CurseForge](https://www.curseforge.com/minecraft/mc-mods/village-management). Choose the file for your Minecraft version and loader.

These builds use the shared 1.20.1 source tree. Build 1.20.1 from the main project. Build the other four targets from this directory with JDK 17 and Gradle 8.1.

```sh
gradle -Pmc=1.20   --project-cache-dir .gradle/mc120  build
gradle -Pmc=1.20.2 --project-cache-dir .gradle/mc1202 build
gradle -Pmc=1.20.3 --project-cache-dir .gradle/mc1203 build
gradle -Pmc=1.20.4 --project-cache-dir .gradle/mc1204 build
```

The remapped JAR for each exact game version is in `build/<version>/libs/`. Keep `../../src/main` and `../economy` alongside this project. The build generates version-specific sources and checks the mod metadata, merchant catalog, mixin list and recipes in the finished JAR.

| Minecraft | Fabric API used for testing | Jade integration | Carry On integration |
| --- | --- | --- | --- |
| 1.20 | 0.83.0+1.20 | Included | Included |
| 1.20.2 | 0.91.6+1.20.2 | Included | Omitted |
| 1.20.3 | 0.91.1+1.20.3 | Included | Omitted |
| 1.20.4 | 0.91.1+1.20.4 | Included | Included |

The build uses compile-only dependencies for the hooks listed above. Install the optional mods separately at runtime. The dedicated server smoke test uses Fabric Loader 0.15.3, Fabric API and Village Management alone. It checks a Town Hall Desk, its item and identifier, 279 coins in one chest slot, a managed villager and its purse, then saves and restarts the same world to verify persistence. Client screens, multiplayer, job workflows, optional integrations and existing-world migrations need separate testing.

## Release checks

**2.8.0 release checks** — Dedicated-server tests covered fresh worlds, saves, restarts, villager data and trading. Client visuals were outside the test scope.
