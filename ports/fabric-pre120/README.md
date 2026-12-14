# Village Management for earlier Fabric versions

Each build targets one Minecraft version. Use JDK 17 and Gradle 8.1 in this
directory. For example, to build the 1.19.4 candidate run

```sh
gradle -Pmc=1.19.4 --project-cache-dir .gradle/mc1194 build
```

Use a separate project cache per target, e.g. `.gradle/mc1192` for 1.19.2.
The remapped candidate is in `build/<minecraft-version>/libs/`. The build
reads the mod version and source files from `../../src/main`, adapts them in
the target's generated source directory, and checks the packaged recipes,
price tables, production rules, furnace data and mixin list against that target.

Install Fabric Loader 0.15.3 or later and a compatible Fabric API. No optional
Jade or Carry On integration is included in these builds. They use native
Minecraft menus and the older item renderer. The current test scope covers
dedicated server startup, desk and coin registration, a managed villager and
the persistence of these records across a restart. Client rendering and
compatibility with third-party modpacks still need separate testing.

Use a new, isolated world for testing. Never open a world saved by a newer
Minecraft version in an older client or server.
