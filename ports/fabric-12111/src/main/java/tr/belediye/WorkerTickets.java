package tr.belediye;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.TicketType;

/** Simulate temporarily and release tickets even when the chunk unloads. */
public final class WorkerTickets {
    private WorkerTickets() {}
    private static final int FLAGS = TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION | TicketType.FLAG_CAN_EXPIRE_IF_UNLOADED;
    public static final TicketType RECALL = new TicketType(200,FLAGS);
    public static final TicketType FISHING = new TicketType(60,FLAGS);
    public static void register() {
        Registry.register(BuiltInRegistries.TICKET_TYPE,Belediye.id("recall"),RECALL);
        Registry.register(BuiltInRegistries.TICKET_TYPE,Belediye.id("fishing"),FISHING);
    }
}
