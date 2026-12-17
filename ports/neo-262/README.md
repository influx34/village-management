# Village Management for NeoForge 26.2, 26.3 and 26.4

[Download Village Management on CurseForge](https://www.curseforge.com/minecraft/mc-mods/village-management). Choose the file for your Minecraft version and loader.

These builds require Java 25 and Gradle 9.4.0. Match the Minecraft and NeoForge versions on both sides.

| Minecraft | NeoForge |
| --- | --- |
| 26.2 | 26.2.0.95 |
| 26.3 | 26.3.0.119 |
| 26.4 | 26.4.0.31-beta |

## Build from this directory

1. Prepare a separate official NeoForge server installation for the selected target with `java -jar neoforge-<version>-installer.jar --installServer`.
2. Get the matching client JAR from your Minecraft installation. For 26.2 also provide LWJGL GLFW 3.4.1. Starting with 26.1 the build can read the official client names directly.
3. Point Gradle at those files and that server installation. Change the game version and paths as needed and omit `-Pglfw` on 26.3 and 26.4.

```sh
gradle --max-workers=1 --offline -Pmc=26.2 -PneoRuntime=/path/to/neoforge-26.2.0.95 -PclientJar=/path/to/26.2.jar -Pglfw=/path/to/lwjgl-glfw-3.4.1.jar build
```

The output goes to `build/<version>/libs/`. Keep `../../src/main`, `../economy`, `../forge-legacy/src`, `../fabric-legacy/src/stem/java`, `../fabric-1219`, `../fabric-261` and `../fabric-262` alongside this project. The Fabric adapters supply shared game transformations and the sleeping hook. NeoForge provides item transfers, networking, events and registration. No Fabric runtime is required.

## Scope

The port uses the overworld clock for shift timing and environment attributes for sleep and irrigation. The depot adapter rechecks ownership for each transaction so a cached pipe cannot keep using a newly assigned chest.

Try upgrades on copies of existing saves. Dedicated server tests and bytecode checks do not cover multiplayer logins or the on-screen appearance of worker animations.

## Optional integrations in 2.8.0

| Minecraft | Hooks included in the JAR |
| --- | --- |
| 26.2, 26.3 | Jade + Carry On |
| 26.4 | Jade |

[Optional hooks](../README.md#optional-integrations) require separately installed mods. Check compatibility with your exact game and loader versions.

**2.8.0 release checks** — Server tests covered village records, coins, desk placement, saving and reloading. Client checks covered code compatibility only.
