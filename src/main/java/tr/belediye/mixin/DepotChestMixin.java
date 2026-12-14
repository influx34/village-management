package tr.belediye.mixin;

import tr.belediye.VillageText;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import tr.belediye.work.PersonalDepots;

@Mixin(ChestBlock.class)
abstract class DepotChestMixin {
    @Inject(method="use",at=@At("HEAD"),cancellable=true)
    private void belediye$checkDepot(BlockState state,Level level,BlockPos pos,Player user,InteractionHand hand,
                                      BlockHitResult hit,CallbackInfoReturnable<InteractionResult> callback) {
        if (user instanceof ServerPlayer p && !PersonalDepots.canOpen(p,pos)) {
            p.displayClientMessage(VillageText.key("vault.restricted"),true);
            callback.setReturnValue(InteractionResult.FAIL);
        }
    }
    @Inject(method="use",at=@At("RETURN"))
    private void belediye$chestButton(BlockState state,Level level,BlockPos pos,Player user,InteractionHand hand,
                                       BlockHitResult hit,CallbackInfoReturnable<InteractionResult> callback) {
        if (user instanceof ServerPlayer p) PersonalDepots.opened(p,pos);
    }
    @Inject(method="onRemove",at=@At("HEAD"))
    private void belediye$removeDepot(BlockState old,Level level,BlockPos pos,BlockState next,boolean moved,CallbackInfo callback) {
        if (old.getBlock()!=next.getBlock() && level instanceof ServerLevel world) PersonalDepots.removed(world,pos,old);
    }
}
