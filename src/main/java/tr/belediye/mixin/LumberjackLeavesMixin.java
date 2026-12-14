package tr.belediye.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import tr.belediye.work.LumberjackJobs;

@Mixin(LeavesBlock.class)
abstract class LumberjackLeavesMixin {
    @Inject(method="randomTick",at=@At("HEAD"))
    private void belediye$beforeNaturalDecay(BlockState state,ServerLevel level,BlockPos pos,RandomSource random,CallbackInfo ci) {
        LumberjackJobs.beforeDecay(level,pos,state);
    }
    @Inject(method="randomTick",at=@At("RETURN"))
    private void belediye$afterNaturalDecay(BlockState state,ServerLevel level,BlockPos pos,RandomSource random,CallbackInfo ci) {
        LumberjackJobs.afterDecay(level,pos);
    }
}
