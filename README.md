<p align="center">
  <img src="docs/images/logo.png" width="126" height="126" alt="VillageWake">
</p>

<h1 align="center">VillageWake</h1>
<p align="center">
  Minecraft Java Edition 1.17–26.4 &nbsp; · &nbsp; Fabric, Forge &amp; NeoForge
</p>
<p align="center">
  <a href="https://www.curseforge.com/minecraft/mc-mods/village-management"><strong>Download on CurseForge</strong></a>
  &nbsp; · &nbsp; <a href="#build-from-source">Build from source</a>
  &nbsp; · &nbsp; <a href="https://buymeacoffee.com/influx34">☕ Buy me a coffee</a>
</p>

Give villagers paid jobs, watch them work and trade with them in a village economy where prices respond to supply and demand.

![Market morning in Willowmere](docs/images/v3/01-Willowmere.jpg)

[Explore 20 in-game screenshots](docs/gallery.md) · [VillageWake 3.0.0 release notes](https://github.com/influx34/village-management/releases/tag/v3.0.0)

> [!IMPORTANT]
> **Back up your world before installing.** VillageWake replaces vanilla professions and trades when adult villagers load, even before you place a desk. Try the mod in a new world first.

## Upgrading from Village Management

Make a backup and remove the previous JAR. Install the same VillageWake file on every client and the server. The loader ID is now villagewake. Existing blocks, items and village saves keep the original belediye namespace.

Open an existing desk to give your settlement a permanent name. Right-click a villager, choose **Assign bed**, then right-click a bed. Residents without an assigned bed wait before starting work.

## Families and village life

Arrange a marriage, follow a child through nine days of growth and explore the family tree. Click a portrait to view the villager’s personality, profession and relatives.

| Five generations | A villager’s profile |
| --- | --- |
| ![Five generations of one family](docs/images/v3/17-Family-Tree.png) | ![Meet Mae Moss](docs/images/v3/18-Profile.png) |

Happiness belongs to the whole village. Check its history and the municipal budget before paying for a permanent upgrade. An optional sign shows the settlement name, level and population.

| The town sign | Village development |
| --- | --- |
| ![A sign at the crossroads](docs/images/v3/03-Village-Sign.jpg) | ![From town to city](docs/images/v3/20-Development.png) |

## Play

Choose a [file on CurseForge](https://www.curseforge.com/minecraft/mc-mods/village-management) for your exact game version and loader. See the [build matrix](ports/README.md#optional-integrations) for loader availability and optional hooks. Install the same file on every client and on the server. Fabric builds also require Fabric API. Install Jade and Carry On separately if you want those features. A hook in the JAR does not guarantee that a particular third-party mod version will run on your client or server.

Each player can use their own Minecraft language, with English as the fallback.

### Minecraft 1.17 to 1.19.4

[Download a Fabric or Forge build](https://www.curseforge.com/minecraft/mc-mods/village-management). Use Java 17. Fabric covers 1.17 through 1.19.4. Forge covers 1.17.1 through 1.19.4. On Forge 1.19 (41.1.0), use Jade 7.3.0 if you want tooltips. Jade 8.9.2 requires a newer Forge loader.

### Fabric 1.20.1

1. Use Minecraft Java Edition 1.20.1 with Java 17 and [Fabric Loader](https://fabricmc.net/use/installer/) 0.15.3 or later.
2. Put [Fabric API for 1.20.1](https://modrinth.com/mod/fabric-api/versions?g=1.20.1) and [the Fabric 1.20.1 mod JAR](https://www.curseforge.com/minecraft/mc-mods/village-management) in your instance's `mods` folder. For multiplayer, install both on the server and on every client.
3. Place the Town Hall Desk near villagers, name your settlement and assign a bed to each resident.

### Fabric 26.x

[Download VillageWake 3.0.0 for Fabric 26.1 through 26.4](https://www.curseforge.com/minecraft/mc-mods/village-management). Choose the exact Minecraft version on both sides. Install Java 25, Fabric Loader 0.20.1 or later and the matching Fabric API. Back up the world before upgrading.

Fabric 26.1 through 26.3 includes hooks for both Jade and Carry On. Fabric 26.4 includes only the Jade hook. Jade shows a villager's profession and, when available, wealth. Carry On preserves the worker assignment when you move a chest.

**Test coverage.** Carry On was tested on Fabric through 26.3. See the [26.x build matrix](ports/README.md#minecraft-261-through-264) for the hooks included on each loader.

### Forge and NeoForge 26.x

[Download VillageWake 3.0.0 for Forge and NeoForge](https://www.curseforge.com/minecraft/mc-mods/village-management). Use Java 25 and install the same file on both sides. Match the loader and the exact Minecraft version. Back up your world before upgrading.

| Minecraft | Hooks included on Forge | Hooks included on NeoForge |
| --- | --- | --- |
| 26.1 and 26.1.1 | None | None |
| 26.1.2, 26.2 and 26.3 | Carry On | Carry On and Jade |
| 26.4 | None | Jade |

On **Forge and NeoForge 26.1 and 26.1.1**, use the base mod alone. The optional mod versions tested required newer loader APIs.

### Minecraft 1.21 to 1.21.11

[Download VillageWake 3.0.0 for Minecraft 1.21.x](https://www.curseforge.com/minecraft/mc-mods/village-management). Choose the exact Minecraft version and loader. Use Java 21 and the same JAR on both sides. Back up your world first.

Fabric requires the matching Fabric API. The JAR metadata specifies these minimum Fabric Loader versions.

| Minecraft | Minimum Fabric Loader |
| --- | --- |
| 1.21 through 1.21.8 | 0.16.14 |
| 1.21.9 and 1.21.10 | 0.17.2 |
| 1.21.11 | 0.18.3 |

* NeoForge covers all twelve versions. Forge skips 1.21.2 because there is no Forge build for it.
* On dedicated servers, leave out Jade 16.0.0 on Fabric 1.21.2 and Jade 16.0.1 on NeoForge 1.21.2. Both tried to load client classes during startup. On Forge 1.21.3, leave out Carry On for the same reason.
* On Forge 51.0.33 for 1.21, the configuration watcher can keep Java running after the world has saved. Our clean shutdown tests used Forge's generated `forge-server.toml` in `defaultconfigs` before creating the world.

### Minecraft 1.20 to 1.20.6

[Download the matching 1.20.x file](https://www.curseforge.com/minecraft/mc-mods/village-management). For Fabric 1.20.1, follow the [installation steps above](#fabric-1201).

Use Java 17 through 1.20.4 and Java 21 for 1.20.5 and 1.20.6. Fabric covers all seven releases. Forge skips 1.20.5. NeoForge starts at 1.20.1, where the original NeoForge 47.1.106 loader uses the Forge 1.20.1 JAR. For NeoForge 1.20.2 through 1.20.6, choose the dedicated NeoForge file.

**Test coverage for 1.20.x.** These builds passed dedicated server checks for new worlds, save and reload, registration, coin storage, merchant pricing and sales. Client rendering, multiplayer sessions and other mod combinations still need broader testing. Try a copy of your world first.

## Your first day as mayor

Craft the desk at a crafting table. Leave the two spaces beside the copper ingot empty.

| Left | Center | Right |
| :---: | :---: | :---: |
| Book | Book | Book |
| | Copper ingot | |
| Chest | Chest | Chest |

Craft another copper ingot into **100 coins**. Give a farmer a hoe, a bucket and a pickaxe. Mark a field, assign a chest, supply seeds and pay for a shift. Watch the farmer bring water, prepare the soil, plant seeds and deliver the harvest.

If work stops, open **Town Hall → Professions → Work status**. It shows the last task, the current goal and what the villager needs.

![Running the town](docs/images/v3/04-Town-Hall.png)

## Seven professions

![Fisherman on the lake](docs/images/v3/09-Fisherman.jpg)

**Fishermen** look for open water near their assigned chests and bring back the catch. The other six professions have their own tools, work routines and ways to earn money.

| Farmer | Lumberjack |
| :--- | :--- |
| ![Farmer at harvest time](docs/images/v3/06-Farmer.jpg) | ![Lumberjack in the cherry grove](docs/images/v3/08-Lumberjack.jpg) |
| Farmers irrigate the soil, plant seeds and harvest ripe crops in the area you mark. | Lumberjacks cut trees in their work area and can replant saplings after the harvest. |

| Miner | Shepherd |
| :--- | :--- |
| ![Miner at the coal face](docs/images/v3/07-Miner.jpg) | ![Shepherd in the paddock](docs/images/v3/10-Shepherd.jpg) |
| Choose which materials the miner brings back from the mine. | Shepherds shear sheep and breed animals up to the herd size you set. |

| Merchant | Librarian |
| :--- | :--- |
| ![Merchant at the market](docs/images/v3/11-Merchant.jpg) | ![Librarian at the lectern](docs/images/v3/12-Librarian.jpg) |
| Order goods from the village discovery log or sell items directly to a merchant. Villagers also post personal requests at the desk. | Librarians offer enchanted books and unlock higher enchantment levels as they gain experience. |

*Screenshots captured in Minecraft with Complementary Reimagined shaders. Villagers were positioned for the photos. The decorated village and market stall are part of the showcase world.*

## Shared market

Every trade changes the price for the whole settlement. Sell wool to one merchant and all wool colors become cheaper at every stall. A full stack pays the same as selling each item in succession. When trade pauses, prices gradually return to normal. Villagers also trade with each other.

![Ordering from Finn Wood](docs/images/v3/19-Orders.png)

## Previous releases

### 2.8.0

The merchant now charges for the fuel used to cook or smelt an item. One ordinary furnace operation takes one eighth of a piece of coal. The price rounds up to a whole coin, so a raw salmon worth 1,900 coins becomes a cooked salmon worth 1,904 when coal costs 29. Smoking and campfire cooking use the same reference cost.

Quick sales account for additional recipes and transformations, including potions and ore drops. Water and empty brewing bases sell at the bottle rate. The quoted price is checked again when you confirm a sale. Merchants reject stale offers without taking your items.

### 2.7.2

Quick sales now cap crafting profit at 10% of the lowest local material cost for supported vanilla recipes. For example, crafting planks from logs costs less than buying them. The merchant takes both routes into account and rounds down once per sale. Wear still reduces the payout. Items worth less than one coin stay in your inventory if the whole sale would pay zero.

### 2.7.1

Miners account for the winding staircase when checking the way out of a deep quarry. They revisit skipped ledges and can use their own materials to bridge short gaps. Farmers, miners, lumberjacks, shepherds and fishermen look for their next task on the tick after a successful action. Tool speed and fishing bite times still apply.

### 2.7.0

Each player sees menus and work reports in their own Minecraft language, with English as the fallback. New villagers draw names from 64 name pools. Children inherit a surname from one parent. Existing names and the internal mod ID `belediye` are preserved.

## Build from source

The root project builds Fabric 1.20.1. For other targets, see the loader and version folders under [ports](ports). For the root project, use **JDK 17**. The Gradle 8.1 wrapper downloads the build tools on first use.

```sh
git clone https://github.com/influx34/village-management.git
cd village-management
./gradlew build
```

On Windows, run `.\gradlew.bat build` in PowerShell. The output is `build/libs/villagewake-fabric-1.20.1-3.0.0.jar`.

The build checks the SHA-256 hashes of the optional integrations, [Carry On 2.1.2.7](https://modrinth.com/mod/carry-on/version/Mkla4B3q) and [Jade 11.13.3](https://modrinth.com/mod/jade/version/ahavHbAT). Gradle resolves them from Modrinth. You can also put the original files in `libs/` under their published filenames. The root project also uses Mod Menu 7.2.2 for the settings screen. These mods are separate downloads.

## License

[All Rights Reserved](LICENSE.md). The Gradle Wrapper and external dependencies retain their own licenses.
