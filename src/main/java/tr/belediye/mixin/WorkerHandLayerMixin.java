package tr.belediye.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.VillagerModel;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.CrossedArmsItemLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.Villager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import tr.belediye.client.WorkerArms;
import tr.belediye.core.WorkerEquipment;

@Mixin(CrossedArmsItemLayer.class)
abstract class WorkerHandLayerMixin {
    @Shadow @Final private ItemInHandRenderer itemInHandRenderer;
    @Inject(method="render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",
            at=@At("HEAD"),cancellable=true)
    private void belediye$heldTool(PoseStack pose,MultiBufferSource buffers,int light,LivingEntity entity,
                                    float walk,float speed,float partial,float age,float yaw,float pitch,CallbackInfo cb) {
        if (!(entity instanceof Villager v)
                || !(((RenderLayer<?,?>)(Object)this).getParentModel() instanceof VillagerModel<?> model)) return;
        if(tr.belediye.client.FamilyModel.active(v))
            tr.belediye.client.FamilyModel.draw(v,model,pose,buffers,light,walk,speed,age);
        if(!WorkerArms.working(v)) return;
        WorkerArms.render(model,v,itemInHandRenderer,WorkerEquipment.displayedTool(v),pose,buffers,light,partial,pitch,walk,speed);
        cb.cancel();
    }
}
