package tr.belediye.mixin;

import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.AcquirePoi;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.Villager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import tr.belediye.work.NightRest;

@Mixin(AcquirePoi.class)
abstract class BedClaimMixin {
    @Shadow @Final private MemoryModuleType<GlobalPos> memoryToAcquire;
    @Inject(method="checkExtraStartConditions(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/PathfinderMob;)Z",
            at=@At("HEAD"),cancellable=true)
    private void belediye$oneBedSearch(ServerLevel level, PathfinderMob mob, CallbackInfoReturnable<Boolean> result) {
        if(memoryToAcquire==MemoryModuleType.HOME && mob instanceof Villager v && NightRest.manages(v))
            result.setReturnValue(false);
    }
}
