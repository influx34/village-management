package tr.belediye.mixin;

import net.minecraft.client.renderer.entity.VillagerRenderer;
import net.minecraft.client.renderer.entity.state.VillagerRenderState;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import tr.belediye.client.WorkerVisual;

@Mixin(VillagerRenderer.class)
abstract class WorkerVisualMixin {
    @Inject(method="extractRenderState(Lnet/minecraft/world/entity/npc/villager/Villager;Lnet/minecraft/client/renderer/entity/state/VillagerRenderState;F)V",at=@At("TAIL"))
    private void belediye$extract(Villager villager, VillagerRenderState state, float partial, CallbackInfo ci) {
        WorkerVisual.update(villager,state,partial,((VillagerRenderer)(Object)this).getTextureLocation(state));
    }
}
