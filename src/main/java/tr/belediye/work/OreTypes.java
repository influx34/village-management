package tr.belediye.work;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

final class OreTypes {
    private static Set<Block> ores;

    static void reset() { ores=null; }

    static int miningXp(BlockState state) {
        if (!contains(state)) return 10;
        var item=state.getBlock().asItem();
        var offer=tr.belediye.core.VillageCatalog.offer(tr.belediye.core.TradeCatalog.id(item));
        if (offer==null) return 20;
        // Coal ore anchors the scale. Each doubling of the base price adds five XP.
        double ratio=Math.max(1.0,offer.quote(1).price()/115.0);
        return 20 + (int)Math.round(5*Math.log(ratio)/Math.log(2));
    }

    static boolean contains(BlockState state) {
        if (ores==null) {
            var found=new HashSet<Block>();
            for (Block block:BuiltInRegistries.BLOCK) {
                var entry=block.defaultBlockState();
                if (entry.hasBlockEntity()) continue;
                var key=BuiltInRegistries.BLOCK.getKey(block);
                if (entry.is(BlockTags.COAL_ORES) || entry.is(BlockTags.IRON_ORES) || entry.is(BlockTags.COPPER_ORES)
                        || entry.is(BlockTags.GOLD_ORES) || entry.is(BlockTags.REDSTONE_ORES) || entry.is(BlockTags.LAPIS_ORES)
                        || entry.is(BlockTags.DIAMOND_ORES) || entry.is(BlockTags.EMERALD_ORES) || entry.is(Blocks.NETHER_QUARTZ_ORE)
                        || entry.is(Blocks.ANCIENT_DEBRIS) || entry.getTags().anyMatch(tag->oreTag(tag.location()))
                        || block.asItem().builtInRegistryHolder().tags().anyMatch(tag->oreTag(tag.location()))
                        || !key.getNamespace().equals("minecraft") && (key.getPath().endsWith("_ore")
                                || key.getPath().startsWith("ore_") || key.getPath().startsWith("ore/") || key.getPath().startsWith("ores/")))
                    found.add(block);
            }
            ores=found;
        }
        return ores.contains(state.getBlock());
    }

    private static boolean oreTag(ResourceLocation tag) {
        String ns=tag.getNamespace(), path=tag.getPath();
        if(ns.equals("belediye")) return path.equals("ores");
        return (ns.equals("c") || ns.equals("forge")) && (path.equals("ores") || path.startsWith("ores/") || path.endsWith("_ores"));
    }
    private OreTypes() {}
}
