package tr.belediye.work;

import java.util.HashSet;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.entity.schedule.Schedule;
import net.minecraft.world.level.block.BedBlock;
import tr.belediye.core.VillageDawn;
import tr.belediye.core.VillageService;

public final class NightRest {
    private record Place(BlockPos bed, BlockPos foot, BlockPos side, boolean waiting, FishingRoute route) {}
    private record Plan(Place place, long review, BlockPos origin,BlockPos target,boolean blocked) {}
    private static final Map<Villager,Plan> plans = new WeakHashMap<>();

    private NightRest() {}
    public static boolean unreachable(ServerLevel level,Villager v){
        var p=plans.get(v);
        return p!=null && p.blocked && !v.isSleeping() && eligible(level,v) && level.hasChunkAt(p.target)
                && p.target.equals(tr.belediye.core.ResidentBeds.assigned(level,v));
    }
    public static boolean safeWaitingSpot(ServerLevel level,BlockPos feet){
        return FishingSite.safeBank(level,feet);
    }
    public static BlockPos walkToDesk(ServerLevel level,Villager v,java.util.Set<BlockPos> goals){
        var path=FishingRoute.walk(level,v,goals,v.blockPosition(),null,null,null);
        if(path==null)return null;
        for(int i=0;i<path.getNodeCount();i++)if(!level.hasChunkAt(path.getNodePos(i)))return null;
        return v.getNavigation().moveTo(path,.62D)?path.getTarget():null;
    }

    public static boolean manages(Villager v) {
        return v.level() instanceof ServerLevel level
                && VillageService.isRegistered(level,v) && !tr.belediye.core.ResidentBeds.sheltered(level,v);
    }

    // Don't edit the global vanilla schedules. The brain may read its schedule
    // again mid-tick, including after panic or a refresh when the child grows up.
    private static final class SolarSchedule extends Schedule {
        final Schedule source;
        final ServerLevel level;
        SolarSchedule(Schedule source,ServerLevel level) {this.source=source;this.level=level;}
        @Override public Activity getActivityAt(int ignored) {
            // Vanilla's first daytime entry starts at 10. Its preceding entry is REST.
            return source.getActivityAt(Math.max(10,VillageDawn.clock(level)));
        }
    }

    public static void syncSchedule(ServerLevel level,Villager v) {
        var brain=v.getBrain();
        var schedule=brain.getSchedule();
        boolean seasonal=VillageDawn.seasonal(level) && VillageService.isRegistered(level,v);
        if(schedule instanceof SolarSchedule solar && (!seasonal || solar.level!=level)) {
            schedule=solar.source;
            brain.setSchedule(schedule);
        }
        if(!seasonal) return;
        if(schedule==Schedule.VILLAGER_DEFAULT || schedule==Schedule.VILLAGER_BABY)
            brain.setSchedule(new SolarSchedule(schedule,level));
        else if(!(schedule instanceof SolarSchedule)) return;
        boolean night=VillageDawn.restTime(level,0);
        if(!night) {
            if(v.isSleeping()) v.stopSleeping();
            if(brain.isActive(Activity.REST)) {
                var plan=plans.remove(v);
                if(plan!=null) {
                    brain.eraseMemory(MemoryModuleType.WALK_TARGET);
                    v.getNavigation().stop();
                }
                brain.setActiveActivityIfPossible(brain.getSchedule().getActivityAt(0));
            }
        } else if((brain.isActive(Activity.IDLE) || brain.isActive(Activity.WORK)
                || brain.isActive(Activity.MEET) || brain.isActive(Activity.PLAY)) && eligible(level,v)) {
            brain.setActiveActivityIfPossible(Activity.REST);
        }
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
        var brain = v.getBrain();
        return VillageDawn.restTime(level,0) && level.dimensionType().bedWorks()
                && v.isAlive() && !v.isPassenger() && !v.isTrading()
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

    // Farm residents keep their normal local sleep cycle. A brief break in
    // line of sight can be shorter than the vanilla POI acquisition cooldown.
    private static BlockPos shelterPillow(ServerLevel level,Villager v){
        var feet=v.blockPosition();
        BlockPos best=null;
        for(var p:BlockPos.betweenClosed(feet.offset(-2,0,-2),feet.offset(2,0,2))){
            if(!level.hasChunkAt(p) || !bed(level,p) || busy(level,v,p)
                    || !tr.belediye.core.ResidentBeds.maySleep(level,v,p)
                    || !beside(level,feet,p,RestBeds.foot(level,p)))continue;
            if(best==null || p.distSqr(feet)<best.distSqr(feet))best=p.immutable();
        }
        return best;
    }
    public static boolean tick(ServerLevel level,Villager v) {
        if (v.isSleeping() || !eligible(level,v)) {plans.remove(v);return false;}
        if (!VillageService.isRegistered(level,v)) {plans.remove(v);return false;}
        var shift=WorkData.get(level.getServer()).shifts.get(v.getUUID());
        if (shift!=null && shift.unloading && !"blocked".equals(shift.activity)
                && !VillageService.onMaternityLeave(level,v)) {plans.remove(v);return false;}
        if(v.isInWater() && (v.tickCount%20==0 ? CustomerAccess.seekDryGround(level,v) : CustomerAccess.returningToShore(v))) {
            plans.remove(v);
            return true;
        }
        var own=tr.belediye.core.ResidentBeds.assigned(level,v);
        if(own==null && tr.belediye.core.ResidentBeds.sheltered(level,v))own=shelterPillow(level,v);
        if(own==null){plans.remove(v);return false;}
        var plan=plans.get(v);
        boolean choosing=plan==null || !own.equals(plan.target) || level.getGameTime()>=plan.review || plan.place!=null &&
                (!own.equals(plan.place.bed) || !bed(level,plan.place.bed) || !plan.place.foot.equals(RestBeds.foot(level,plan.place.bed))
                        || plan.place.waiting!=busy(level,v,plan.place.bed));
        if (choosing) {
            var place=level.hasChunkAt(own) && bed(level,own)?approach(level,v,own,busy(level,v,own)):null;
            boolean stalled=place!=null && !place.waiting && plan!=null && plan.target.equals(own)
                    && plan.place!=null && !plan.place.waiting && level.getGameTime()>=plan.review
                    && plan.origin.equals(v.blockPosition()) && !beside(level,v.blockPosition(),place.bed,place.foot);
            plan=new Plan(place,level.getGameTime()+(place==null || place.waiting?40:100),v.blockPosition(),own,place==null || stalled);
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
