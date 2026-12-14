package tr.belediye.work;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;

/** A certified walking path, followed in short legs within the ordinary villager brain's range. */
final class FishingRoute {
    private static final int LEG=12;
    private final List<BlockPos> stops;
    private int next;
    private FishingRoute(List<BlockPos> stops) {this.stops=stops;}

    static FishingRoute plan(ServerLevel level,Villager v,Set<BlockPos> goals) {
        return plan(level,v,goals,v.blockPosition(),null,null,null);
    }

    static FishingRoute quarry(ServerLevel level,Villager v,Set<BlockPos> goals,BlockPos lo,BlockPos hi) {
        return plan(level,v,goals,v.blockPosition(),null,lo,hi);
    }

    // For a proposed excavation, test the escape from the chosen stance with that block removed.
    static FishingRoute plan(ServerLevel level,Villager v,Set<BlockPos> goals,BlockPos start,BlockPos excavated,
                             BlockPos lo,BlockPos hi) {
        if(goals.isEmpty()) return null;
        if(goals.contains(start)) return new FishingRoute(List.of(start));
        int distance=0,minX=start.getX(),minY=start.getY(),minZ=start.getZ(),maxX=minX,maxY=minY,maxZ=minZ;
        for(BlockPos goal:goals) {
            distance=Math.max(distance,(int)Math.ceil(Math.sqrt(start.distSqr(goal))));
            minX=Math.min(minX,goal.getX());minY=Math.min(minY,goal.getY());minZ=Math.min(minZ,goal.getZ());
            maxX=Math.max(maxX,goal.getX());maxY=Math.max(maxY,goal.getY());maxZ=Math.max(maxZ,goal.getZ());
        }
        int margin=Math.min(64,12+distance/4);
        float maxWalk=distance*1.65F+24;
        minX-=margin;maxX+=margin;minZ-=margin;maxZ+=margin;
        if(lo!=null && hi!=null && lo.getX()<hi.getX() && lo.getZ()<hi.getZ()) {
            // A spiral stair may start across the pit even when the rim is directly overhead.
            // Reserve a crossing at each end and room for the rising diagonal steps and turns.
            // Keep the same node budget and only include the pit if the usual margin misses it.
            int perimeter=2*((hi.getX()-lo.getX())+(hi.getZ()-lo.getZ()));
            maxWalk=Math.max(maxWalk,perimeter+3F*(maxY-minY)+16);
            minX=Math.min(minX,lo.getX()-2);maxX=Math.max(maxX,hi.getX()+2);
            minZ=Math.min(minZ,lo.getZ()-2);maxZ=Math.max(maxZ,hi.getZ()+2);
        }
        // PathNavigationRegion snapshots only already-loaded chunks using ChunkSource.getChunkNow.
        var region=new LoadedRegion(level,new BlockPos(minX,minY-margin,minZ),
                new BlockPos(maxX,maxY+margin,maxZ),excavated);
        var original=v.getNavigation().getNodeEvaluator();
        var evaluator=excavated==null ? new WalkNodeEvaluator() : new WalkNodeEvaluator() {
            @Override public net.minecraft.world.level.pathfinder.Node getStart() { return getStartNode(start); }
        };
        evaluator.setCanPassDoors(original.canPassDoors());evaluator.setCanOpenDoors(original.canOpenDoors());
        evaluator.setCanFloat(original.canFloat());evaluator.setCanWalkOverFences(original.canWalkOverFences());
        var finder=new PathFinder(evaluator,Math.min(6144,Math.max(384,20*distance)));
        // Vanilla caps walked path length as well as straight-line distance. Allow ordinary detours.
        var path=finder.findPath(region,v,goals,maxWalk,0,1F);
        if(path==null || !path.canReach() || path.getNodeCount()==0) return null;
        List<BlockPos> stops=new ArrayList<>();
        for(int i=0;i<path.getNodeCount();i++) {
            BlockPos node=path.getNodePos(i);
            if(!level.hasChunkAt(node)) return null;
            if(i>0 && i%LEG==0 || i==path.getNodeCount()-1) stops.add(node);
        }
        return new FishingRoute(stops);
    }

