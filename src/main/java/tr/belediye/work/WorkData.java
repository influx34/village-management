package tr.belediye.work;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

final class WorkData extends SavedData {
    final Map<UUID, Shift> shifts = new HashMap<>();
    final Set<String> observedMineProducts = new HashSet<>();
    final Map<String,Set<String>> observedOreSources = new HashMap<>();
    static final class Shift {
        String dimension = "", role = "", status = "Çalışma alanı seçilmedi.";
        String activity = "working";
        // A transient decision belongs to the running worker, not the saved world.
        long statusTick=-1;
        boolean evaluatedDelivery;
        void rethink() {
            statusTick=-1;
            retry=0;
            stairNotice="";
            penWaitReason="";
        }
        final OreFindings oreFindings = new OreFindings();
        BlockPos lo, hi, depot, target;
        final java.util.LinkedHashSet<BlockPos> depots = new java.util.LinkedHashSet<>();
        UUID depotOwner;
        int remaining, finishTick, travelSeconds, retry;
        // One extra decision after successful work. Never persisted across a reload.
        boolean continueWork;
        boolean paused;
        boolean unloading;
        boolean replant;
        int forestTop=ForestFloor.EXPLICIT;
        ForestFloor forestFloor;
        String stairNotice="", penWaitReason="";
        final java.util.Set<BlockPos> tempSteps=new java.util.HashSet<>();
        ItemStack stepStock=ItemStack.EMPTY;
        final List<ItemStack> extraStepStock=new ArrayList<>();
        final MineProducts mineProducts = new MineProducts();
        BlockPos saplingTarget, saplingWalkFrom;
        long nextSaplingSearch, saplingProgressAt;
        boolean tendingSaplings,collectingForestDrop;
        final java.util.NavigableMap<BlockPos,String> stumps=new java.util.TreeMap<>();
        final Map<BlockPos,Long> cutLeaves=new HashMap<>();
        final Map<UUID,Long> fallenSaplings=new HashMap<>();
        String crop="auto";
        final FieldBeds fieldBeds=new FieldBeds();
        FarmPlot farmPlot;
        long tendingUntil=-1;
        final java.util.LinkedHashSet<String> species=new java.util.LinkedHashSet<>();
        final Map<String,Integer> herdTargets=new HashMap<>();
        BlockPos deliveryTarget;
        final Set<BlockPos> workTrail=new HashSet<>(),deliveryTrail=new HashSet<>();
        int deliverySeconds;
        final Map<BlockPos,Long> retryDepotAfter = new HashMap<>();
        final List<ItemStack> cargo = new ArrayList<>();
    }
    static WorkData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(WorkData::load, WorkData::new, "belediye_isleri");
    }
    @Override public CompoundTag save(CompoundTag tag) {
        MineProducts.writeIds(tag,"ObservedMineProducts",observedMineProducts);
        CompoundTag sources=new CompoundTag();
        observedOreSources.forEach((item,ores)->MineProducts.writeIds(sources,item,ores));
        if(!sources.isEmpty()) tag.put("ObservedOreSources",sources);
        ListTag list = new ListTag();
        shifts.forEach((id,s) -> {
            CompoundTag row = new CompoundTag();
            row.putUUID("Worker", id);
            row.putString("Dimension", s.dimension);
            row.putString("Role", s.role);
            row.putInt("Seconds", s.remaining);
            row.putBoolean("Paused", s.paused);
            row.putBoolean("Unloading", s.unloading);
            row.putBoolean("Replant",s.replant);
            if(s.role.equals("lumberjack")) row.putInt("ForestGroundTop",s.forestTop);
            s.mineProducts.save(row);
            if(!s.stepStock.isEmpty()) row.put("StepStock",s.stepStock.save(new CompoundTag()));
            if(!s.extraStepStock.isEmpty()) {
                var stones=new ListTag();
                for(var stack:s.extraStepStock) if(!stack.isEmpty()) stones.add(stack.save(new CompoundTag()));
                row.put("ExtraStepStock",stones);
            }
            if(!s.tempSteps.isEmpty()) row.putLongArray("TemporarySteps",s.tempSteps.stream().mapToLong(BlockPos::asLong).toArray());
            ListTag stumps=new ListTag(), leaves=new ListTag();
            s.stumps.forEach((pos,plant)->{
                CompoundTag entry=new CompoundTag();entry.putLong("Pos",pos.asLong());entry.putString("Plant",plant);stumps.add(entry);
            });
            s.cutLeaves.forEach((pos,time)->{
                CompoundTag entry=new CompoundTag();entry.putLong("Pos",pos.asLong());entry.putLong("Cut",time);leaves.add(entry);
            });
            if(!stumps.isEmpty()) row.put("Stumps",stumps);
            if(!leaves.isEmpty()) row.put("CutLeaves",leaves);
            if(!s.fallenSaplings.isEmpty()) {
                var fallen=new ListTag();
                s.fallenSaplings.forEach((drop,time)->{
                    var entry=new CompoundTag();entry.putUUID("Drop",drop);entry.putLong("Time",time);fallen.add(entry);
                });
                row.put("FallenSaplings",fallen);
            }
            row.putString("Crop",s.crop);
            if(s.role.equals("farmer") && s.lo!=null) row.put("FieldBeds",s.fieldBeds.save());
            ListTag species=new ListTag();
            s.species.forEach(speciesId -> species.add(net.minecraft.nbt.StringTag.valueOf(speciesId)));
            row.put("Species",species);
            CompoundTag herdTargets=new CompoundTag();
            s.herdTargets.forEach(herdTargets::putInt);
            row.put("HerdTargets",herdTargets);
            row.putString("Status", s.status);
            row.putString("Activity", s.activity);
            s.oreFindings.save(row);
            if (s.lo != null) { row.putLong("Min",s.lo.asLong()); row.putLong("Max",s.hi.asLong()); }
            if (s.depot != null) row.putLong("Depot",s.depot.asLong());
            row.putLongArray("Depots",s.depots.stream().mapToLong(BlockPos::asLong).toArray());
            if (s.depotOwner != null) row.putUUID("DepotOwner",s.depotOwner);
            ListTag cargo = new ListTag();
            for (ItemStack stack : s.cargo) cargo.add(stack.save(new CompoundTag()));
            row.put("Cargo",cargo);
            list.add(row);
        });
        tag.put("Shifts",list);
        return tag;
    }
    static WorkData load(CompoundTag tag) {
        WorkData data = new WorkData();
        MineProducts.readIds(tag,"ObservedMineProducts",data.observedMineProducts);
        var sources=tag.getCompound("ObservedOreSources");
        for(String item:sources.getAllKeys()) {
            if(!data.observedMineProducts.contains(item)) continue;
            var ores=new HashSet<String>();
            MineProducts.readIds(sources,item,ores);
            if(!ores.isEmpty()) data.observedOreSources.put(item,ores);
        }
        for (Tag raw: tag.getList("Shifts",Tag.TAG_COMPOUND)) {
            CompoundTag row = (CompoundTag)raw;
            if (!row.hasUUID("Worker")) continue;
            Shift s = new Shift();
            s.role = row.getString("Role"); s.dimension = row.getString("Dimension");
            s.remaining = Math.max(0,row.getInt("Seconds")); s.paused = row.getBoolean("Paused");
            s.unloading = row.getBoolean("Unloading");
            s.replant = row.getBoolean("Replant");
            s.mineProducts.load(row);
            s.stepStock=ItemStack.of(row.getCompound("StepStock"));
            for(Tag entry:row.getList("ExtraStepStock",Tag.TAG_COMPOUND)) {
                var stack=ItemStack.of((CompoundTag)entry);
                if(QuarryStairs.stone(stack)) s.extraStepStock.add(stack);
            }
            for(long p:row.getLongArray("TemporarySteps")) s.tempSteps.add(BlockPos.of(p));
            for(Tag rawStump:row.getList("Stumps",Tag.TAG_COMPOUND)) {
                CompoundTag n=(CompoundTag)rawStump;s.stumps.put(BlockPos.of(n.getLong("Pos")),n.getString("Plant"));
            }
            for(Tag rawLeaf:row.getList("CutLeaves",Tag.TAG_COMPOUND)) {
                CompoundTag n=(CompoundTag)rawLeaf;s.cutLeaves.put(BlockPos.of(n.getLong("Pos")),n.getLong("Cut"));
            }
            for(Tag rawDrop:row.getList("FallenSaplings",Tag.TAG_COMPOUND)) {
                CompoundTag n=(CompoundTag)rawDrop;
                if(n.hasUUID("Drop")) s.fallenSaplings.put(n.getUUID("Drop"),n.getLong("Time"));
            }
            if (row.contains("Crop")) s.crop=row.getString("Crop");
            for(Tag id:row.getList("Species",Tag.TAG_STRING)) s.species.add(id.getAsString());
            CompoundTag herdTargets=row.getCompound("HerdTargets");
            for(String id:s.species) {
                int target=herdTargets.getInt(id);
                if(target>0) s.herdTargets.put(id,target);
            }
            s.status = row.getString("Status");
            if (row.contains("Activity", Tag.TAG_STRING)) s.activity = row.getString("Activity");
            s.oreFindings.load(row);
            if (row.contains("Min") && row.contains("Max")) {
                s.lo = BlockPos.of(row.getLong("Min")); s.hi = BlockPos.of(row.getLong("Max"));
                if(s.role.equals("farmer")) s.fieldBeds.load(row.getCompound("FieldBeds"),s.lo,s.hi);
                if (s.role.equals("lumberjack")) {
                    BlockPos ceiling=LaborService.forestCeiling(s.lo,s.hi,false);
                    if(row.contains("ForestGroundTop",Tag.TAG_INT)) s.forestTop=row.getInt("ForestGroundTop");
                    else if(!ceiling.equals(s.hi)) s.forestTop=s.hi.getY();
                    else if(s.hi.getY()-s.lo.getY()==31) s.forestTop=ForestFloor.LEGACY;
                    if (!ceiling.equals(s.hi)) {s.hi=ceiling;data.setDirty();}
                }
            }
            if (row.contains("Depot")) s.depot = BlockPos.of(row.getLong("Depot"));
            for (long pos : row.getLongArray("Depots")) s.depots.add(BlockPos.of(pos));
            if (s.depot != null) s.depots.add(s.depot);
            if (row.hasUUID("DepotOwner")) s.depotOwner=row.getUUID("DepotOwner");
            for (Tag item: row.getList("Cargo",Tag.TAG_COMPOUND)) {
                ItemStack stack = ItemStack.of((CompoundTag)item);
                if (!stack.isEmpty()) s.cargo.add(stack);
            }
            data.shifts.put(row.getUUID("Worker"),s);
        }
        return data;
    }
}
