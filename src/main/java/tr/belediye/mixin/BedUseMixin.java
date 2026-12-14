package tr.belediye.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import tr.belediye.work.RestBeds;

@Mixin(BedBlock.class)
abstract class BedUseMixin {
    // In a crowded room a sleeper's hitbox can drift away from the pillow.
    @Inject(method="kickVillagerOutOfBed",at=@At("HEAD"),cancellable=true)
    private void belediye$givePlayerTime(Level world,BlockPos head,CallbackInfoReturnable<Boolean> result) {
        if(world instanceof ServerLevel level) {
            var outcome=RestBeds.handOff(level,head);
            if(outcome!=null) result.setReturnValue(outcome);
        }
    }
}
