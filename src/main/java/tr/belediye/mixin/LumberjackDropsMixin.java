package tr.belediye.mixin;

import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import tr.belediye.work.LumberjackJobs;

@Mixin(ItemEntity.class)
abstract class LumberjackDropsMixin {
    @Inject(method="tryToMerge(Lnet/minecraft/world/entity/item/ItemEntity;)V",at=@At("HEAD"),cancellable=true)
    private void belediye$keepHarvestSeparate(ItemEntity other,CallbackInfo cb) {
        if(!LumberjackJobs.compatibleDrops((ItemEntity)(Object)this,other)) cb.cancel();
    }
}
