package tr.belediye.core;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** The registered workers who may receive a depot, including workers in unloaded chunks. */
public final class DepotWorkers {
    public record Worker(UUID id, String name, String role, String profession) {}
    private DepotWorkers() {}
    private static Worker describe(VillageData.Resident r) {
        return new Worker(r.id,r.name,r.role.id(),r.role.label);
    }
    private static Worker eligible(ServerLevel level, VillageData.Resident r) {
        if (r == null || r.hall.isEmpty() || !r.dimension.equals(level.dimension().location().toString())) return null;
        return r.role == VillageCatalog.Role.NONE ? null : describe(r);
    }
    public static Worker owner(ServerLevel level, UUID worker) {
        if (worker==null) return null;
        var resident=VillageData.get(level.getServer()).residents.get(worker);
        return resident==null?null:describe(resident);
    }
    public static Worker find(ServerLevel level, UUID worker) {
        return eligible(level,VillageData.get(level.getServer()).residents.get(worker));
    }
    public static boolean belongsTo(ServerLevel level,UUID id,BlockPos desk) {
        if (desk==null) return false;
        var resident=VillageData.get(level.getServer()).residents.get(id);
        return resident!=null && resident.hall.equals(VillageService.hallKey(level,desk));
    }
    public static List<Worker> list(ServerLevel level,BlockPos desk) {
        if (desk==null) return List.of();
        String hall=VillageService.hallKey(level,desk);
        return VillageData.get(level.getServer()).residents.values().stream().filter(r -> hall.equals(r.hall)).map(r -> eligible(level,r))
                .filter(java.util.Objects::nonNull).sorted(Comparator.comparing(Worker::name).thenComparing(Worker::id)).toList();
    }
}
