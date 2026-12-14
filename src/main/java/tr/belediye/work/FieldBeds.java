package tr.belediye.work;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.StemGrownBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;

/** Per-worker history of cultivated cells. Positions refer to the crop, one block above the soil. */
public final class FieldBeds {
    private record Crop(String block,String seed) {}
    private final Map<BlockPos,Crop> crops=new HashMap<>();
    private final Set<BlockPos> repairs=new HashSet<>(),awaitingWater=new HashSet<>();
    private final Set<BlockPos> pending=Collections.unmodifiableSet(repairs);
    private boolean adopted=true;

    Set<BlockPos> pending() { return pending; }
    Item seed(BlockPos pos) {
        Crop crop=crops.get(pos);
        if(crop==null || crop.seed.isEmpty()) return Items.AIR;
        var id=ResourceLocation.tryParse(crop.seed);
        return id==null?Items.AIR:BuiltInRegistries.ITEM.getOptional(id).orElse(Items.AIR);
    }
    boolean waitingForWater(BlockPos pos) { return awaitingWater.contains(pos); }
    void waitForWater(ServerLevel level,BlockPos pos,boolean wait) {
        boolean changed=wait?awaitingWater.add(pos.immutable()):awaitingWater.remove(pos);
        if(changed) WorkData.get(level.getServer()).setDirty();
    }
    void finish(ServerLevel level,BlockPos pos) {
        if(repairs.remove(pos)) WorkData.get(level.getServer()).setDirty();
    }
    /** The cell now has another use, so a later field must not inherit this crop or dry-soil history. */
    void forget(ServerLevel level,BlockPos pos) {
        boolean changed=crops.remove(pos)!=null;
        if(awaitingWater.remove(pos)) changed=true;
        if(repairs.remove(pos)) changed=true;
        if(changed) WorkData.get(level.getServer()).setDirty();
    }
    void planted(ServerLevel level,BlockPos pos,Item seed) {
        if(seed==Items.AIR || !level.getBlockState(pos.below()).is(Blocks.FARMLAND)) return;
        record(level,pos,level.getBlockState(pos),BuiltInRegistries.ITEM.getKey(seed).toString());
        waitForWater(level,pos,false);
    }
    private void record(ServerLevel level,BlockPos pos,BlockState state,String seed) {
        String block=BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        var old=crops.get(pos);
        if(old!=null && old.block.equals(block) && (old.seed.equals(seed) || seed.isEmpty())) return;
        crops.put(pos.immutable(),new Crop(block,seed));
        WorkData.get(level.getServer()).setDirty();
    }
    private static boolean recognizableCrop(ServerLevel level,BlockPos pos,BlockState state) {
        return state.getBlock() instanceof CropBlock || GourdBeds.isStem(state) || FarmSeeds.isCrop(level,pos,state);
    }
    void observe(ServerLevel level,BlockPos pos,BlockState state) {
        if(state.isAir() || !recognizableCrop(level,pos,state)) return;
        // Keep the exact planting item learned from the actual sowing interaction, including custom seed items.
        var old=crops.get(pos);
        if(old!=null && !old.seed.isEmpty() && BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().equals(old.block)) return;
        var clone=state.getBlock().getCloneItemStack(level,pos,state);
        String seed=FarmSeeds.cropId(clone).isEmpty()?"":BuiltInRegistries.ITEM.getKey(clone.getItem()).toString();
        record(level,pos,state,seed);
    }

