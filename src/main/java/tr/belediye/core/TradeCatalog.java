package tr.belediye.core;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import tr.belediye.core.VillageCatalog.Offer;

/** The original 1.20.1 exclusion list is used when no version catalog is bundled. */
public final class TradeCatalog {
    private static final Set<String> UNOBTAINABLE=Set.of(
            "air","bedrock","barrier","light","structure_void","structure_block","jigsaw","debug_stick","knowledge_book",
            "command_block","chain_command_block","repeating_command_block","command_block_minecart","spawner",
            "end_portal_frame","budding_amethyst","reinforced_deepslate","petrified_oak_slab","bundle","player_head",
            "suspicious_sand","suspicious_gravel","frogspawn","farmland","dirt_path","chorus_plant");
    private static final Set<String> PRECIOUS_CRAFTS=Set.of("lodestone","enchanting_table","jukebox","end_crystal","respawn_anchor","recovery_compass");
    private static final Set<String> MECHANISMS=Set.of("piston","sticky_piston","observer","dispenser","dropper","comparator","repeater","redstone_lamp","rail",
            "detector_rail","activator_rail","tripwire_hook","lightning_rod","lectern","target","note_block","daylight_detector","tnt","slime_block",
            "brewing_stand","stonecutter","blast_furnace","smithing_table","lantern","soul_lantern","chain","compass","clock","shears","spyglass","shield","flint_and_steel");
    private static final Set<String> LOOT=Set.of("saddle","name_tag","phantom_membrane","nautilus_shell","ghast_tear","blaze_rod","blaze_powder","magma_cream",
            "ender_pearl","dragon_breath","end_rod","end_stone","end_stone_bricks","sea_lantern","glowstone","prismarine_crystals",
            "prismarine_shard","sponge","wet_sponge","sculk","sculk_vein","slime_ball","ochre_froglight","verdant_froglight","pearlescent_froglight");
    public static String id(Item item) {
        var key=BuiltInRegistries.ITEM.getKey(item);
        return key.getNamespace().equals("minecraft")?key.getPath():key.toString();
    }
    public static boolean discoverable(Item item) {
        String id=id(item);
        if(item==Items.AIR || item==tr.belediye.Belediye.COIN || id.equals("belediye:belediye_kasasi")) return false;
        if (item instanceof SpawnEggItem) return false;
        if (id.contains(":")) return !id.equals("farmersdelight:debug_pumpkin_pie") && !id.equals("farmersdelight:rich_soil_farmland");
        // Only offer the intersection of the loaded registry and the target version's survival list.
        if (VersionPrices.active()) return VersionPrices.coins(id) > 0;
        return !UNOBTAINABLE.contains(id) && !id.startsWith("infested_");
    }
    // Older saves can contain paid orders for items that have since gone off sale.
    static Offer orderDefinition(String id) {return id.equals("belediye:belediye_kasasi") ? price(id,tr.belediye.Belediye.TREASURY.asItem()) : Prices.TABLE.get(id);}
    private static final Set<String> SINGLE=Set.of("enchanting_table","respawn_anchor","recovery_compass","smithing_table",
            "brewing_stand","bucket","lectern","blast_furnace","compass","clock","stonecutter","anvil","chipped_anvil",
            "damaged_anvil","cauldron","hopper","lead","campfire","soul_campfire","crafting_table","furnace");
    private static boolean soldSingly(String id) {
        return SINGLE.contains(id) || id.endsWith("_door") || id.endsWith("_trapdoor") || id.endsWith("_fence_gate");
    }
    private static final class Prices {
        static final Map<String,Offer> TABLE=build();
        static Map<String,Offer> build() {
            Map<String,Offer> table=new LinkedHashMap<>();
            for (Item item:BuiltInRegistries.ITEM) {
                if (!discoverable(item)) continue;
                String id=id(item);
                table.put(id,price(id,item));
            }
            return Collections.unmodifiableMap(table);
        }
    }
    private static Offer price(String id,Item item) {
        int count=item.getMaxStackSize();
        Item coin=Items.GOLD_INGOT;
        int amount=1, minutes=3;
        String family="Temel malzemeler ve gündelik eşyalar";
        if (id.equals("shulker_shell") || id.equals("ender_eye")) {
            coin=Items.DIAMOND;amount=id.equals("shulker_shell")?40:10;minutes=20;family="End ganimeti";
        } else if (id.endsWith("shulker_box")) {
            coin=Items.DIAMOND;amount=2;minutes=20;family="Boş shulker kutusu";
        } else if (id.startsWith("diamond_") || PRECIOUS_CRAFTS.contains(id)) {
            coin=Items.DIAMOND;
            amount=switch(id) {
                case "diamond_chestplate" -> 8; case "diamond_leggings" -> 7;
                case "diamond_helmet" -> 5; case "diamond_boots","diamond_horse_armor" -> 4;
                case "diamond_pickaxe","diamond_axe" -> 3; case "diamond_shovel" -> 1;
                case "enchanting_table","respawn_anchor" -> 3;
                case "recovery_compass" -> 5;
                default -> count>1?20:2;
            };
            minutes=20;family="Değerli malzemeli eşya";
        } else if (id.equals("blue_ice") || id.equals("packed_ice")) {
            coin=Items.EMERALD;amount=id.equals("blue_ice")?10:2;minutes=15;family="Yoğunlaştırılmış buz";
        } else if (id.equals("ender_chest") || id.equals("calibrated_sculk_sensor") || id.equals("turtle_helmet") || id.equals("powered_rail")) {
            coin=Items.EMERALD;amount=count==1?3:15;minutes=18;family="Nadir malzemeli işçilik";
        } else if (id.contains("prismarine") || id.contains("quartz") || id.contains("purpur") || id.contains("coral") ||
                id.contains("blackstone") || id.startsWith("sculk") || id.startsWith("end_stone") || LOOT.contains(id) ||
                id.equals("crying_obsidian") || id.equals("obsidian") || id.equals("sea_pickle") || id.equals("wither_rose")) {
            coin=Items.EMERALD;amount=(id.contains("dark_prismarine") || id.contains("sponge") || id.contains("sculk_sensor")
                    || id.equals("sculk_catalyst") || id.equals("sculk_shrieker") || id.equals("ghast_tear"))?6:2;
            if (id.equals("nautilus_shell") || id.equals("wither_rose") || id.equals("name_tag")) amount=4;
            minutes=15;family="Özel biyom ve boyut malzemesi";
        } else if (id.contains("anvil") || id.contains("hopper") || id.contains("cauldron") || id.equals("iron_bars") ||
                id.equals("iron_door") || id.equals("iron_trapdoor") || id.equals("bell") || id.equals("brush")) {
            coin=Items.EMERALD;amount=switch(id) {
                case "anvil" -> 4; case "chipped_anvil" -> 3; case "damaged_anvil","hopper" -> 2;
                case "cauldron","iron_door","iron_trapdoor" -> 1;
                default -> count==64?8:2;
            };minutes=12;family="Metal ağırlıklı işçilik";
        } else if (MECHANISMS.contains(id) || id.startsWith("golden_") || id.startsWith("iron_") ||
                id.startsWith("chainmail_") || id.contains("minecart") || id.endsWith("bucket") || id.endsWith("horse_armor")) {
            coin=Items.EMERALD;amount=count==64 && !soldSingly(id)?2:1;minutes=10;family="Düzenek ve ekipman";
        } else if (id.equals("tall_grass") || id.equals("large_fern") || id.equals("spore_blossom") || id.equals("cobweb") ||
                id.equals("rabbit_foot") || id.equals("glow_ink_sac") || id.equals("gunpowder")) {
            coin=Items.EMERALD;amount=(id.equals("tall_grass") || id.equals("large_fern"))?10:3;minutes=12;family="Keşif ve yaratık ganimeti";
        } else if (id.contains("terracotta") || id.contains("concrete") || id.contains("glass") || id.contains("brick") ||
                id.endsWith("_dye") || id.contains("candle") || id.endsWith("_banner") || id.endsWith("_bed") ||
                id.contains("bookshelf") || id.contains("honey") || id.equals("book") || id.contains("leather_") ||
                id.startsWith("polished_") || id.startsWith("chiseled_") || id.endsWith("_tiles") || id.endsWith("_pot") ||
                id.contains("hanging_sign") || id.equals("crossbow") || id.equals("bow") || id.equals("fishing_rod")) {
            amount=2;minutes=8;family="İşlenmiş malzeme ve zanaat";
        } else if (id.contains("warped_") || id.contains("crimson_") || id.contains("basalt") ||
                id.contains("soul_") || id.contains("nether") || id.contains("magma") || id.equals("shroomlight")) {
            amount=3;minutes=9;family="Nether malzemesi";
        } else if (id.equals("sand")) minutes=5;
        else if (id.equals("cobblestone")) minutes=4;
        else if (id.endsWith("_log") || id.endsWith("_wood")) {minutes=6;family="Odun ve kütük";}
        return VillageMarket.priceMerchant(new Offer(id,item.getDescription().getString(),item,soldSingly(id)?1:count,coin,amount,minutes*1200,family));
    }
    private TradeCatalog() {}
}