    /** Vanilla otherwise allocates an empty chunk on each lookup past the snapshot's boundary. */
    private static final class LoadedRegion extends PathNavigationRegion {
        private final BlockPos excavated;
        LoadedRegion(ServerLevel level,BlockPos min,BlockPos max,BlockPos excavated) {super(level,min,max);this.excavated=excavated;}
        private ChunkAccess loaded(int chunkX,int chunkZ) {
            int x=chunkX-centerX,z=chunkZ-centerZ;
            return x>=0 && z>=0 && x<chunks.length && z<chunks[x].length?chunks[x][z]:null;
        }
        @Override public BlockGetter getChunkForCollisions(int x,int z) {
            ChunkAccess chunk=loaded(x,z);
            return chunk==null?this:chunk;
        }
        @Override public BlockState getBlockState(BlockPos p) {
            if(p.equals(excavated)) return Blocks.AIR.defaultBlockState();
            ChunkAccess chunk=loaded(p.getX()>>4,p.getZ()>>4);
            return chunk==null?Blocks.BARRIER.defaultBlockState():chunk.getBlockState(p);
        }
        @Override public FluidState getFluidState(BlockPos p) {
            ChunkAccess chunk=loaded(p.getX()>>4,p.getZ()>>4);
            return chunk==null?Fluids.EMPTY.defaultFluidState():chunk.getFluidState(p);
        }
    }

    BlockPos destination() {return stops.get(stops.size()-1);}

    BlockPos next(Villager v) {
        // The brain may round a corner just short of the center of an intermediate waypoint.
        while(next<stops.size()-1 && v.blockPosition().distSqr(stops.get(next))<=2) next++;
        return stops.get(next);
    }

    private record Delivery(BlockPos chest,FishingRoute route,long expires) {}
    private static final Map<Villager,Delivery> deliveries=new WeakHashMap<>();
    static void forgetDelivery(Villager worker) { deliveries.remove(worker); }

    static BlockPos depotStep(ServerLevel level,Villager v,BlockPos chest) {
        if(!level.hasChunkAt(chest)) return null;
        long now=level.getGameTime();
        Delivery delivery=deliveries.get(v);
        if(delivery==null || !delivery.chest.equals(chest) || now>=delivery.expires) {
            Set<BlockPos> feet=new HashSet<>();
            for(BlockPos pos:BlockPos.betweenClosed(chest.offset(-2,-2,-2),chest.offset(2,2,2))) {
                if(!level.hasChunkAt(pos) || pos.getX()==chest.getX() && pos.getZ()==chest.getZ()) continue;
                var floor=pos.below();
                var shape=level.getBlockState(floor).getCollisionShape(level,floor);
                if(shape.isEmpty() || !level.getFluidState(pos).isEmpty()) continue;
                double height=shape.max(net.minecraft.core.Direction.Axis.Y);
                if(height<=0 || height>1) continue;
                var standing=net.minecraft.world.phys.Vec3.atBottomCenterOf(floor).add(0,height,0);
                var body=v.getDimensions(v.getPose()).makeBoundingBox(standing);
                if(level.getBlockCollisions(v,body.move(0,-.015,0)).iterator().hasNext()
                        && !level.getBlockCollisions(v,body.deflate(.001)).iterator().hasNext()
                        && LaborService.canWorkFrom(v,chest,standing,standing.add(0,v.getEyeHeight(),0))) feet.add(pos.immutable());
            }
            FishingRoute route=plan(level,v,feet);
            delivery=new Delivery(chest,route,now+(route==null?100:400));
            deliveries.put(v,delivery);
        }
        return delivery.route==null?null:delivery.route.next(v);
    }
}
