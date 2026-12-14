package tr.belediye.work;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import tr.belediye.mixin.FishingHookAccess;

/** Casting from dry ground into the surface of water that passes the bobber's own open-water test. */
final class FishingWater {
    static final int CAST_RANGE=5;
    private static final List<BlockPos> CAST_OFFSETS=castOffsets();
    private static final Map<ServerLevel,WeakReference<FishingHookAccess>> BOBBERS=new WeakHashMap<>();
    private final ServerLevel level;
    private final Map<BlockPos,Boolean> checked=new HashMap<>();

    FishingWater(ServerLevel level) {
        this.level=level;
    }

    private static List<BlockPos> castOffsets() {
        List<BlockPos> offsets=new ArrayList<>();
        for(int x=-CAST_RANGE;x<=CAST_RANGE;x++) for(int z=-CAST_RANGE;z<=CAST_RANGE;z++) {
            if(x*x+z*z<=CAST_RANGE*CAST_RANGE) offsets.add(new BlockPos(x,0,z));
        }
        offsets.sort(Comparator.comparingDouble(BlockPos.ZERO::distSqr));
        return List.copyOf(offsets);
    }

    static boolean source(BlockState state) {
        var fluid=state.getFluidState();
        return fluid.isSource() && fluid.is(FluidTags.WATER);
    }
    static boolean headroom(BlockState state) {
        return state.isAir() || state.is(Blocks.LILY_PAD);
    }
    static boolean surface(ServerLevel level,BlockPos pos) {
        if(!level.hasChunkAt(pos)) return false;
        var state=level.getBlockState(pos);
        return source(state) && state.getCollisionShape(level,pos).isEmpty() && headroom(level.getBlockState(pos.above()));
    }
    static boolean open(ServerLevel level,BlockPos cast) {
        int x=cast.getX(),z=cast.getZ();
        if(!level.hasChunksAt(x-2,z-2,x+2,z+2) || !surface(level,cast)) return false;
        // calculateOpenWater only reads the hook's level. Never spawn the probe or retain a closed world.
        var reference=BOBBERS.get(level);
        FishingHookAccess probe=reference==null?null:reference.get();
        if(probe==null) {
            probe=(FishingHookAccess)new FishingHook(EntityType.FISHING_BOBBER,level);
            BOBBERS.put(level,new WeakReference<>(probe));
        }
        return probe.belediye$checkWater(cast);
    }

    BlockPos fromBank(BlockPos bank,BlockPos shore,Villager worker,BlockPos searchOrigin,int range) {
        Vec3 feet=Vec3.atBottomCenterOf(bank);
        Vec3 eye=feet.add(0,worker.getEyeHeight(),0);
        for(BlockPos offset:CAST_OFFSETS) {
            BlockPos cast=new BlockPos(bank.getX()+offset.getX(),shore.getY(),bank.getZ()+offset.getZ());
            if(searchOrigin.distSqr(cast)>range*range || feet.distanceToSqr(Vec3.atCenterOf(cast))>CAST_RANGE*CAST_RANGE) continue;
            if((shore.getX()-bank.getX())*offset.getX()+(shore.getZ()-bank.getZ())*offset.getZ()<=0) continue;
            if(checked.computeIfAbsent(cast,p->open(level,p)) && connected(level,shore,cast) && visible(level,worker,eye,cast)) return cast;
        }
        return null;
    }

    /** A separate pond seen beyond an irrigation hole does not make the hole a fishing bank. */
    static boolean connected(ServerLevel level,BlockPos shore,BlockPos cast) {
        if(!surface(level,shore)) return false;
        int dx=cast.getX()-shore.getX(), dz=cast.getZ()-shore.getZ();
        int steps=Math.max(Math.abs(dx),Math.abs(dz));
        BlockPos previous=shore;
        for(int i=1;i<=steps;i++) {
            BlockPos next=shore.offset(Math.round(dx*i/(float)steps),0,Math.round(dz*i/(float)steps));
            if(!surface(level,next)) return false;
            // A diagonal crossing needs a water cell to join its two corners.
            if(next.getX()!=previous.getX() && next.getZ()!=previous.getZ()
                    && !surface(level,new BlockPos(previous.getX(),shore.getY(),next.getZ()))
                    && !surface(level,new BlockPos(next.getX(),shore.getY(),previous.getZ()))) return false;
            previous=next;
        }
        return true;
    }

    static boolean visible(ServerLevel level,Villager worker,Vec3 eye,BlockPos cast) {
        int x=(int)Math.floor(eye.x),z=(int)Math.floor(eye.z);
        if(!level.hasChunksAt(Math.min(x,cast.getX()),Math.min(z,cast.getZ()),Math.max(x,cast.getX()),Math.max(z,cast.getZ()))) return false;
        Vec3 surface=new Vec3(cast.getX()+.5,cast.getY()+.92,cast.getZ()+.5);
        return level.clip(new ClipContext(eye,surface,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,worker)).getType()==HitResult.Type.MISS;
    }
}
