package tr.belediye.mixin;

import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(BlockEntityRenderers.class)
public interface SignRenderAccess {
    @Invoker("register")
    static void villagewake$register(BlockEntityType type, BlockEntityRendererProvider provider){
        throw new AssertionError();
    }
}
