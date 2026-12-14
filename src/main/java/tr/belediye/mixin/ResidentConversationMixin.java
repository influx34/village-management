package tr.belediye.mixin;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import tr.belediye.ResidentConversation;

@Mixin(Mob.class)
abstract class ResidentConversationMixin {
    @Inject(method="serverAiStep",at=@At("HEAD"),cancellable=true)
    private void belediye$pauseConversation(CallbackInfo ci) {
        if ((Object)this instanceof Villager v && ResidentConversation.paused(v)) {
            v.setSpeed(0);
            v.setXxa(0);
            v.setZza(0);
            v.setJumping(false);
            v.setDeltaMovement(v.getDeltaMovement().multiply(0,1,0));
            ci.cancel();
        }
    }
}
