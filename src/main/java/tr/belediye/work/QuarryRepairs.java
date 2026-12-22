package tr.belediye.work;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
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
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import tr.belediye.core.VillageService;

/** Small, local repairs. Never excavate, replace a solid block, or create material. */
final class QuarryRepairs {
    private QuarryRepairs() {}
    private static final int MAX_SPAN=4;
    private record Support(BlockPos face,long until) {}
    private static final Map<Villager,Map<BlockPos,Support>> supports=new WeakHashMap<>();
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
        var active=supports.get(v);
        var support=active==null?null:active.get(pos);
        return support!=null && l.getGameTime()<support.until
                && l.hasChunkAt(support.face) && Quarry.natural(l.getBlockState(support.face));
    }

    private static boolean inside(ServerLevel l,WorkData.Shift s,BlockPos pos) {
        return s!=null && s.lo!=null && s.hi!=null && !l.isOutsideBuildHeight(pos) && l.hasChunkAt(pos)
                && pos.getY()<=s.hi.getY() && pos.getX()>=s.lo.getX() && pos.getX()<=s.hi.getX()
                && pos.getZ()>=s.lo.getZ() && pos.getZ()<=s.hi.getZ();
    }

    static boolean free(ServerLevel l,Villager worker,BlockPos pos) {
        var box=new AABB(pos);
        return !box.intersects(worker.getBoundingBox()) && l.getEntities(worker,box,e->e.isAlive() && !e.isSpectator()).isEmpty();
    }
    static boolean canExtend(ServerLevel l,BlockPos pos) {
        if(!dry(l,pos) || !dry(l,pos.above())) return false;
        for(var d:Direction.Plane.HORIZONTAL) {
            var n=pos.relative(d);
            if(l.getBlockState(n).isFaceSturdy(l,n,d.getOpposite())) return true;
        }
        return false;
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

    // Search backwards from the work face. Lay just the first block from a real,
    // reachable landing, then verify the changed terrain again on the next pass.
    static boolean bridge(ServerLevel l,Villager v,WorkData.Shift s,BlockPos target) {
        if(!inside(l,s,target) || !Quarry.natural(l.getBlockState(target))) return false;
        var material=QuarryStairs.cheapest(s,v,true);
        if(material.isEmpty()) return false;
        var active=supports.computeIfAbsent(v,key->new HashMap<>());
        active.keySet().removeIf(p->!inside(l,s,p) || !Quarry.natural(l.getBlockState(p)));
        // Never build another bridge to recover a bridge. Released supports can
        // be dug normally, from the same landing used to place them.
        if(active.containsKey(target)) return false;
        int spent=0;
        for(var support:active.values()) if(support.face.equals(target)) spent++;
        int limit=Math.min(MAX_SPAN-spent,available(s,v));
        if(limit<=0) return false;
        var frontier=new LinkedHashSet<BlockPos>();
        for(int drop=0;drop<=2;drop++) for(var d:Direction.Plane.HORIZONTAL) {
            BlockPos feet=target.relative(d).below(drop);
            if(!spanCell(l,v,s,feet.below(),target)) continue;
            Vec3 center=Vec3.atBottomCenterOf(feet);
            if(LaborService.canWorkFrom(v,target,center,center.add(0,v.getEyeHeight(),0))) frontier.add(feet.below());
        }
        var visited=new HashSet<>(frontier);
        for(int distance=1;distance<=limit && !frontier.isEmpty();distance++) {
            var landings=new LinkedHashMap<BlockPos,BlockPos>();
            for(var pos:frontier) for(var p:approaches(l,v,pos)) {
                if(p.getX()==target.getX() && p.getZ()==target.getZ()) continue;
                // A one-block jump needs headroom above the lower of the two feet.
                if(p.getY()==pos.getY() && !l.isEmptyBlock(p.above(2))
                        || p.getY()==pos.getY()+2 && !l.isEmptyBlock(pos.above(3))) continue;
                landings.putIfAbsent(p,pos);
            }
            for(int attempt=0;attempt<3 && !landings.isEmpty();attempt++) {
                var route=FishingRoute.quarry(l,v,landings.keySet(),s.lo,s.hi);
                if(route==null) break;
                var landing=route.destination();
                var pos=landings.remove(landing);
                if(!QuarryStairs.exitFrom(l,v,landing,target,s.lo,s.hi)) continue;
                if(!landing.equals(v.blockPosition()) || !MiningFooting.ready(l,v,pos)) {
                    if(!canApproach(v,pos,l.getGameTime())) continue;
                    JobOperations.walkToMiningSide(v,route.next(v));
                    working(s,"Geçiş için basamak kuracağı yere gidiyor.",pos);
                    return true;
                }
                if(place(l,v,s,pos,material,"Boşluğa bir geçiş basamağı yerleştirdi.")) {
                    var lock=new Support(target,l.getGameTime()+600);
                    active.replaceAll((p,old)->old.face.equals(target)?lock:old);
                    active.put(pos,lock);
                    return true;
                }
            }
            if(distance==limit) break;
            var next=new LinkedHashSet<BlockPos>();
            for(var pos:frontier) for(var d:Direction.Plane.HORIZONTAL) {
                var p=pos.relative(d);
                if(visited.add(p) && spanCell(l,v,s,p,target)) next.add(p);
            }
            frontier=next;
        }
        return false;
    }

    private static int available(WorkData.Shift s,Villager v) {
        int count=s.stepStock.getCount();
        for(var stack:s.extraStepStock) count+=stack.getCount();
        var bag=v.getInventory();
        for(int i=0;i<bag.getContainerSize() && count<MAX_SPAN;i++) {
            var item=bag.getItem(i);
            if(QuarryStairs.stone(item) || item.is(Items.DIRT) && !item.hasTag()) count+=item.getCount();
        }
        return count;
    }

    private static boolean spanCell(ServerLevel l,Villager v,WorkData.Shift s,BlockPos p,BlockPos target) {
        if(!inside(l,s,p) || p.getX()==target.getX() && p.getZ()==target.getZ()
                || !l.isEmptyBlock(p) || !l.isEmptyBlock(p.above()) || !l.isEmptyBlock(p.above(2))) return false;
        // Do not seal a traversable passage, cover the stairwell or build over a worker.
        for(int i=0;i<=2;i++) {
            var step=p.below(i);
            if(step.equals(Quarry.tread(s.lo,s.hi,step.getY()))) return false;
        }
        return !FishingSite.stand(l,p) && !FishingSite.stand(l,p.below())
                && dry(l,p) && dry(l,p.above()) && free(l,v,p);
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
        var route=FishingRoute.quarry(l,v,options,s.lo,s.hi);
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
