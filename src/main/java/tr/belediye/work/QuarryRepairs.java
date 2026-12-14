package tr.belediye.work;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import tr.belediye.core.VillageService;

/** Small, local repairs. Never excavate, replace a solid block, or create material. */
final class QuarryRepairs {
    private QuarryRepairs() {}
    private record Support(BlockPos pos,BlockPos face,long until) {}
    private static final Map<Villager,Support> supports=new WeakHashMap<>();
    private static final class Walk {
        final Set<BlockPos> visited=new HashSet<>();
        long lastProgress, retryAfter;
    }
    private static final Map<Villager,Map<BlockPos,Walk>> walks=new WeakHashMap<>();

    // A path to the right block may still bounce between two occupied landings.
    // Give another approach or another face a chance after six seconds without progress.
    static boolean canApproach(Villager v,BlockPos goal,long now) {
        var attempts=walks.computeIfAbsent(v,k->new HashMap<>());
        attempts.values().removeIf(a->now>=a.retryAfter && now-a.lastProgress>200);
        var walk=attempts.computeIfAbsent(goal,k->new Walk());
        if(walk.retryAfter>now) return false;
        if(walk.visited.add(v.blockPosition())) walk.lastProgress=now;
        if(now-walk.lastProgress<120 && walk.visited.size()<=384) return true;
        walk.retryAfter=now+200;
        walk.visited.clear();
        JobOperations.releaseFocus(v);
        return false;
    }

    static void arrived(Villager v,BlockPos goal) {
        var attempts=walks.get(v);
        if(attempts!=null) attempts.remove(goal);
    }

    static boolean protectedStep(ServerLevel l,Villager v,BlockPos pos) {
        var support=supports.get(v);
        return support!=null && support.pos.equals(pos) && l.getGameTime()<support.until
                && l.hasChunkAt(support.face) && Quarry.natural(l.getBlockState(support.face));
    }

    private static boolean inside(ServerLevel l,WorkData.Shift s,BlockPos pos) {
        return s!=null && s.lo!=null && s.hi!=null && !l.isOutsideBuildHeight(pos) && l.hasChunkAt(pos)
                && pos.getY()<=s.hi.getY() && pos.getX()>=s.lo.getX() && pos.getX()<=s.hi.getX()
                && pos.getZ()>=s.lo.getZ() && pos.getZ()<=s.hi.getZ();
    }

    private static boolean free(ServerLevel l,Villager worker,BlockPos pos) {
        var box=new AABB(pos);
        return !box.intersects(worker.getBoundingBox()) && l.getEntities(worker,box,e->e.isAlive() && !e.isSpectator()).isEmpty();
    }

    private static void working(WorkData.Shift s,String text,BlockPos pos) {
        s.activity="working";
        s.stairNotice=text+" ("+pos.toShortString()+")";
    }

    private static boolean place(ServerLevel l,Villager v,WorkData.Shift s,BlockPos pos,ItemStack material,String job) {
        if(v.isInLava() || v.isInWater() || !MiningFooting.ready(l,v,pos) || !free(l,v,pos)) return false;
        var replacement=((BlockItem)material.getItem()).getBlock().defaultBlockState();
        if(!l.setBlockAndUpdate(pos,replacement)) return false;
        material.shrink(1);
        arrived(v,pos);
        s.extraStepStock.removeIf(ItemStack::isEmpty);
        v.getInventory().setChanged();
        WorkData.get(l.getServer()).setDirty();
        v.getLookControl().setLookAt(Vec3.atCenterOf(pos));
        v.swing(InteractionHand.MAIN_HAND);
        working(s,job,pos);
        VillageService.recordCompletedJob(l,v,s.stairNotice);
        return true;
    }

    // Join a reachable landing to the face by a single step. Standard perimeter
    // stairs handle longer descents. Never rely on the block that will be mined.
    static boolean bridge(ServerLevel l,Villager v,WorkData.Shift s,BlockPos target) {
        if(!inside(l,s,target) || !Quarry.natural(l.getBlockState(target)) || v.blockPosition().distSqr(target)>100) return false;
        var material=QuarryStairs.cheapest(s,v,true);
        if(material.isEmpty()) return false;
        for(var d:Direction.Plane.HORIZONTAL) {
            var feet=target.relative(d);
            var pos=feet.below();
            if(!inside(l,s,pos) || !l.isEmptyBlock(pos) || !l.isEmptyBlock(feet) || !l.isEmptyBlock(feet.above())
                    || !free(l,v,pos) || !dry(l,pos) || !dry(l,feet)) continue;
            var center=Vec3.atBottomCenterOf(feet);
            if(!LaborService.canWorkFrom(v,target,center,center.add(0,v.getEyeHeight(),0))) continue;
            var landings=approaches(l,v,pos);
            landings.removeIf(p->p.getY()<feet.getY()-1 || p.getY()>feet.getY()+1
                    || p.getX()==target.getX() && p.getZ()==target.getZ());
            var route=FishingRoute.plan(l,v,landings);
            if(route==null || !QuarryStairs.exitFrom(l,v,route.destination(),target,s.lo,s.hi)) continue;
            if(!landings.contains(v.blockPosition())) {
                if(!canApproach(v,pos,l.getGameTime())) continue;
                JobOperations.walkToMiningSide(v,route.next(v));
                working(s,"Geçiş için basamak kuracağı yere gidiyor.",pos);
                return true;
            }
            if(place(l,v,s,pos,material,"Boşluğa bir geçiş basamağı yerleştirdi.")) {
                supports.put(v,new Support(pos,target,l.getGameTime()+400));
                return true;
            }
        }
        return false;
    }

