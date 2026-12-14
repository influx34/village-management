package tr.belediye.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FarmBlock.class)
abstract class VillagerFarmlandMixin {
    @Inject(method = "turnToDirt", at = @At("HEAD"), cancellable = true)
    private static void belediye$protectSoilUnderVillager(Entity cause, BlockState state, Level level,
                                                         BlockPos pos, CallbackInfo ci) {
        if (cause instanceof Villager) ci.cancel();
    }
}
