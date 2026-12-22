package tr.belediye.core;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import tr.belediye.Treasury;
import tr.belediye.VillageText;
import tr.belediye.core.VillageData.Resident;
import tr.belediye.work.LaborService;
import tr.belediye.work.NightRest;
import tr.belediye.work.RestBeds;

/** A resident owns a single pillow, independently of vanilla POI tickets and OCCUPIED. */
public final class ResidentBeds {
    private ResidentBeds(){}
    public record Address(String world,BlockPos head){}
    private static Address key(ServerLevel level,BlockPos head){
        return new Address(level.dimension().location().toString(),head.immutable());
    }
    private static BlockPos head(BlockPos pos,BlockState state){
        return state.getValue(BedBlock.PART)==BedPart.HEAD?pos:pos.relative(BedBlock.getConnectedDirection(state));
    }
    public static Address address(ServerLevel level,UUID id){
        var r=VillageData.get(level.getServer()).residents.get(id);
        return r==null?null:r.bed;
    }
    public static BlockPos assigned(ServerLevel level,Villager v){
        var bed=address(level,v.getUUID());
        return bed!=null && bed.world.equals(level.dimension().location().toString())?bed.head:null;
    }
    public static boolean missing(ServerLevel level,Villager v){
        var r=VillageData.get(level.getServer()).residents.get(v.getUUID());
        return r!=null && !r.hall.isEmpty() && r.bed==null;
    }
    public static boolean sheltered(ServerLevel level,Villager v){
        var r=VillageData.get(level.getServer()).residents.get(v.getUUID());
        return r!=null && r.bed==null && r.farmShelter;
    }
    static void release(VillageData data,Resident r){
        if(r.bed!=null)data.bedOwners.remove(r.bed,r.id);
        r.bed=null;r.bedWarned=false;r.waiting=false;r.waitingSpot=null;r.farmShelter=false;r.shelterReview=0;
        r.deskBlocked=false;r.nextDeskRoute=0;
        data.setDirty();
    }
    private static void bind(VillageData data,Resident r,Address address){
        release(data,r);
        data.bedOwners.put(address,r.id);
        r.bed=address;
    }
    public static void changed(ServerLevel level,BlockPos pos,BlockState before,BlockState after){
        // Bed-use, redstone and other state changes do not break the association.
        if(after.is(before.getBlock()) && after.getValue(BedBlock.PART)==before.getValue(BedBlock.PART)
                && after.getValue(BedBlock.FACING)==before.getValue(BedBlock.FACING))return;
        var data=VillageData.get(level.getServer());
        var old=key(level,head(pos,before));
        var r=data.residents.get(data.bedOwners.get(old));
        if(r!=null && old.equals(r.bed))release(data,r);
    }
    public static boolean maySleep(ServerLevel level,Villager v,BlockPos pos){
        var state=level.getBlockState(pos);
        if(!(state.getBlock() instanceof BedBlock))return true;
        var data=VillageData.get(level.getServer());
        var address=key(level,head(pos,state));
        var r=data.residents.get(v.getUUID());
        if(r!=null && !r.hall.isEmpty() && VillageDawn.seasonal(level) && !VillageDawn.restTime(level,0))return false;
        if(r!=null && !r.hall.isEmpty() && !r.farmShelter)return address.equals(r.bed);
        return !data.bedOwners.containsKey(address);
    }
    public static boolean blocked(ServerPlayer player,BlockPos pos){
        var level=player.serverLevel();
        var state=level.getBlockState(pos);
        if(!(state.getBlock() instanceof BedBlock))return false;
        var data=VillageData.get(level.getServer());
        var r=data.residents.get(data.bedOwners.get(key(level,head(pos,state))));
        if(r==null)return false;
        if(player.connection!=null)player.displayClientMessage(VillageText.key("bed.owned",r.name),true);
        return true;
    }
    // Check the reservation seen when the player opened selection again at commit.
    public static String choose(ServerPlayer player,UUID id,Address expected,BlockPos clicked){
        var level=player.serverLevel();
        var data=VillageData.get(level.getServer());
        var r=data.residents.get(id);
        if(r==null || r.hall.isEmpty() || !Objects.equals(expected,r.bed)
                || player.isSpectator() || !player.isAlive() || !level.dimensionType().bedWorks()
                || !level.hasChunkAt(clicked) || player.distanceToSqr(Vec3.atCenterOf(clicked))>64)return "bed.invalid";
        var state=level.getBlockState(clicked);
        if(!(state.getBlock() instanceof BedBlock))return "bed.invalid";
        var pos=head(clicked,state);
        var desk=Treasury.location(level,r.hall);
        if(desk==null || desk.distSqr(pos)>260*260 || !level.getWorldBorder().isWithinBounds(pos))return "bed.range";
        var foot=RestBeds.foot(level,pos);
        if(foot==null || !level.getBlockState(pos.above()).getCollisionShape(level,pos.above()).isEmpty()
                || !level.getBlockState(foot.above()).getCollisionShape(level,foot.above()).isEmpty())return "bed.invalid";
        var requested=key(level,pos);
        if(requested.equals(r.bed))return "bed.done";
        if(data.bedOwners.containsKey(requested) || RestBeds.sleeper(level,pos,foot))return "bed.busy";
        bind(data,r,requested);
        if(level.getEntity(id) instanceof Villager v){
            v.getNavigation().stop();
            if(v.isSleeping())v.stopSleeping();
            forgetOtherBed(v);
        }
        return "bed.done";
    }
    private static void forgetOtherBed(Villager v){
        if(v.getBrain().hasMemoryValue(MemoryModuleType.HOME)){
            v.releasePoi(MemoryModuleType.HOME);v.getBrain().eraseMemory(MemoryModuleType.HOME);
        }
    }
    private static boolean safe(ServerLevel level,Villager v,BlockPos pos){
        if(!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos))return false;
        if(!NightRest.safeWaitingSpot(level,pos))return false;
        var box=new AABB(pos.getX()+.18,pos.getY(),pos.getZ()+.18,pos.getX()+.82,pos.getY()+2,pos.getZ()+.82);
        return level.noCollision(v,box);
    }
    private static Set<BlockPos> spots(ServerLevel level,Villager v,BlockPos desk){
        var options=new LinkedHashSet<BlockPos>();
        for(int dy:new int[]{0,1,-1})for(int radius=1;radius<=5;radius++)
            for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++){
                if(Math.max(Math.abs(x),Math.abs(z))!=radius)continue;
                var p=desk.offset(x,dy,z);
                if(safe(level,v,p) && level.getEntitiesOfClass(Villager.class,new AABB(p),other->other!=v).isEmpty())options.add(p);
                if(options.size()>=12)return options;
            }
        return options;
    }
    static void notifyMissing(net.minecraft.server.MinecraftServer server,Resident r){
        if(r.bedWarned || r.bed!=null || r.hall.isEmpty() || server.getPlayerList().getPlayerCount()==0)return;
        server.getPlayerList().broadcastSystemMessage(VillageText.key("bed.warning",r.name),false);
        r.bedWarned=true;
    }
    static void describe(ServerLevel level,Resident r,com.google.gson.JsonObject row){
        row.addProperty("bed",r.bed==null?"":r.bed.head.toShortString());
        if(r.bed==null){
            if(r.farmShelter)row.addProperty("bedIssue","shelter");
            else if(r.deskBlocked)row.addProperty("bedIssue","noRoute");
        }else if(!r.bed.world.equals(level.dimension().location().toString()) || !level.hasChunkAt(r.bed.head)){
            row.addProperty("bedIssue","unloaded");
        }else if(level.getEntity(r.id) instanceof Villager v && NightRest.unreachable(level,v))
            row.addProperty("bedIssue","unreachable");
    }
    public static boolean select(ServerPlayer player,BlockPos desk,String id){
        var level=player.serverLevel();
        var data=VillageData.get(level.getServer());
        UUID uuid;
        try{uuid=UUID.fromString(id);}catch(IllegalArgumentException e){return false;}
        var r=data.residents.get(uuid);
        if(player.isSpectator() || !player.isAlive() || r==null || r.hall.isEmpty()
                || !r.hall.equals(VillageService.hallKey(level,desk)))return false;
        LaborService.beginBed(player,r.id,r.name);
        return true;
    }
    // A compact iron-farm cell is unsafe to empty on migration. Leave its idle
    // villagers to the vanilla brain. Never claim beds on the player's behalf.
    private static boolean shelter(ServerLevel level,Villager v,Resident r){
        if(r.role!=VillageCatalog.Role.NONE || r.life.baby || v.isBaby() || r.waiting)return false;
        if(r.shelterReview>level.getGameTime())return r.farmShelter;
        r.shelterReview=level.getGameTime()+40;
        var center=v.blockPosition();
        int heads=0;
        boolean overBed=false,shutter=false;
        for(var p:BlockPos.betweenClosed(center.offset(-2,-1,-2),center.offset(2,1,2))){
            if(!level.hasChunkAt(p))continue;
            var state=level.getBlockState(p);
            if(state.getBlock() instanceof BedBlock){
                if(p.getX()==center.getX() && p.getZ()==center.getZ())overBed=true;
                if(state.getValue(BedBlock.PART)==BedPart.HEAD)heads++;
            }
            if(state.getBlock() instanceof net.minecraft.world.level.block.TrapDoorBlock)shutter=true;
        }
        if(!overBed || heads<3)return false;
        if(r.farmShelter && shutter)return true;
        return !level.getEntitiesOfClass(net.minecraft.world.entity.monster.Zombie.class,
                v.getBoundingBox().inflate(4,2,4),z->z.isAlive() && z.getVehicle() instanceof net.minecraft.world.entity.vehicle.Boat).isEmpty()
                || shutter && !level.getBlockState(center.above(3)).getCollisionShape(level,center.above(3)).isEmpty()
                && level.getEntitiesOfClass(Villager.class,v.getBoundingBox().inflate(2,1,2)).size()>=3;
    }
    public static boolean waitAtDesk(Villager v){
        if(!(v.level() instanceof ServerLevel level) || !v.isAlive())return false;
        var data=VillageData.get(level.getServer());
        var r=data.residents.get(v.getUUID());
        if(r==null || r.hall.isEmpty())return false;
        if(r.bed!=null){
            if(v.isSleeping() && v.getSleepingPos().filter(p->key(level,p).equals(r.bed)).isEmpty())v.stopSleeping();
            return false;
        }
        r.farmShelter=shelter(level,v,r);
        if(r.farmShelter)return false;
        notifyMissing(level.getServer(),r);
        boolean arrived=!r.waiting;
        if(arrived){
            if(v.isSleeping())v.stopSleeping();
            forgetOtherBed(v);
            LaborService.suspendWork(level.getServer(),r.id);
            r.waiting=true;
        }
        if(arrived)v.getNavigation().stop();
        v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
        v.getBrain().eraseMemory(MemoryModuleType.PATH);
        long now=level.getGameTime();
        if(!v.isPassenger() && (arrived || now>=r.nextDeskRoute)){
            var desk=Treasury.location(level,r.hall);
            if(desk==null || !level.hasChunkAt(desk)){
                r.deskBlocked=true;
                v.getNavigation().stop();
            }else if(v.blockPosition().distSqr(desk)<=10 && safe(level,v,v.blockPosition())){
                r.waitingSpot=v.blockPosition();
                r.deskBlocked=false;
                v.getNavigation().stop();
            }else if(v.getNavigation().isDone() || r.waitingSpot==null || desk.distSqr(r.waitingSpot)>51){
                v.getNavigation().stop();
                if(!v.blockPosition().equals(r.waitingSpot) || !safe(level,v,r.waitingSpot))
                    r.waitingSpot=NightRest.walkToDesk(level,v,spots(level,v,desk));
                r.deskBlocked=r.waitingSpot==null;
            }
            r.nextDeskRoute=now+(r.deskBlocked?80:20);
        }
        if(v.getNavigation().isDone()){
            v.setSpeed(0);v.setXxa(0);v.setZza(0);v.setJumping(false);
            v.setDeltaMovement(0,Math.min(0,v.getDeltaMovement().y),0);
        }
        return true;
    }
}
