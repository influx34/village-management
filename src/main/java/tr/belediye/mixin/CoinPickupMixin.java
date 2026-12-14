package tr.belediye.mixin;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import tr.belediye.Belediye;
import tr.belediye.CoinItem;

@Mixin(Inventory.class)
abstract class CoinPickupMixin {
    @Inject(method="add(ILnet/minecraft/world/item/ItemStack;)Z",at=@At("HEAD"),cancellable=true)
    private void mergeCoins(int slot,ItemStack incoming,CallbackInfoReturnable<Boolean> result) {
        if(!incoming.is(Belediye.COIN)) return;
        Inventory inv=(Inventory)(Object)this;
        for(int i=0;i<inv.getContainerSize();i++) {
            if((slot<0 || slot==i) && CoinItem.merge(inv.getItem(i),incoming)) {
                inv.setChanged();result.setReturnValue(true);return;
            }
        }
    }
}
