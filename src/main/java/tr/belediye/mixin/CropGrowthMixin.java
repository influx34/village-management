package tr.belediye.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import tr.belediye.work.LaborService;

@Mixin({CropBlock.class, StemBlock.class})
public abstract class CropGrowthMixin {
    @Redirect(method="randomTick",at=@At(value="INVOKE",target="Lnet/minecraft/util/RandomSource;nextInt(I)I"))
    private int belediye$growthRoll(RandomSource random,int bound,BlockState state,ServerLevel level,BlockPos pos,RandomSource tickRandom) {
        int roll=random.nextInt(bound);
        // Vanilla grows on zero. Accept a small fraction of the equally likely ones as well.
        if(roll!=1) return roll;
        int chance=random.nextInt(100);
        return chance<8 && chance<LaborService.cropGrowthBonus(level,pos)?0:roll;
    }
}
