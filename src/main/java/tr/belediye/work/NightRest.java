package tr.belediye.work;

import java.util.Comparator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.ChunkPos;
import tr.belediye.core.VillageService;

public final class NightRest {
    private static final int RANGE = 260;
    private static final int LOCAL = 48;
    private record Place(BlockPos bed, BlockPos foot, BlockPos side, boolean waiting, FishingRoute route) {}
    private record Plan(Place place, long review, BlockPos origin) {}
    private static final Map<Villager,Plan> plans = new WeakHashMap<>();

    private NightRest() {}

    public static boolean manages(Villager v) {
        return plans.containsKey(v) || v.isSleeping() && v.level() instanceof ServerLevel level
                && VillageService.isRegistered(level,v);
    }

    // REST can issue another walk target after we put a resident to sleep, particularly
    // if their HOME ticket belongs to a different bed. Let vanilla wake/panic run first.
    public static void afterBrain(Villager v) {
        // A sunrise / skipped night can precede the brain's wake-up by several ticks.
        // Use the actual sleep state here, never the time window for seeking a bed.
        if(!v.isSleeping() || !(v.level() instanceof ServerLevel level)
                || !v.isAlive() || v.isPassenger() || !VillageService.isRegistered(level,v)) return;
        var head=v.getSleepingPos().orElseThrow();
        if(RestBeds.foot(level,head)==null) return;
        if(!v.getBrain().isActive(Activity.REST)) {
            v.stopSleeping();
            return;
        }
        v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
        v.getBrain().eraseMemory(MemoryModuleType.PATH);
        v.getNavigation().stop();
        v.getMoveControl().setWantedPosition(v.getX(),v.getY(),v.getZ(),0);
        v.setSpeed(0);
        v.setXxa(0);
        v.setZza(0);
        v.setJumping(false);
        v.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
    }

    private static boolean eligible(ServerLevel level,Villager v) {
        long time = Math.floorMod(level.getDayTime(),24000L);
        var brain = v.getBrain();
        return time >= 12000 && time < 23500 && level.dimensionType().bedWorks()
                && !v.isBaby() && v.isAlive() && !v.isPassenger() && !v.isTrading()
                && !brain.isActive(Activity.PANIC) && !brain.isActive(Activity.HIDE)
                && !brain.isActive(Activity.RAID) && !brain.hasMemoryValue(MemoryModuleType.NEAREST_HOSTILE);
    }

    private static boolean bed(ServerLevel level,BlockPos pos) {
        var foot=RestBeds.foot(level,pos);
        if(foot==null) return false;
        RestBeds.inspect(level,pos,foot);
        return level.getBlockState(pos.above()).getCollisionShape(level,pos.above()).isEmpty()
                && level.getBlockState(foot.above()).getCollisionShape(level,foot.above()).isEmpty();
    }

    private static boolean busy(ServerLevel level,Villager v,BlockPos bed) {
        if (level.getBlockState(bed).getValue(BedBlock.OCCUPIED) || RestBeds.reservedForPlayer(level,bed)) return true;
        for (var entry : plans.entrySet()) {
            var other = entry.getKey();
            var place = entry.getValue().place;
            if (other!=v && other.level()==level && !other.isRemoved() && other.isAlive() && place!=null
                    && !place.waiting && place.bed.equals(bed) && level.getGameTime()<entry.getValue().review) return true;
        }
        return false;
    }

    // A bed against a wall can still be reached from the aisle at its foot.
    // Only same-floor, face-adjacent cells count. Never sleep through a wall or ceiling.
    private static boolean beside(ServerLevel level,BlockPos feet,BlockPos head,BlockPos foot) {
        if(feet.getY()!=head.getY() || feet.distManhattan(head)>1 && feet.distManhattan(foot)>1) return false;
        return level.getBlockState(feet).getBlock() instanceof BedBlock || FishingSite.safeBank(level,feet);
    }

    private static Place approach(ServerLevel level,Villager v,BlockPos head,boolean waiting) {
        var foot=RestBeds.foot(level,head);
        if(foot==null) return null;
        var origin=v.blockPosition();
        if(beside(level,origin,head,foot) && (!waiting || !origin.equals(head) && !origin.equals(foot)))
            return new Place(head,foot,origin,waiting,null);
        var goals=new HashSet<BlockPos>();
        for(var end:new BlockPos[]{head,foot}) for(var direction:Direction.Plane.HORIZONTAL) {
            var side=end.relative(direction);
            if(!side.equals(head) && !side.equals(foot) && FishingSite.safeBank(level,side)) goals.add(side);
        }
        var route=FishingRoute.plan(level,v,goals);
        if(route==null && !waiting) {
            // Tight dormitories sometimes have a walkable mattress but no free side.
            route=FishingRoute.plan(level,v,java.util.Set.of(head,foot));
        }
        return route==null ? null : new Place(head,foot,route.destination(),waiting,route);
    }

