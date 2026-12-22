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
    private static String token(int slot,ItemStack stack,long[] payments) {
        return selection(slot,stack)+":"+java.util.Arrays.hashCode(payments);
    }
    static long[] payments(VillageData data,String hall,VillageCatalog.Offer offer,ItemStack stack,long day) {
        int max=Math.min(stack.getCount(),offer.count());
        long[] totals=new long[max+1];
        String family=VillagePrices.family(offer.id());
        int durability=stack.getMaxDamage(), left=durability-stack.getDamageValue();
        // Every recipe input is non-increasing over this sale. If even the last unit's
        // cheapest route covers the first payout, no intermediate cap can bind.
        var floor=data.market.limit(hall,offer.id(),day,family,1-max);
        boolean inspect=floor!=null && floor.payout(1,0,0)<data.market.unit(hall,offer,day)/2L+1;
        for(int i=0;i<max;i++) {
            int unit=saleUnit(data,hall,offer,stack,day,family,-i);
            long amount=VillageCatalog.resalePayout(unit,1,left,durability);
            var cap=!inspect?null:i==max-1?floor:data.market.limit(hall,offer.id(),day,family,-i);
            if(cap!=null)amount=Math.min(amount,cap.payout(1,left,durability));
            totals[i+1]=totals[i]+amount;
        }
        return totals;
    }
    // A filled water bottle, an empty brewing base and a healing potion share
    // one item ID. Use the actual contents for both the preview and payment.
    private static int saleUnit(VillageData data,String hall,VillageCatalog.Offer offer,ItemStack stack,long day,String moving,int offset) {
        int normal=data.market.shifted(hall,offer,day,moving,offset);
        if((stack.is(Items.POTION)||stack.is(Items.SPLASH_POTION)||stack.is(Items.LINGERING_POTION))
                && PotionUtils.getMobEffects(stack).isEmpty()) {
            int bottle=data.market.shifted(hall,VillageCatalog.offer("glass_bottle"),day,moving,offset);
            var bottleLimit=data.market.limit(hall,"glass_bottle",day,moving,offset);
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
        record Line(String id,int amount,net.minecraft.nbt.CompoundTag tag) {}
        var curves=new java.util.HashMap<Line,long[]>();
        for(int slot=0;slot<bag.size();slot++) {
            var stack=bag.get(slot);
            String id=TradeCatalog.id(stack.getItem());
            if(stack.isEmpty() || !known.contains(id)) continue;
            var offer=VillageCatalog.offer(id);
            if(offer==null) continue;
            var row=new JsonObject();
            row.addProperty("id",id);
            VillageText.itemLabel(row,stack);
            var line=new Line(id,stack.getCount(),stack.getTag());
            long[] payments=curves.computeIfAbsent(line,k->payments(data,trader.hall,offer,stack,day));
            row.addProperty("selection",token(slot,stack,payments));
            var totals=new JsonArray();
            for(long amount:payments) totals.add(amount);
            row.add("totals",totals);
            int unit=saleUnit(data,trader.hall,offer,stack,day,"",0);
            int durability=stack.getMaxDamage();
            if(payments[1]<VillageCatalog.resalePayout(unit,1,durability-stack.getDamageValue(),durability))
                row.addProperty("capped",true);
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
        if(trader.bed==null && !trader.hall.isEmpty())return tr.belediye.work.WorkStatus.NO_BED.description();
        if(trader.life.family.maternityLeave())return tr.belediye.work.WorkStatus.MATERNITY.description();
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
        if(!stack.is(offer.item())) return "Envanter veya fiyat değişti. Ürünü tekrar seç.";
        long[] payments=payments(data,trader.hall,offer,stack,day);
        if(!stack.is(offer.item()) || quantity<1 || quantity>Math.min(stack.getCount(),offer.count())
                || !terms.equals(token(slot,stack,payments)+":"+quantity)) return "Envanter veya fiyat değişti. Ürünü tekrar seç.";
        if(space(trader,stack)<quantity) return "Envanterimde bu kadar yer yok. Yarın tekrar gel.";
        long payout=payments[quantity];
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
