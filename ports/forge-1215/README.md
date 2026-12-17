# Village Management for Minecraft 1.21.5 and Forge

[Download Village Management on CurseForge](https://www.curseforge.com/minecraft/mc-mods/village-management). Choose the file for your Minecraft version and loader.

This build targets Forge 55.1.18 on Java 21. Install the same mod build on the
client and server. It uses typed saved data, chunk tickets for fishing and
recalls, and the 1.21.5 rendering and item formats.

## Build

1. Run the official Forge 1.21.5-55.1.18 installer with `--installServer`
   in an empty development directory. Set `VM_FORGE_HOME` to this directory
   or its `libraries` subdirectory.
2. Set `VM_MOJMAP_CLIENT` to the 1.21.5 client JAR mapped with Mojang names.
   A matching merged JAR from Fabric Loom works as well. If no explicit
   file is provided, the build searches the Gradle user home's Loom cache.
   Use `-PnamedCache=/path/to/caches` for another cache.
3. With JDK 21 and Gradle 8.7, run `gradle clean build` in this directory.
   The output goes to `build/1.21.5/libs/`. The properties
   `-PforgeRuntime` and `-PnamedClient` override the environment variables.

This module reads the common sources in `../../src/main` and the adjacent
`economy`, `fabric-1215`, `fabric-legacy`, `forge-components` and
`forge-legacy` directories. Keep the repository layout intact. Forge's block
entity type access rules are mirrored for compilation only. The compiled
mod excludes Minecraft, loader libraries and test classes.

## Optional integrations in 2.8.0

The build includes the Carry On hook only.

[Optional hooks](../README.md#optional-integrations) require separately installed mods. Check compatibility with your exact game and loader versions.

**2.8.0 release checks** — Automated server tests covered trades, prices, villager identities, coins and world reloads. Visual gameplay and live multiplayer were outside the test scope.
