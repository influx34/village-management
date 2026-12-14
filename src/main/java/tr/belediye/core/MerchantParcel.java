package tr.belediye.core;

import tr.belediye.VillageText;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.FireworkRocketItem;
import net.minecraft.world.item.InstrumentItem;
import net.minecraft.world.item.Instruments;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.item.SuspiciousStewItem;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.item.enchantment.Enchantments;

/** Discovery records the item type. A merchant supplies a fresh standard variant with no buyer-owned contents. */
public final class MerchantParcel {
    private enum Variant {
        ORDINARY(""), BOOK("Koruma I büyülü kitap"), POTION("Anında Sağlık I iksiri"),
        ARROW("Hız I etkili ok"), MAP("Belediye çevresinin yeni haritası"),
        WRITTEN("Köy Belediyesi Rehberi"), HORN("Düşünce keçi boynuzu"),
        ROCKET("Uçuş süresi 1"), STAR("Kırmızı, küçük top şeklinde patlama"),
        STEW("5 saniye gece görüşü");

        final String description;
        Variant(String description) { this.description = description; }
    }

    private static Variant variant(Item item) {
        if (item == Items.ENCHANTED_BOOK) return Variant.BOOK;
        if (item == Items.POTION || item == Items.SPLASH_POTION || item == Items.LINGERING_POTION) return Variant.POTION;
        if (item == Items.TIPPED_ARROW) return Variant.ARROW;
        if (item == Items.FILLED_MAP) return Variant.MAP;
        if (item == Items.WRITTEN_BOOK) return Variant.WRITTEN;
        if (item == Items.GOAT_HORN) return Variant.HORN;
        if (item == Items.FIREWORK_ROCKET) return Variant.ROCKET;
        if (item == Items.FIREWORK_STAR) return Variant.STAR;
        if (item == Items.SUSPICIOUS_STEW) return Variant.STEW;
        return Variant.ORDINARY;
    }

    public static String description(Item item) {
        return variant(item).description;
    }

    static ItemStack create(MinecraftServer server, VillageData.Resident resident, Item item) {
        var stack = item.getDefaultInstance().copy();
        switch (variant(item)) {
            case BOOK -> stack = EnchantedBookItem.createForEnchantment(new EnchantmentInstance(Enchantments.ALL_DAMAGE_PROTECTION, 1));
            case POTION -> PotionUtils.setPotion(stack, Potions.HEALING);
            case ARROW -> PotionUtils.setPotion(stack, Potions.SWIFTNESS);
            case MAP -> stack = villageMap(server, resident);
            case WRITTEN -> {
                var tag = stack.getOrCreateTag();
                tag.putString("title","Village Management");
                stack.setHoverName(VillageText.key("goods.guide"));
                tag.putString("author","Village Management");
                var pages = new ListTag();
                var page = VillageText.key("goods.guide_text");
                pages.add(StringTag.valueOf(Component.Serializer.toJson(page)));
                tag.put("pages", pages);
                tag.putBoolean("resolved", true);
            }
            case HORN -> stack = InstrumentItem.create(item, server.registryAccess()
                    .registryOrThrow(Registries.INSTRUMENT).getHolderOrThrow(Instruments.PONDER_GOAT_HORN));
            case ROCKET -> FireworkRocketItem.setDuration(stack, (byte)1);
            case STAR -> {
                var explosion = stack.getOrCreateTagElement("Explosion");
                explosion.putByte("Type", (byte)0);
                explosion.putIntArray("Colors", new int[]{DyeColor.RED.getFireworkColor()});
            }
            case STEW -> SuspiciousStewItem.saveMobEffect(stack, MobEffects.NIGHT_VISION, 100);
            case ORDINARY -> { }
        }
        stack.setCount(resident.order.quantity);
        return stack;
    }

    private static ItemStack villageMap(MinecraftServer server, VillageData.Resident resident) {
        String hall = resident.order.purchaseHall;
        for(var world:server.getAllLevels()) {
            BlockPos desk=tr.belediye.Treasury.location(world,hall);
            if(desk!=null) return MapItem.create(world,desk.getX(),desk.getZ(),(byte)0,true,false);
        }
        int separator = hall.lastIndexOf('@');
        if (separator > 0) {
            var level = VillageService.level(server, hall.substring(0, separator));
            if (level != null) {
                try {
                    var pos = BlockPos.of(Long.parseLong(hall.substring(separator + 1)));
                    return MapItem.create(level, pos.getX(), pos.getZ(), (byte)0, true, false);
                } catch (NumberFormatException ignored) {
                    // Older orders without a usable hall location use the merchant's last known position.
                }
            }
        }
        var level = VillageService.level(server, resident.dimension);
        return MapItem.create(level == null ? server.overworld() : level, resident.lastPos.getX(), resident.lastPos.getZ(),
                (byte)0, true, false);
    }

    private MerchantParcel() {}
}
