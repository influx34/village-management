package tr.belediye.core;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import tr.belediye.core.ResidentWishes.Family;
import tr.belediye.core.ResidentWishes.Want;
import tr.belediye.core.VillageCatalog.Offer;
import tr.belediye.core.VillageEconomy.Coin;

/** Base pack quotes plus release-specific vanilla acquisition costs, before local market activity. */
final class VillageMarket {
    private record Lot(int count,Coin coin,int amount) {
        static Lot parse(String[] fields,int offset,int paymentSlots) {
            int count=Integer.parseInt(fields[offset]);
            Coin coin=Coin.valueOf(fields[offset+1]);
            int amount=Integer.parseInt(fields[offset+2]);
            if(count<1 || count>64 || amount<1 || amount>paymentSlots*coin.item.getMaxStackSize())
                throw new IllegalStateException("Invalid market lot");
            return new Lot(count,coin,amount);
        }
    }
    private record Catalog(Map<Item,Want> wishes,Map<Item,Lot> merchant) {}
    private static final Catalog CATALOG=load();
    static final Map<Item,Want> WISHES=CATALOG.wishes();

    private static Catalog load() {
        var properties=new Properties();
        try(var in=Objects.requireNonNull(VillageMarket.class.getResourceAsStream("/belediye/market-1.8.properties"))) {
            properties.load(in);
        } catch(IOException ex) { throw new UncheckedIOException(ex); }
        var currentWishes=loadProperties("resident-wishes.properties");
        Map<Item,Want> wishes=new LinkedHashMap<>();
        Map<Item,Lot> merchant=new LinkedHashMap<>();
        for(Item item:BuiltInRegistries.ITEM) {
            String entry=properties.getProperty(TradeCatalog.id(item));
            if(entry==null) continue;
            String[] sides=entry.split("\\|",-1);
            String wish=currentWishes.getProperty(TradeCatalog.id(item),sides[0]);
            if(!wish.isEmpty()) {
                String[] fields=wish.split(",");
                Lot lot=Lot.parse(fields,1,1);
                wishes.put(item,new Want(item,lot.count(),lot.coin(),lot.amount(),Family.valueOf(fields[0])));
            }
            if(!sides[1].isEmpty()) merchant.put(item,Lot.parse(sides[1].split(","),0,36));
        }
        return new Catalog(Collections.unmodifiableMap(wishes),Map.copyOf(merchant));
    }

    private static final Properties MERCHANT_LOTS=loadProperties("merchant-lots.properties");

    private static Properties loadProperties(String filename) {
        var prices=new Properties();
        try(var in=Objects.requireNonNull(VillageMarket.class.getResourceAsStream("/belediye/"+filename))) {
            prices.load(in);
        } catch(IOException ex) { throw new UncheckedIOException(ex); }
        return prices;
    }

    static Offer priceMerchant(Offer original) {
        Item item=original.item();
        Lot historical=CATALOG.merchant().get(item);
        int count=original.count(),copper;
        int versionUnit=VersionPrices.coins(original.id());
        String entry=MERCHANT_LOTS.getProperty(original.id());
        if(versionUnit>0) {
            // Delivery time is still expressed in the old copper brackets. Do not round the sale price.
            copper=Math.toIntExact((versionUnit*(long)count+99)/100);
        } else if(entry!=null) {
            String[] terms=entry.split(",",-1);
            if(terms.length!=2) throw new IllegalStateException("Invalid merchant lot: "+original.id());
            count=Integer.parseInt(terms[0]);
            copper=Integer.parseInt(terms[1]);
            if(count<1 || count>64 || copper<=0)
                throw new IllegalStateException("Invalid merchant quantity or price: "+original.id());
        } else if(historical!=null) {
            count=historical.count();
            copper=historical.amount()*historical.coin().units/100;
        } else {
            String path=BuiltInRegistries.ITEM.getKey(item).getPath();
            if(path.endsWith("_log") || item.builtInRegistryHolder().is(net.minecraft.tags.ItemTags.LOGS)
                    && (path.endsWith("_stem") || path.endsWith("_trunk"))) {
                if(count>=4) count-=count%4;
                copper=Math.max(1,(count+3)/4);
            } else {
                int unit=switch(item.getDefaultInstance().getRarity()) {
                    case COMMON -> 30; case UNCOMMON -> 113; case RARE -> 450; default -> 1350;
                };
                copper=count*unit;
            }
        }
        int unit=versionUnit>0?versionUnit:Math.max(1,Math.toIntExact(((long)copper*100+count-1)/count));
        if(item==Items.COAL_BLOCK && versionUnit==0) unit=9*unitFromTable("coal");
        if(item==tr.belediye.Belediye.DESK.asItem()) unit=3*unitFromTable("chest")+3*unitFromTable("book")+100;
        if(item==tr.belediye.Belediye.SIGN.asItem()){
            unit=unitFromTable("oak_sign")+2*unitFromTable("stick")+Coin.COPPER.units;
            copper=(unit*count+99)/100;
        }
        int ticks=original.ticks();
        if(historical==null) {
            if(copper>=count*90) ticks=Math.max(ticks,20*1200);
            else if(copper>=count*18) ticks=Math.max(ticks,10*1200);
        }
        int maximum=Math.min(64,item.getMaxStackSize());
        return new Offer(original.id(),original.name(),item,maximum,Coin.MINT.item,Math.multiplyExact(unit,maximum),
                ticks,historical==null?category(original):original.family());
    }

    private static int unitFromTable(String id) {
        int override=VersionPrices.coins(id);
        if(override>0) return override;
        String[] terms=MERCHANT_LOTS.getProperty(id).split(",");
        int count=Integer.parseInt(terms[0]);
        return Math.toIntExact((100L*Integer.parseInt(terms[1])+count-1)/count);
    }
    private static Coin largestExactCoin(int copper) {
        Coin display=Coin.COPPER;
        for(Coin c:Coin.values()) if(c.units>display.units && copper%c.units==0) display=c;
        return display;
    }

    private static String category(Offer offer) {
        Item item=offer.item();
        String id=offer.id();
        if(VillageEconomy.isCurrency(item)) return "Para birimleri";
        if(item instanceof net.minecraft.world.item.ArmorItem || item instanceof net.minecraft.world.item.HorseArmorItem)
            return "Zırhlar";
        if(item.getMaxDamage()>0) return "Aletler ve silahlar";
        if(item.isEdible()) return "Yiyecek ve içecekler";
        if(id.endsWith("_wool")) return "Yünler";
        if(id.endsWith("_seeds") || id.endsWith("_sapling") || id.endsWith("_propagule")) return "Tohum ve fidanlar";
        if(id.endsWith("_ore") || id.startsWith("raw_") || id.endsWith("_ingot") || id.endsWith("_nugget"))
            return "Madenler";
        if(id.contains("disc_") || id.endsWith("_disc")) return "Müzik plakları";
        if(id.contains(":")) return "Mod eşyaları";
        return offer.family();
    }

    private VillageMarket() {}
}