    private static boolean dry(ServerLevel l,BlockPos p) {
        for(var d:Direction.values()) {
            var n=p.relative(d);
            if(!l.hasChunkAt(n) || !l.getFluidState(n).isEmpty() || l.getBlockState(n).hasBlockEntity()) return false;
        }
        return true;
    }

    private static Set<BlockPos> approaches(ServerLevel l,Villager v,BlockPos pos) {
        var feet=new HashSet<BlockPos>();
        for(var d:Direction.Plane.HORIZONTAL) for(int dy=0;dy<=2;dy++) {
            var p=pos.relative(d).above(dy);
            if(!MiningFooting.safe(l,p,pos)) continue;
            var center=Vec3.atBottomCenterOf(p);
            if(LaborService.canWorkFrom(v,pos,center,center.add(0,v.getEyeHeight(),0))) feet.add(p);
        }
        return feet;
    }

    static boolean seal(ServerLevel l,Villager v,WorkData.Shift s,BlockPos target) {
        if(!inside(l,s,target)) return false;
        BlockPos wet=target;
        if(l.getFluidState(target).isEmpty()) {
            if(!Quarry.natural(l.getBlockState(target))) return false;
            for(var d:Direction.values()) {
                var side=target.relative(d);
                if(!l.hasChunkAt(side)) return false;
                if(!l.getFluidState(side).isEmpty()) {wet=side;break;}
            }
        }
        boolean lava=l.getBlockState(wet).is(Blocks.LAVA);
        if(!lava && !l.getBlockState(wet).is(Blocks.WATER)) return false;
        var material=QuarryStairs.cheapest(s,v,!lava);
        if(material.isEmpty()) return false;
        var sources=pocket(l,s,wet,lava);
        if(sources.isEmpty()) return false;
        sources.sort(Comparator.comparingDouble(v.blockPosition()::distSqr));
        var options=new HashSet<BlockPos>();
        for(var source:sources) {
            if(!free(l,v,source)) continue;
            var feet=approaches(l,v,source);
            if(feet.contains(v.blockPosition()) && place(l,v,s,source,material,
                    lava?"Küçük lav birikintisinin kaynağını kapattı.":"Su birikintisinin kaynağını kapattı.")) {
                arrived(v,wet);
                Quarry.afterRepair(v);
                return true;
            }
            options.addAll(feet);
        }
        options.remove(v.blockPosition());
        var route=FishingRoute.plan(l,v,options);
        if(route==null || !canApproach(v,wet,l.getGameTime())) return false;
        JobOperations.walkToMiningSide(v,route.next(v));
        working(s,lava?"Lav kaynağını kapatmak için kuru zemine gidiyor.":"Su kaynağını kapatmaya gidiyor.",wet);
        return true;
    }

    // Flood-fill only a pocket enclosed by natural ground. Unknown edges, fluid
    // mixtures, flowing outlets, irrigation and waterlogged blocks are off limits.
    private static List<BlockPos> pocket(ServerLevel l,WorkData.Shift s,BlockPos wet,boolean lava) {
        var fluid=lava?Blocks.LAVA:Blocks.WATER;
        var cells=new ArrayList<BlockPos>();
        var sources=new ArrayList<BlockPos>();
        cells.add(wet);
        for(int i=0;i<cells.size();i++) {
            var p=cells.get(i);
            if(!inside(l,s,p) || !l.getBlockState(p).is(fluid)) return List.of();
            if(l.getFluidState(p).isSource()) sources.add(p);
            for(var d:Direction.values()) {
                var n=p.relative(d);
                if(!l.hasChunkAt(n)) return List.of();
                var state=l.getBlockState(n);
                if(state.is(fluid)) {
                    if(!cells.contains(n)) cells.add(n);
                    if(cells.size()>(lava?4:12)) return List.of();
                } else if(d==Direction.UP && state.isAir()) {
                    continue;
                } else if(!state.getFluidState().isEmpty() || state.getBlock() instanceof FallingBlock
                        || !Quarry.natural(state) && !state.is(Blocks.BEDROCK)) return List.of();
            }
        }
        if(!lava) for(var cell:cells) {
            for(var n:BlockPos.betweenClosed(cell.offset(-4,-1,-4),cell.offset(4,0,4))) {
                if(!l.hasChunkAt(n) || l.getBlockState(n).is(Blocks.FARMLAND)) return List.of();
            }
        }
        return sources;
    }
}
