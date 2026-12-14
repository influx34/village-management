package tr.belediye.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import tr.belediye.work.FieldBeds;

@Mixin(LevelChunk.class)
abstract class FarmlandDamageMixin {
    @Inject(method="setBlockState",at=@At("HEAD"))
    private void belediye$rememberDamagedBed(BlockPos pos,BlockState next,boolean moving,CallbackInfoReturnable<BlockState> ci) {
        if(!next.is(Blocks.DIRT)) return;
        var chunk=(LevelChunk)(Object)this;
        if(chunk.getLevel() instanceof ServerLevel level && chunk.getBlockState(pos).is(Blocks.FARMLAND))
            FieldBeds.losingFarmland(level,pos);
    }
}
