package tr.belediye.work;

import java.util.Comparator;
import java.util.HashSet;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Follow a walking route to a standable spot with a clear view of the actual work face. */
final class WorkApproach {
    private record Approach(BlockPos target,BlockPos end,FishingRoute route,long expires) {}
    private static final Map<Villager,Approach> routes=new WeakHashMap<>();
    private static final int MAX_DISTANCE=260;
    static void invalidate(Villager worker) { routes.remove(worker); }

    static BlockPos next(ServerLevel level,Villager worker,BlockPos target) {
        return next(level,worker,target,false,false);
    }

    static BlockPos next(ServerLevel level,Villager worker,BlockPos target,boolean trunk) {
        return next(level,worker,target,trunk,false);
    }
    static BlockPos farm(ServerLevel level,Villager worker,BlockPos target) {
        return next(level,worker,target,false,true);
    }
    private static BlockPos next(ServerLevel level,Villager worker,BlockPos target,boolean trunk,boolean farm) {
        if(farm?farmReach(worker,target,worker.position(),worker.getEyePosition(),4.5):reachable(worker,target,worker.position(),worker.getEyePosition(),trunk)) return worker.blockPosition();
        var current=routes.get(worker);
        if(current==null || !current.target.equals(target) || current.expires<=level.getGameTime()
                || !standing(level,current.end) || current.end.equals(worker.blockPosition())
                || current.route==null && current.end.distSqr(worker.blockPosition())<=MAX_DISTANCE*MAX_DISTANCE) {
            current=plan(level,worker,target,trunk,farm);
            if(current==null) {routes.remove(worker);return null;}
            routes.put(worker,current);
        }
        return current.route==null ? current.end : current.route.next(worker);
    }

    private static Approach plan(ServerLevel level,Villager worker,BlockPos target,boolean trunk,boolean farm) {
        var goals=new HashSet<BlockPos>();
        int radius=trunk||farm?4:2;
        for(var cell:BlockPos.betweenClosed(target.offset(-radius,-2,-radius),target.offset(radius,3,radius))) {
            var feet=Vec3.atBottomCenterOf(cell);
            if(cell.equals(worker.blockPosition()) || feet.distanceToSqr(Vec3.atCenterOf(target))>(trunk?25:farm?12.25:9) || !standing(level,cell)
                    || !level.hasChunkAt(new BlockPos(cell.getX(),cell.getY(),target.getZ()))
                    || !level.hasChunkAt(new BlockPos(target.getX(),cell.getY(),cell.getZ()))) continue;
            var eye=feet.add(0,worker.getEyeHeight(),0);
            if(farm?farmReach(worker,target,feet,eye,3.5):reachable(worker,target,feet,eye,trunk)) goals.add(cell.immutable());
        }
        if(goals.isEmpty()) return null;
        var origin=worker.blockPosition();
        var closest=goals.stream().min(Comparator.comparingDouble(origin::distSqr)).orElseThrow();
        if(closest.distSqr(origin)>MAX_DISTANCE*MAX_DISTANCE)
            return new Approach(target,closest,null,level.getGameTime()+160);
        var route=FishingRoute.plan(level,worker,goals);
        return route==null ? null : new Approach(target,route.destination(),route,level.getGameTime()+160);
    }

    private static boolean reachable(Villager worker,BlockPos target,Vec3 feet,Vec3 eye,boolean trunk) {
        if(!trunk) return LaborService.canWorkFrom(worker,target,feet,eye);
        return LumberjackJobs.workFace(worker,target,eye)!=null;
    }

    static boolean farmReach(Villager worker,BlockPos target,Vec3 feet,Vec3 eye,double reach) {
        var center=Vec3.atCenterOf(target);
        if(feet.distanceToSqr(center)>reach*reach) return false;
        var ray=new net.minecraft.world.level.ClipContext(eye,center,net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE,worker);
        var hit=worker.level().clip(ray);
        return hit.getType()==net.minecraft.world.phys.HitResult.Type.MISS || hit.getBlockPos().equals(target);
    }
    private static boolean standing(ServerLevel level,BlockPos feet) {
        if(FishingSite.stand(level,feet)) return true;
        if(!level.hasChunkAt(feet)) return false;
        var floor=level.getBlockState(feet.below());
        if(!floor.is(Blocks.FARMLAND) && !floor.is(Blocks.DIRT_PATH)) return false;
        return level.getFluidState(feet).isEmpty() && level.getFluidState(feet.above()).isEmpty()
                && !level.getBlockCollisions(null,new AABB(feet.getX()+.2,feet.getY(),feet.getZ()+.2,
                feet.getX()+.8,feet.getY()+1.95,feet.getZ()+.8)).iterator().hasNext();
    }

    private WorkApproach() {}
}
