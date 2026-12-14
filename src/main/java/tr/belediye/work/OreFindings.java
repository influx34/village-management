package tr.belediye.work;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Keep a few witnesses per ore so breaking just one block in a vein doesn't erase the whole notice. */
public final class OreFindings {
    private static final int MAX_TYPES = 48, SAMPLES_PER_ORE = 4;
    private final Map<Block,LinkedHashSet<BlockPos>> sites = new LinkedHashMap<>();

    boolean needsSample(Block ore, BlockPos pos) {
        var positions = sites.get(ore);
        return positions == null ? sites.size() < MAX_TYPES : positions.size() < SAMPLES_PER_ORE && !positions.contains(pos);
    }

    void record(Block ore, BlockPos pos) {
        sites.computeIfAbsent(ore, ignored -> new LinkedHashSet<>()).add(pos.immutable());
    }

    void clear() { sites.clear(); }

    void save(CompoundTag row) {
        if (sites.isEmpty()) return;
        var saved = new ListTag();
        sites.forEach((block,positions) -> {
            var group = new CompoundTag();
            group.putString("Ore", BuiltInRegistries.BLOCK.getKey(block).toString());
            group.putLongArray("Positions", positions.stream().mapToLong(BlockPos::asLong).toArray());
            saved.add(group);
        });
        row.put("OreFindings", saved);
    }

    void load(CompoundTag row) {
        for (Tag raw : row.getList("OreFindings", Tag.TAG_COMPOUND)) {
            var group = (CompoundTag)raw;
            ResourceLocation key = ResourceLocation.tryParse(group.getString("Ore"));
            if (key == null) continue;
            Block block = BuiltInRegistries.BLOCK.getOptional(key).orElse(null);
            if (block == null) continue;
            for (long packed : group.getLongArray("Positions")) {
                var pos = BlockPos.of(packed);
                if (needsSample(block, pos)) record(block, pos);
            }
        }
    }

    void verify(ServerLevel world, WorkData data, ItemStack tool) {
        var groups = sites.entrySet().iterator();
        while (groups.hasNext()) {
            var group = groups.next();
            Block ore = group.getKey();
            boolean removed = group.getValue().removeIf(pos -> {
                // An unloaded area keeps its last observation; a new pick can still resolve the notice.
                BlockState state = world.hasChunkAt(pos) ? world.getBlockState(pos) : ore.defaultBlockState();
                return !state.is(ore) || !state.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(state);
            });
            if (removed) data.setDirty();
            if (group.getValue().isEmpty()) groups.remove();
        }
    }

    public static JsonArray forMiner(ServerLevel world, UUID id, ItemStack pick) {
        var result = new JsonArray();
        var data = WorkData.get(world.getServer());
        var shift = data.shifts.get(id);
        if (shift == null || !"miner".equals(shift.role) || !shift.dimension.equals(world.dimension().location().toString())) return result;
        var findings = shift.oreFindings;
        findings.verify(world, data, pick);
        findings.sites.forEach((block,positions) -> {
            var pos = positions.iterator().next();
            var state = world.hasChunkAt(pos) ? world.getBlockState(pos) : block.defaultBlockState();
            var row = new JsonObject();
            row.addProperty("ore", BuiltInRegistries.BLOCK.getKey(block).toString());
            Item needed = minimumPick(state);
            row.addProperty("pickaxe", needed == null ? "" : BuiltInRegistries.ITEM.getKey(needed).toString());
            result.add(row);
        });
        return result;
    }

    private static Item minimumPick(BlockState state) {
        for (Item pick : List.of(Items.WOODEN_PICKAXE, Items.STONE_PICKAXE, Items.IRON_PICKAXE, Items.DIAMOND_PICKAXE, Items.NETHERITE_PICKAXE))
            if (pick.getDefaultInstance().isCorrectToolForDrops(state)) return pick;
        // A modded ore can require a tool outside the vanilla tiers.
        Item best = null;
        int bestTier = Integer.MAX_VALUE;
        for (Item item : BuiltInRegistries.ITEM) {
            if (!(item instanceof PickaxeItem) && !item.builtInRegistryHolder().is(ItemTags.PICKAXES)) continue;
            int tier = item instanceof TieredItem t ? t.getTier().getLevel() : Integer.MAX_VALUE;
            if ((best == null || tier < bestTier) && item.getDefaultInstance().isCorrectToolForDrops(state)) { best = item; bestTier = tier; }
        }
        return best;
    }
}
