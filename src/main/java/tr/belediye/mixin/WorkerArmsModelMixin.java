package tr.belediye.mixin;

import net.minecraft.client.model.VillagerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import tr.belediye.client.WorkerArms;

@Mixin(VillagerModel.class)
abstract class WorkerArmsModelMixin {
    @Shadow @Final private ModelPart root;
    @Unique private ModelPart belediye$hiddenFold;

    @Inject(method="setupAnim",at=@At("HEAD"))
    private void belediye$restoreFold(Entity entity,float walk,float speed,float age,float yaw,float pitch,CallbackInfo cb) {
        if (belediye$hiddenFold!=null) {
            belediye$hiddenFold.visible=true;
            belediye$hiddenFold=null;
        }
    }

    @Inject(method="setupAnim",at=@At("TAIL"))
    private void belediye$foldedArms(Entity entity,float walk,float speed,float age,float yaw,float pitch,CallbackInfo cb) {
        root.visible=!(entity instanceof net.minecraft.world.entity.npc.Villager v && tr.belediye.client.FamilyModel.active(v));
        if (!WorkerArms.working(entity) || !root.hasChild("arms")) return;
        ModelPart folded=root.getChild("arms");
        if (folded.visible) {
            folded.visible=false;
            belediye$hiddenFold=folded;
        }
    }
}
