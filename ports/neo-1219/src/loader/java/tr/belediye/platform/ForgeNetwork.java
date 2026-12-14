package tr.belediye.platform;

import io.netty.buffer.Unpooled;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import tr.belediye.Wire;

/** NeoForge 20.5+ calls handlers on the main thread by default. */
public final class ForgeNetwork {
    private ForgeNetwork() {}
    private static final Map<ResourceLocation,BiConsumer<Wire,ServerContext>> SERVER=new ConcurrentHashMap<>();
    private static final Map<ResourceLocation,Consumer<Wire>> CLIENT=new ConcurrentHashMap<>();
    public record ServerContext(ServerPlayer player) {}
    public static void receiveServer(Wire packet, IPayloadContext context) {
        var handler=SERVER.get(packet.type().id());
        if (handler!=null && context.player() instanceof ServerPlayer sender)
            handler.accept(packet, new ServerContext(sender));
    }
    public static void receiveClient(Wire packet, IPayloadContext context) {
        var handler=CLIENT.get(packet.type().id());
        if (handler!=null) handler.accept(packet);
    }
    public static final class ServerPlayNetworking {
        public static void registerGlobalReceiver(CustomPacketPayload.Type<Wire> type, BiConsumer<Wire,ServerContext> handler) {
            if (SERVER.putIfAbsent(type.id(),handler)!=null) throw new IllegalStateException("Duplicate server channel "+type.id());
        }
        public static boolean canSend(ServerPlayer player, ResourceLocation id) {
            return player.connection!=null && player.connection.hasChannel(id);
        }
        public static void send(ServerPlayer player, Wire packet) {
            if (canSend(player,packet.type().id())) PacketDistributor.sendToPlayer(player,packet);
        }
    }
    public static final class ClientPlayNetworking {
        public static final class ClientContext {
            public net.minecraft.client.Minecraft client() { return net.minecraft.client.Minecraft.getInstance(); }
        }
        public static void registerGlobalReceiver(CustomPacketPayload.Type<Wire> type, BiConsumer<Wire,ClientContext> handler) {
            if(CLIENT.putIfAbsent(type.id(), packet->handler.accept(packet,new ClientContext()))!=null)
                throw new IllegalStateException("Duplicate client channel "+type.id());
        }
        public static void send(Wire packet) { net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(packet); }
    }
    public static final class PacketByteBufs {
        public static FriendlyByteBuf create() { return new FriendlyByteBuf(Unpooled.buffer()); }
    }
}