    /** Mod seeds may plant a block whose pick item is a fruit or an unrelated block item. */
    public record Planting(BlockPos pos,Item seed,BlockState before) {
        public void remember(ServerLevel level) {
            var after=level.getBlockState(pos);
            if(after.isAir() || after.is(Blocks.WATER) || after.getBlock()==before.getBlock()
                    || !level.getBlockState(pos.below()).is(Blocks.FARMLAND)) return;
            var data=WorkData.get(level.getServer());
            for(var shift:data.shifts.values()) if(ownsBed(level,shift,pos)) {
                shift.fieldBeds.planted(level,pos,seed);
                shift.fieldBeds.finish(level,pos);
            }
        }
    }
    public static Planting planting(ServerLevel level,BlockHitResult hit,ItemStack held) {
        if(FarmSeeds.cropId(held).isEmpty()) return null;
        BlockPos clicked=hit.getBlockPos(),pos;
        if(level.getBlockState(clicked).is(Blocks.FARMLAND) && hit.getDirection()==Direction.UP) pos=clicked.above();
        else if(level.getBlockState(clicked.below()).is(Blocks.FARMLAND)) pos=clicked;
        else return null;
        var before=level.getBlockState(pos);
        return before.canBeReplaced()?new Planting(pos.immutable(),held.getItem(),before):null;
    }
    private static boolean ownsBed(ServerLevel level,WorkData.Shift s,BlockPos pos) {
        if(!"farmer".equals(s.role) || !level.dimension().location().toString().equals(s.dimension) || s.lo==null || s.hi==null
                || pos.getX()<s.lo.getX() || pos.getX()>s.hi.getX() || pos.getZ()<s.lo.getZ() || pos.getZ()>s.hi.getZ()
                || pos.getY()<s.lo.getY()-15 || pos.getY()>s.hi.getY()+16) return false;
        return pos.getY()>=s.lo.getY() && pos.getY()<=s.hi.getY()+1
                || s.fieldBeds.crops.containsKey(pos) || s.fieldBeds.repairs.contains(pos)
                || new FarmPlot(level,s.lo,s.hi).contains(pos);
    }
    static void register() {
        PlayerBlockBreakEvents.AFTER.register((world,player,pos,before,blockEntity)->{
            if(!(world instanceof ServerLevel level) || !level.isEmptyBlock(pos)) return;
            // Breaking the upper half of e.g. a pitcher crop also removes its planted base.
            if(before.getBlock() instanceof DoublePlantBlock && before.getValue(DoublePlantBlock.HALF)==DoubleBlockHalf.UPPER) {
                pos=pos.below();
                if(!level.isEmptyBlock(pos)) return;
                before=before.setValue(DoublePlantBlock.HALF,DoubleBlockHalf.LOWER);
            }
            if(!level.getBlockState(pos.below()).is(Blocks.FARMLAND)) return;
            // Only the planted base needs sowing. Removing a fruit or a rice panicle leaves its plant alive.
            if(before.getBlock() instanceof StemGrownBlock) {
                releaseBed(level,pos);
                return;
            }
            if(FarmSeeds.harvestTop(before)) return;
            var data=WorkData.get(level.getServer());
            String blockId=BuiltInRegistries.BLOCK.getKey(before.getBlock()).toString();
            boolean recognizable=recognizableCrop(level,pos,before);
            for(var shift:data.shifts.values()) {
                var beds=shift.fieldBeds;
                var last=beds.crops.get(pos);
                if(!recognizable && (last==null || !last.block.equals(blockId))) continue;
                if(!ownsBed(level,shift,pos)) continue;
                beds.observe(level,pos,before);
                beds.queue(level,pos);
                if(shift.target==null) shift.retry=0;
            }
        });
    }
    private void queue(ServerLevel level,BlockPos pos) {
        if(repairs.add(pos.immutable())) WorkData.get(level.getServer()).setDirty();
    }
    /** A saved bed may already be empty when this version first sees the field. Read only loaded, remembered cells. */
    void findMissingCrops(ServerLevel level,FarmPlot plot,GourdBeds gourds) {
        for(BlockPos pos:crops.keySet()) {
            if(repairs.contains(pos) || !plot.canRestoreRemembered(pos) || gourds.reserved(pos) || !level.hasChunkAt(pos)) continue;
            if(!level.isEmptyBlock(pos)) continue;
            var ground=level.getBlockState(pos.below());
            if(ground.is(Blocks.FARMLAND) || ground.isAir()) queue(level,pos);
        }
    }
    /** All overlapping plots must release a cell deliberately used for crop rotation or gourd fruit. */
    static void releaseBed(ServerLevel level,BlockPos pos) {
        String dimension=level.dimension().location().toString();
        for(var shift:WorkData.get(level.getServer()).shifts.values())
            if(dimension.equals(shift.dimension)) shift.fieldBeds.forget(level,pos);
    }
    /** Runs before the soil changes, while both its crop and the intact terrace connection still exist. */
    public static void losingFarmland(ServerLevel level,BlockPos ground) {
        if(!level.getServer().isSameThread()) return;
        var data=WorkData.get(level.getServer());
        BlockPos pos=ground.above();
        for(var shift:data.shifts.values()) {
            if(!ownsBed(level,shift,pos)) continue;
            var beds=shift.fieldBeds;
            var crop=level.getBlockState(pos);
            beds.observe(level,pos,crop);
            beds.queue(level,pos);
        }
    }

