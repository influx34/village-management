# Village Management for NeoForge 26.1 through 26.1.2

[Download Village Management on CurseForge](https://www.curseforge.com/minecraft/mc-mods/village-management). Choose the file for your Minecraft version and loader.

These builds require Java 25 and Gradle 9.4.0. Match the Minecraft and NeoForge versions on both sides.

| Minecraft | NeoForge |
| --- | --- |
| 26.1 | 26.1.0.19-beta |
| 26.1.1 | 26.1.1.15-beta |
| 26.1.2 | 26.1.2.130 |

## Build from this directory

1. Prepare a separate official NeoForge server installation for the selected target with `java -jar neoforge-<version>-installer.jar --installServer`.
2. Get the matching client JAR and LWJGL GLFW 3.4.1 from your Minecraft installation. Starting with 26.1 the build can read the official client names directly.
3. Point Gradle at those files and that server installation.

```sh
gradle --max-workers=1 --offline -Pmc=26.1 -PneoRuntime=/path/to/neoforge-26.1.0.19-beta -PclientJar=/path/to/26.1.jar -Pglfw=/path/to/lwjgl-glfw-3.4.1.jar build
```

The output goes to `build/<version>/libs/`. Keep `../../src/main`, `../economy`, `../forge-legacy/src`, `../fabric-legacy/src/stem/java`, `../fabric-1219` and `../fabric-261` alongside this project. The Fabric adapters supply shared game transformations and the sleeping hook. NeoForge provides item transfers, networking, events and registration. No Fabric runtime is required.

## Scope

The port uses the overworld clock for shift timing and environment attributes for sleep and irrigation. The depot adapter rechecks ownership for each transaction so a cached pipe cannot keep using a newly assigned chest.

Try upgrades on copies of existing saves. Dedicated server tests and bytecode checks do not cover multiplayer logins or the on-screen appearance of worker animations.

## Optional integrations in 2.8.0

| Minecraft | Hooks included in the JAR |
| --- | --- |
| 26.1, 26.1.1 | None |
| 26.1.2 | Jade + Carry On |

[Optional hooks](../README.md#optional-integrations) require separately installed mods. Check compatibility with your exact game and loader versions.

**Compatibility note.** Use the base mod alone on 26.1 and 26.1.1. The optional builds tested required newer loader APIs. This adapter enables the integration script only for 26.1.2.

**2.8.0 release checks** — Server tests covered village records, coins, desk placement, saving and reloading. Client checks covered code compatibility only.
