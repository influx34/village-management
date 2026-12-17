# Village Management · Forge and NeoForge 1.20–1.20.4

[Download Village Management on CurseForge](https://www.curseforge.com/minecraft/mc-mods/village-management). Choose the file for your Minecraft version and loader.

Use Java 17 and the repository's Gradle 8.1 wrapper. Run the commands from the repository root. On Windows, replace `./gradlew` with `.\gradlew.bat`. Build one Minecraft version at a time.

| Minecraft | Forge | NeoForge |
|---|---|---|
| 1.20 | 46.0.14 | — |
| 1.20.2 | 48.1.0 | 20.2.93 |
| 1.20.3 | 49.0.2 | 20.3.8-beta |
| 1.20.4 | 49.2.13 | 20.4.253 |

The adapters use the shared sources in `src/main`, price tables in `ports/economy` and the stem adapter in `ports/fabric-legacy/src/stem/java`. The build checks the mod metadata, mixin classes, desk and coin recipes, price catalog, production rules and furnace inputs inside the final archive.

For Minecraft 1.20.1, use the [separate Forge project](../forge-1.20.1/). Its JAR also runs on NeoForge 47.1.106.

## Forge

```sh
./gradlew -p ports/forge-legacy -Pmc=1.20 build
```

Replace `1.20` with any Forge target above. The resulting JAR is in `ports/forge-legacy/build/<minecraft>/libs/`.

## NeoForge

NeoForge 20.2–20.4 uses official Mojang names at runtime. The build needs a matching NeoForge server installation and a client JAR with Mojang names for compilation. Keep all game and loader files outside version control.

1. Download the matching [official NeoForge installer](https://maven.neoforged.net/releases/net/neoforged/neoforge/) and verify its checksum. Run `java -jar neoforge-20.4.253-installer.jar --installServer` in a new empty directory for 1.20.4. Use the corresponding installer from the table for the other targets. The server does not need to be started.
2. Set `VM_NEOFORGE_HOME` to that directory or its `libraries` subdirectory. To keep multiple installations, point the variable at a parent directory with one `neo-<minecraft>/libraries` subdirectory per target. The Gradle property `-PneoRuntime` takes precedence.
3. Set `VM_MOJMAP_CLIENT` or `-PnamedClient` to a matching client JAR using official Mojang names. Alternatively, build the Fabric adapter first with the same Gradle user home. The script detects a unique matching named JAR in Loom's cache.

```sh
./gradlew -p ports/fabric-legacy -Pmc=1.20.4 build
./gradlew -p ports/forge-legacy -Pneo -Pmc=1.20.4 build
```

The result is in `ports/forge-legacy/build/neo-<minecraft>/libs/`. Only the mod JAR belongs in the test installation. All Minecraft classes, loader libraries and compilation helpers stay out of this archive.

## Scope

Dedicated-server tests exercise the desk, coin data, villager registration and identity persistence across a restart. They do not cover client rendering, live packet exchanges, every job or third-party integrations. Test each target with a matching client and a disposable world before using it with existing saves.

## Optional integrations in 2.8.0

| Minecraft | Forge hooks | NeoForge hooks |
| --- | --- | --- |
| 1.20 | Jade + Carry On | No build |
| 1.20.2 | Jade | Jade |
| 1.20.3 | Jade | None |
| 1.20.4 | Jade + Carry On | Jade + Carry On |

[Optional hooks](../README.md#optional-integrations) require separately installed mods. Check compatibility with your exact game and loader versions.

**2.8.0 release checks** — Dedicated-server tests covered fresh worlds, saves, restarts, villager data and trading. Client visuals were outside the test scope.
