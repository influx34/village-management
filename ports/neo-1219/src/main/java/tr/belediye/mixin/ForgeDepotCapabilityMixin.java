package tr.belediye.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import tr.belediye.platform.DepotTransfer;

@Mixin(value=BlockCapability.class, remap=false)
abstract class ForgeDepotCapabilityMixin {
    @SuppressWarnings("unchecked")
    @Inject(method="getCapability", at=@At("RETURN"), cancellable=true, remap=false)
    private void belediye$guardDepot(Level level, BlockPos pos, BlockState state, BlockEntity entity, Object context,
                                     CallbackInfoReturnable<Object> callback) {
        if ((Object)this != Capabilities.Item.BLOCK || !(callback.getReturnValue() instanceof ResourceHandler<?> raw)) return;
        if (entity == null) entity = level.getBlockEntity(pos);
        if (entity instanceof ChestBlockEntity chest)
            callback.setReturnValue(new DepotTransfer(chest, (ResourceHandler<ItemResource>)raw));
    }
}
