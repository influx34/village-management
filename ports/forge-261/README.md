# Village Management for Minecraft 26.1 through 26.1.2 and Forge

Use JDK 25 and Gradle 9.4.0. Install the matching JAR on the client and server.

| Minecraft | Forge | Gradle property |
| --- | --- | --- |
| 26.1 | 62.0.9 | `-Pmc=26.1` |
| 26.1.1 | 63.0.2 | `-Pmc=26.1.1` |
| 26.1.2 | 64.1.6 | `-Pmc=26.1.2` |

## Build

1. Run the official Forge installer for your target with `--installServer`
   in a separate development directory. Set `VM_FORGE_HOME` to that directory.
2. Set `VM_MOJMAP_CLIENT` to the matching official Minecraft client JAR.
   These versions already use readable class names.
3. Run `gradle -Pmc=26.1 clean build` from this directory. The output is
   under `build/<version>/libs/`. Use the table to select another patch.
   Command-line properties `-PforgeRuntime` and `-PnamedClient` override
   the environment variables.

The build checks the client, server and Forge artifacts against official
manifest hashes. Forge includes Mixin 0.8.7, whose highest compatibility
level is Java 21. The mod classes use that class file format. Building and
running the game still require JDK 25.

Keep the repository layout intact. The module uses the common code in
`../../src/main` and the adjacent `economy`, `fabric-1219`, `fabric-261`,
`fabric-legacy`, `forge-components` and `forge-legacy` modules.
The optional Carry On and Jade integrations are omitted.
