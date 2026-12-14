package tr.belediye.work;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** Dimension-local history of placed logs and the original cells belonging to a tree. */
public final class TreeOrigins extends SavedData {
    private final LongOpenHashSet placed=new LongOpenHashSet();
    private final Map<BlockPos,Set<BlockPos>> stems=new HashMap<>();
    // The footprint belongs to the original tree, even if a player removes one foot of a 2 x 2 trunk.
    private final Map<Set<BlockPos>,Set<BlockPos>> roots=new IdentityHashMap<>();
    private final Set<Set<BlockPos>> inferred=Collections.newSetFromMap(new IdentityHashMap<>());
    record Species(Block sapling,Set<Block> leaves) {}
    private final Map<Set<BlockPos>,Species> species=new IdentityHashMap<>();

    final Map<Block,TreeFamilies.Space> measured=new HashMap<>();
    int largestRadius=8;
    void measure(Block plant,TreeFamilies.Space sample) {
        var previous=measured.get(plant);
        var result=previous==null?sample:previous.max(sample);
        if(!result.equals(previous)) {measured.put(plant,result);largestRadius=Math.max(largestRadius,result.radius());setDirty();}
    }
    public static TreeOrigins get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TreeOrigins::load,TreeOrigins::new,"belediye_agaclar");
    }
    public boolean isPlaced(BlockPos pos) {return placed.contains(pos.asLong());}
    public void markPlaced(BlockPos pos) {
        forget(pos);
        placed.add(pos.asLong());setDirty();
    }
    public void forget(BlockPos pos) {
        boolean removed=placed.remove(pos.asLong());
        Set<BlockPos> group=stems.remove(pos);
        if(group!=null) {
            group.remove(pos);
            if(group.isEmpty()) {species.remove(group);roots.remove(group);inferred.remove(group);}
        }
        if(removed || group!=null) setDirty();
    }
    Set<BlockPos> group(BlockPos pos) {return stems.get(pos);}
    Set<BlockPos> roots(Set<BlockPos> group) {return roots.get(group);}
    boolean rootsInferred(Set<BlockPos> group) {return inferred.contains(group);}
    void confirmRoots(Set<BlockPos> group) {if(inferred.remove(group)) setDirty();}
    Species species(BlockPos pos) {return species.get(stems.get(pos));}
    private static Set<BlockPos> lowestLogs(Collection<BlockPos> logs) {
        int lowest=logs.stream().mapToInt(BlockPos::getY).min().orElseThrow();
        var feet=new HashSet<BlockPos>();
        for(BlockPos p:logs) if(p.getY()==lowest) feet.add(p.immutable());
        return Set.copyOf(feet);
    }
    public void remember(Collection<BlockPos> logs) {
        remember(logs,null);
    }
    void remember(Collection<BlockPos> logs,Species info) {
        Set<BlockPos> group=new HashSet<>();
        for(BlockPos pos:logs) {
            if(isPlaced(pos) || stems.containsKey(pos)) continue;
            BlockPos cell=pos.immutable();
            group.add(cell);stems.put(cell,group);
        }
        if(!group.isEmpty()) {
            roots.put(group,lowestLogs(logs));
            if(info!=null) species.put(group,info);
            setDirty();
        }
    }
    @Override public CompoundTag save(CompoundTag out) {
        var sizes=new CompoundTag();
        measured.forEach((b,s)->sizes.putIntArray(BuiltInRegistries.BLOCK.getKey(b).toString(),new int[]{s.radius(),s.height(),s.group()}));
        out.put("TreeSizes",sizes);
        out.putLongArray("Placed",placed.toLongArray());
        var groups=Collections.newSetFromMap(new IdentityHashMap<Set<BlockPos>,Boolean>());
        groups.addAll(stems.values());
        var list=new ListTag();
        for(var group:groups) list.add(new LongArrayTag(group.stream().mapToLong(BlockPos::asLong).toArray()));
        out.put("Trees",list);
        var footprints=new ListTag();
        for(var group:groups) {
            var entry=new CompoundTag();
            entry.putLong("Member",group.iterator().next().asLong());
            entry.putLongArray("Feet",roots.get(group).stream().mapToLong(BlockPos::asLong).toArray());
            if(inferred.contains(group)) entry.putBoolean("Inferred",true);
            footprints.add(entry);
        }
        out.put("TreeRoots",footprints);
        var entries=new ListTag();
        for(var e:species.entrySet()) {
            var record=new CompoundTag();
            record.putLong("Member",e.getKey().iterator().next().asLong());
            record.putString("Sapling",BuiltInRegistries.BLOCK.getKey(e.getValue().sapling()).toString());
            var leaves=new ListTag();
            for(Block block:e.getValue().leaves()) leaves.add(StringTag.valueOf(BuiltInRegistries.BLOCK.getKey(block).toString()));
            record.put("Leaves",leaves);entries.add(record);
        }
        out.put("TreeSpecies",entries);return out;
    }
    public static TreeOrigins load(CompoundTag tag) {
        TreeOrigins data=new TreeOrigins();
        var sizes=tag.getCompound("TreeSizes");
        for(String key:sizes.getAllKeys()) {
            int[] a=sizes.getIntArray(key);var id=ResourceLocation.tryParse(key);
            if(id!=null && a.length==3 && a[0]>0 && a[1]>0 && a[2]>0)
                BuiltInRegistries.BLOCK.getOptional(id).ifPresent(b->data.measure(b,new TreeFamilies.Space(a[0],a[1],a[2])));
        }
        for(long cell:tag.getLongArray("Placed")) data.placed.add(cell);
        for(var raw:tag.getList("Trees",Tag.TAG_LONG_ARRAY)) {
            var group=new HashSet<BlockPos>();
            for(long packed:((LongArrayTag)raw).getAsLongArray()) {
                BlockPos pos=BlockPos.of(packed);
                if(!data.isPlaced(pos) && data.stems.putIfAbsent(pos,group)==null) group.add(pos);
            }
            if(!group.isEmpty()) {data.roots.put(group,lowestLogs(group));data.inferred.add(group);}
        }
        for(var raw:tag.getList("TreeRoots",Tag.TAG_COMPOUND)) {
            var entry=(CompoundTag)raw;
            var group=data.group(BlockPos.of(entry.getLong("Member")));
            if(group==null) continue;
            var feet=new HashSet<BlockPos>();
            for(long packed:entry.getLongArray("Feet")) feet.add(BlockPos.of(packed));
            if(!feet.isEmpty()) {
                data.roots.put(group,Set.copyOf(feet));
                if(!entry.getBoolean("Inferred")) data.inferred.remove(group);
            }
        }
        for(var raw:tag.getList("TreeSpecies",Tag.TAG_COMPOUND)) {
            var entry=(CompoundTag)raw;
            var group=data.group(BlockPos.of(entry.getLong("Member")));
            var sapling=ResourceLocation.tryParse(entry.getString("Sapling"));
            if(group==null || sapling==null || !BuiltInRegistries.BLOCK.containsKey(sapling)) continue;
            var leaves=new HashSet<Block>();
            for(var leaf:entry.getList("Leaves",Tag.TAG_STRING)) {
                var id=ResourceLocation.tryParse(leaf.getAsString());
                if(id!=null) BuiltInRegistries.BLOCK.getOptional(id).ifPresent(leaves::add);
            }
            data.species.put(group,new Species(BuiltInRegistries.BLOCK.get(sapling),Set.copyOf(leaves)));
        }
        return data;
    }
}
