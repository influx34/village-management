package tr.belediye.mixin;

import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import tr.belediye.Belediye;
import tr.belediye.CoinItem;

@Mixin(AbstractContainerMenu.class)
abstract class CoinQuickMoveMixin {
    @Inject(method="moveItemStackTo",at=@At("HEAD"),cancellable=true)
    private void mergeCoins(ItemStack incoming,int start,int end,boolean reverse,CallbackInfoReturnable<Boolean> result) {
        if(!incoming.is(Belediye.COIN)) return;
        var menu=(AbstractContainerMenu)(Object)this;
        for(int i=0;i<end-start;i++) {
            var slot=menu.getSlot(reverse?end-1-i:start+i);
            if(slot.mayPlace(incoming) && CoinItem.merge(slot.getItem(),incoming)) {
                slot.setChanged();result.setReturnValue(true);return;
            }
        }
    }
}
