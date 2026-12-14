package tr.belediye.platform;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** One negotiated Forge channel. Keep the existing seven payloads and their direction fixed. */
public final class ForgeNetwork {
    private static final String PROTOCOL = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation("belediye", "main"), () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);
    private static final Map<ResourceLocation, ServerReceiver> SERVER = new HashMap<>();
    // Only the physical client installs these callbacks. No client classes in common signatures.
    private static final Map<ResourceLocation, BiConsumer<Connection, FriendlyByteBuf>> CLIENT = new HashMap<>();

    private ForgeNetwork() {}

    private record Limits(int minimum, int maximum) {
        boolean accepts(int length) { return minimum <= length && length <= maximum; }
    }

    private static ResourceLocation id(String path) { return new ResourceLocation("belediye", path); }
    private static final Map<ResourceLocation, Limits> REQUESTS = Map.of(
            id("action"), new Limits(1, 2048),
            id("assign_depot"), new Limits(17, 21),    // VarInt menu id + UUID
            id("release_depot"), new Limits(17, 21));
    private static final Map<ResourceLocation, Limits> UPDATES = Map.of(
            id("screen"), new Limits(1, 262144 * 3 + 5), // UTF-8 bytes + VarInt
            id("mark"), new Limits(1, 1),
            id("seek_depot"), new Limits(0, 0),
            id("chest_staff"), new Limits(2, 1048576 - 64));

    /** Register both codecs even on a dedicated server, independently of client initialization. */
    public static void register() {
        CHANNEL.messageBuilder(Request.class, 0, NetworkDirection.PLAY_TO_SERVER)
                .encoder((packet, out) -> packet.frame.write(out))
                .decoder(in -> new Request(Frame.read(in, REQUESTS)))
                .consumerMainThread((packet, context) -> {
                    ServerPlayer player = context.get().getSender();
                    if (player == null || player.connection == null || !player.connection.isAcceptingMessages()) return;
                    ServerReceiver receiver = SERVER.get(packet.frame.id);
                    if (receiver != null) packet.frame.deliver(input -> receiver.receive(
                            player.serverLevel().getServer(), player, player.connection, input,
                            (id, reply) -> ServerPlayNetworking.send(player, id, reply)));
                }).add();
        CHANNEL.messageBuilder(Update.class, 1, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((packet, out) -> packet.frame.write(out))
                .decoder(in -> new Update(Frame.read(in, UPDATES)))
                .consumerMainThread((packet, context) -> {
                    var receiver = CLIENT.get(packet.frame.id);
                    if (receiver != null) packet.frame.deliver(input ->
                            receiver.accept(context.get().getNetworkManager(), input));
                }).add();
    }

    private record Request(Frame frame) {}
    private record Update(Frame frame) {}

    /** No retained Netty slices cross a thread boundary. Validate before allocating the copy. */
    private record Frame(ResourceLocation id, byte[] bytes) {
        static Frame read(FriendlyByteBuf input, Map<ResourceLocation, Limits> routes) {
            ResourceLocation id = ResourceLocation.tryParse(input.readUtf(32));
            Limits bounds = id == null ? null : routes.get(id);
            if (bounds == null || !bounds.accepts(input.readableBytes())) {
                throw new DecoderException("Invalid Village Management packet");
            }
            if (routes == REQUESTS) {
                // Reject malformed commands before they can reach the server tick.
                int start = input.readerIndex();
                if (id.getPath().equals("action")) input.readUtf(1024);
                else {
                    input.readVarInt();
                    input.readUUID();
                }
                if (input.isReadable()) throw new DecoderException("Trailing bytes in Village Management request");
                input.readerIndex(start);
            }
            return copy(id, input);
        }

        static Frame copy(ResourceLocation id, FriendlyByteBuf input) {
            byte[] bytes = new byte[input.readableBytes()];
            input.readBytes(bytes);
            return new Frame(id, bytes);
        }

        void write(FriendlyByteBuf out) {
            out.writeResourceLocation(id);
            out.writeBytes(bytes);
        }

        void deliver(Consumer<FriendlyByteBuf> receiver) {
            var input = new FriendlyByteBuf(Unpooled.wrappedBuffer(bytes));
            try { receiver.accept(input); }
            finally { input.release(); }
        }
    }

    public static final class PacketByteBufs {
        private PacketByteBufs() {}
        public static FriendlyByteBuf create() { return new FriendlyByteBuf(Unpooled.buffer()); }
    }

    @FunctionalInterface
    public interface ServerReceiver {
        void receive(MinecraftServer server, ServerPlayer player, ServerGamePacketListenerImpl handler,
                     FriendlyByteBuf input, BiConsumer<ResourceLocation, FriendlyByteBuf> sender);
    }

    public static final class ServerPlayNetworking {
        private ServerPlayNetworking() {}

        public static void registerGlobalReceiver(ResourceLocation id, ServerReceiver receiver) {
            if (!REQUESTS.containsKey(id) || SERVER.putIfAbsent(id, receiver) != null)
                throw new IllegalArgumentException("Unknown or duplicate server receiver " + id);
        }

        public static boolean canSend(ServerPlayer player, ResourceLocation id) {
            if (!UPDATES.containsKey(id) || player.connection == null) return false;
            Connection connection = player.connection.connection;
            return connection.isConnected() && (connection.isMemoryConnection() || CHANNEL.isRemotePresent(connection));
        }

        public static void send(ServerPlayer player, ResourceLocation id, FriendlyByteBuf data) {
            try {
                if (!canSend(player, id) || !UPDATES.get(id).accepts(data.readableBytes())) return;
                CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Update(Frame.copy(id, data)));
            } finally { data.release(); }
        }
    }

    public static final class ClientPlayNetworking {
        private ClientPlayNetworking() {}

        @FunctionalInterface
        public interface ClientReceiver {
            void receive(net.minecraft.client.Minecraft client, net.minecraft.client.multiplayer.ClientPacketListener handler,
                         FriendlyByteBuf input, BiConsumer<ResourceLocation, FriendlyByteBuf> sender);
        }

        public static void registerGlobalReceiver(ResourceLocation id, ClientReceiver receiver) {
            if (!UPDATES.containsKey(id) || CLIENT.putIfAbsent(id, (connection, input) -> {
                var client = net.minecraft.client.Minecraft.getInstance();
                var handler = client.getConnection();
                if (handler != null && handler.getConnection() == connection && connection.isConnected())
                    receiver.receive(client, handler, input, ClientPlayNetworking::send);
            }) != null) throw new IllegalArgumentException("Unknown or duplicate client receiver " + id);
        }

        public static void send(ResourceLocation id, FriendlyByteBuf data) {
            try {
                Limits bounds = REQUESTS.get(id);
                var handler = net.minecraft.client.Minecraft.getInstance().getConnection();
                if (bounds == null || !bounds.accepts(data.readableBytes())
                        || handler == null || !handler.getConnection().isConnected()) return;
                CHANNEL.sendToServer(new Request(Frame.copy(id, data)));
            } finally { data.release(); }
        }
    }
}
