package tr.belediye.core;

import tr.belediye.VillageText;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.Objects;
import java.util.Set;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import tr.belediye.CoinItem;

final class MerchantSales {
    static void openDay(VillageData data,VillageData.Resident trader,long day) {
        if(day<=trader.stockDay) return;
        trader.stock.clearContent();
        trader.stockDay=day;
        data.setDirty();
    }
    private static int space(VillageData.Resident trader,ItemStack incoming) {
        int space=0;
        for(int i=0;i<trader.stock.getContainerSize();i++) {
            var stored=trader.stock.getItem(i);
            if(stored.isEmpty()) space+=incoming.getMaxStackSize();
            else if(ItemStack.isSameItemSameTags(stored,incoming)) space+=stored.getMaxStackSize()-stored.getCount();
        }
        return space;
    }
    private static String selection(int slot,ItemStack stack) {
        return slot+":"+stack.getCount()+":"+Objects.hashCode(stack.getTag());
    }
    private static String token(int slot, ItemStack stack,int unit,CraftMargins.Rate cap) {
        return selection(slot,stack)+":"+unit+(cap==null?"":"~"+cap.token());
    }
    // A filled water bottle, an empty brewing base and a healing potion share
    // one item ID. Use the actual contents for both the preview and payment.
    private static int saleUnit(VillageData data,String hall,VillageCatalog.Offer offer,ItemStack stack,long day) {
        int normal=data.market.unit(hall,offer,day);
        if((stack.is(Items.POTION)||stack.is(Items.SPLASH_POTION)||stack.is(Items.LINGERING_POTION))
                && PotionUtils.getMobEffects(stack).isEmpty()) {
            int bottle=data.market.unit(hall,VillageCatalog.offer("glass_bottle"),day);
            var bottleLimit=data.market.resaleLimit(hall,"glass_bottle",day);
            if(bottleLimit!=null) bottle=Math.min(bottle,Math.toIntExact(2*bottleLimit.payout(1,0,0)));
            return Math.min(normal,bottle);
        }
        return normal;
    }

    static JsonArray view(ServerPlayer player,VillageData data,VillageData.Resident trader) {
        JsonArray rows=new JsonArray();
        long day=VillagePrices.today(player.serverLevel().getServer());
        openDay(data,trader,day);
        Set<String> known=data.discoveries.getOrDefault(trader.hall,Set.of());
        var bag=player.getInventory().items;
        for(int slot=0;slot<bag.size();slot++) {
            var stack=bag.get(slot);
            String id=TradeCatalog.id(stack.getItem());
            if(stack.isEmpty() || !known.contains(id)) continue;
            var offer=VillageCatalog.offer(id);
            if(offer==null) continue;
            var row=new JsonObject();
            row.addProperty("id",id);
            VillageText.itemLabel(row,stack);
            int unit=saleUnit(data,trader.hall,offer,stack,day);
            var cap=data.market.resaleLimit(trader.hall,id,day);
            row.addProperty("selection",token(slot,stack,unit,cap));
            if(cap!=null) {
                row.addProperty("capN",cap.numerator().toString());
                row.addProperty("capD",cap.denominator().toString());
            }
            row.addProperty("room",space(trader,stack));
            row.addProperty("count",Math.min(stack.getCount(),offer.count()));
            row.addProperty("unit",unit);
            if(stack.getMaxDamage()>0) {
                row.addProperty("durability",stack.getMaxDamage());
                row.addProperty("remaining",Math.max(0,stack.getMaxDamage()-stack.getDamageValue()));
            }
            rows.add(row);
        }
        return rows;
    }

    static String sell(ServerPlayer player,VillageData data,VillageData.Resident trader,String id,String terms) {
        if(player.isSpectator()) return "Teslimat için oyuna katıl.";
        if(trader.role!=VillageCatalog.Role.MERCHANT || trader.hall.isEmpty()) return "Kayıtlı bir tüccarla konuş.";
        if(!data.discoveries.getOrDefault(trader.hall,Set.of()).contains(id)) return "Ürün henüz keşfedilmedi.";
        var offer=VillageCatalog.offer(id);
        if(offer==null) return "Bu ürün katalogda yok.";
        var fields=terms.split(":",-1);
        if(fields.length!=5) return "Satış seçimi geçersiz.";
        int slot,quantity;
        try {slot=Integer.parseInt(fields[0]);quantity=Integer.parseInt(fields[4]);}
        catch(NumberFormatException invalid){return "Satış adedi veya yuva geçersiz.";}
        var inv=player.getInventory();
        if(slot<0 || slot>=inv.items.size()) return "Envanter yuvası geçersiz.";
        var stack=inv.items.get(slot);
        long day=VillagePrices.today(player.serverLevel().getServer());
        openDay(data,trader,day);
        int unit=saleUnit(data,trader.hall,offer,stack,day);
        var cap=data.market.resaleLimit(trader.hall,id,day);
        if(!stack.is(offer.item()) || quantity<1 || quantity>Math.min(stack.getCount(),offer.count())
                || !terms.equals(token(slot,stack,unit,cap)+":"+quantity)) return "Envanter veya fiyat değişti. Ürünü tekrar seç.";
        if(space(trader,stack)<quantity) return "Envanterimde bu kadar yer yok. Yarın tekrar gel.";
        int durability=stack.getMaxDamage();
        long payout=VillageCatalog.resalePayout(unit,quantity,durability-stack.getDamageValue(),durability);
        if(cap!=null) payout=Math.min(payout,cap.payout(quantity,durability-stack.getDamageValue(),durability));
        if(payout<1) return "Satış bedeli 1 madeni paranın altında.";
        long funds=trader.wallet.cash.get(VillageEconomy.Coin.MINT);
        if(funds==0 || funds<payout) return "Param yetmiyor. Bakiyem: "+funds+" madeni para.";
        var sold=inv.removeItem(slot,quantity);
        if(!CoinItem.credit(player,payout)) {
            if(inv.getItem(slot).isEmpty()) inv.setItem(slot,sold); else inv.getItem(slot).grow(quantity);
            inv.setChanged();
            return "Ödeme için envanterinde bir yuva aç.";
        }
        trader.wallet.cash.add(VillageEconomy.Coin.MINT,-payout);
        trader.stock.addItem(sold);
        data.market.trade(trader.hall,offer,day,-quantity);
        data.setDirty();inv.setChanged();
        return quantity+" adet satıldı. Ödeme: "+payout+" madeni para.";
    }
}
