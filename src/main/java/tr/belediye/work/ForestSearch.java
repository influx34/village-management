package tr.belediye.work;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunkSection;

/** Searches only loaded sections. All workers in one dimension share a round-robin tick budget. */
final class ForestSearch {
    private static final int CELLS_PER_SLICE=512;
    private static final int SLICES_PER_TICK=8;
    private static final int TREE_CHECKS_PER_SLICE=2;
    private static final int SECTIONS_PER_SLICE=12;
    private static final Map<Villager,ForestSearch> trees=new WeakHashMap<>(),plants=new WeakHashMap<>();
    private static final Map<Villager,BlockPos> lastTree=new WeakHashMap<>();
    private static final Map<ServerLevel,Schedule> schedules=new WeakHashMap<>();
    private record Job(Villager worker,ForestSearch search) {}
    private static final class Schedule {
        final ArrayDeque<Job> queue=new ArrayDeque<>();
        long tick=Long.MIN_VALUE;
        int credits,paths;
        void refresh(long now) {
            if(tick!=now) {tick=now;credits=CELLS_PER_SLICE*SLICES_PER_TICK;paths=1;}
        }
    }
    static {
        ServerTickEvents.END_WORLD_TICK.register(ForestSearch::tick);
        ServerWorldEvents.UNLOAD.register((server,level)->schedules.remove(level));
    }

    private record Section(int cx,int sy,int cz,int x,int y,int z,int width,int height,int depth,double distance) {}
    private enum PlantPass { STUMPS, DARK_OAK, GROUND, FLEX }
    private final BlockPos lo,hi;
    private final ForestFloor floor;
    private final boolean planting;
    private final List<Section> sections=new ArrayList<>();
    private final PriorityQueue<BlockPos> candidates;
    private PlantPass plantPass;
    private BlockPos lastStump;
    private LumberjackJobs.Planting preferred;
    private int sectionIndex,cell;
    private boolean done,hasPlantingSurface;
    private BlockPos result, inaccessibleRoot;
    private long lastRequest,completed;

    private ForestSearch(ServerLevel level,Villager worker,BlockPos lo,BlockPos hi,boolean planting,ForestFloor floor) {
        this.lo=lo.immutable();this.hi=hi.immutable();this.planting=planting;this.floor=floor;
        plantPass=planting && volume()>CELLS_PER_SLICE?PlantPass.STUMPS:PlantPass.GROUND;
        BlockPos origin=worker.blockPosition();
        candidates=new PriorityQueue<>(Comparator.comparingDouble(origin::distSqr));
        BlockPos previous=lastTree.get(worker);
        if(!planting && previous!=null && LumberjackJobs.inside(previous,lo,hi)) candidates.add(previous);
        int lowY=Math.max(lo.getY(),level.getMinBuildHeight()),highY=Math.min(hi.getY(),level.getMaxBuildHeight()-1);
        for(int cx=lo.getX()>>4;cx<=(hi.getX()>>4);cx++) for(int cz=lo.getZ()>>4;cz<=(hi.getZ()>>4);cz++)
            for(int sy=lowY>>4;sy<=(highY>>4);sy++) {
                int x=Math.max(lo.getX(),cx<<4),y=Math.max(lowY,sy<<4),z=Math.max(lo.getZ(),cz<<4);
                int endX=Math.min(hi.getX(),(cx<<4)+15),endY=Math.min(highY,(sy<<4)+15),endZ=Math.min(hi.getZ(),(cz<<4)+15);
                double dx=distance(origin.getX(),x,endX),dy=distance(origin.getY(),y,endY),dz=distance(origin.getZ(),z,endZ);
                sections.add(new Section(cx,sy,cz,x,y,z,endX-x+1,endY-y+1,endZ-z+1,dx*dx+dy*dy+dz*dz));
            }
        sections.sort(Comparator.comparingDouble(Section::distance));
    }
    private static int distance(int value,int min,int max) {return Math.max(0,Math.max(min-value,value-max));}
    private long volume() {
        return (long)(hi.getX()-lo.getX()+1)*(hi.getY()-lo.getY()+1)*(hi.getZ()-lo.getZ()+1);
    }
    private int cost() {
        return planting?(int)Math.max(32,Math.min(CELLS_PER_SLICE,volume())):CELLS_PER_SLICE;
    }
    private static Map<Villager,ForestSearch> searches(boolean planting) {return planting?plants:trees;}
    static boolean pending(Villager v,boolean planting) {
        ForestSearch search=searches(planting).get(v);
        return search!=null && !search.done;
    }
    static BlockPos inaccessibleRoot(Villager worker) {
        ForestSearch search=trees.get(worker);
        return search!=null && search.done && search.result==null ? search.inaccessibleRoot : null;
    }
    static BlockPos find(ServerLevel level,Villager v,BlockPos lo,BlockPos hi,boolean planting) {
        if(lo==null || hi==null) return null;
        var floor=ForestFloor.forSearch(level,WorkData.get(level.getServer()).shifts.get(v.getUUID()),lo,hi);
        if(floor!=null) {lo=floor.scanLo;hi=floor.scanHi;}
        var searches=searches(planting);
        var search=searches.get(v);
        long now=level.getGameTime();
        if(search==null || search.floor!=floor || !lo.equals(search.lo) || !hi.equals(search.hi) || search.done && now-search.completed>=100) {
            search=new ForestSearch(level,v,lo,hi,planting,floor);
            searches.put(v,search);
            var schedule=schedules.computeIfAbsent(level,key->new Schedule());
            schedule.refresh(now);
            if(schedule.queue.isEmpty() && schedule.credits>=search.cost()) {
                schedule.credits-=search.cost();
                search.advance(level,v,schedule);
            }
            if(!search.done) schedule.queue.addLast(new Job(v,search));
        }
        search.lastRequest=now;
        if(search.result==null) return null;
        searches.remove(v);
        if(!planting) lastTree.put(v,search.result);
        return search.result;
    }

