package tr.belediye;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.ItemStack;

/**
 * 2.x writes Turkish descriptions to disk (including the last job), and checks
 * some of them while planning work. Keep that representation language-neutral
 * with respect to the viewer. Convert only display fields to vanilla text at
 * the boundary. A server must never resolve a player's language globally.
 */
public final class VillageText {
    private VillageText() {}
    private static final Map<String,String> SOURCE = read("lang/tr_tr.json");
    private static final Map<String,String> EXACT = new HashMap<>();
    private static final List<Format> FORMATS = new ArrayList<>();
    private static final Map<String,String> BOOKS = read("enchantment_names.json");
    private static final Pattern RANK = Pattern.compile("(.+) (I|II|III|IV|V)$");
    private static final String PREFIX = "belediye.";

    private static Map<String,String> read(String name) {
        var stream=VillageText.class.getResourceAsStream("/assets/belediye/"+name);
        if(stream==null) throw new IllegalStateException("Missing Village Management resource "+name);
        try(var reader=new InputStreamReader(stream,StandardCharsets.UTF_8)){
            var values=new LinkedHashMap<String,String>();
            JsonParser.parseReader(reader).getAsJsonObject().entrySet()
                    .forEach(entry->values.put(entry.getKey(),entry.getValue().getAsString()));
            return Collections.unmodifiableMap(values);
        } catch(java.io.IOException e){throw new IllegalStateException(name,e);}
    }

    // Only whole, known message templates are decoded. Arguments that denote
    // player/villager names are literals even if the name is a Turkish job title.
    private record Format(String key,String kinds,Pattern pattern,String prefix,String suffix) {
        static Format compile(String key,String kinds) {
            var parts=SOURCE.get(key).split("%s",-1);
            if(parts.length!=kinds.length()+1) throw new IllegalStateException(key);
            StringBuilder expression=new StringBuilder(Pattern.quote(parts[0]));
            for(int i=0;i<kinds.length();i++) {
                expression.append(switch(kinds.charAt(i)){
                    case 'n' -> "(-?\\d{1,24})";
                    case 'c' -> "(-?\\d{1,10}, ?-?\\d{1,10}, ?-?\\d{1,10})";
                    case 'l','b','i','t' -> "(.{1,512}?)";
                    default -> throw new IllegalArgumentException(key);
                }).append(Pattern.quote(parts[i+1]));
            }
            return new Format(key,kinds,Pattern.compile(expression.toString(),Pattern.DOTALL),parts[0],parts[parts.length-1]);
        }
    }
    static {
        SOURCE.forEach((key,value)->{
            if(key.startsWith(PREFIX) && !value.contains("%s") && value.equals(value.strip()))
                EXACT.putIfAbsent(value,key);
        });
        read("message_formats.json").forEach((k,v)->FORMATS.add(Format.compile(k,v)));
        // A generic "thing · detail" pair must never hide a more specific template.
        FORMATS.sort(Comparator.comparingInt(f->f.key.endsWith(".equipment")?1:0));
    }

    public static MutableComponent key(String id,Object... args) {
        String key=PREFIX+id;
        return Component.translatableWithFallback(key,SOURCE.get(key),args);
    }
    public static MutableComponent component(String source) {
        return decode(source,0);
    }
    private static MutableComponent decode(String source,int depth) {
        if(source==null || source.isEmpty()) return Component.empty();
        String exact=EXACT.get(source);
        if(exact!=null) return Component.translatableWithFallback(exact,source);
        if(depth>=5 || source.length()>768) return Component.literal(source);
        for(var form:FORMATS) {
            if(!source.startsWith(form.prefix)||!source.endsWith(form.suffix))continue;
            var matcher=form.pattern.matcher(source);
            if(!matcher.matches())continue;
            Object[] args=new Object[form.kinds.length()];
            for(int i=0;i<args.length;i++) {
                String value=matcher.group(i+1);
                args[i]=switch(form.kinds.charAt(i)){
                    case 't' -> decode(value,depth+1);
                    case 'b' -> book(value);
                    case 'i' -> item(value);
                    default -> value;
                };
            }
            return Component.translatableWithFallback(form.key,SOURCE.get(form.key),args);
        }
        return Component.literal(source);
    }

    private static Component book(String title) {
        var rank=RANK.matcher(title);
        if(!rank.matches()) return Component.literal(title);
        String key=BOOKS.get(rank.group(1));
        if(key==null) return Component.literal(title);
        return Component.translatableWithFallback(key,rank.group(1)).append(" "+rank.group(2));
    }

    // Older order records have a display name instead of an item identifier.
    // Look it up lazily, after registries have loaded, never during mod init.
    private static final class ItemNames {
        static final Map<String,String> IDS=build();
        static Map<String,String> build(){
            var names=new HashMap<String,String>();
            var english=readGameEnglish();
            for(var item:BuiltInRegistries.ITEM) {
                var id=item.getDescriptionId();
                names.putIfAbsent(id,id);
                if(english.containsKey(id))names.putIfAbsent(english.get(id),id);
                names.putIfAbsent(item.getDescription().getString(),id);
            }
            return names;
        }
        static Map<String,String> readGameEnglish(){
            var in=Component.class.getResourceAsStream("/assets/minecraft/lang/en_us.json");
            if(in==null)return Map.of();
            try(var r=new InputStreamReader(in,StandardCharsets.UTF_8)){
                var names=new HashMap<String,String>();
                JsonParser.parseReader(r).getAsJsonObject().entrySet().forEach(e->{
                    if(e.getKey().startsWith("block.")||e.getKey().startsWith("item."))names.put(e.getKey(),e.getValue().getAsString());
                });
                return names;
            }catch(java.io.IOException e){return Map.of();}
        }
    }
    private static Component item(String display) {
        String key=ItemNames.IDS.get(display);
        return key==null?Component.literal(display):Component.translatableWithFallback(key,display);
    }

    /** Keep names from anvils literal. Never send the item's NBT or container contents. */
    public static void itemLabel(JsonObject row,ItemStack stack) {
        var label=stack.getHoverName();
        row.addProperty("name",label.getString());
        if(!stack.hasCustomHoverName() && label.getContents() instanceof TranslatableContents content && content.getArgs().length==0) {
            row.addProperty("nameKey",content.getKey());
        }
    }
}
