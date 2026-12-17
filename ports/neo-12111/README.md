# Village Management for NeoForge 1.21.11

[Download Village Management on CurseForge](https://www.curseforge.com/minecraft/mc-mods/village-management). Choose the file for your Minecraft version and loader.

These builds require Java 21. Use the matching Minecraft and NeoForge versions on the server and client.

| Minecraft | NeoForge |
| --- | --- |
| 1.21.11 | 21.11.48 |

## Build from this directory

1. Prepare the corresponding official NeoForge server files in a separate folder using `java -jar neoforge-<version>-installer.jar --installServer`. The build only reads from the installation.
2. Prepare the Mojang-named client and GLFW dependency with the selected game version and Gradle 9.2.1. For example, run `gradle -p ../fabric-12111 --max-workers=1 -Pmc=1.21.11 compileJava`.
3. Build the NeoForge JAR with Gradle 8.7. If the previous step used a separate Gradle user home, append `-PnamedCache=/path/to/previous-gradle-home/caches`. The optional `-PnamedClient` argument can point to a matching Mojang-named game JAR directly. If GLFW is outside the Gradle cache, provide `-Pglfw=/path/to/lwjgl-glfw-3.3.3.jar`.

```sh
gradle --max-workers=1 --offline -Pmc=1.21.11 -PneoRuntime=/path/to/neoforge-21.11.48 build
```

The output goes to `build/<version>/libs/`. Keep `../../src/main`, `../economy`, `../forge-legacy/src`, `../fabric-legacy/src/stem/java` and `../fabric-12111` alongside this project. The Fabric adapter supplies shared Minecraft code and transforms. NeoForge supplies runtime networking, events, item handler protection and registration. No Fabric runtime is required.

## Scope

The port uses the new Identifier type, registry-aware item codecs and the new GUI input events. Fishing and recall register transient tickets. Worker rendering submits the tool, pose and swing to the render queue. Gradle checks the pricing inputs, recipes, mixins, ticket registration and item models in the output JAR.

The NeoForge item transfer API uses ResourceHandler. The chest capability rechecks ownership each time a pipe accesses a chest, even if the pipe cached the handler before assignment.

Try upgrades on copies of existing saves. Dedicated server tests and bytecode checks do not cover live multiplayer connections or the on-screen appearance of worker animations.

## Optional integrations in 2.8.0

The build includes hooks for Jade and Carry On.

[Optional hooks](../README.md#optional-integrations) require separately installed mods. Check compatibility with your exact game and loader versions.

**2.8.0 release checks** — Automated server tests covered trades, prices, villager identities, coins and world reloads. Visual gameplay and live multiplayer were outside the test scope.
