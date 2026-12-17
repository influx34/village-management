# Village Management for Fabric 1.17 through 1.19.4

[Download Village Management on CurseForge](https://www.curseforge.com/minecraft/mc-mods/village-management). Choose the file for your Minecraft version and loader.

Each build targets one Minecraft version. Use JDK 17 and Gradle 8.1 in this
directory. For example, to build the 1.19.4 JAR, run

```sh
gradle -Pmc=1.19.4 --project-cache-dir .gradle/mc1194 build
```

Use a separate project cache per target, e.g. `.gradle/mc1192` for 1.19.2.
The remapped JAR is in `build/<minecraft-version>/libs/`. The build
reads the mod version and source files from `../../src/main`, adapts them in
the target's generated source directory, and checks the packaged recipes,
price tables, production rules, furnace data and mixin list against that target.

Install Fabric Loader 0.15.3 or later and a compatible Fabric API. These builds use native
Minecraft menus and the older item renderer. The adapter smoke test covers
dedicated server startup, desk and coin registration, a managed villager and
the persistence of these records across a restart. Client rendering and
compatibility with third-party modpacks still need separate testing.

Use a new, isolated world for testing. Never open a world saved by a newer
Minecraft version in an older client or server.

## Optional integrations in 2.8.0

| Minecraft | Hooks included in the JAR |
| --- | --- |
| 1.17, 1.18, 1.18.1, 1.19 | None |
| 1.17.1, 1.18.2, 1.19.1 | Jade |
| 1.19.2, 1.19.3, 1.19.4 | Jade + Carry On |

[Optional hooks](../README.md#optional-integrations) require separately installed mods. Check compatibility with your exact game and loader versions.

**2.8.0 release checks** — Dedicated-server tests covered fresh worlds, saves, restarts, villager data and trading. Automated client checks did not cover visual gameplay or manual Carry On interactions.
