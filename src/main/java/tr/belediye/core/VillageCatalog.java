package tr.belediye.core;


import java.util.Locale;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import tr.belediye.core.VillageEconomy.Coin;

public final class VillageCatalog {
    public static String roleLabel(String id) { return Role.from(id).label; }

    enum Role {
        NONE("Mesleksiz", Items.GRAY_DYE),
        MERCHANT("Tüccar", Items.EMERALD),
        FARMER("Çiftçi", Items.WHEAT),
        MINER("Madenci", Items.IRON_PICKAXE),
        LUMBERJACK("Oduncu", Items.IRON_AXE),
        FISHERMAN("Balıkçı", Items.FISHING_ROD),
        SHEPHERD("Çoban", Items.SHEARS),
        LIBRARIAN("Kütüphaneci", Items.ENCHANTED_BOOK);

        final String label;
        final Item icon;
        Role(String label, Item icon) { this.label = label; this.icon = icon; }
        String id() { return name().toLowerCase(Locale.ROOT); }
        static Role from(String id) {
            for (Role role : values()) if (role.id().equals(id)) return role;
            return NONE;
        }
        static Role fromVanilla(VillagerProfession profession) {
            if (profession == VillagerProfession.LIBRARIAN) return LIBRARIAN;
            if (profession == VillagerProfession.FARMER) return FARMER;
            if (profession == VillagerProfession.SHEPHERD) return SHEPHERD;
            if (profession == VillagerProfession.FISHERMAN) return FISHERMAN;
            if (profession == VillagerProfession.MASON || profession == VillagerProfession.TOOLSMITH
                    || profession == VillagerProfession.WEAPONSMITH || profession == VillagerProfession.ARMORER) return MINER;
            if (profession == VillagerProfession.FLETCHER) return LUMBERJACK;
            if (profession != VillagerProfession.NONE && profession != VillagerProfession.NITWIT) return MERCHANT;
            return NONE;
        }
    }

    public record Quote(int quantity, Item currency, int price, int copper) {}

    public static long resalePayout(com.google.gson.JsonObject row, int quantity) {
        if(row.has("totals"))return row.getAsJsonArray("totals").get(quantity).getAsLong();
        int remaining=row.has("remaining")?row.get("remaining").getAsInt():0;
        int durability=row.has("durability")?row.get("durability").getAsInt():0;
        long standard=resalePayout(row.get("unit").getAsInt(),quantity,remaining,durability);
        if(!row.has("capN")) return standard;
        return Math.min(standard,new CraftMargins.Rate(row.get("capN").getAsBigInteger(),row.get("capD").getAsBigInteger())
                .payout(quantity,remaining,durability));
    }

    public static long resalePayout(int unit,int quantity,int remaining,int durability) {
        long total=(long)unit*quantity;
        if(durability<=0) return total/2;
        return total*Math.max(0,Math.min(remaining,durability))/(2L*durability);
    }

    public record Offer(String id, String name, Item item, int count, Item currency, int price, int ticks, String family) {
        public boolean librarianOnly() {return item instanceof net.minecraft.world.item.EnchantedBookItem;}
        public int quantityStep() {return 1;}
        public Offer atPercent(int percent) {
            if(percent==0) return this;
            int unit=Math.max(1,Math.toIntExact(((long)(price/count)*(100+percent)+50)/100));
            return atUnit(unit);
        }
        public Offer atUnit(int unit) {
            if(unit<1) throw new IllegalArgumentException("Invalid unit price");
            if(unit==price/count) return this;
            return new Offer(id,name,item,count,currency,Math.multiplyExact(unit,count),ticks,family);
        }
        public Quote quote(int quantity) {
            if(quantity<1 || quantity>count) throw new IllegalArgumentException("Quantity outside offer");
            int total=Math.multiplyExact(price/count,quantity);
            return new Quote(quantity,currency,total,total);
        }

        public int deliveryTicks(int merchantLevel) {
            int level=Math.max(1,Math.min(merchantLevel,VillageProgress.MAX_LEVEL));
            return ticks*(100-10*(level-1))/100;
        }
    }
    public static Offer offer(String id) {
        return "belediye:belediye_kasasi".equals(id)?null:TradeCatalog.orderDefinition(id);
    }
    static String key(Item item) { return BuiltInRegistries.ITEM.getKey(item).toString(); }
    private VillageCatalog() {}
}
