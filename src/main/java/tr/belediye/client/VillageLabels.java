package tr.belediye.client;

import com.google.gson.JsonObject;
import java.text.Collator;
import java.util.Comparator;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import tr.belediye.VillageText;

/** Resolve at display time, including after the player changes language in-game. */
final class VillageLabels {
    private VillageLabels() {}
    static String tr(String key,Object... args){return I18n.get("belediye."+key,args);}
    static Locale locale() {
        return "tr_tr".equals(Minecraft.getInstance().getLanguageManager().getSelected())
                ? Locale.forLanguageTag("tr-TR"):Locale.US;
    }
    static String message(String value){
        return value.isEmpty()?"":VillageText.component(value).getString();
    }
    static String worker(String label) {
        int at=label.lastIndexOf(" · ");
        return at<0?label:label.substring(0,at+3)+message(label.substring(at+3));
    }
    private static String raw(JsonObject row,String key) {
        return row!=null && row.has(key) && row.get(key).isJsonPrimitive()?row.get(key).getAsString():"";
    }
    static String field(JsonObject row,String key) {
        String value=raw(row,key);
        if(value.isEmpty())return "";
        return switch(key) {
            case "role","wealth","status","lastJob","currentGoal","waitReason","exchangeRates",
                 "reward","requiredEquipment","optionalEquipment","equipment","detail","notice",
                 "message","area","alternative" -> message(value);
            case "title" -> "resident".equals(raw(row,"view"))?value:message(value);
            case "name" -> name(row,value);
            // IDs, network action parameters and player data are never translated.
            default -> value;
        };
    }
    private static String name(JsonObject row,String value) {
        if(row.has("enchantment")) {
            var id=ResourceLocation.tryParse(raw(row,"enchantment"));
            if(id!=null) {
                var enchant=BuiltInRegistries.ENCHANTMENT.getOptional(id);
                if(enchant.isPresent() && I18n.exists(enchant.get().getDescriptionId())) {
                    int rank=row.get("rank").getAsInt();
                    return I18n.get(enchant.get().getDescriptionId())+" "+I18n.get("enchantment.level."+rank);
                }
            }
            return value;
        }
        if(row.has("equipment")||row.has("nameCurrency"))return message(value);
        String item=raw(row,"nameKey");
        if(!item.isEmpty())value=Component.translatableWithFallback(item,value).getString();
        if(row.has("personal"))return tr("report.personal",value);
        if(row.has("stairStock"))return tr("report.stair_item",value);
        if(row.has("equipmentDetail"))return value+" · "+message(raw(row,"equipmentDetail"));
        return value;
    }
    static Comparator<JsonObject> bookOrder() {
        var collator=Collator.getInstance(locale());
        return Comparator.comparing((JsonObject row)->field(row,"name"),collator)
                .thenComparing(row->raw(row,"id"));
    }
}
