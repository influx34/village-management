package tr.belediye.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(net.minecraft.world.level.block.grower.AbstractTreeGrower.class)
public interface TreeFeatureAccess {
    @Invoker("getConfiguredFeature")
    net.minecraft.resources.ResourceKey<net.minecraft.world.level.levelgen.feature.ConfiguredFeature<?,?>> belediye$feature(net.minecraft.util.RandomSource random,boolean flowers);
}
