package tr.belediye.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import tr.belediye.core.VillageService;
import tr.belediye.work.RestBeds;

@Mixin(LivingEntity.class)
abstract class ResidentSleepMixin {
    @Inject(method = "startSleeping", at = @At("HEAD"), cancellable = true)
    private void belediye$letPlayerUseBed(BlockPos bed, CallbackInfo info) {
        if ((Object)this instanceof Villager resident && resident.level() instanceof ServerLevel level
                && RestBeds.reservedForPlayer(level, bed)
                && VillageService.isRegistered(level, resident)) info.cancel();
    }
}
