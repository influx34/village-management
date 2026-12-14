package tr.belediye.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.grower.AbstractTreeGrower;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import tr.belediye.work.TreeGrowth;

@Mixin(SaplingBlock.class)
abstract class SaplingGrowthMixin {
    @Redirect(method="advanceTree",at=@At(value="INVOKE",target="Lnet/minecraft/world/level/block/grower/AbstractTreeGrower;growTree(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/ChunkGenerator;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/util/RandomSource;)Z"))
    private boolean belediye$grow(AbstractTreeGrower grower,ServerLevel level,ChunkGenerator generator,BlockPos pos,BlockState state,RandomSource random) {
        return TreeGrowth.grow(grower,level,generator,pos,state,random);
    }
}
