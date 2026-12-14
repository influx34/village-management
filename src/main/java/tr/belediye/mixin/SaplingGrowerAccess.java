package tr.belediye.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(net.minecraft.world.level.block.SaplingBlock.class)
public interface SaplingGrowerAccess {
    @Accessor("treeGrower")
    net.minecraft.world.level.block.grower.AbstractTreeGrower belediye$grower();
}
