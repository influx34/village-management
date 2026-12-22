package tr.belediye.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Comparator;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.Villager;
import tr.belediye.core.VillageCatalog.Role;
import tr.belediye.core.VillageData.Resident;
import tr.belediye.work.WorkStatus;
import tr.belediye.work.JobOperations;
import tr.belediye.work.OreFindings;

public final class WorkOverview {
    public static final int MAX_PAGE_SIZE = 12;
    private record Row(Resident resident, WorkStatus status, boolean loaded, JsonArray oreAlerts) {
        boolean attention() { return status.attention() || !oreAlerts.isEmpty(); }
    }
    private WorkOverview() {}

    public static JsonObject report(ServerLevel level, BlockPos desk, int requestedPage, int requestedSize) {
        String hall = VillageService.hallKey(level, desk);
        var rows = new ArrayList<Row>();
        int attention = 0;
        for (Resident person : VillageData.get(level.getServer()).residents.values()) {
            if (!person.hall.equals(hall)) continue;
            var world = VillageService.level(level.getServer(), person.dimension);
            Villager v = world != null && world.getEntity(person.id) instanceof Villager found ? found : null;
            if (v!=null && !v.isAlive() || person.life.baby && person.bed!=null)continue;
            WorkStatus status=forResident(level,v,person);
            var ores = person.role == Role.MINER && world != null && !person.life.family.maternityLeave()
                    ? OreFindings.forMiner(world, person.id, person.equipment.primary) : new JsonArray();
            var row = new Row(person, status, v != null, ores);
            rows.add(row);
            if (row.attention()) attention++;
        }
        rows.sort(Comparator.comparing((Row r) -> !r.attention()).thenComparing(r -> !r.loaded)
                .thenComparing(r -> r.resident.name).thenComparing(r -> r.resident.id));
        int size = Math.max(1, Math.min(MAX_PAGE_SIZE, requestedSize));
        int pages = rows.isEmpty() ? 1 : 1 + (rows.size() - 1) / size;
        int page = Math.max(0, Math.min(pages - 1, requestedPage));
        JsonArray records = new JsonArray();
        for (int i = page * size; i < rows.size() && i - page * size < size; i++) {
            Row row = rows.get(i);
            Resident person = row.resident;
            JsonObject entry = new JsonObject();
            entry.addProperty("id", person.id.toString());
            entry.addProperty("name", bounded(person.name, 160));
            entry.addProperty("role", person.role.label);
            entry.addProperty("roleId", person.role.id());
            entry.addProperty("icon", VillageCatalog.key(person.role.icon));
            entry.addProperty("state", row.status.state());
            entry.addProperty("status", bounded(row.status.description(), 320));
            entry.addProperty("lastJob", bounded(person.lastJob.isBlank() ? "Henüz tamamlanmış iş kaydı yok." : person.lastJob, 320));
            entry.addProperty("currentGoal", bounded(row.status.currentGoal(), 320));
            entry.addProperty("waitReason", bounded(row.status.waitReason(), 320));
            entry.addProperty("attention", row.attention());
            if (!row.oreAlerts.isEmpty()) entry.add("oreAlerts", row.oreAlerts);
            entry.addProperty("loaded", row.loaded);
            records.add(entry);
        }
        JsonObject result = new JsonObject();
        result.addProperty("page", page);
        result.addProperty("size", size);
        result.addProperty("pages", pages);
        result.addProperty("total", rows.size());
        result.addProperty("attention", attention);
        result.add("rows", records);
        return result;
    }