    /** Old saves contain no event history. Adopt only isolated, watered dirt holes in an established row. */
    void adoptLegacy(ServerLevel level,FarmPlot plot) {
        if(adopted || !level.hasChunksAt(plot.lo.getX()-4,plot.lo.getZ()-4,plot.hi.getX()+4,plot.hi.getZ()+4)) return;
        var beds=new GourdBeds(level,plot);
        for(int x=plot.lo.getX();x<=plot.hi.getX();x++) for(int z=plot.lo.getZ();z<=plot.hi.getZ();z++)
            for(int y=plot.bottom;y<=plot.top;y++) {
                BlockPos p=new BlockPos(x,y,z),g=p.below();
                if(!plot.contains(p) || repairs.contains(p) || !level.isEmptyBlock(p) || !level.getBlockState(g).is(Blocks.DIRT)
                        || beds.reserved(p)) continue;
                int tilled=0;
                for(Direction dir:Direction.Plane.HORIZONTAL) {
                    var side=p.relative(dir);
                    if(plot.contains(side) && level.getBlockState(side.below()).is(Blocks.FARMLAND)) tilled++;
                }
                if(tilled<3) continue;
                for(var water:BlockPos.betweenClosed(g.offset(-4,0,-4),g.offset(4,1,4))) {
                    if(level.getFluidState(water).is(FluidTags.WATER)) {
                        repairs.add(p);break;
                    }
                }
            }
        adopted=true;WorkData.get(level.getServer()).setDirty();
    }
    void clear() {
        crops.clear();repairs.clear();awaitingWater.clear();adopted=true;
    }
    CompoundTag save() {
        var tag=new CompoundTag();tag.putBoolean("Adopted",adopted);
        var positions=new HashSet<>(crops.keySet());positions.addAll(repairs);positions.addAll(awaitingWater);
        var entries=new ListTag();
        for(BlockPos pos:positions) {
            var row=new CompoundTag();row.putLong("Pos",pos.asLong());
            var crop=crops.get(pos);
            if(crop!=null) {
                if(!crop.block.isEmpty()) row.putString("Crop",crop.block);
                if(!crop.seed.isEmpty()) row.putString("Seed",crop.seed);
            }
            if(repairs.contains(pos)) row.putBoolean("Repair",true);
            if(awaitingWater.contains(pos)) row.putBoolean("AwaitWater",true);
            entries.add(row);
        }
        tag.put("Beds",entries);return tag;
    }
    void load(CompoundTag tag,BlockPos lo,BlockPos hi) {
        adopted=tag.getBoolean("Adopted");
        for(Tag raw:tag.getList("Beds",Tag.TAG_COMPOUND)) {
            var row=(CompoundTag)raw;
            if(!row.contains("Pos",Tag.TAG_LONG)) continue;
            BlockPos pos=BlockPos.of(row.getLong("Pos"));
            if(pos.getX()<lo.getX() || pos.getX()>hi.getX() || pos.getZ()<lo.getZ() || pos.getZ()>hi.getZ()
                    || pos.getY()<lo.getY()-15 || pos.getY()>hi.getY()+16) continue;
            String block=row.getString("Crop"), seed=row.getString("Seed");
            if(!block.isEmpty() || !seed.isEmpty()) crops.put(pos,new Crop(block,seed));
            if(row.getBoolean("Repair")) repairs.add(pos);
            if(row.getBoolean("AwaitWater")) awaitingWater.add(pos);
        }
    }
}
