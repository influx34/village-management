package tr.belediye.work;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Physical footing shared by quarry excavation and stair repair. */
final class MiningFooting {
    private MiningFooting() {}

    static final String NO_SIDE = "Bloğun yanında yürüyerek ulaşabileceği sağlam ve güvenli bir basamak gerekiyor.";

    static boolean safe(ServerLevel level, BlockPos feet, BlockPos target) {
        if (Math.abs(feet.getX()-target.getX()) + Math.abs(feet.getZ()-target.getZ()) != 1
                || !FishingSite.safeBank(level,feet)) return false;
        BlockPos ground = feet.below();
        BlockState support = level.getBlockState(ground);
        if (!support.getFluidState().isEmpty()) return false;
        while (support.getBlock() instanceof FallingBlock) {
            ground = ground.below();
            support = level.getBlockState(ground);
            if (FallingBlock.isFree(support)) return false;
        }
        return true;
    }

    static boolean ready(ServerLevel level, Villager v, BlockPos target) {
        BlockPos feet = v.blockPosition();
        if (!v.onGround() || Math.abs(v.getY()-feet.getY()) > .02 || !safe(level,feet,target)) return false;
        var body = v.getBoundingBox();
        if (body.maxX > target.getX() && body.minX < target.getX()+1
                && body.maxZ > target.getZ() && body.minZ < target.getZ()+1) return false;
        return LaborService.canWorkFrom(v,target,v.position(),v.getEyePosition());
    }

    static Set<BlockPos> sides(ServerLevel level, Villager v, BlockPos target) {
        var goals = new HashSet<BlockPos>();
        for (BlockPos feet : FishingSite.nearbyFeet(level,target,v)) {
            Vec3 center = Vec3.atBottomCenterOf(feet);
            if (safe(level,feet,target) && LaborService.canWorkFrom(v,target,center,center.add(0,v.getEyeHeight(),0)))
                goals.add(feet);
        }
        return goals;
    }
}
