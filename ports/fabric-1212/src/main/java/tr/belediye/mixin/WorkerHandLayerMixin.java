package tr.belediye.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.VillagerModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.entity.layers.CrossedArmsItemLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.entity.state.VillagerRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import tr.belediye.client.WorkerArms;
import tr.belediye.client.WorkerVisual;

@Mixin(CrossedArmsItemLayer.class)
abstract class WorkerHandLayerMixin {
    @Shadow @Final private ItemRenderer itemRenderer;
    @Inject(method="render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;FF)V",
            at=@At("HEAD"),cancellable=true)
    private void belediye$heldTool(PoseStack pose,MultiBufferSource buffers,int light,LivingEntityRenderState state,
                                   float yaw,float pitch,CallbackInfo ci) {
        if (!(state instanceof VillagerRenderState v) ||
                !(((RenderLayer<?,?>)(Object)this).getParentModel() instanceof VillagerModel model)) return;
        WorkerVisual visual=WorkerVisual.at(v);
        if(visual!=null&&tr.belediye.client.FamilyModel.active(visual.appearance()))
            tr.belediye.client.FamilyModel.draw(v,visual,model,pose,buffers,light,v.walkAnimationPos,v.walkAnimationSpeed,v.ageInTicks);
        if (visual==null || !visual.working()) return;
        WorkerArms.render(model,v,visual,itemRenderer,visual.tool(),pose,buffers,light,0,v.xRot,v.walkAnimationPos,v.walkAnimationSpeed);
        ci.cancel();
    }
}
