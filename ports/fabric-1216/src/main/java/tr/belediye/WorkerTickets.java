package tr.belediye;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.TicketType;

/** 1.21.5 tickets belong to a chunk, not a UUID. Neither type persists on disk. */
public final class WorkerTickets {
    private WorkerTickets() {}
    public static final TicketType RECALL = new TicketType(200,false,TicketType.TicketUse.LOADING_AND_SIMULATION);
    public static final TicketType FISHING = new TicketType(60,false,TicketType.TicketUse.LOADING_AND_SIMULATION);
    public static void register() {
        Registry.register(BuiltInRegistries.TICKET_TYPE,Belediye.id("recall"),RECALL);
        Registry.register(BuiltInRegistries.TICKET_TYPE,Belediye.id("fishing"),FISHING);
    }
}
