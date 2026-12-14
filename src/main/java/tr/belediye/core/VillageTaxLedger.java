package tr.belediye.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import tr.belediye.core.VillageData.Resident;
import tr.belediye.core.VillageEconomy.Balances;
import tr.belediye.core.VillageEconomy.Coin;

/** Lifetime taxes received by each hall. A payer's entry outlives their resident record. */
final class VillageTaxLedger {
    private static final class Payer {
        String name;
        final Balances paid = new Balances();
        Payer(String name) { this.name = name; }
    }
    private final Map<String,Map<UUID,Payer>> halls = new HashMap<>();
    private final Set<String> legacyHalls = new HashSet<>();

    void credit(String hall, Resident resident, Coin coin, long amount) {
        Map<UUID,Payer> payers = halls.computeIfAbsent(hall, ignored -> new HashMap<>());
        Payer payer = payers.computeIfAbsent(resident.id, ignored -> new Payer(resident.name));
        payer.name = resident.name;
        payer.paid.add(coin,amount);
    }

    void markLegacyHalls(VillageData data) {
        // Past treasury balances mix deposits, withdrawals and tax. No payer can be inferred.
        legacyHalls.addAll(data.treasuries.keySet());
        legacyHalls.addAll(data.discoveries.keySet());
        for (Resident resident : data.residents.values()) {
            if (!resident.hall.isEmpty()) legacyHalls.add(resident.hall);
            legacyHalls.addAll(resident.wallet.owed.keySet());
        }
    }

    CompoundTag save() {
        CompoundTag out = new CompoundTag();
        ListTag legacy = new ListTag();
        legacyHalls.forEach(hall -> legacy.add(StringTag.valueOf(hall)));
        out.put("LegacyHalls",legacy);
        CompoundTag byHall = new CompoundTag();
        halls.forEach((hall,payers) -> {
            ListTag people = new ListTag();
            payers.forEach((id,payer) -> {
                CompoundTag entry = new CompoundTag();
                entry.putUUID("Id",id);
                entry.putString("Name",payer.name);
                entry.put("Paid",payer.paid.save());
                people.add(entry);
            });
            byHall.put(hall,people);
        });
        out.put("Halls",byHall);
        return out;
    }

    void read(CompoundTag tag) {
        for (Tag hall : tag.getList("LegacyHalls",Tag.TAG_STRING)) legacyHalls.add(hall.getAsString());
        CompoundTag byHall = tag.getCompound("Halls");
        for (String hall : byHall.getAllKeys()) {
            Map<UUID,Payer> payers = new HashMap<>();
            for (Tag raw : byHall.getList(hall,Tag.TAG_COMPOUND)) {
                CompoundTag entry = (CompoundTag) raw;
                if (!entry.hasUUID("Id")) continue;
                Payer payer = new Payer(entry.getString("Name"));
                payer.paid.read(entry.getCompound("Paid"));payer.paid.consolidate();
                payers.put(entry.getUUID("Id"),payer);
            }
            halls.put(hall,payers);
        }
    }

    private record Row(UUID id, String name, boolean active, Balances paid, long debt) {
        JsonObject json() {
            JsonObject row = new JsonObject();
            row.addProperty("id",id.toString());
            row.addProperty("name",name);
            row.addProperty("active",active);
            for(Coin coin:Coin.values()) row.addProperty(coin.name().toLowerCase(java.util.Locale.ROOT),paid==null?0:paid.get(coin));
            row.addProperty("debtGold",debt);
            return row;
        }
    }

    JsonObject report(String hall, Map<UUID,Resident> residents) {
        Map<UUID,Payer> payers = halls.getOrDefault(hall,Map.of());
        List<Row> rows = new ArrayList<>();
        for (Resident resident : residents.values()) {
            boolean active = hall.equals(resident.hall);
            Payer payer = payers.get(resident.id);
            long debt = resident.wallet.owed.getOrDefault(hall,0L);
            if (active || payer != null || debt > 0) {
                rows.add(new Row(resident.id,resident.name,active,payer == null ? null : payer.paid,debt));
            }
        }
        payers.forEach((id,payer) -> {
            if (!residents.containsKey(id)) rows.add(new Row(id,payer.name,false,payer.paid,0));
        });
        rows.sort(Comparator.comparing(Row::active).reversed().thenComparing(Row::name).thenComparing(Row::id));
        JsonArray people = new JsonArray();
        rows.forEach(row -> people.add(row.json()));
        JsonObject report = new JsonObject();
        report.addProperty("legacyHistory",legacyHalls.contains(hall));
        report.add("rows",people);
        return report;
    }
}
