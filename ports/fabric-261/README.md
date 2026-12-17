# Village Management for Fabric 26.1, 26.1.1 and 26.1.2

[Download Village Management on CurseForge](https://www.curseforge.com/minecraft/mc-mods/village-management). Choose the file for your Minecraft version and loader.

Install the matching game build on the client and server. Use Java 25,
Fabric Loader 0.20.1 and Fabric API 0.155.5+26.1.2. The API declares
support for this entire 26.1 series.

## Rebuild

Use JDK 25 and Gradle 9.4.0 in this directory. Keep the shared source
tree, economy tables, Fabric 1.21.9 adapter and legacy stem helpers in
the repository layout. No precompiled mod or server is required.

```sh
gradle -Pmc=26.1 build
gradle -Pmc=26.1.1 build
gradle -Pmc=26.1.2 build
```

The output is in `build/<version>/libs/`. This adapter uses the
non-remapping Fabric Loom plugin. It reads clock and environment data
from the running world for sleep and irrigation decisions. The sleep
guard applies only to registered villagers. Saved records use their
world's registry provider and retain the original data keys.

Jade and Carry On are optional. The integration preserves assigned chest owners when Carry On moves a chest.
Use a copy of your save when testing. A restart on one game version
does not establish compatibility across Minecraft world upgrades.
