# Village Management for Fabric 1.21.4

Use Java 21, Gradle 8.11.1, Fabric Loom 1.9.2 and Fabric Loader 0.16.14.

| Minecraft | Fabric API |
| --- | --- |
| 1.21.4 | 0.119.4+1.21.4 |

Run the command for your target from this directory, using a separate Gradle user home.

```sh
gradle --max-workers=1 -Pmc=1.21.4 build
```

The remapped JAR is in `build/<version>/libs/`. Keep the shared sources in `../../src/main`, `../economy` and `../fabric-legacy/src/stem/java` alongside this project. The build needs no previously compiled mod or local server installation.

## Version-specific behavior

- The client extracts a worker's role, task, tool, swing phase, handedness and skin before rendering. The extracted data contains no world or entity references.
- The build verifies the 1.21.4 item definitions and models for coins, desks and legacy treasury blocks.
- The mod assigns registry keys to blocks and items during construction. Crafting recipes use the simplified ingredient format.
- Mining and forestry use the inclusive upper height and section bounds introduced by this version.
- The librarian reads enchantments and levels from the server's dynamic registry.

This is an experimental build. Jade and Carry On integrations are omitted. Test upgrades on copies of existing worlds. Dedicated server tests do not exercise client rendering, screens or real multiplayer sessions.
