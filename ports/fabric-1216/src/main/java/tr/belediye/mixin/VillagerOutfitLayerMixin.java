package tr.belediye.mixin;

import net.minecraft.client.renderer.entity.layers.VillagerProfessionLayer;
import net.minecraft.client.renderer.entity.state.VillagerRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;
import tr.belediye.client.JobRobe;
import tr.belediye.client.WorkerVisual;

@Mixin(VillagerProfessionLayer.class)
abstract class VillagerOutfitLayerMixin {
    @ModifyArgs(method="render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;FF)V",
            at=@At(value="INVOKE",ordinal=1,target="Lnet/minecraft/client/renderer/entity/layers/VillagerProfessionLayer;renderColoredCutoutModel(Lnet/minecraft/client/model/EntityModel;Lnet/minecraft/resources/ResourceLocation;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;I)V"))
    private void belediye$dyeProfessionCloth(Args args) {
        if(args.get(5) instanceof VillagerRenderState state) {
            var visual=WorkerVisual.at(state);
            if(visual!=null) args.set(1,JobRobe.forRole(visual.role(),args.get(1)));
        }
    }
}
