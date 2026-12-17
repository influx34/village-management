# Village Management for NeoForge 1.21.5

[Download Village Management on CurseForge](https://www.curseforge.com/minecraft/mc-mods/village-management). Choose the file for your Minecraft version and loader.

This build uses Java 21 and NeoForge 21.5.101. Run the matching Minecraft and loader versions on both ends.

## Building from this directory

1. In a separate folder, prepare the official NeoForge server libraries with `java -jar neoforge-21.5.101-installer.jar --installServer`. The build reads only the files in the installation.
2. Run `gradle -p ../fabric-1215 --max-workers=1 -Pmc=1.21.5 compileJava` using Gradle 8.12.1. This prepares the matching Mojang-named client and GLFW dependency.
3. Use Gradle 8.7 for the NeoForge build. If the previous step used another Gradle user home, append `-PnamedCache=/path/to/previous-gradle-home/caches`. The optional `-PnamedClient` property can point to the matching Mojang-named game JAR directly.

```sh
gradle --offline --max-workers=1 -Pmc=1.21.5 -PneoRuntime=/path/to/neoforge-21.5.101 build
```

The output is under `build/1.21.5/libs/`. Keep the repository's `../../src/main`, `../economy`, `../forge-legacy/src`, `../fabric-legacy/src/stem/java` and `../fabric-1215` beside this project. Minecraft, the mapped client and loader libraries are compile inputs only. The distributed mod uses NeoForge events, registry hooks and packet codecs without a Fabric runtime.

## Port details

World records use the 1.21.5 saved data codec and registry lookup. Recall and fishing use two transient ticket types registered by NeoForge. The worker render state captures the active tool and swing from the entity before rendering. Gradle checks the pricing files, worker state, tickets, recipes, mixins and item models inside the final JAR.

Test upgrades on a copy of an existing world. Dedicated server and bytecode checks do not cover a real multiplayer login or the appearance of the client screen.

## Optional integrations in 2.8.0

The build includes hooks for Jade and Carry On.

[Optional hooks](../README.md#optional-integrations) require separately installed mods. Check compatibility with your exact game and loader versions.

**2.8.0 release checks** — Automated server tests covered trades, prices, villager identities, coins and world reloads. Visual gameplay and live multiplayer were outside the test scope.
