package tr.belediye;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.Villager;

/** Short-lived server-side ownership of the resident menu. */
public final class ResidentConversation {
    private static final Map<UUID,ResidentConversation> active=new HashMap<>();
    private final Villager resident;
    private final ServerPlayer viewer;
    final String token=UUID.randomUUID().toString();
    private long expires;

    private ResidentConversation(ServerPlayer viewer,Villager resident) {
        this.viewer=viewer;
        this.resident=resident;
        refresh();
    }
    private boolean valid() {
        return resident.isAlive() && !resident.isRemoved() && viewer.isAlive() && !viewer.isRemoved()
                && !viewer.isSpectator() && viewer.level()==resident.level() && viewer.distanceToSqr(resident)<=64
                && resident.level().getGameTime()<expires;
    }
    void refresh() { expires=resident.level().getGameTime()+100; }
    static ResidentConversation begin(ServerPlayer player,Villager resident) {
        var current=active.get(resident.getUUID());
        if (current!=null && current.valid() && current.viewer!=player) return null;
        var conversation=new ResidentConversation(player,resident);
        active.put(resident.getUUID(),conversation);
        return conversation;
    }
    boolean owns() {return active.get(resident.getUUID())==this && valid();}
    void close() {active.remove(resident.getUUID(),this);}
    static void prune() {active.values().removeIf(c->!c.valid());}
    static void clear() {active.clear();}
    public static boolean paused(Villager v) {
        var c=active.get(v.getUUID());
        return c!=null && c.resident==v && c.valid();
    }
}
