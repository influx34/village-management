package tr.belediye.platform;

import com.mojang.authlib.GameProfile;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.OptionalInt;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.stats.Stat;
import net.minecraft.world.MenuProvider;

/** Pre-Fabric FakePlayer compatibility for useOn and interactOn, never added to the player list. */
public final class FakePlayer extends ServerPlayer {
    private static final Map<ServerLevel,Map<UUID,FakePlayer>> actors = new IdentityHashMap<>();
    static {
        ServerWorldEvents.UNLOAD.register((server,level) -> actors.remove(level));
    }
    public static FakePlayer get(ServerLevel level,GameProfile profile) {
        return actors.computeIfAbsent(level, key -> new HashMap<>())
                .computeIfAbsent(profile.getId(), key -> new FakePlayer(level,profile));
    }
    private FakePlayer(ServerLevel world,GameProfile profile) {
        super(world.getServer(),world,profile);
        connection = new ServerGamePacketListenerImpl(world.getServer(),new Connection(PacketFlow.SERVERBOUND),this) {
            @Override public void send(Packet<?> message) {}
            @Override public void send(Packet<?> message,net.minecraft.network.PacketSendListener callback) {}
        };
    }
    @Override public void awardStat(Stat<?> stat,int value) {}
    @Override public OptionalInt openMenu(MenuProvider menu) { return OptionalInt.empty(); }
}
