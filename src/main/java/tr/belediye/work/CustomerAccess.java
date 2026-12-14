package tr.belediye.work;

import java.util.HashSet;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Trading residents can change where they stand, without moving a customer or their property. */
public final class CustomerAccess {
    private CustomerAccess() {}
    private record Shore(FishingRoute route,long expires) {}
    private static final Map<Villager,Shore> shores=new WeakHashMap<>();

    public static boolean returningToShore(Villager v) {
        var shore=shores.get(v);
        return shore!=null && shore.route!=null && shore.expires>v.level().getGameTime()
                && v.level().getFluidState(v.blockPosition()).is(FluidTags.WATER);
    }

    public static boolean seekDryGround(ServerLevel level,Villager v) {
        BlockPos start=v.blockPosition();
        if(!level.getFluidState(start).is(FluidTags.WATER) || v.isPassenger()) {
            shores.remove(v);
            return false;
        }
        long now=level.getGameTime();
        var shore=shores.get(v);
        if(shore==null || now>=shore.expires || shore.route!=null && !FishingSite.safeBank(level,shore.route.destination())) {
            var options=new HashSet<BlockPos>();
            for(var p:BlockPos.betweenClosed(start.offset(-6,-1,-6),start.offset(6,2,6))) {
                if(FishingSite.safeBank(level,p)) options.add(p.immutable());
            }
            shore=new Shore(FishingRoute.plan(level,v,options),now+80);
            shores.put(v,shore);
        }
        if(shore.route==null) return false;
        JobOperations.walkForWork(v,new WalkTarget(shore.route.next(v),.65F,0),20);
        return true;
    }

    public static boolean approach(ServerLevel level,Villager v,ServerPlayer buyer) {
        var center=buyer.blockPosition();
        var goals=new HashSet<BlockPos>();
        for(var p:BlockPos.betweenClosed(center.offset(-3,-2,-3),center.offset(3,2,3))) {
            var feet=Vec3.atBottomCenterOf(p);
            if(feet.distanceToSqr(buyer.position())>9 || !FishingSite.safeBank(level,p)
                    || !level.noCollision(v,v.getDimensions(v.getPose()).makeBoundingBox(feet))) continue;
            var ray=new ClipContext(feet.add(0,v.getEyeHeight(),0),buyer.getEyePosition(),
                    ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,v);
            if(level.clip(ray).getType()==HitResult.Type.MISS) goals.add(p.immutable());
        }
        var route=FishingRoute.plan(level,v,goals);
        if(route==null) return false;
        JobOperations.walkForWork(v,new WalkTarget(route.next(v),.5F,0),20);
        return true;
    }
}
