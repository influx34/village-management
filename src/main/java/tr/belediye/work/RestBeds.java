package tr.belediye.work;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.AABB;
import tr.belediye.core.VillageService;

/** Live sleepers, POI tickets and player respawn points are three separate things. */
public final class RestBeds {
    private RestBeds() {}
    private record Check(BlockState head,BlockPos foot,long due) {}
    private static final Map<ServerLevel,Map<BlockPos,Check>> pending=new WeakHashMap<>();
    private static final Map<ServerLevel,Map<BlockPos,Long>> handoffs=new WeakHashMap<>();

    public static void register() {
        ServerTickEvents.END_WORLD_TICK.register(RestBeds::review);
    }

    // null leaves beds unrelated to the town to the normal bed interaction.
    public static Boolean handOff(ServerLevel level,BlockPos head) {
        var foot=foot(level,head);
        if(foot==null) return null;
        for(var player:level.players()) if(sleepingHere(player,head,foot)) return false;
        var v=VillageService.sleepingResident(level,head,foot);
        if(v!=null) {
            handoffs.computeIfAbsent(level,k->new HashMap<>()).put(head.immutable(),level.getGameTime()+100);
            v.stopSleeping();
            return true;
        }
        inspect(level,head,foot);
        // Never remove a sleeper belonging to an adjacent bed.
        return level.getEntitiesOfClass(Villager.class,new AABB(head),
                e->e.isSleeping() && !sleepingHere(e,head,foot)).isEmpty() ? null : Boolean.FALSE;
    }

    public static boolean reservedForPlayer(ServerLevel level,BlockPos head) {
        var map=handoffs.get(level);
        return map!=null && map.getOrDefault(head,Long.MIN_VALUE)>level.getGameTime();
    }

    public static BlockPos foot(ServerLevel level,BlockPos head) {
        if(!level.hasChunkAt(head)) return null;
        var state=level.getBlockState(head);
        if(!(state.getBlock() instanceof BedBlock) || state.getValue(BedBlock.PART)!=BedPart.HEAD) return null;
        var foot=head.relative(BedBlock.getConnectedDirection(state));
        if(!level.hasChunkAt(foot)) return null;
        var other=level.getBlockState(foot);
        return other.is(state.getBlock()) && other.getValue(BedBlock.PART)==BedPart.FOOT
                && other.getValue(BedBlock.FACING)==state.getValue(BedBlock.FACING) ? foot : null;
    }

    private static boolean loaded(ServerLevel level,BlockPos pos) {
        return level.isPositionEntityTicking(pos) && level.areEntitiesLoaded(ChunkPos.asLong(pos));
    }

    private static boolean sleepingHere(LivingEntity e,BlockPos head,BlockPos foot) {
        return e.getSleepingPos().filter(p->p.equals(head) || p.equals(foot)).isPresent();
    }

    public static boolean sleeper(ServerLevel level,BlockPos head,BlockPos foot) {
        for(var player:level.players()) if(sleepingHere(player,head,foot)) return true;
        return !level.getEntitiesOfClass(LivingEntity.class,new AABB(head).inflate(3),
                e->sleepingHere(e,head,foot)).isEmpty() || VillageService.sleepingResident(level,head,foot)!=null;
    }

    // Only inspect beds noticed by a resident. Never load a chunk or clear a ticket for this.
    static void inspect(ServerLevel level,BlockPos head,BlockPos foot) {
        var state=level.getBlockState(head);
        if(!state.getValue(BedBlock.OCCUPIED) || !loaded(level,head) || !loaded(level,foot)) return;
        var checks=pending.computeIfAbsent(level,k->new HashMap<>());
        if(!checks.containsKey(head) && !sleeper(level,head,foot))
            checks.put(head.immutable(),new Check(state,foot,level.getGameTime()+40));
    }

    private static void review(ServerLevel level) {
        long now=level.getGameTime();
        var holds=handoffs.get(level);
        if(holds!=null) holds.values().removeIf(until->now>=until);
        var checks=pending.get(level);
        if(checks==null || checks.isEmpty()) return;
        var it=checks.entrySet().iterator();
        while(it.hasNext()){
            var entry=it.next();
            var head=entry.getKey();
            var check=entry.getValue();
            if(!loaded(level,head) || !loaded(level,check.foot) || level.getBlockState(head)!=check.head
                    || !check.foot.equals(foot(level,head))) {it.remove();continue;}
            if(now<check.due) continue;
            it.remove();
            if(!reservedForPlayer(level,head) && !sleeper(level,head,check.foot))
                level.setBlockAndUpdate(head,check.head.setValue(BedBlock.OCCUPIED,false));
        }
    }
}