    private static Place choose(ServerLevel level,Villager v,BlockPos stalled) {
        var nearby = choose(level,v,0,LOCAL,null,stalled);
        if (nearby!=null && !nearby.waiting) return nearby;
        var far=choose(level,v,LOCAL,RANGE,nearby,stalled);
        if(stalled!=null && (far==null || far.waiting) && bed(level,stalled) && !busy(level,v,stalled)) {
            var retry=approach(level,v,stalled,false);
            if(retry!=null) return retry;
        }
        return far;
    }

    private static Place choose(ServerLevel level,Villager v,int inner,int outer,Place waiting,BlockPos stalled) {
        var origin=v.blockPosition();
        var beds=new ArrayList<BlockPos>();
        for (int x=(origin.getX()-outer)>>4;x<=(origin.getX()+outer)>>4;x++) {
            for (int z=(origin.getZ()-outer)>>4;z<=(origin.getZ()+outer)>>4;z++) {
                if (!level.getChunkSource().hasChunk(x,z)) continue;
                level.getPoiManager().getInChunk(t->t.is(PoiTypes.HOME),new ChunkPos(x,z),PoiManager.Occupancy.ANY)
                        .map(PoiRecord::getPos).filter(pos->{
                            double d=origin.distSqr(pos);
                            return d<=outer*outer && (inner==0 || d>inner*inner) && !pos.equals(stalled) && bed(level,pos);
                        }).forEach(beds::add);
            }
        }
        beds.sort(Comparator.comparingDouble(origin::distSqr));
        for (var pos : beds) {
            boolean busy = busy(level,v,pos);
            if (busy && waiting!=null) continue;
            var place=approach(level,v,pos,busy);
            if (place==null) continue;
            if (!busy) return place;
            waiting=place;
        }
        return waiting;
    }

    public static boolean tick(ServerLevel level,Villager v) {
        if (v.isSleeping() || !eligible(level,v)) {plans.remove(v);return false;}
        if (!VillageService.isRegistered(level,v)) {plans.remove(v);return false;}
        var shift=WorkData.get(level.getServer()).shifts.get(v.getUUID());
        if (shift!=null && shift.unloading && !"blocked".equals(shift.activity)) {plans.remove(v);return false;}
        if(v.isInWater() && (v.tickCount%20==0 ? CustomerAccess.seekDryGround(level,v) : CustomerAccess.returningToShore(v))) {
            plans.remove(v);
            return true;
        }
        var plan=plans.get(v);
        boolean choosing=plan==null || level.getGameTime()>=plan.review || plan.place!=null &&
                (!bed(level,plan.place.bed) || !plan.place.foot.equals(RestBeds.foot(level,plan.place.bed))
                        || plan.place.waiting!=busy(level,v,plan.place.bed));
        if (choosing) {
            // A path can look valid before a door closes or a corridor fills up.
            // Give another bed a turn if we are still at the same spot after five seconds.
            BlockPos stalled=plan!=null && plan.place!=null && !plan.place.waiting
                    && level.getGameTime()>=plan.review && v.blockPosition().equals(plan.origin)
                    && !beside(level,v.blockPosition(),plan.place.bed,plan.place.foot) ? plan.place.bed : null;
            var place=choose(level,v,stalled);
            plan=new Plan(place,level.getGameTime()+(place==null || place.waiting?40:100),v.blockPosition());
            plans.put(v,plan);
        }
        var place=plan.place;
        if (place==null) return false;
        var brain=v.getBrain();
        var home=brain.getMemory(MemoryModuleType.HOME);
        var target=GlobalPos.of(level.dimension(),place.bed);
        // Keep the current HOME until we actually have another ticket. Clearing it
        // while waiting makes vanilla AcquirePoi reacquire it and emit event 14 in a loop.
        if (!place.waiting && home.filter(target::equals).isEmpty() && (choosing || v.tickCount%20==0)) {
            level.getPoiManager().take(t->t.is(PoiTypes.HOME),(type,pos)->pos.equals(place.bed),place.bed,1)
                    .ifPresent(p->{
                        if(home.isPresent()) v.releasePoi(MemoryModuleType.HOME);
                        brain.setMemory(MemoryModuleType.HOME,target);
                    });
        }
        if (JobOperations.leaveMine(level,v,place.side)) return true;
        if (place.waiting ? v.blockPosition().equals(place.side) : beside(level,v.blockPosition(),place.bed,place.foot)) {
            brain.eraseMemory(MemoryModuleType.WALK_TARGET);
            v.getNavigation().stop();
            if (!place.waiting && !busy(level,v,place.bed) && !RestBeds.sleeper(level,place.bed,place.foot)
                    && brain.isActive(Activity.REST)) {
                v.startSleeping(place.bed);
                plans.remove(v);
            }
        } else {
            var step=place.route==null?place.side:place.route.next(v);
            var current=brain.getMemory(MemoryModuleType.WALK_TARGET);
            if (current.isEmpty() || !current.get().getTarget().currentBlockPosition().equals(step))
                brain.setMemory(MemoryModuleType.WALK_TARGET,new WalkTarget(step,.62F,0));
        }
        return true;
    }
}
