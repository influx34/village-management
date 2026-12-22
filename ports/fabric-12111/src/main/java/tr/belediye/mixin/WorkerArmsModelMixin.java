package tr.belediye.mixin;

import net.minecraft.client.model.npc.VillagerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.VillagerRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import tr.belediye.client.WorkerVisual;

@Mixin(VillagerModel.class)
abstract class WorkerArmsModelMixin {
    @Unique private ModelPart belediye$hiddenFold;
    @Inject(method="setupAnim(Lnet/minecraft/client/renderer/entity/state/VillagerRenderState;)V",at=@At("HEAD"))
    private void belediye$restoreFold(VillagerRenderState state, CallbackInfo ci) {
        if (belediye$hiddenFold!=null) {
            belediye$hiddenFold.visible=true;
            belediye$hiddenFold=null;
        }
    }
    @Inject(method="setupAnim(Lnet/minecraft/client/renderer/entity/state/VillagerRenderState;)V",at=@At("TAIL"))
    private void belediye$foldedArms(VillagerRenderState state, CallbackInfo ci) {
        var visual=WorkerVisual.at(state);
        var root=((VillagerModel)(Object)this).root();
        root.visible=visual==null || !tr.belediye.client.FamilyModel.active(visual.appearance());
        if (visual==null || !visual.working() || !root.hasChild("arms")) return;
        ModelPart folded=root.getChild("arms");
        if (folded.visible) {
            folded.visible=false;
            belediye$hiddenFold=folded;
        }
    }
}
