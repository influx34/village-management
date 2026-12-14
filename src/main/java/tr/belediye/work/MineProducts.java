package tr.belediye.work;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.TreeMap;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootDataManager;
import net.minecraft.world.level.storage.loot.LootDataType;
import net.minecraft.world.level.storage.loot.LootTable;
import org.slf4j.LoggerFactory;

/** A miner's selection applies to actual item drops, including Silk Touch and modded loot. */
final class MineProducts {
    private record Catalog(Map<String,Set<String>> products,Set<String> unresolvedOres) {}
    private static final Map<LootDataManager,Catalog> catalogs=new WeakHashMap<>();
    private boolean collectByDefault=true;
    private final Set<String> exceptions=new HashSet<>();

    static void register() {
        ServerLifecycleEvents.SERVER_STARTING.register(server->resetCatalog());
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server,resources,success)->{if(success) resetCatalog();});
    }
    private static void resetCatalog() {
        catalogs.clear();
        OreTypes.reset();
    }

    private boolean collects(String id) {
        return collectByDefault != exceptions.contains(id);
    }

    static List<ItemStack> keep(ServerLevel level,Villager worker,List<ItemStack> drops) {
        return keep(level,worker,null,drops);
    }
    static List<ItemStack> keep(ServerLevel level,Villager worker,BlockState mined,List<ItemStack> drops) {
        WorkData data=WorkData.get(level.getServer());
        var shift=data.shifts.get(worker.getUUID());
        String ore=mined!=null && OreTypes.contains(mined)?BuiltInRegistries.BLOCK.getKey(mined.getBlock()).toString():null;
        for(ItemStack drop:drops) {
            if(drop.isEmpty()) continue;
            String product=id(drop);
            if(data.observedMineProducts.add(product)) data.setDirty();
            if(ore!=null && data.observedOreSources.computeIfAbsent(product,k->new HashSet<>()).add(ore)) data.setDirty();
        }
        if(shift==null) return drops;
        return drops.stream().filter(stack->shift.mineProducts.collects(id(stack))).toList();
    }

    private static String id(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    String update(ServerLevel level,String action,String value) {
        switch(action) {
            case "workMineAll","workMineNone" -> {
                collectByDefault=action.equals("workMineAll");
                exceptions.clear();
            }
            case "workMineInclude","workMineExclude" -> {
                if(!options(level).containsKey(value)) return "Bu ürün madencinin listesinde bulunmuyor.";
                if(action.equals("workMineInclude")==collectByDefault) exceptions.remove(value);
                else exceptions.add(value);
            }
            default -> {return "Bilinmeyen filtre işlemi.";}
        }
        WorkData.get(level.getServer()).setDirty();
        return "Madencinin ürün filtresi güncellendi.";
    }

    static void appendView(ServerLevel level,WorkData.Shift shift,JsonObject work) {
        JsonArray rows=new JsonArray();
        var unresolved=new TreeSet<>(catalog(level).unresolvedOres());
        for(var product:options(level).entrySet()) {
            String id=product.getKey();
            JsonObject row=new JsonObject();
            row.addProperty("id",id);
            row.addProperty("selected",shift==null || shift.mineProducts.collects(id));
            if(!product.getValue().isEmpty()) {
                unresolved.removeAll(product.getValue());
                var sources=new JsonArray();
                product.getValue().forEach(sources::add);
                row.add("ores",sources);
            }
            rows.add(row);
        }
        work.add("mineProducts",rows);
        JsonArray pending=new JsonArray();
        unresolved.forEach(pending::add);
        work.add("mineUnresolvedOres",pending);
    }

    private static Catalog catalog(ServerLevel level) {
        return catalogs.computeIfAbsent(level.getServer().getLootData(),MineProducts::catalog);
    }
    private static Map<String,Set<String>> options(ServerLevel level) {
        Map<String,Set<String>> ids=new TreeMap<>(catalog(level).products());
        WorkData data=WorkData.get(level.getServer());
        for(String observed:data.observedMineProducts) {
            var key=ResourceLocation.tryParse(observed);
            if(key==null || !BuiltInRegistries.ITEM.containsKey(key)) continue;
            var known=ids.getOrDefault(observed,Set.of());
            var seen=data.observedOreSources.getOrDefault(observed,Set.of());
            if(known.containsAll(seen)) ids.putIfAbsent(observed,known);
            else {
                var sources=new TreeSet<>(known);
                for(String source:seen) if(BuiltInRegistries.BLOCK.containsKey(new ResourceLocation(source))) sources.add(source);
                ids.put(observed,sources);
            }
        }
        return ids;
    }

    private static Catalog catalog(LootDataManager loot) {
        Map<ResourceLocation,Set<String>> tables=new HashMap<>();
        Map<String,Set<String>> products=new HashMap<>();
        Set<String> unresolved=new TreeSet<>();
        for(var block:BuiltInRegistries.BLOCK) {
            if(!Quarry.natural(block.defaultBlockState())) continue;
            var drops=tables.computeIfAbsent(block.getLootTable(),key->{
                Set<String> items=new HashSet<>();
                collectTable(loot,key,new HashSet<>(),items);
                return items;
            });
            String ore=OreTypes.contains(block.defaultBlockState())?BuiltInRegistries.BLOCK.getKey(block).toString():null;
            if(drops.isEmpty() && ore!=null) unresolved.add(ore);
            for(String drop:drops) {
                var sources=products.computeIfAbsent(drop,k->new TreeSet<>());
                if(ore!=null) sources.add(ore);
            }
        }
        return new Catalog(products,unresolved);
    }

    // Walk the loaded tables once per datapack load, without rolling loot or consuming world randomness.
    private static void collectTable(LootDataManager loot,ResourceLocation key,Set<ResourceLocation> visited,Set<String> products) {
        if(!visited.add(key)) return;
        JsonObject table;
        try {
            table=LootDataType.TABLE.parser().toJsonTree(loot.getLootTable(key),LootTable.class).getAsJsonObject();
        } catch(RuntimeException error) {
            // A custom entry with no serializer can still contribute products when actually mined.
            LoggerFactory.getLogger("belediye").warn("Could not list mining products for loot table {}",key,error);
            return;
        }
        if(!table.has("pools") || !table.get("pools").isJsonArray()) return;
        for(JsonElement pool:table.getAsJsonArray("pools")) {
            if(pool.isJsonObject()) collectEntries(loot,pool.getAsJsonObject().get("entries"),visited,products);
        }
    }

    private static void collectEntries(LootDataManager loot,JsonElement entries,Set<ResourceLocation> visited,Set<String> products) {
        if(entries==null || !entries.isJsonArray()) return;
        for(JsonElement raw:entries.getAsJsonArray()) {
            if(!raw.isJsonObject()) continue;
            JsonObject entry=raw.getAsJsonObject();
            if(entry.has("children")) collectEntries(loot,entry.get("children"),visited,products);
            if(!entry.has("name") || !entry.get("name").isJsonPrimitive() || !entry.has("type") || !entry.get("type").isJsonPrimitive()) continue;
            ResourceLocation key=ResourceLocation.tryParse(entry.get("name").getAsString());
            if(key==null) continue;
            switch(entry.get("type").getAsString()) {
                case "minecraft:item" -> {
                    if(BuiltInRegistries.ITEM.get(key)!=Items.AIR) products.add(key.toString());
                }
                case "minecraft:tag" -> {
                    for(var item:BuiltInRegistries.ITEM.getTagOrEmpty(TagKey.create(Registries.ITEM,key)))
                        if(item.value()!=Items.AIR) products.add(BuiltInRegistries.ITEM.getKey(item.value()).toString());
                }
                case "minecraft:loot_table" -> collectTable(loot,key,visited,products);
            }
        }
    }

    void save(CompoundTag row) {
        if(collectByDefault && exceptions.isEmpty()) return;
        CompoundTag filter=new CompoundTag();
        filter.putBoolean("CollectByDefault",collectByDefault);
        writeIds(filter,"Exceptions",exceptions);
        row.put("MineProducts",filter);
    }

    void load(CompoundTag row) {
        if(!row.contains("MineProducts",Tag.TAG_COMPOUND)) return;
        CompoundTag filter=row.getCompound("MineProducts");
        collectByDefault=!filter.contains("CollectByDefault") || filter.getBoolean("CollectByDefault");
        readIds(filter,"Exceptions",exceptions);
    }

    static void writeIds(CompoundTag tag,String key,Set<String> values) {
        if(values.isEmpty()) return;
        ListTag list=new ListTag();
        values.stream().sorted().forEach(id->list.add(StringTag.valueOf(id)));
        tag.put(key,list);
    }

    static void readIds(CompoundTag tag,String key,Set<String> target) {
        for(Tag value:tag.getList(key,Tag.TAG_STRING)) {
            String id=value.getAsString();
            if(ResourceLocation.tryParse(id)!=null) target.add(id);
        }
    }
}
