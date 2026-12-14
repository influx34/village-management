package tr.belediye.mixin;

import net.minecraft.client.renderer.entity.layers.VillagerProfessionLayer;
import net.minecraft.world.entity.npc.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;
import tr.belediye.client.JobRobe;
import tr.belediye.core.ResidentOutfit;

@Mixin(VillagerProfessionLayer.class)
abstract class VillagerOutfitLayerMixin {
    @ModifyArgs(method="render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",
            at=@At(value="INVOKE",ordinal=1,target="Lnet/minecraft/client/renderer/entity/layers/VillagerProfessionLayer;renderColoredCutoutModel(Lnet/minecraft/client/model/EntityModel;Lnet/minecraft/resources/ResourceLocation;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFF)V"))
    private void belediye$dyeProfessionCloth(Args args) {
        if (args.get(5) instanceof Villager v)
            args.set(1,JobRobe.forRole(((ResidentOutfit)v).belediye$outfit(),args.get(1)));
    }
}
