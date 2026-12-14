package tr.belediye.mixin;

import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(AbstractVillager.class)
abstract class ResidentInventoryMixin {
    // The last square in the 36-slot view holds a separately persisted, buyer-owned parcel.
    @ModifyArg(method = "<init>", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/SimpleContainer;<init>(I)V"), index = 0)
    private int belediye$carriedSlots(int original) {
        return (Object)this instanceof Villager ? 35 : original;
    }
}
