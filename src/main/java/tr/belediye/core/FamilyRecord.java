package tr.belediye.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.LinkedHashMap;
import java.util.ArrayList;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import tr.belediye.core.VillageData.Resident;

/** Family history belongs to the hall, never to its roster, marriage eligibility or economy. */
final class FamilyRecord {
    private final LinkedHashMap<UUID,CompoundTag> records=new LinkedHashMap<>();

    static JsonObject person(Resident r){
        var row=new JsonObject();
        r.life.fields(row);
        row.addProperty("uuid",r.id.toString());
        row.addProperty("name",r.name);
        row.addProperty("roleId",r.role.id());
        row.addProperty("level",VillageProgress.level(r));
        row.addProperty("model",r.life.family.model(r));
        if(r.life.first!=null)row.addProperty("first",r.life.first.toString());
        if(r.life.second!=null)row.addProperty("second",r.life.second.toString());
        if(r.life.family.spouse!=null){
            row.addProperty("spouse",r.life.family.spouse.toString());
            row.addProperty("births",r.life.family.children);
            if(r.life.family.weddingDay!=Long.MIN_VALUE)row.addProperty("wedding",r.life.family.weddingDay);
        }
        return row;
    }

    void remember(Resident r,long date){
        var n=new CompoundTag();
        n.putUUID("Id",r.id);
        n.putLong("Date",date);
        // Retain only public profile fields. No inventory, account or gameplay state.
        n.putString("Profile",person(r).toString());
        records.put(r.id,n);
    }
    boolean empty(){return records.isEmpty();}
    ListTag save(){
        var rows=new ListTag();
        records.values().forEach(n->rows.add(n.copy()));
        return rows;
    }
    void load(CompoundTag n){
        for(var item:n.getList("Memorials",Tag.TAG_COMPOUND)){
            var row=(CompoundTag)item;
            if(row.hasUUID("Id")&&row.contains("Profile",Tag.TAG_STRING))records.put(row.getUUID("Id"),row.copy());
        }
    }
    void append(JsonObject snapshot){
        if(records.isEmpty())return;
        var all=new ArrayList<>(records.values());
        var rows=new JsonArray();
        int budget=250000-snapshot.toString().length();
        for(int i=all.size()-1;i>=0;i--){
            var n=all.get(i);
            try {
                var row=com.google.gson.JsonParser.parseString(n.getString("Profile")).getAsJsonObject();
                if(!row.has("name")||!row.has("uuid")||!row.get("uuid").getAsString().equals(n.getUUID("Id").toString()))continue;
                row.addProperty("death",n.getLong("Date"));
                budget-=row.toString().length()+1;
                if(budget<0){snapshot.addProperty("historyLimited",true);break;}
                rows.add(row);
            }catch(com.google.gson.JsonParseException|IllegalStateException|UnsupportedOperationException ex){
                // A corrupt historic portrait must not make the hall inaccessible.
            }
        }
        snapshot.add("memorial",rows);
    }
}