    static WorkStatus forResident(ServerLevel level,Villager v,Resident r) {
        if(r.life.family.maternityLeave())return WorkStatus.MATERNITY;
        if(!r.hall.isEmpty() && r.bed==null)return r.farmShelter?WorkStatus.SHELTER:r.deskBlocked?WorkStatus.DESK_ROUTE:WorkStatus.NO_BED;
        if(v!=null && tr.belediye.work.NightRest.unreachable(level,v))return WorkStatus.BED_ROUTE;
        if(r.order!=null) VillageService.finish(VillageData.get(level.getServer()),r,level.getServer());
        // The order timer follows server time even where villagers cannot physically perform actions.
        if(r.role==Role.MERCHANT && r.order!=null && (v==null || v.level()==level && !level.isPositionEntityTicking(v.blockPosition()))) {
            if(r.order.parcel.isEmpty()) return preparingOrder(level,r);
            return WorkStatus.waiting("ready",orderLabel(r)+" siparişini teslim etmek","Sipariş hazır. Alıcının köylünün bulunduğu bölgeye gelmesini bekliyor.");
        }
        if(v==null) return WorkStatus.waiting("unloaded","Bölge yüklenince belirlenecek.","Bulunduğu bölge yüklü değil.");
        if(v.level()!=level) return WorkStatus.waiting("away","Köydeki göreve dönmek","Başka bir boyutta.");
        if(r.role!=Role.NONE && r.role!=Role.LIBRARIAN && r.role!=Role.MERCHANT
                || WorkStatus.finishingPreviousShift(level,v,r.role.id()))
            return WorkStatus.forWorker(level,v,r.role.id());
        WorkStatus interruption = WorkStatus.interruption(v);
        if (interruption != null) return interruption;
        if (r.role == Role.NONE) return WorkStatus.waiting("available","Meslek edinmek","Meslek ataması bekliyor.");
        if (r.role == Role.MERCHANT && r.order != null && r.order.parcel.isEmpty()) return preparingOrder(level,r);
        if (!VillageService.serving(level,v)) return WorkStatus.waiting("resting","Dinlenmek","Gece oldu. Sabah müşterilere dönecek.");
        if(tr.belediye.work.CustomerAccess.returningToShore(v))
            return WorkStatus.active("working","Müşteriler için kuru bir yere çıkmak");
        if (r.role == Role.LIBRARIAN) return JobOperations.attendingCustomer(v)
                ? WorkStatus.active("working","Müşteriye büyülü kitap göstermek")
                : WorkStatus.waiting("available","Büyülü kitap satmak","Büyülü kitap alacak müşteri bekliyor.");
        if (r.order == null) return WorkStatus.waiting("available","Yeni sipariş almak","Sipariş verecek müşteri bekliyor.");
        String goal = orderLabel(r) + " siparişini teslim etmek";
        var buyer = level.getServer().getPlayerList().getPlayer(r.order.buyer);
        if (buyer == null || buyer.level() != level || !buyer.isAlive() || buyer.isSpectator() || v.distanceToSqr(buyer) > 256)
            return WorkStatus.waiting("ready",goal,"Alıcının yakına gelmesini bekliyor.");
        if (!VillageService.canReceive(buyer,r.order.parcel)) return WorkStatus.waiting("ready",goal,"Alıcının envanterinde yer açılmasını bekliyor.");
        if (v.distanceToSqr(buyer) <= 9 && v.hasLineOfSight(buyer)) return WorkStatus.waiting("ready",goal,"Alıcının siparişi teslim almasını bekliyor.");
        if (JobOperations.walkingForWork(v)) return WorkStatus.active("working",goal + " için alıcıya yürümek");
        return VillageService.buyerPathBlocked(level,v,r.order,buyer)
                ? WorkStatus.waiting("ready",goal,"Alıcıya ulaşabileceği bir yol bekliyor.")
                : WorkStatus.active("working",goal+" için alıcıya ulaşmak");
    }

    private static String orderLabel(Resident r) {
        return r.order.quantity + " × " + TradeCatalog.orderDefinition(r.order.offer).item().getDescriptionId();
    }
    private static WorkStatus preparingOrder(ServerLevel level,Resident r) {
        long remaining=r.order.remaining(level.getServer().overworld().getGameTime());
        long seconds=(remaining+19)/20;
        return WorkStatus.active("working",orderLabel(r)+" siparişini hazırlamak · "+seconds/60+" dk "+seconds%60+" sn");
    }

    private static String bounded(String text, int limit) {
        if (text.length() <= limit) return text;
        int end = Character.isHighSurrogate(text.charAt(limit - 2)) ? limit - 2 : limit - 1;
        return text.substring(0, end) + "…";
    }
}
