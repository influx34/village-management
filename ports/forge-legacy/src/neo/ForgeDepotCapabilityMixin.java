package tr.belediye.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import tr.belediye.platform.ForgeEvents;

/** NeoForge 20.3 moved vanilla chest handlers to the block capability registry. */
@Mixin(value=BlockCapability.class, remap=false)
abstract class ForgeDepotCapabilityMixin {
    @Inject(method="getCapability", at=@At("RETURN"), cancellable=true, remap=false)
    private void belediye$guardDepot(Level level, BlockPos pos, BlockState state, BlockEntity entity, Object context,
                                     CallbackInfoReturnable<Object> callback) {
        if ((Object)this != Capabilities.ItemHandler.BLOCK ||
                !(callback.getReturnValue() instanceof IItemHandlerModifiable inventory)) return;
        if (entity == null) entity = level.getBlockEntity(pos);
        if (entity instanceof ChestBlockEntity chest) callback.setReturnValue(ForgeEvents.protect(chest, inventory));
    }
}
