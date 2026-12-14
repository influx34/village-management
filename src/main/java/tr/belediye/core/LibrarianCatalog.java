package tr.belediye.core;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.item.enchantment.Enchantments;
import tr.belediye.core.VillageData.Book;
import tr.belediye.core.VillageData.Resident;

final class LibrarianCatalog {
    record Edition(String id, String enchantmentId, String name, int rank, int price, Enchantment enchantment) {
        ItemStack createBook() {
            return EnchantedBookItem.createForEnchantment(new EnchantmentInstance(enchantment,rank));
        }
    }

    private static final String[] ROMAN = {"", "I", "II", "III", "IV", "V"};
    private static final Map<String,String> TURKISH = Map.ofEntries(
        Map.entry("aqua_affinity","Su Adaptasyonu"), Map.entry("bane_of_arthropods","Eklembacaklıların Kıyameti"),
        Map.entry("binding_curse","Bağlanma Laneti"), Map.entry("blast_protection","Patlama Koruması"),
        Map.entry("channeling","Yıldırım Yönlendirmesi"), Map.entry("depth_strider","Derin Koşucu"),
        Map.entry("efficiency","Verimlilik"), Map.entry("feather_falling","Tüy Düşüşü"),
        Map.entry("fire_aspect","Alevden Çehre"), Map.entry("fire_protection","Ateş Koruması"),
        Map.entry("flame","Alev"), Map.entry("fortune","Servet"), Map.entry("frost_walker","Dondurucu Yürüyüş"),
        Map.entry("impaling","Saplama"), Map.entry("infinity","Sonsuzluk"), Map.entry("knockback","Savurma"),
        Map.entry("looting","Ganimet"), Map.entry("loyalty","Sadakat"), Map.entry("luck_of_the_sea","Deniz Şansı"),
        Map.entry("lure","Yemleme"), Map.entry("mending","Tamir"), Map.entry("multishot","Çoklu Atış"),
        Map.entry("piercing","Delme"), Map.entry("power","Güç"), Map.entry("projectile_protection","Uzun Menzil Koruması"),
        Map.entry("protection","Koruma"), Map.entry("punch","İtme"), Map.entry("quick_charge","Hızlı Çekiş"),
        Map.entry("respiration","Solungaç"), Map.entry("riptide","Girdap"), Map.entry("sharpness","Keskinlik"),
        Map.entry("silk_touch","İpeksi Dokunuş"), Map.entry("smite","Çarpma"), Map.entry("soul_speed","Ruh Hızı"),
        Map.entry("sweeping","Süpürücü Kenar"), Map.entry("swift_sneak","Çevik Gizlilik"),
        Map.entry("thorns","Dikenli"), Map.entry("unbreaking","Kırılmazlık"), Map.entry("vanishing_curse","Kaybolma Laneti"));

    // Loaded on the first librarian interaction, after Minecraft has finished registering enchantments.
    private static final class Index {
        static final List<Edition> SORTED = build();
        static final Map<String,Edition> BY_ID = byId();
        private static List<Edition> build() {
            List<Edition> editions = new ArrayList<>();
            for (Enchantment enchant : BuiltInRegistries.ENCHANTMENT) {
                ResourceLocation key = BuiltInRegistries.ENCHANTMENT.getKey(enchant);
                String name = key.getNamespace().equals("minecraft") ? TURKISH.get(key.getPath()) : null;
                if (name == null) name = Component.translatable(enchant.getDescriptionId()).getString();
                for (int rank = Math.max(1,enchant.getMinLevel()); rank <= Math.min(VillageProgress.MAX_LEVEL,enchant.getMaxLevel()); rank++) {
                    String title = name + " " + ROMAN[rank];
                    editions.add(new Edition(key + "@" + rank, key.toString(),title,rank,price(enchant,rank),enchant));
                }
            }
            Collator turkish = Collator.getInstance(Locale.forLanguageTag("tr"));
            editions.sort(Comparator.comparing(Edition::name,turkish).thenComparing(Edition::id));
            return List.copyOf(editions);
        }
        private static Map<String,Edition> byId() {
            Map<String,Edition> index = new LinkedHashMap<>();
            SORTED.forEach(edition -> index.put(edition.id(),edition));
            return Map.copyOf(index);
        }
    }
    static List<Edition> editions() { return Index.SORTED; }
    static Edition edition(String id) { return Index.BY_ID.get(id); }
    static String affordableEdition(Edition requested,Map<String,Book> imported,int balance) {
        for(int rank=requested.rank()-1;rank>=1;rank--) {
            var option=edition(requested.enchantmentId()+"@"+rank);
            if(option==null) continue;
            var old=imported.get(option.id());
            int coins=Math.multiplyExact(old==null?option.price():old.price(),VillageEconomy.Coin.EMERALD.units);
            if(coins<=balance) return option.name()+" · "+coins+" madeni para";
        }
        return null;
    }
    private static int price(Enchantment enchant, int rank) {
        if (enchant == Enchantments.MENDING) return 18;
        int base = switch (enchant.getRarity()) {
            case COMMON -> 4;
            case UNCOMMON -> 6;
            case RARE -> 8;
            case VERY_RARE -> 12;
        };
        return Math.min(64, base + (rank - 1) * 4 + (enchant.isTreasureOnly() ? 4 : 0));
    }
    static Map<String,Book> legacyOffers(Resident resident) {
        Map<String,Book> result = new HashMap<>();
        for (Book old : resident.books) {
            Map<Enchantment,Integer> enchants = EnchantmentHelper.getEnchantments(old.stack());
            if (enchants.size() != 1) continue;
            var entry = enchants.entrySet().iterator().next();
            ResourceLocation key = BuiltInRegistries.ENCHANTMENT.getKey(entry.getKey());
            String id = key + "@" + entry.getValue();
            if (edition(id) != null) result.merge(id,old,(a,b) -> a.price() <= b.price() ? a : b);
        }
        return result;
    }
    private LibrarianCatalog() {}
}
