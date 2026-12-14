package tr.belediye.work;

import java.util.HashSet;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.levelgen.Heightmap;

/** Long journeys to an assigned field, forest or pen, before choosing a local task. */
final class WorkCommute {
    private record Journey(BlockPos lo,BlockPos hi,FishingRoute route,long expires) {}
    private static final Map<Villager,Journey> journeys=new WeakHashMap<>();

    static boolean toArea(ServerLevel level,Villager worker,BlockPos lo,BlockPos hi) {
        BlockPos here=worker.blockPosition();
        int x=Mth.clamp(here.getX(),lo.getX(),hi.getX()),z=Mth.clamp(here.getZ(),lo.getZ(),hi.getZ());
        int y=Mth.clamp(here.getY(),lo.getY(),hi.getY());
        var edge=new BlockPos(x,y,z);
        // Close enough for the profession's own target selection.
        if(here.distSqr(edge)<=16*16) {journeys.remove(worker);return false;}
        if(here.distSqr(edge)>FishingSite.FISHING_RANGE*FishingSite.FISHING_RANGE || !level.hasChunkAt(edge)) return false;
        long now=level.getGameTime();
        var trip=journeys.get(worker);
        if(trip==null || !lo.equals(trip.lo) || !hi.equals(trip.hi) || now>=trip.expires) {
            var feet=new HashSet<BlockPos>();
            for(int dx=-3;dx<=3;dx++) for(int dz=-3;dz<=3;dz++) {
                var column=edge.offset(dx,0,dz);
                if(!level.hasChunkAt(column)) continue;
                for(int dy=-4;dy<=4;dy++) if(FishingSite.stand(level,column.above(dy))) feet.add(column.above(dy));
                var surface=level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,column);
                if(Math.abs(surface.getY()-y)<=8 && FishingSite.stand(level,surface)) feet.add(surface);
            }
            var route=FishingRoute.plan(level,worker,feet);
            trip=new Journey(lo,hi,route,now+(route==null?100:200));
            journeys.put(worker,trip);
        }
        if(trip.route==null) return false;
        var step=trip.route.next(worker);
        JobOperations.walkForWork(worker,new WalkTarget(step,.62F,0),20);
        return true;
    }
    private WorkCommute() {}
}
