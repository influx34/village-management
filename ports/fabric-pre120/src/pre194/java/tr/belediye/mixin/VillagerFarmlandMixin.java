package tr.belediye.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Before 1.19.4 turnToDirt has no entity parameter. Only filter trampling within fallOn. */
@Mixin(FarmBlock.class)
abstract class VillagerFarmlandMixin {
    @Redirect(method = "fallOn", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/block/FarmBlock;turnToDirt(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)V"))
    private void belediye$soil(BlockState state,Level world,BlockPos pos,
                               Level source,BlockState original,BlockPos location,Entity cause,float distance) {
        if (!(cause instanceof Villager)) FarmBlock.turnToDirt(state, world, pos);
    }
}
