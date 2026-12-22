package tr.belediye.mixin;

import com.mojang.datafixers.util.Either;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import tr.belediye.core.ResidentBeds;

@Mixin(ServerPlayer.class)
abstract class PlayerBedMixin {
    @Inject(method="startSleepInBed",at=@At("HEAD"),cancellable=true)
    private void villagewake$personalBed(BlockPos pos,CallbackInfoReturnable<Either<Player.BedSleepingProblem,Unit>> ci){
        if(ResidentBeds.blocked((ServerPlayer)(Object)this,pos))
            ci.setReturnValue(Either.left(Player.BedSleepingProblem.OTHER_PROBLEM));
    }
}
