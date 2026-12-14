package tr.belediye.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(net.minecraft.world.level.block.grower.AbstractMegaTreeGrower.class)
public interface MegaTreeFeatureAccess {
    @Invoker("getConfiguredMegaFeature")
    net.minecraft.resources.ResourceKey<net.minecraft.world.level.levelgen.feature.ConfiguredFeature<?,?>> belediye$mega(net.minecraft.util.RandomSource random);
}
