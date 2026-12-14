package tr.belediye.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import tr.belediye.work.FieldBeds;

@Mixin(ServerPlayerGameMode.class)
abstract class PlayerSeedMixin {
    @Unique private FieldBeds.Planting belediye$planting;

    @Inject(method="useItemOn",at=@At("HEAD"))
    private void belediye$beforeSowing(ServerPlayer player,Level world,ItemStack held,InteractionHand hand,
                                      BlockHitResult hit,CallbackInfoReturnable<InteractionResult> ci) {
        belediye$planting=world instanceof ServerLevel level?FieldBeds.planting(level,hit,held):null;
    }
    @Inject(method="useItemOn",at=@At("RETURN"))
    private void belediye$afterSowing(ServerPlayer player,Level world,ItemStack held,InteractionHand hand,
                                     BlockHitResult hit,CallbackInfoReturnable<InteractionResult> ci) {
        var planting=belediye$planting;
        belediye$planting=null;
        if(planting!=null && ci.getReturnValue().consumesAction() && world instanceof ServerLevel level) planting.remember(level);
    }
}
