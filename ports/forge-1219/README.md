# Village Management for Minecraft 1.21.9–1.21.11 and Forge

[Download Village Management on CurseForge](https://www.curseforge.com/minecraft/mc-mods/village-management). Choose the file for your Minecraft version and loader.

Use JDK 21 and Gradle 8.7. Install the matching mod build on both the
client and server.

| Minecraft | Forge | Gradle property |
| --- | --- | --- |
| 1.21.9 | 59.0.5 | `-Pmc=1.21.9` |
| 1.21.10 | 60.1.18 | `-Pmc=1.21.10` |
| 1.21.11 | 61.2.5 | `-Pmc=1.21.11` |

These builds use Forge's typed event buses and the game's ValueInput and
ValueOutput APIs. Each target uses its own recipe and pricing tables.

## Build

1. Run the matching official Forge installer with `--installServer` in its
   own development directory. Set `VM_FORGE_HOME` to that directory or its
   `libraries` subdirectory.
2. Set `VM_MOJMAP_CLIENT` to a client JAR for the same Minecraft version
   with official Mojang names. The matching merged Fabric Loom JAR works as
   well. If omitted, the build searches the Gradle user home's Loom cache.
   Use `-PnamedCache=/path/to/caches` for a separate cache.
3. From this directory, run `gradle -Pmc=1.21.9 clean build`. Select a
   different version from the table as needed. The output is under
   `build/<version>/libs/`. The command-line properties `-PforgeRuntime`
   and `-PnamedClient` override the corresponding environment variables.

Keep the repository layout intact. The module uses the common sources in
`../../src/main` and the adjacent `economy`, `fabric-1219`, `fabric-12111`, `fabric-legacy`,
`forge-components` and `forge-legacy` directories. Forge's block entity
access rules are mirrored during compilation. Third-party code and test
classes stay out of the distributed mod JAR.

## Forge 59.0.5 shutdown

The 1.21.9 build includes a dedicated-server hook for Forge 59.0.5 only.
That loader calls its config cleanup routine when opening the server window
and skips the call on headless shutdown. If the server has no GUI and the
Forge common configuration is still loaded, the hook runs the same Forge
cleanup once at the end of server exit, after the worlds have been saved.
The 1.21.10 and 1.21.11 builds use native shutdown handling.

## Optional integrations in 2.8.0

The build includes the Carry On hook only.

[Optional hooks](../README.md#optional-integrations) require separately installed mods. Check compatibility with your exact game and loader versions.

**2.8.0 release checks** — Automated server tests covered trades, prices, villager identities, coins and world reloads. Visual gameplay and live multiplayer were outside the test scope.
