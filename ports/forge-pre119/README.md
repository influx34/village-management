# Village Management for Forge 1.17.1 and 1.18.x

[Download Village Management on CurseForge](https://www.curseforge.com/minecraft/mc-mods/village-management). Choose the file for your Minecraft version and loader.

Build with Gradle 8.1 on a Java 17 JDK from the repository root. The first build downloads Minecraft, Mojang mappings and the selected Forge development files.

```sh
gradle -p ports/forge-pre119 -Pmc=1.18.2 build
```

Choose the game version with `-Pmc`. Each build produces a separate JAR in `ports/forge-pre119/build/<minecraft>/libs/`. Use Java 17 and matching game, mod and Forge versions on both sides.

| Minecraft | Forge build target |
| --- | --- |
| 1.18.2 | 40.3.12 |
| 1.18.1 | 39.1.2 |
| 1.18 | 38.0.17 |
| 1.17.1 | 37.1.1 |

Keep the repository's `src/main`, `ports/economy`, `ports/fabric-pre120`, `ports/forge-legacy` and `ports/forge-pre120` directories alongside this adapter. The build reuses the vanilla compatibility rules and older helper classes, then supplies Forge registry, networking, client and event bindings. The generated sources remain in the build directory. Fabric API is unnecessary at runtime.

The build checks loader metadata, mixin classes, both crafting recipes and the version-specific product prices, production rules and furnace tables after remapping. Try upgrades on a copy of your world.

## Optional integrations in 2.8.0

| Minecraft | Hooks included in the JAR |
| --- | --- |
| 1.17.1, 1.18.2 | Jade + Carry On |
| 1.18, 1.18.1 | Jade |

[Optional hooks](../README.md#optional-integrations) require separately installed mods. Check compatibility with your exact game and loader versions.

**2.8.0 release checks** — Dedicated-server tests covered fresh worlds, saves, restarts, villager data and trading. Automated client checks did not cover visual gameplay or manual Carry On interactions.
