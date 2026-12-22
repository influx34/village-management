package tr.belediye.core;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;

public final class VillagePrices {
    // One price point is 32 ticks. Keep fractional changes across trades and saves.
    private static final int BELOW=-2880, ABOVE=3200, STEP=10;
    private record Product(String hall,String item) {}
    private record Day(long day,int ticks) {
        int at(long today) {
            long idle=Math.min(10,Math.max(0,today-day-1));
            return Integer.signum(ticks)*Math.max(0,Math.abs(ticks)-(int)idle*320);
        }
    }
    private final Map<Product,Day> prices=new HashMap<>();
    private final Map<String,Long> revisions=new HashMap<>();
    private static final java.util.regex.Pattern COLORS=java.util.regex.Pattern.compile(
            "^(?:white|light_gray|gray|black|brown|red|orange|yellow|lime|green|cyan|light_blue|blue|purple|magenta|pink)_(wool|carpet|bed|banner|concrete|concrete_powder|glazed_terracotta|terracotta|stained_glass|stained_glass_pane|candle|shulker_box|dye|harness|bundle)$");
    static String family(String id) {
        if(id.equals("charcoal"))return "coal";
        var heat=FurnacePrices.process(id);
        if(heat!=null && VillageCatalog.offer(heat.material())!=null)return family(heat.material());
        var m=COLORS.matcher(id);
        return m.matches()?"white_"+m.group(1):id;
    }
    long revision(String hall){return revisions.getOrDefault(hall,0L);}
    private static int clamp(long ticks){return (int)Math.max(BELOW,Math.min(ABOVE,ticks));}
    static long today(MinecraftServer server) {return Math.floorDiv(server.overworld().getDayTime(),24000L);}
    private int pressure(String hall,String family,long day){
        Day p=prices.get(new Product(hall,family));
        return p==null?0:p.at(day);
    }
    int percent(String hall,VillageCatalog.Offer offer,long day) {
        return fixed(offer)?0:pressure(hall,family(offer.id()),day)/32;
    }
    com.google.gson.JsonObject snapshot(String hall,long day) {
        var obj=new com.google.gson.JsonObject();
        prices.forEach((k,p)->{if(k.hall.equals(hall) && p.at(day)!=0)obj.addProperty(k.item,p.at(day));});
        return obj;
    }
    // Raw metal can be smelted and minted. An ordinary 20% discount here
    // would pay out more coins than went into the order, bypassing resale.
    private static boolean fixed(VillageCatalog.Offer offer) {
        return VillageEconomy.isMoneyExchange(offer.item()) || switch(offer.id()) {
            case "raw_copper","raw_copper_block","raw_gold","raw_gold_block","raw_iron","raw_iron_block" -> true;
            default -> false;
        };
    }
    private static int price(VillageCatalog.Offer offer,java.util.function.ToIntFunction<String> ticks) {
        if(fixed(offer)) return offer.quote(1).price();
        if("charcoal".equals(offer.id()))return price(VillageCatalog.offer("coal"),ticks);
        var heat=FurnacePrices.process(offer.id());
        if(heat!=null) {
            var input=VillageCatalog.offer(heat.material());
            if(input!=null) return heat.cost(price(input,ticks),price(VillageCatalog.offer("coal"),ticks));
        }
        long base=offer.quote(1).price();
        return (int)Math.max(1,(base*(3200L+ticks.applyAsInt(family(offer.id())))+1600)/3200);
    }
    int unit(String hall,VillageCatalog.Offer offer,long day) {return shifted(hall,offer,day,"",0);}
    int shifted(String hall,VillageCatalog.Offer offer,long day,String moving,int offset) {
        return price(offer,k->clamp(pressure(hall,k,day)+(k.equals(moving)?offset*STEP:0)));
    }
    public static VillageCatalog.Quote order(com.google.gson.JsonObject snapshot,VillageCatalog.Offer offer,int quantity) {
        offer.quote(quantity);
        String moving=family(offer.id());
        int total=0;
        for(int i=0;i<quantity;i++) {
            final int offset=i*STEP;
            int amount=price(offer,k->clamp((snapshot.has(k)?snapshot.get(k).getAsInt():0)+(k.equals(moving)?offset:0)));
            total=Math.addExact(total,amount);
        }
        return new VillageCatalog.Quote(quantity,offer.currency(),total,total);
    }
    CraftMargins.Rate resaleLimit(String hall,String id,long day) {return limit(hall,id,day,"",0);}
    CraftMargins.Rate limit(String hall,String id,long day,String moving,int offset) {
        return CraftMargins.limit(id,product->{
            var offer=VillageCatalog.offer(product);
            return offer==null || offer.librarianOnly()?0:shifted(hall,offer,day,moving,offset);
        });
    }
    void trade(String hall,VillageCatalog.Offer offer,long today,int quantity) {
        if(fixed(offer)||quantity==0)return;
        var key=new Product(hall,family(offer.id()));
        var before=prices.getOrDefault(key,new Day(today,0));
        prices.put(key,new Day(Math.max(today,before.day),clamp(before.at(today)+(long)quantity*STEP)));
        revisions.merge(hall,1L,Long::sum);
    }
    void purchase(VillageData.Order order,VillageCatalog.Offer offer,long today) {
        String hall=order.purchaseHall,key=family(offer.id());
        int before=pressure(hall,key,today);
        trade(hall,offer,today,order.quantity);
        order.impact=pressure(hall,key,today)-before;
        order.priceDay=today;
        order.priced=true;
    }
    void cancel(VillageData.Order order) {
        if(!order.priced || order.impact<=0)return;
        var key=new Product(order.purchaseHall,family(order.offer));
        Day current=prices.get(key);
        // Reverse the original pressure before any idle-day decay. A later trading
        // day has already closed this price, so never inject a fresh artificial sale.
        if(current!=null && current.day==order.priceDay) {
            prices.put(key,new Day(current.day,clamp(current.ticks-order.impact)));
            revisions.merge(order.purchaseHall,1L,Long::sum);
        }
    }
    void forget(String hall){prices.keySet().removeIf(k->k.hall.equals(hall));revisions.remove(hall);}
    ListTag save(){
        ListTag list=new ListTag();
        prices.forEach((key,p)->{
            CompoundTag n=new CompoundTag();
            n.putString("Hall",key.hall);n.putString("Product",key.item);n.putLong("Day",p.day);
            n.putInt("Ticks",p.ticks);n.putInt("Percent",p.ticks/32);list.add(n);
        });
        return list;
    }
    void load(CompoundTag root){
        prices.clear();revisions.clear();
        // Fold old per-colour ledgers at their latest common date. Clamp only after summing.
        Map<Product,java.util.List<Day>> legacy=new HashMap<>();
        for(Tag tag:root.getList("MarketPrices",Tag.TAG_COMPOUND)){
            CompoundTag n=(CompoundTag)tag;
            var key=new Product(n.getString("Hall"),family(n.getString("Product")));
            int value=n.contains("Ticks")?n.getInt("Ticks"):clamp(n.getInt("Percent")*32L+n.getLong("Net")*STEP);
            legacy.computeIfAbsent(key,k->new java.util.ArrayList<>()).add(new Day(n.getLong("Day"),value));
        }
        legacy.forEach((k,days)->{
            long day=days.stream().mapToLong(Day::day).max().orElseThrow();
            prices.put(k,new Day(day,clamp(days.stream().mapToLong(d->d.at(day)).sum())));
        });
    }
}
