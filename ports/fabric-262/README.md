# Village Management for Fabric 26.2, 26.3 and 26.4

Install the same game-specific mod JAR on the server and client. Use Java 25 and Fabric Loader 0.20.1.

| Minecraft | Fabric API | Build command |
| --- | --- | --- |
| 26.2 | 0.161.2+26.2 | `gradle -Pmc=26.2 build` |
| 26.3 | 0.169.4+26.3 | `gradle -Pmc=26.3 build` |
| 26.4 | 0.169.4+26.4 | `gradle -Pmc=26.4 build` |

Run the command in this directory with JDK 25 and Gradle 9.9.4. Keep the shared source tree and adjacent economy, fabric-legacy, fabric-1219 and fabric-261 modules in place. The build writes the mod to `build/<version>/libs` and checks that its catalog and recipes match the target.

The 26.2 adapter reads the vanilla ore and sapling tags directly. Starting with 26.3 it uses the game's swing timer, shared bed behavior, new tree feature registry and SDL key mappings. On 26.4 the screens read the mouse position from the graphics extractor and the profession overlays use the current texture provider.

Test on a copy of your world. Check multiplayer, other mods and visual behavior in your own setup. Jade and Carry On are optional. See the integration table in ../optional/support.tsv for the versions used in testing.
