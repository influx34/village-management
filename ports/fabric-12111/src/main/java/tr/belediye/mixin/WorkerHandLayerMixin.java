package tr.belediye.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.npc.VillagerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.CrossedArmsItemLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.HoldingEntityRenderState;
import net.minecraft.client.renderer.entity.state.VillagerRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import tr.belediye.client.WorkerArms;
import tr.belediye.client.WorkerVisual;

@Mixin(CrossedArmsItemLayer.class)
abstract class WorkerHandLayerMixin {
    @Inject(method="submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/HoldingEntityRenderState;FF)V",
            at=@At("HEAD"),cancellable=true)
    private void belediye$heldTool(PoseStack pose,SubmitNodeCollector buffers,int light,HoldingEntityRenderState state,
                                   float yaw,float pitch,CallbackInfo ci) {
        if (!(state instanceof VillagerRenderState v) ||
                !(((RenderLayer<?,?>)(Object)this).getParentModel() instanceof VillagerModel model)) return;
        WorkerVisual visual=WorkerVisual.at(v);
        if(visual!=null&&tr.belediye.client.FamilyModel.active(visual.appearance()))
            tr.belediye.client.FamilyModel.draw(v,visual,model,pose,buffers,light,v.walkAnimationPos,v.walkAnimationSpeed,v.ageInTicks);
        if (visual==null || !visual.working()) return;
        WorkerArms.render(model,v,visual,visual.tool(),pose,buffers,light,0,v.xRot,v.walkAnimationPos,v.walkAnimationSpeed);
        ci.cancel();
    }
}
