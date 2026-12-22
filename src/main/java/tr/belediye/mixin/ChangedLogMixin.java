package tr.belediye.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import tr.belediye.work.TreeFamilies;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import tr.belediye.work.TreeOrigins;

@Mixin(LevelChunk.class)
abstract class ChangedLogMixin {
    @Shadow public abstract Level getLevel();
    @Inject(method="setBlockState",at=@At("RETURN"))
    private void belediye$changed(BlockPos pos,BlockState state,boolean moving,CallbackInfoReturnable<BlockState> ci) {
        BlockState before=ci.getReturnValue();
        if(before!=null && before.getBlock() instanceof net.minecraft.world.level.block.BedBlock
                && getLevel() instanceof ServerLevel world && world.getServer().isSameThread())
            tr.belediye.core.ResidentBeds.changed(world,pos,before,state);
        if(before==null || before.is(state.getBlock()) || !(getLevel() instanceof ServerLevel level)) return;
        if(TreeFamilies.log(level,before)) TreeOrigins.get(level).forget(pos);
        // A moved construction log loses its old position. Treat its piston destination as placed.
        if(before.is(Blocks.MOVING_PISTON) && TreeFamilies.log(level,state)) TreeOrigins.get(level).markPlaced(pos);
    }
}
