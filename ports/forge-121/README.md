# Village Management for Minecraft 1.21 and 1.21.1 on Forge

[Download Village Management on CurseForge](https://www.curseforge.com/minecraft/mc-mods/village-management). Choose the file for your Minecraft version and loader.

Use Java 21 and install the same mod build on the client and server.

| Minecraft | Forge used for the build | Gradle property |
| --- | --- | --- |
| 1.21 | 51.0.33 | `-Pmc=1.21` |
| 1.21.1 | 52.1.21 | `-Pmc=1.21.1` |

This build uses the world's enchantment registry, the 1.21 data pack layout
and the packed color argument in the villager rendering layer.

## Building a specific version

1. Run the matching official Forge installer with `--installServer` in its
   own development folder. Set `VM_FORGE_HOME` to this folder or to the
   `libraries` directory it contains.
2. Set `VM_MOJMAP_CLIENT` to the corresponding Minecraft client JAR mapped
   with official Mojang names. The merged client from the matching Fabric
   Loom build also works. When omitted, the build looks in the Gradle user's
   Loom cache. Use `-PnamedCache=/path/to/caches` for a separate cache.
3. Run Gradle 8.7 in this directory. For example, use
   `gradle -Pmc=1.21.1 clean build` for Minecraft 1.21.1. The output is in
   `build/1.21.1/libs/`. The command-line properties `-PforgeRuntime` and
   `-PnamedClient` override the corresponding environment variables.

Keep the repository layout intact. This module uses the source tree in
`../../src/main`, the tables in `../economy`, the component helpers in
`../fabric-121`, and code shared with `../forge-components`,
`../forge-legacy` and `../fabric-legacy`. The build checks the Forge
runtime files and GLFW against their published digests and mirrors the
block entity supplier access rule for compilation. Third-party libraries
and compile-only access files stay out of the release JAR.

## Optional integrations in 2.8.0

| Minecraft | Hooks included in the JAR |
| --- | --- |
| 1.21 | None |
| 1.21.1 | Carry On |

[Optional hooks](../README.md#optional-integrations) require separately installed mods. Check compatibility with your exact game and loader versions.

**Compatibility note.** On Forge 51.0.33 for Minecraft 1.21, the configuration watcher can delay shutdown after saving. The release tests used Forge’s generated `forge-server.toml` in `defaultconfigs` before world creation.

**2.8.0 release checks** — Automated server tests covered trades, prices, villager identities, coins and world reloads. Visual gameplay and live multiplayer were outside the test scope.
