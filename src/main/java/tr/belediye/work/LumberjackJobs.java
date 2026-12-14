package tr.belediye.work;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class LumberjackJobs {
    private static final Map<Block,Block> SAPLINGS=Map.of(
            Blocks.OAK_LOG,Blocks.OAK_SAPLING, Blocks.BIRCH_LOG,Blocks.BIRCH_SAPLING,
            Blocks.SPRUCE_LOG,Blocks.SPRUCE_SAPLING, Blocks.JUNGLE_LOG,Blocks.JUNGLE_SAPLING,
            Blocks.DARK_OAK_LOG,Blocks.DARK_OAK_SAPLING, Blocks.ACACIA_LOG,Blocks.ACACIA_SAPLING,
            Blocks.MANGROVE_LOG,Blocks.MANGROVE_PROPAGULE, Blocks.CHERRY_LOG,Blocks.CHERRY_SAPLING);
    private static final Map<Villager,Map<BlockPos,Long>> missed=new WeakHashMap<>();
    private record SupplyWalk(BlockPos chest,BlockPos waypoint,long deadline,long started) {}
    private static final Map<Villager,SupplyWalk> supplyWalks=new WeakHashMap<>();
    private static final Map<Villager,BlockPos> checkedStumps=new WeakHashMap<>();
    private record Decay(UUID owner,AABB cells,Set<ItemEntity> existing) {}
    private static final Map<ServerLevel,Map<BlockPos,Decay>> decays=new WeakHashMap<>();
    private LumberjackJobs() {}

    static boolean searchPending(Villager v,boolean planting) {return ForestSearch.pending(v,planting);}
    static boolean isSapling(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof BlockItem item
                && (stack.is(ItemTags.SAPLINGS) || item.getBlock() instanceof net.minecraft.world.level.block.SaplingBlock);
    }
    static boolean enabled(ServerLevel level,Villager v) {
        var shift=WorkData.get(level.getServer()).shifts.get(v.getUUID());
        return shift!=null && shift.replant;
    }
    static boolean inside(BlockPos pos,BlockPos lo,BlockPos hi) {
        return lo!=null && hi!=null && pos.getX()>=lo.getX() && pos.getX()<=hi.getX() && pos.getY()>=lo.getY()
                && pos.getY()<=hi.getY() && pos.getZ()>=lo.getZ() && pos.getZ()<=hi.getZ();
    }
    private static boolean trunk(BlockState state,Block log) {
        return state.is(log) && state.hasProperty(RotatedPillarBlock.AXIS) && state.getValue(RotatedPillarBlock.AXIS)==Direction.Axis.Y;
    }
    static BlockPos find(ServerLevel level,BlockPos min,BlockPos max,Villager v) {
        return ForestSearch.find(level,v,min,max,false);
    }
    // Beyond the canopy, find the first natural leaf on an otherwise clear line to the trunk.
    static BlockPos workFace(Villager v,BlockPos root,Vec3 eye) {
        var level=(ServerLevel)v.level();
        var shift=WorkData.get(level.getServer()).shifts.get(v.getUUID());
        double x=net.minecraft.util.Mth.clamp(eye.x,root.getX()+.02,root.getX()+.98);
        double z=net.minecraft.util.Mth.clamp(eye.z,root.getZ()+.02,root.getZ()+.98);
        var end=new Vec3(x,root.getY()+.5,z);
        if(eye.distanceToSqr(end)>4.5*4.5) return null;
        var shape=net.minecraft.world.level.ClipContext.Block.COLLIDER;
        var fluid=net.minecraft.world.level.ClipContext.Fluid.NONE;
        var ray=new net.minecraft.world.level.ClipContext(eye,end,shape,fluid,v);
        var first=level.clip(ray);
        if(first.getType()!=net.minecraft.world.phys.HitResult.Type.BLOCK) return null;
        var hit=first.getBlockPos();
        if(root.equals(hit)) return root;
        if(shift==null || shift.lo==null || shift.hi==null) return null;
        var floor=ForestFloor.forAction(shift,shift.lo,shift.hi);
        var lo=floor==null?shift.lo:floor.scanLo;
        var hi=floor==null?shift.hi:floor.scanHi;
        var wood=level.getBlockState(root).getBlock();
        var clear=new net.minecraft.world.level.ClipContext(eye,end,shape,fluid,v) {
            @Override public net.minecraft.world.phys.shapes.VoxelShape getBlockShape(BlockState state,net.minecraft.world.level.BlockGetter world,BlockPos pos) {
                if(inside(pos,lo,hi) && state.hasProperty(LeavesBlock.PERSISTENT) && !state.getValue(LeavesBlock.PERSISTENT)
                        && matchingLeaf(level,wood,state)) return net.minecraft.world.phys.shapes.Shapes.empty();
                return super.getBlockShape(state,world,pos);
            }
        };
        var behind=level.clip(clear);
        return behind.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK && behind.getBlockPos().equals(root)?hit:null;
    }
    static boolean planApproach(ServerLevel level,Villager v,BlockPos root) {
        return WorkApproach.next(level,v,root,true)!=null;
    }
    static BlockPos approach(ServerLevel level,Villager v,BlockPos root) {
        return WorkApproach.next(level,v,root,true);
    }
    static boolean cut(ServerLevel level,Villager v,BlockPos target,BlockState log,BlockPos min,BlockPos max) {
        // Always re-check the live target at the actual stroke, including when automatic planting is off.
        if(!level.hasChunkAt(target) || !level.getBlockState(target).is(log.getBlock())) return false;
        var floor=ForestFloor.forAction(WorkData.get(level.getServer()).shifts.get(v.getUUID()),min,max);
        if(floor!=null) {min=floor.scanLo;max=floor.scanHi;}
        BlockPos top=TreeSafety.nextCut(level,target,log,min,max,floor);
        if(top==null) return false;
        if(!enabled(level,v)) return level.destroyBlock(top,false,v);
        WorkData data=WorkData.get(level.getServer());
        WorkData.Shift shift=data.shifts.get(v.getUUID());
        // Record support before breaking; leaf distance updates on subsequent world ticks.
        var species=TreeOrigins.get(level).species(top);
        Set<BlockPos> leaves=supportedLeaves(level,top,log.getBlock(),species);
        if(!level.destroyBlock(top,false,v)) return false;
        // The tree settles one original piece per swing while the worker can still reach its foot.
        if(!target.equals(top)) level.levelEvent(2001,target,Block.getId(log));
        long now=level.getGameTime();
        shift.cutLeaves.entrySet().removeIf(e->now-e.getValue()>72000L);
        for(BlockPos leaf:leaves) shift.cutLeaves.put(leaf,now);
        Block plant=species!=null?species.sapling():SAPLINGS.get(log.getBlock());
        if(plant==null) plant=TreeFamilies.sapling(log.getBlock());
        if(target.equals(top) && plant!=null && trunk(log,log.getBlock()) && plant.defaultBlockState().canSurvive(level,target))
            shift.stumps.put(target.immutable(),BuiltInRegistries.BLOCK.getKey(plant).toString());
        data.setDirty();
        return true;
    }
    static boolean matchingLeaf(ServerLevel level,Block log,BlockState leaf) {
        var l=leaf.getBlock();
        if(log==Blocks.OAK_LOG) return l==Blocks.OAK_LEAVES || l==Blocks.AZALEA_LEAVES || l==Blocks.FLOWERING_AZALEA_LEAVES;
        if(log==Blocks.SPRUCE_LOG) return l==Blocks.SPRUCE_LEAVES;
        if(log==Blocks.BIRCH_LOG) return l==Blocks.BIRCH_LEAVES;
        if(log==Blocks.JUNGLE_LOG) return l==Blocks.JUNGLE_LEAVES;
        if(log==Blocks.ACACIA_LOG) return l==Blocks.ACACIA_LEAVES;
        if(log==Blocks.DARK_OAK_LOG) return l==Blocks.DARK_OAK_LEAVES;
        if(log==Blocks.CHERRY_LOG) return l==Blocks.CHERRY_LEAVES;
        if(log==Blocks.MANGROVE_LOG) return l==Blocks.MANGROVE_LEAVES;
        return TreeFamilies.matchingLeaf(level,log,l);
    }
    private static Set<BlockPos> supportedLeaves(ServerLevel level,BlockPos log,Block wood,TreeOrigins.Species species) {
        Set<BlockPos> leaves=new HashSet<>();
        var queue=new ArrayDeque<BlockPos>();
        queue.add(log);
        for(int distance=1;distance<=6 && !queue.isEmpty();distance++) {
            int count=queue.size();
            for(int i=0;i<count;i++) {
                BlockPos parent=queue.removeFirst();
                for(Direction side:Direction.values()) {
                    BlockPos p=parent.relative(side);
                    if(!level.hasChunkAt(p) || leaves.contains(p)) continue;
                    var leaf=level.getBlockState(p);
                    if(!leaf.hasProperty(LeavesBlock.DISTANCE) || !leaf.hasProperty(LeavesBlock.PERSISTENT)
                            || leaf.getValue(LeavesBlock.PERSISTENT) || leaf.getValue(LeavesBlock.DISTANCE)!=distance) continue;
                    if(species!=null && !species.leaves().isEmpty() ? !species.leaves().contains(leaf.getBlock()) : !matchingLeaf(level,wood,leaf)) continue;
                    leaves.add(p);queue.addLast(p);
                }
            }
        }
        return leaves;
    }

    // The caller surrounds exactly one vanilla natural decay, including a hanging propagule
    // released below a mangrove leaf. No loot chances are replaced and drops remain player-pickable.
    public static void beforeDecay(ServerLevel level,BlockPos pos,BlockState state) {
        if(state.getValue(LeavesBlock.PERSISTENT) || state.getValue(LeavesBlock.DISTANCE)!=7) return;
        WorkData data=WorkData.get(level.getServer());
        String dim=level.dimension().location().toString();
        UUID owner=null;
        long newest=Long.MIN_VALUE;
        for(var e:data.shifts.entrySet()) {
            WorkData.Shift s=e.getValue();
            if(!s.dimension.equals(dim)) continue;
            Long marked=s.cutLeaves.remove(pos);
            if(marked==null) continue;
            data.setDirty();
            if(s.replant && s.role.equals("lumberjack")
                    && marked>newest && level.getGameTime()-marked<=72000L) {owner=e.getKey();newest=marked;}
        }
        if(owner==null) return;
        AABB cell=new AABB(pos);
        if(state.is(Blocks.MANGROVE_LEAVES) && level.getBlockState(pos.below()).is(Blocks.MANGROVE_PROPAGULE)) cell=cell.expandTowards(0,-1,0);
        decays.computeIfAbsent(level,k->new HashMap<>()).put(pos.immutable(),new Decay(owner,cell,new HashSet<>(level.getEntitiesOfClass(ItemEntity.class,cell))));
    }
    public static void afterDecay(ServerLevel level,BlockPos pos) {
        var active=decays.get(level);
        if(active==null) return;
        Decay harvest=active.remove(pos);
        if(harvest==null) return;
        var data=WorkData.get(level.getServer());
        var shift=data.shifts.get(harvest.owner);
        if(shift==null) return;
        for(ItemEntity drop:level.getEntitiesOfClass(ItemEntity.class,harvest.cells,e->!harvest.existing.contains(e) && isSapling(e.getItem()))) {
            drop.addTag("belediye_fidan_"+harvest.owner);
            shift.fallenSaplings.put(drop.getUUID(),level.getGameTime());data.setDirty();
        }
    }
    static void unreachable(Villager v,BlockPos target) {
        if(target!=null) missed.computeIfAbsent(v,k->new HashMap<>()).put(target.immutable(),v.level().getGameTime()+600);
    }
    static Map<BlockPos,Long> missedSites(ServerLevel level,Villager v) {
        var sites=missed.get(v);
        if(sites==null) return Map.of();
        sites.values().removeIf(time->time<=level.getGameTime());
        return sites;
    }
    public static boolean compatibleDrops(ItemEntity left,ItemEntity right) {
        if(!isSapling(left.getItem()) || !isSapling(right.getItem())) return true;
        return java.util.Objects.equals(ownerTag(left),ownerTag(right));
    }
    private static String ownerTag(ItemEntity drop) {
        for(String tag:drop.getTags()) if(tag.startsWith("belediye_fidan_")) return tag;
        return null;
    }
    private static boolean canTake(Villager v,ItemEntity drop) {
        return drop.isAlive() && !drop.hasPickUpDelay() && v.getInventory().canAddItem(drop.getItem());
    }
    private static List<ItemEntity> drops(ServerLevel level,Villager v,BlockPos lo,BlockPos hi,AABB area) {
        var shift=WorkData.get(level.getServer()).shifts.get(v.getUUID());
        if(shift==null) return List.of();
        var floor=ForestFloor.forSearch(level,shift,lo,hi);
        BlockPos low=floor==null?lo:floor.scanLo, high=floor==null?hi:floor.scanHi;
        String owner="belediye_fidan_"+v.getStringUUID();
        return level.getEntitiesOfClass(ItemEntity.class,area,e->{
            if(!canTake(v,e)) return false;
            boolean inPlot=inside(e.blockPosition(),low,high);
            if(e.getItem().is(Items.APPLE)) return inPlot;
            if(!shift.replant || !isSapling(e.getItem())) return false;
            String tag=ownerTag(e);
            if(tag==null) return inPlot && (e.getItem().is(Items.OAK_SAPLING)
                    || shift.stumps.containsValue(BuiltInRegistries.BLOCK.getKey(((BlockItem)e.getItem().getItem()).getBlock()).toString()));
            return owner.equals(tag) && (inPlot || shift.fallenSaplings.containsKey(e.getUUID()));
        });
    }
    static boolean collectDrops(ServerLevel level,Villager v,BlockPos lo,BlockPos hi) {
        if(lo==null || hi==null) return false;
        boolean collected=false;
        for(ItemEntity drop:drops(level,v,lo,hi,v.getBoundingBox().inflate(1.5,.75,1.5))) {
            if(LaborService.canWorkFrom(v,drop.blockPosition(),v.position(),v.getEyePosition()) && take(v,drop)) collected=true;
        }
        return collected;
    }
    private static boolean take(Villager v,ItemEntity drop) {
        ItemStack held=drop.getItem(),remaining=v.getInventory().addItem(held.copy());
        if(remaining.getCount()==held.getCount()) return false;
        if(remaining.isEmpty()) {
            var data=WorkData.get(((ServerLevel)v.level()).getServer());
            var shift=data.shifts.get(v.getUUID());
            if(shift!=null && shift.fallenSaplings.remove(drop.getUUID())!=null) data.setDirty();
            drop.discard();
        } else drop.setItem(remaining);
        return true;
    }
    static BlockPos findPickup(ServerLevel level,Villager v,BlockPos lo,BlockPos hi) {
        if(lo==null || hi==null) return null;
        var avoid=missedSites(level,v);
        var data=WorkData.get(level.getServer());
        var shift=data.shifts.get(v.getUUID());
        if(shift==null) return null;
        var floor=ForestFloor.forSearch(level,shift,lo,hi);
        var plot=new AABB(floor==null?lo:floor.scanLo,(floor==null?hi:floor.scanHi).offset(1,1,1));
        var tracked=shift.fallenSaplings;
        if(tracked.values().removeIf(time->level.getGameTime()-time>72000L)) data.setDirty();
        // A branch can overhang the boundary. Look up its actual drops without scanning neighbouring chunks.
        var outside=tracked.keySet().stream().map(level::getEntity).filter(e->e instanceof ItemEntity)
                .map(e->(ItemEntity)e).filter(e->!plot.contains(e.position()) && shift.replant && isSapling(e.getItem()) && canTake(v,e));
        return java.util.stream.Stream.concat(drops(level,v,lo,hi,plot).stream(),outside)
                .filter(e->!avoid.containsKey(e.blockPosition()))
                .min(java.util.Comparator.comparingDouble(v::distanceToSqr)).map(ItemEntity::blockPosition).orElse(null);
    }

    static boolean takeAt(ServerLevel level,Villager v,BlockPos lo,BlockPos hi,BlockPos target) {
        boolean picked=false;
        for(var drop:drops(level,v,lo,hi,new AABB(target)))
            if(target.equals(drop.blockPosition()) && take(v,drop)) picked=true;
        if(picked) v.swing(InteractionHand.MAIN_HAND,true);
        return picked;
    }
    static boolean pickupAt(ServerLevel level,Villager v,BlockPos lo,BlockPos hi,BlockPos target) {
        return !drops(level,v,lo,hi,new AABB(target)).isEmpty();
    }

    // Fallen saplings are tried first. Only fetch stock for a recorded, still plantable stump.
    static boolean restock(ServerLevel level,Villager v,WorkData.Shift shift) {
        if(!shift.replant || shift.stumps.isEmpty() || shift.unloading || !shift.cargo.isEmpty()
                || LaborService.full(v.getInventory())) return false;
        var avoid=missedSites(level,v);
        var needed=new HashMap<Block,Integer>();
        var floor=ForestFloor.forAction(shift,shift.lo,shift.hi);
        var lo=floor==null?shift.lo:floor.scanLo;
        var hi=floor==null?shift.hi:floor.scanHi;
        // Advance to the next batch only when this one needs no obtainable supplies.
        // A worker walking to a chest must keep the same batch until arrival or timeout.
        var previous=checkedStumps.get(v);
        var cursor=previous==null?shift.stumps.firstEntry():shift.stumps.higherEntry(previous);
        if(cursor==null) cursor=shift.stumps.firstEntry();
        BlockPos last=null;
        for(int checked=0;checked<32 && cursor!=null;checked++) {
            var stump=cursor;
            var pos=stump.getKey();
            last=pos;
            cursor=shift.stumps.higherEntry(pos);
            if(!inside(pos,lo,hi) || avoid.containsKey(pos) || !level.hasChunkAt(pos)
                    || floor!=null && !floor.live(level,pos)) continue;
            var id=net.minecraft.resources.ResourceLocation.tryParse(stump.getValue());
            if(id==null) continue;
            var plant=BuiltInRegistries.BLOCK.get(id);
            if(!canPlant(level,plant,pos) || plant==Blocks.DARK_OAK_SAPLING && darkOakGroup(level,pos,lo,hi,floor)<0) continue;
            needed.merge(plant,1,Integer::sum);
        }
        if(needed.isEmpty()) {
            checkedStumps.put(v,last);
            supplyWalks.remove(v);
            return false;
        }
        long now=level.getGameTime();
        int paths=0;
        for(var pos:PersonalDepots.positions(level,v)) {
            if(!level.hasChunkAt(pos) || avoid.containsKey(pos)) continue;
            var chest=PersonalDepots.container(level,v,pos);
            if(chest==null) continue;
            for(int slot=0;slot<chest.getContainerSize();slot++) {
                var stack=chest.getItem(slot);
                if(!isSapling(stack) || stack.hasTag() || !v.getInventory().canAddItem(stack)) continue;
                int count=needed.getOrDefault(((BlockItem)stack.getItem()).getBlock(),0);
                if(count==0) continue;
                if(LaborService.canWorkFrom(v,pos,v.position(),v.getEyePosition())) {
                    var taken=chest.removeItem(slot,Math.min(count,stack.getCount()));
                    if(taken.isEmpty()) break;
                    var left=v.getInventory().addItem(taken);
                    if(!left.isEmpty()) {
                        if(chest.getItem(slot).isEmpty()) chest.setItem(slot,left);
                        else chest.getItem(slot).grow(left.getCount());
                    }
                    chest.setChanged();
                    supplyWalks.remove(v);
                    v.swing(InteractionHand.MAIN_HAND,true);
                    shift.status="Eksik fidanları sandıktan aldı.";
                } else {
                    if(++paths>2) return false;
                    var step=FishingRoute.depotStep(level,v,pos);
                    var walk=supplyWalks.get(v);
                    if(step==null || walk!=null && walk.chest.equals(pos)
                            && (now>=walk.started+1200 || walk.waypoint.equals(step) && now>=walk.deadline)) {
                        unreachable(v,pos);
                        supplyWalks.remove(v);
                        break;
                    }
                    if(walk==null || !walk.chest.equals(pos)) walk=new SupplyWalk(pos,step,now+200,now);
                    else if(!walk.waypoint.equals(step)) walk=new SupplyWalk(pos,step,now+200,walk.started);
                    supplyWalks.put(v,walk);
                    JobOperations.walkForWork(v,new net.minecraft.world.entity.ai.memory.WalkTarget(step,.62F,0),20);
                    shift.status="Eksik fidanları almak için sandığa gidiyor ("+pos.toShortString()+").";
                }
                shift.tendingSaplings=true;
                shift.collectingForestDrop=false;
                shift.activity="working";
                return true;
            }
        }
        checkedStumps.put(v,last);
        supplyWalks.remove(v);
        return false;
    }

    static boolean plantingSurface(BlockState state) {
        return state.isAir() || state.is(Blocks.GRASS) || state.is(Blocks.FERN)
                || (state.is(Blocks.TALL_GRASS) || state.is(Blocks.LARGE_FERN)) && state.getValue(DoublePlantBlock.HALF)==DoubleBlockHalf.LOWER;
    }
    private static boolean canPlant(ServerLevel level,Block plant,BlockPos p) {
        if(!level.hasChunkAt(p)) return false;
        var surface=level.getBlockState(p);
        var above=level.getBlockState(p.above());
        return plantingSurface(surface) && plant.defaultBlockState().canSurvive(level,p)
                && (above.isAir() || above.is(BlockTags.LEAVES)
                || (surface.is(Blocks.TALL_GRASS) || surface.is(Blocks.LARGE_FERN)) && above.is(surface.getBlock())
                && above.getValue(DoublePlantBlock.HALF)==DoubleBlockHalf.UPPER);
    }
    private static int darkOakGroup(ServerLevel level,BlockPos p,BlockPos lo,BlockPos hi,ForestFloor floor) {
        int best=-1;
        for(int x=-1;x<=0;x++) for(int z=-1;z<=0;z++) {
            BlockPos corner=p.offset(x,0,z),last=corner.offset(1,0,1);
            if(!inside(corner,lo,hi) || !inside(last,lo,hi)) continue;
            int planted=0;
            for(BlockPos spot:BlockPos.betweenClosed(corner,last)) {
                if(!level.hasChunkAt(spot) || floor!=null && !floor.live(level,spot)) {planted=-1;break;}
                if(level.getBlockState(spot).is(Blocks.DARK_OAK_SAPLING)) planted++;
                else if(!canPlant(level,Blocks.DARK_OAK_SAPLING,spot)) {planted=-1;break;}
            }
            best=Math.max(best,planted);
        }
        return best;
    }
    private static int plantingSide(TreeFamilies.Space space,Block plant,Villager worker) {
        int side=space.group();
        if((plant==Blocks.SPRUCE_SAPLING || plant==Blocks.JUNGLE_SAPLING)
                && worker.getInventory().countItem(plant.asItem())<side*side) return 1;
        return side;
    }
    private static int spacing(TreeFamilies.Space space) {return 2*space.radius()+space.group()+1;}
    private static boolean spareSite(ServerLevel level,Villager worker,Block plant,BlockPos p,BlockPos lo,BlockPos hi,ForestFloor floor,boolean flexible) {
        if(!TreeFamilies.knownSpace(level,plant)) return false;
        var space=TreeFamilies.space(level,plant);
        if(space.radius()>31 || space.group()>8 || space.height()>level.getMaxBuildHeight()-p.getY()) return false;
        int step=spacing(space),dx=Math.floorMod(p.getX()-lo.getX(),step),dz=Math.floorMod(p.getZ()-lo.getZ(),step);
        int size=plantingSide(space,plant,worker);
        boolean gradual=plant==Blocks.DARK_OAK_SAPLING;
        if(!flexible && (dx>=(gradual?size:1) || dz>=(gradual?size:1))) return false;
        if(!gradual && worker.getInventory().countItem(plant.asItem())<size*size) return false;
        if(flexible && gradual) {
            for(int x=0;x<size;x++) for(int z=0;z<size;z++)
                if(spareAtCorner(level,plant,p.offset(-x,0,-z),lo,hi,floor,space,size,gradual,flexible)) return true;
            return false;
        }
        return spareAtCorner(level,plant,flexible?p:p.offset(-dx,0,-dz),lo,hi,floor,space,size,gradual,flexible);
    }
    private static boolean spareAtCorner(ServerLevel level,Block plant,BlockPos corner,BlockPos lo,BlockPos hi,ForestFloor floor,
                                         TreeFamilies.Space space,int size,boolean gradual,boolean flexible) {
        BlockPos p=corner;
        var end=corner.offset(size-1,0,size-1);
        int r=space.radius(), range=Math.min(63,r+TreeFamilies.largestRadius(level));
        if(!inside(corner,lo,hi) || !inside(end,lo,hi)) return false;
        for(var foot:BlockPos.betweenClosed(corner,end)) {
            if(!level.hasChunkAt(foot) || floor!=null && !floor.live(level,foot)) return false;
            if(!(gradual && level.getBlockState(foot).is(plant)) && !canPlant(level,plant,foot)) return false;
        }
        var cell=new BlockPos.MutableBlockPos();
        for(int x=corner.getX()-range;x<=end.getX()+range;x++) for(int z=corner.getZ()-range;z<=end.getZ()+range;z++) {
            int distance=Math.max(Math.max(corner.getX()-x,x-end.getX()),Math.max(corner.getZ()-z,z-end.getZ()));
            cell.set(x,p.getY(),z);
            if(!level.hasChunkAt(cell)) {if(distance<=r) return false;continue;}
            int bottom=p.getY()-2,top=Math.min(p.getY()+space.height(),level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE,x,z)-1);
            for(int y=bottom;y<=top;y++) {
                cell.set(x,y,z);
                var state=level.getBlockState(cell);
                if(state.isAir() || gradual && y==p.getY() && distance<=0 && state.is(plant)) continue;
                if(state.is(BlockTags.SAPLINGS) || state.getBlock() instanceof net.minecraft.world.level.block.SaplingBlock) {
                    int other=TreeFamilies.space(level,state.getBlock()).radius();
                    // Ordinary oaks can grow with overlapping outer leaves. Keep a full crown radius
                    // between their trunks in the fallback pass; retain declared envelopes for mod trees.
                    int separation=flexible && plant==Blocks.OAK_SAPLING && state.is(Blocks.OAK_SAPLING)
                            ?Math.max(r,other):r+other;
                    if(distance<=separation) return false;
                }
                if(distance>r) continue;
                // Check the growing trunk at its foot and the canopy above it. Underground ores,
                // low vegetation and a path under the edge of the future canopy do not block growth.
                if(y<p.getY()-1) continue;
                if(state.is(Blocks.DIRT_PATH) || state.is(Blocks.FARMLAND)) {
                    if(distance<=1 || y>=p.getY()+2) return false;
                    continue;
                }
                if(y==p.getY()-1) {
                    if(distance<=1 && !state.canBeReplaced() && !ForestFloor.ground(level,cell)
                            && !state.is(BlockTags.BASE_STONE_OVERWORLD)) return false;
                    continue;
                }
                if(distance>0 && y<=p.getY()+1 && (ForestFloor.ground(level,cell)
                        || state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.FLOWERS))) continue;
                if(distance>0 && state.getBlock() instanceof LeavesBlock && !state.getValue(LeavesBlock.PERSISTENT)
                        && state.getValue(LeavesBlock.DISTANCE)==7) continue;
                if(state.hasBlockEntity() || !state.canBeReplaced() || state.is(BlockTags.LEAVES)) return false;
            }
        }
        return true;
    }
    record Seed(int slot,Block block,String id) {}
    record Planting(BlockPos pos,int slot,int rank,double distance) {
        boolean betterThan(Planting other) {return other==null || rank>other.rank || rank==other.rank && distance<other.distance;}
    }
    static List<Seed> seeds(Villager v) {
        var seeds=new java.util.ArrayList<Seed>();
        Set<Block> tried=new HashSet<>();
        for(int slot=0;slot<v.getInventory().getContainerSize();slot++) {
            ItemStack stack=v.getInventory().getItem(slot);
            if(!isSapling(stack)) continue;
            Block plant=((BlockItem)stack.getItem()).getBlock();
            if(tried.add(plant)) seeds.add(new Seed(slot,plant,BuiltInRegistries.BLOCK.getKey(plant).toString()));
        }
        return seeds;
    }
    static Planting chooseAt(ServerLevel level,Villager v,BlockPos lo,BlockPos hi,BlockPos pos,List<Seed> seeds,
                             WorkData.Shift shift,Map<BlockPos,Long> avoid,boolean flexible) {
        var floor=ForestFloor.forAction(shift,lo,hi);
        if(floor!=null) {
            if(!floor.live(level,pos)) return null;
            lo=floor.scanLo;hi=floor.scanHi;
        }
        if(shift==null || avoid.containsKey(pos) || !inside(pos,lo,hi)) return null;
        Planting best=null;
        for(Seed seed:seeds) {
            Block plant=seed.block;
            if(!canPlant(level,plant,pos)) continue;
            String stump=shift.stumps.get(pos);
            boolean matches=seed.id.equals(stump) || (plant==Blocks.AZALEA || plant==Blocks.FLOWERING_AZALEA) && "minecraft:oak_sapling".equals(stump);
            if(!matches && (stump!=null || !spareSite(level,v,plant,pos,lo,hi,floor,flexible))) continue;
            int rank=matches?100:2;
            if(plant==Blocks.DARK_OAK_SAPLING) {
                int adjacent=darkOakGroup(level,pos,lo,hi,floor);
                if(adjacent<0) continue;
                rank+=adjacent*10;
            }
            Planting candidate=new Planting(pos.immutable(),seed.slot,rank,v.distanceToSqr(Vec3.atCenterOf(pos)));
            if(candidate.betterThan(best)) best=candidate;
        }
        return best;
    }
    static BlockPos findPlanting(ServerLevel level,Villager v,BlockPos lo,BlockPos hi) {
        return ForestSearch.find(level,v,lo,hi,true);
    }
    static boolean performSaplingTask(ServerLevel level,Villager v,BlockPos lo,BlockPos hi,BlockPos target) {
        if(v.distanceToSqr(Vec3.atCenterOf(target))>9 || !v.isAlive()) return false;
        Planting plant=chooseAt(level,v,lo,hi,target,seeds(v),WorkData.get(level.getServer()).shifts.get(v.getUUID()),missedSites(level,v),true);
        if(plant==null) return false;
        var stack=v.getInventory().getItem(plant.slot);
        BlockState sapling=((BlockItem)stack.getItem()).getBlock().defaultBlockState();
        if(!level.setBlockAndUpdate(target,sapling)) return false;
        var data=WorkData.get(level.getServer());
        var shift=data.shifts.get(v.getUUID());
        Block kind=sapling.getBlock();
        int side=shift.stumps.containsKey(target) || kind==Blocks.DARK_OAK_SAPLING?1:plantingSide(TreeFamilies.space(level,kind),kind,v);
        int used=1;
        for(int x=0;x<side;x++) for(int z=0;z<side;z++) {
            if(x==0 && z==0) continue;
            var foot=target.offset(x,0,z);
            if(canPlant(level,kind,foot) && level.setBlockAndUpdate(foot,sapling)) used++;
        }
        for(int i=0;i<v.getInventory().getContainerSize() && used>0;i++) {
            var stock=v.getInventory().getItem(i);
            if(stock.is(kind.asItem())) {int n=Math.min(used,stock.getCount());stock.shrink(n);used-=n;}
        }
        v.getInventory().setChanged();
        v.getLookControl().setLookAt(Vec3.atCenterOf(target));v.swing(InteractionHand.MAIN_HAND,true);
        shift.stumps.remove(target);
        data.setDirty();
        return true;
    }
}
