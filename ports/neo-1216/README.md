# Village Management for NeoForge 1.21.6, 1.21.7 and 1.21.8

[Download Village Management on CurseForge](https://www.curseforge.com/minecraft/mc-mods/village-management). Choose the file for your Minecraft version and loader.

These builds require Java 21. Use the matching Minecraft and NeoForge versions on the server and client.

| Minecraft | NeoForge |
| --- | --- |
| 1.21.6 | 21.6.20-beta |
| 1.21.7 | 21.7.25-beta |
| 1.21.8 | 21.8.57 |

## Build from this directory

1. Prepare the corresponding official NeoForge server files in a separate folder using `java -jar neoforge-<version>-installer.jar --installServer`. The build only reads from the installation.
2. Prepare the Mojang-named client and GLFW dependency with the selected game version and Gradle 8.12.1. For example, run `gradle -p ../fabric-1216 --max-workers=1 -Pmc=1.21.6 compileJava`.
3. Build the NeoForge JAR with Gradle 8.7. If the previous step used a separate Gradle user home, append `-PnamedCache=/path/to/previous-gradle-home/caches`. The optional `-PnamedClient` argument can point to a matching Mojang-named game JAR directly.

```sh
gradle --max-workers=1 --offline -Pmc=1.21.6 -PneoRuntime=/path/to/neoforge-21.6.20-beta build
gradle --max-workers=1 --offline -Pmc=1.21.7 -PneoRuntime=/path/to/neoforge-21.7.25-beta build
gradle --max-workers=1 --offline -Pmc=1.21.8 -PneoRuntime=/path/to/neoforge-21.8.57 build
```

The output goes to `build/<version>/libs/`. Keep `../../src/main`, `../economy`, `../forge-legacy/src`, `../fabric-legacy/src/stem/java` and `../fabric-1216` alongside this project. The Fabric adapter supplies shared Minecraft code and transforms. NeoForge supplies runtime networking, events, item handler protection and registration. No Fabric runtime is required.

## Scope

The port uses the 1.21.6 storage API with registry-aware item codecs. Fishing and recall register transient tickets. Worker rendering extracts the tool, pose and swing before drawing. Gradle checks the pricing inputs, recipes, mixins, ticket registration and item models in the output JAR.

Try upgrades on copies of existing saves. Dedicated server tests and bytecode checks do not cover live multiplayer connections or the on-screen appearance of worker animations.

## Optional integrations in 2.8.0

The build includes hooks for Jade and Carry On.

[Optional hooks](../README.md#optional-integrations) require separately installed mods. Check compatibility with your exact game and loader versions.

**2.8.0 release checks** — Automated server tests covered trades, prices, villager identities, coins and world reloads. Visual gameplay and live multiplayer were outside the test scope.
