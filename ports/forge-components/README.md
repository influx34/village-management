# Village Management for Minecraft 1.20.6 and Forge

[Download Village Management on CurseForge](https://www.curseforge.com/minecraft/mc-mods/village-management). Choose the file for your Minecraft version and loader.

This build targets Forge 50.2.15 with Java 21. Install the mod on both the
client and server.

## Build from the repository

1. Use JDK 21 and Gradle 8.7. Run the official Forge 1.20.6-50.2.15 installer
   with `--installServer` in an empty development directory. Set
   `VM_FORGE_HOME` to that directory or its `libraries` subdirectory.
2. Set `VM_MOJMAP_CLIENT` to a Minecraft 1.20.6 client JAR with the official
   Mojang names. A matching merged JAR from the Fabric component build also
   works. If no explicit JAR is given, the build looks in the Gradle user
   home's Fabric Loom cache. Use `-PnamedCache=/path/to/caches` for another
   cache location.
3. From this directory, run `gradle clean build`. The mod is in
   `build/1.20.6/libs/`. The command-line properties `-PforgeRuntime` and
   `-PnamedClient` override the corresponding environment variables.

Keep the repository layout intact. This project shares the main source tree,
economy tables, component migration helpers and loader adapters from
`../economy`, `../fabric-components`, `../fabric-legacy` and `../forge-legacy`.
The build checks the selected Forge runtime files and GLFW against published
SHA-1 digests. It mirrors Forge's block entity supplier access rule in a
compile-only directory. Minecraft classes, Forge libraries and the compile-only
files stay out of the mod JAR.

## Optional integrations in 2.8.0

This build includes neither the Jade hook nor the Carry On hook.

See the [build matrix](../README.md#optional-integrations) for other targets.

**2.8.0 release checks** — Dedicated-server tests covered fresh worlds, saves, restarts, villager data and trading. Client visuals were outside the test scope.
