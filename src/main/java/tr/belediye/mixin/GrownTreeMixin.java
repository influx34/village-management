package tr.belediye.mixin;

import java.util.List;
import java.util.HashSet;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import tr.belediye.work.TreeFamilies;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelSimulatedReader;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.TreeFeature;
import net.minecraft.world.level.levelgen.feature.configurations.TreeConfiguration;
import net.minecraft.world.level.levelgen.feature.foliageplacers.FoliagePlacer;
import net.minecraft.world.level.levelgen.feature.trunkplacers.TrunkPlacer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import tr.belediye.work.TreeGrowth;

@Mixin(TreeFeature.class)
abstract class GrownTreeMixin {
    @ModifyVariable(method="doPlace",at=@At("HEAD"),argsOnly=true)
    private FoliagePlacer.FoliageSetter belediye$leaves(FoliagePlacer.FoliageSetter original) {
        return TreeGrowth.observeLeaves(original);
    }
    @Redirect(method="doPlace",at=@At(value="INVOKE",target="Lnet/minecraft/world/level/levelgen/feature/trunkplacers/TrunkPlacer;placeTrunk(Lnet/minecraft/world/level/LevelSimulatedReader;Ljava/util/function/BiConsumer;Lnet/minecraft/util/RandomSource;ILnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/levelgen/feature/configurations/TreeConfiguration;)Ljava/util/List;"))
    private List<FoliagePlacer.FoliageAttachment> belediye$grown(TrunkPlacer placer,LevelSimulatedReader reader,
            BiConsumer<BlockPos,BlockState> place,RandomSource random,int height,BlockPos base,TreeConfiguration config) {
        // New-chunk biome decoration uses WorldGenRegion; only record actual in-world growth.
        if(!(reader instanceof ServerLevel level)) return placer.placeTrunk(reader,place,random,height,base,config);
        var logs=new HashSet<BlockPos>();
        var result=placer.placeTrunk(reader,(pos,state)->{
            place.accept(pos,state);
            if(TreeFamilies.log(level,state) && level.getBlockState(pos).is(state.getBlock())) logs.add(pos.immutable());
        },random,height,base,config);
        if(!logs.isEmpty()) TreeGrowth.trunk(level,logs);
        return result;
    }
}
