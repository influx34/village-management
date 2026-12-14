package tr.belediye.core;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;

final class VillagePrices {
    private record Product(String hall,String item) {}
    private record Day(long day,int percent,long net) {
        int at(long today,int stack) {
            if(today<=day) return percent;
            long step=Math.min(5,(Math.abs(net)*5+stack-1)/stack);
            int next=net==0 ? relax(percent,1) : (int)Math.max(-20,Math.min(20,percent+Long.signum(net)*step));
            return relax(next,today-day-1);
        }
        private static int relax(int value,long days) {
            return Integer.signum(value)*Math.max(0,Math.abs(value)-(int)Math.min(10,days)*2);
        }
    }
    private final Map<Product,Day> prices=new HashMap<>();
    private long capDay=Long.MIN_VALUE;
    private final Map<String,Map<String,CraftMargins.Rate>> dailyCaps=new HashMap<>();
    CraftMargins.Rate resaleLimit(String hall,String id,long day) {
        // Trade volume changes tomorrow's prices. All offers today share one snapshot per hall.
        if(day!=capDay) { dailyCaps.clear(); capDay=day; }
        return dailyCaps.computeIfAbsent(hall,key->CraftMargins.limits(product->{
            var offer=VillageCatalog.offer(product);
            return offer==null || offer.librarianOnly() ? 0 : unit(key,offer,day);
        })).get(id);
    }
    static long today(MinecraftServer server) {return Math.floorDiv(server.overworld().getDayTime(),24000L);}
    int percent(String hall,VillageCatalog.Offer offer,long day) {
        Day p=prices.get(new Product(hall,offer.id()));
        return p==null?0:p.at(day,offer.count());
    }
    int unit(String hall,VillageCatalog.Offer offer,long day) {
        return offer.atPercent(percent(hall,offer,day)).quote(1).price();
    }
    void trade(String hall,VillageCatalog.Offer offer,long today,int quantity) {
        if(VillageEconomy.isMoneyExchange(offer.item())) return;
        var key=new Product(hall,offer.id());
        var before=prices.getOrDefault(key,new Day(today,0,0));
        long day=Math.max(today,before.day);
        long net=(day==before.day?before.net:0)+quantity;
        prices.put(key,new Day(day,before.at(day,offer.count()),net));
    }
    void forget(String hall){ prices.keySet().removeIf(k->k.hall.equals(hall)); dailyCaps.remove(hall); }
    ListTag save(){
        ListTag list=new ListTag();
        prices.forEach((key,p)->{
            CompoundTag n=new CompoundTag();
            n.putString("Hall",key.hall);n.putString("Product",key.item);n.putLong("Day",p.day);
            n.putInt("Percent",p.percent);n.putLong("Net",p.net);list.add(n);
        });
        return list;
    }
    void load(CompoundTag root){
        dailyCaps.clear();
        for(Tag tag:root.getList("MarketPrices",Tag.TAG_COMPOUND)){
            CompoundTag n=(CompoundTag)tag;
            prices.put(new Product(n.getString("Hall"),n.getString("Product")),new Day(n.getLong("Day"),n.getInt("Percent"),n.getLong("Net")));
        }
    }
}
