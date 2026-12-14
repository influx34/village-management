package tr.belediye.mixin;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import tr.belediye.Belediye;
import tr.belediye.CoinItem;

@Mixin(GuiGraphics.class)
abstract class CoinCountMixin {
    @Inject(method="renderItemDecorations(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;IILjava/lang/String;)V",at=@At("HEAD"),cancellable=true)
    private void renderCoins(Font font,ItemStack item,int x,int y,String label,CallbackInfo cb) {
        if(label!=null || !item.is(Belediye.COIN)) return;
        String full=CoinItem.amount(item).toString();
        String[] suffix={"","k","M","G","T"};
        int group=(full.length()-1)/3;
        String compact=group==0 ? full : group<suffix.length ? full.substring(0,full.length()-3*group)+suffix[group] : full.charAt(0)+"e"+(full.length()-1);
        ((GuiGraphics)(Object)this).renderItemDecorations(font,item,x,y,compact);
        cb.cancel();
    }
}
