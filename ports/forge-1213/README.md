# Village Management for Forge 1.21.3 and 1.21.4

[Download Village Management on CurseForge](https://www.curseforge.com/minecraft/mc-mods/village-management). Choose the file for your Minecraft version and loader.

Use Java 21 on both the client and server.

| Minecraft | Forge | Shared source adapter |
| --- | --- | --- |
| 1.21.3 | 53.1.16 | fabric-1212 |
| 1.21.4 | 54.1.22 | fabric-1214 |

## Build from the repository

1. Use JDK 21 and Gradle 8.7. Run the matching official Forge installer with
   `--installServer` in an empty directory. Set `VM_FORGE_HOME` to the result.
2. Set `VM_MOJMAP_CLIENT` to a client JAR for the same Minecraft version using
   the official Mojang names. A matching merged JAR in the Fabric Loom cache
   also works. Use `-PnamedCache=/path/to/caches` for a separate cache.
3. Run `gradle -Pmc=1.21.3 clean build` in this directory, changing the
   Minecraft version as needed. Find the mod in `build/<version>/libs/`.

Keep the repository layout intact. Both targets share the main source,
economy tables, Forge event and networking adapters, legacy stem handling
and the corresponding render state and item component adapters. Forge
runtime and GLFW inputs are checked against published digests. Client
classes and the block entity supplier access adjustment are compile-only.
The build checks loader metadata, mixins, recipe paths and pricing tables.

## Optional integrations in 2.8.0

The build includes the Carry On hook only.

[Optional hooks](../README.md#optional-integrations) require separately installed mods. Check compatibility with your exact game and loader versions.

**Compatibility note.** On dedicated servers running Forge 1.21.3, leave out Carry On. The tested version loads client classes during startup.

**2.8.0 release checks** — Automated server tests covered trades, prices, villager identities, coins and world reloads. Visual gameplay and live multiplayer were outside the test scope.
