package tr.belediye.mixin;

import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraftforge.items.IItemHandlerModifiable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import tr.belediye.platform.ForgeEvents;

@Mixin(ChestBlockEntity.class)
abstract class ForgeDepotCapabilityMixin {
    // createHandler is added by Forge itself. Its name is not in the vanilla mappings.
    @Inject(method = "createHandler", at = @At("RETURN"), cancellable = true, remap = false)
    private void belediye$guardDepot(CallbackInfoReturnable<IItemHandlerModifiable> callback) {
        callback.setReturnValue(ForgeEvents.protect((ChestBlockEntity)(Object)this, callback.getReturnValue()));
    }
}
