package tr.belediye.work;

import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.ChunkPos;

/** Bridge the gap between loaded terrain and the shorter distance where villagers normally tick. */
final class FishingChunks {
    // Radius three keeps the worker's chunk and its immediate neighbours entity-ticking across a boundary.
    private static final int RADIUS=3;
    private static final TicketType<UUID> WORK_TICKET=TicketType.create("belediye_fishing",UUID::compareTo,60);

    static void keepActive(ServerLevel level,Villager worker) {
        ChunkPos here=worker.chunkPosition();
        int nearest=Integer.MAX_VALUE;
        for (var player:level.players()) {
            ChunkPos playerChunk=player.chunkPosition();
            int distance=Math.max(Math.abs(here.x-playerChunk.x),Math.abs(here.z-playerChunk.z));
            nearest=Math.min(nearest,distance);
        }
        int simulation=level.getServer().getPlayerList().getSimulationDistance();
        if (nearest<Math.max(1,simulation-2) || nearest>(FishingSite.FISHING_RANGE+15)/16+1) return;
        var chunks=level.getChunkSource();
        for (int x=here.x-RADIUS;x<=here.x+RADIUS;x++) for (int z=here.z-RADIUS;z<=here.z+RADIUS;z++)
            if (chunks.getChunkNow(x,z)==null) return;
        chunks.addRegionTicket(WORK_TICKET,here,RADIUS,worker.getUUID());
    }

    private FishingChunks() {}
}
