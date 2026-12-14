package tr.belediye.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.ChestBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import tr.belediye.Belediye;
import tr.belediye.work.PersonalDepots;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class MunicipalAccessMixin {
    @Redirect(method="handleUseItemOn",at=@At(value="INVOKE",target="Lnet/minecraft/server/level/ServerLevel;mayInteract(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/core/BlockPos;)Z"))
    private boolean belediye$openProtectedDesk(ServerLevel level, Player player, BlockPos pos, ServerboundUseItemOnPacket packet) {
        if(level.mayInteract(player,pos)) return true;
        if(player.isSpectator() || player.isSecondaryUseActive() || !level.getWorldBorder().isWithinBounds(pos)) return false;
        var state=level.getBlockState(pos);
        if(state.is(Belediye.DESK) || state.is(Belediye.TREASURY)
                || state.getBlock() instanceof ChestBlock && PersonalDepots.serviceHall(level,pos)!=null) {
            state.use(level,player,packet.getHand(),packet.getHitResult());
        }
        return false;
    }
}
