# Village Management for Fabric 26.2, 26.3 and 26.4

[Download Village Management on CurseForge](https://www.curseforge.com/minecraft/mc-mods/village-management). Choose the file for your Minecraft version and loader.

Install the same game-specific mod JAR on the server and client. Use Java 25 and Fabric Loader 0.20.1.

| Minecraft | Fabric API | Build command |
| --- | --- | --- |
| 26.2 | 0.161.2+26.2 | `gradle -Pmc=26.2 build` |
| 26.3 | 0.169.4+26.3 | `gradle -Pmc=26.3 build` |
| 26.4 | 0.169.4+26.4 | `gradle -Pmc=26.4 build` |

Run the command in this directory with JDK 25 and Gradle 9.9.4. Keep the shared source tree and adjacent economy, fabric-legacy, fabric-1219 and fabric-261 modules in place. The build writes the mod to `build/<version>/libs` and checks that its catalog and recipes match the target.

The 26.2 adapter reads the vanilla ore and sapling tags directly. Starting with 26.3 it uses the game's swing timer, shared bed behavior, new tree feature registry and SDL key mappings. On 26.4 the screens read the mouse position from the graphics extractor and the profession overlays use the current texture provider.

Test on a copy of your world. Check multiplayer, other mods and visual behavior in your own setup.

## Optional integrations in 2.8.0

| Minecraft | Hooks included in the JAR |
| --- | --- |
| 26.2, 26.3 | Jade + Carry On |
| 26.4 | Jade |

[Optional hooks](../README.md#optional-integrations) require separately installed mods. Check compatibility with your exact game and loader versions.

Carry On preserves chest assignments after relocation and restart on 26.2 and 26.3. The 26.4 build has no Carry On hook.

**2.8.0 release checks** — Automated tests covered save and reload, villager and desk identities, coins, trading and client class loading. Visual gameplay and live multiplayer were outside the test scope.