    private static void tick(ServerLevel level) {
        Schedule schedule=schedules.get(level);
        if(schedule==null) return;
        long now=level.getGameTime();
        schedule.refresh(now);
        int turns=Math.min(schedule.queue.size(),SLICES_PER_TICK);
        for(int i=0;i<turns;i++) {
            if(schedule.queue.getFirst().search.cost()>schedule.credits) break;
            Job job=schedule.queue.removeFirst();
            Villager v=job.worker;
            ForestSearch search=job.search;
            var searches=searches(search.planting);
            if(searches.get(v)!=search) continue;
            if(v.isRemoved() || !v.isAlive() || v.level()!=level || now-search.lastRequest>100) {
                searches.remove(v);continue;
            }
            schedule.credits-=search.cost();
            search.advance(level,v,schedule);
            if(!search.done) schedule.queue.addLast(job);
        }
    }
    private void finish(ServerLevel level,BlockPos found) {
        result=found;done=true;completed=level.getGameTime();
    }
    // A stable key cursor permits pruning, planting and reconfiguration between slices.
    private void checkStumps(ServerLevel level,Villager v,List<LumberjackJobs.Seed> seeds,WorkData.Shift shift,Map<BlockPos,Long> avoid) {
        boolean darkOak=seeds.stream().anyMatch(seed->seed.block()==Blocks.DARK_OAK_SAPLING);
        for(int count=0;count<24;count++) {
            var stump=lastStump==null?shift.stumps.firstEntry():shift.stumps.higherEntry(lastStump);
            if(stump==null) {
                plantPass=darkOak?PlantPass.DARK_OAK:PlantPass.GROUND;
                if(preferred!=null) finish(level,preferred.pos());
                return;
            }
            lastStump=stump.getKey();
            var match=LumberjackJobs.chooseAt(level,v,lo,hi,lastStump,seeds,shift,avoid,false);
            if(match!=null && match.rank()>=100 && match.betterThan(preferred)) preferred=match;
        }
        if(preferred!=null) finish(level,preferred.pos());
    }
    private LumberjackJobs.Planting extendDarkOak(ServerLevel level,Villager v,BlockPos anchor,List<LumberjackJobs.Seed> seeds,
                                                 WorkData.Shift shift,Map<BlockPos,Long> avoid) {
        LumberjackJobs.Planting best=null;
        for(BlockPos p:BlockPos.betweenClosed(anchor.offset(-1,0,-1),anchor.offset(1,0,1))) {
            if(p.equals(anchor)) continue;
            var spot=LumberjackJobs.chooseAt(level,v,lo,hi,p,seeds,shift,avoid,false);
            if(spot!=null && spot.rank()>=10 && spot.betterThan(best)) best=spot;
        }
        return best;
    }
    private void advance(ServerLevel level,Villager v,Schedule schedule) {
        if(floor!=null && !floor.advance(level)) return;
        var avoid=LumberjackJobs.missedSites(level,v);
        var seeds=planting?LumberjackJobs.seeds(v):List.<LumberjackJobs.Seed>of();
        var shift=planting?WorkData.get(level.getServer()).shifts.get(v.getUUID()):null;
        if(planting && (seeds.isEmpty() || shift==null)) {finish(level,null);return;}
        if(plantPass==PlantPass.STUMPS) {
            checkStumps(level,v,seeds,shift,avoid);
            if(done || plantPass==PlantPass.STUMPS) return;
        }
        int cells=0,visited=0,checked=0;
        var pos=new BlockPos.MutableBlockPos();
        LumberjackJobs.Planting best=null;
        while(true) {
            while(!candidates.isEmpty()) {
                if(checked++>=TREE_CHECKS_PER_SLICE) return;
                BlockPos root=candidates.peek();
                // Leave the candidate on the queue while another worker uses this tick's path budget.
                if(schedule.paths==0) return;
                candidates.remove();
                if(!level.hasChunkAt(root) || !TreeSafety.canTarget(level,root,level.getBlockState(root),lo,hi,floor)) continue;
                if(!avoid.containsKey(root)) {
                    schedule.paths--;
                    if(LumberjackJobs.planApproach(level,v,root)) {
                        finish(level,root);return;
                    }
                }
                if(inaccessibleRoot==null) inaccessibleRoot=root;
            }
            if(sectionIndex==sections.size() || visited>=SECTIONS_PER_SLICE || cells>=CELLS_PER_SLICE) break;
            Section section=sections.get(sectionIndex);
            var chunk=level.getChunkSource().getChunkNow(section.cx,section.cz);
            LevelChunkSection blocks=chunk==null?null:chunk.getSection(level.getSectionIndexFromSectionY(section.sy));
            visited++;
            int height=section.height;
            if(blocks==null || !planting && (blocks.hasOnlyAir() || !blocks.maybeHas(state->TreeFamilies.log(level,state)))) height=0;
            else if(plantPass==PlantPass.DARK_OAK && !blocks.maybeHas(state->state.is(Blocks.DARK_OAK_SAPLING))) height=0;
            // An all-air section can only be planted in its bottom layer, supported by the section below.
            else if(planting && blocks.hasOnlyAir()) height=(section.y&15)==0?1:0;
            // A mapped outdoor parcel has only one eligible root level per X/Z column.
            int limit=(floor!=null?Math.min(height,1):height)*section.width*section.depth;
            while(cell<limit && cells<CELLS_PER_SLICE) {
                int column=cell%(section.width*section.depth);
                int x=section.x+column%section.width,z=section.z+column/section.width;
                int y=floor==null?section.y+cell/(section.width*section.depth):floor.rootY(x,z);
                cell++;cells++;
                if(y<section.y || y>=section.y+height) continue;
                pos.set(x,y,z);
                var state=blocks.getBlockState(pos.getX()&15,pos.getY()&15,pos.getZ()&15);
                if(plantPass==PlantPass.DARK_OAK) {
                    if(!state.is(Blocks.DARK_OAK_SAPLING)) continue;
                    var spot=extendDarkOak(level,v,pos,seeds,shift,avoid);
                    if(spot!=null) {finish(level,spot.pos());return;}
                    if(++checked>=4) return;
                } else if(planting) {
                    if(!LumberjackJobs.plantingSurface(state) || level.getBlockState(pos.below()).isAir()) continue;
                    hasPlantingSurface=true;
                    var candidate=LumberjackJobs.chooseAt(level,v,lo,hi,pos,seeds,shift,avoid,plantPass==PlantPass.FLEX);
                    if(plantPass==PlantPass.FLEX) {
                        if(candidate!=null) {finish(level,candidate.pos());return;}
                        if(++checked>=4) return;
                    }
                    if(candidate!=null && candidate.betterThan(best)) best=candidate;
                } else if(!state.isAir() && TreeSafety.possibleBase(level,pos,state)) {
                    candidates.add(pos.immutable());
                }
            }
            if(cell>=limit) {cell=0;sectionIndex++;}
        }
        if(plantPass==PlantPass.DARK_OAK && sectionIndex==sections.size()) {
            if(preferred!=null && LumberjackJobs.chooseAt(level,v,lo,hi,preferred.pos(),seeds,shift,avoid,false)!=null) finish(level,preferred.pos());
            else {plantPass=PlantPass.GROUND;sectionIndex=0;cell=0;}
        } else if(planting && hasPlantingSurface && plantPass==PlantPass.GROUND && best==null && sectionIndex==sections.size()) {
            plantPass=PlantPass.FLEX;sectionIndex=0;cell=0;
        } else if(best!=null || sectionIndex==sections.size()) finish(level,best==null?null:best.pos());
    }
}
