package tr.belediye;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Keep the same packet body as the shared implementation. Each channel has
 * its own direction, type and size limit. Do not retain the Netty input
 * across the hand-off to the main thread.
 */
public record Wire(CustomPacketPayload.Type<Wire> type, byte[] data) implements CustomPacketPayload {
    public static void register() {
        inbound("action", 2048);
        inbound("assign_depot", 21);
        inbound("release_depot", 21);
        outbound("mark", 1);
        outbound("seek_depot", 0);
        outbound("chest_staff", 1048576);
        outbound("screen", 3 * 262144 + 5);
    }
    public static Type<Wire> channel(ResourceLocation id) { return new Type<>(id); }
    private static void inbound(String id, int max) {
        var type = channel(Belediye.id(id));
        PayloadTypeRegistry.playC2S().register(type, codec(type, max));
    }
    private static void outbound(String id, int max) {
        var type = channel(Belediye.id(id));
        PayloadTypeRegistry.playS2C().register(type, codec(type, max));
    }
    private static StreamCodec<RegistryFriendlyByteBuf, Wire> codec(Type<Wire> type, int max) {
        return StreamCodec.of((buf,msg) -> buf.writeBytes(msg.data), buf -> read(type, buf, max));
    }
    private static Wire read(Type<Wire> type, FriendlyByteBuf buf, int max) {
        if (buf.readableBytes() > max) throw new DecoderException("Oversized Village Management payload");
        byte[] data = new byte[buf.readableBytes()];
        buf.readBytes(data);
        return new Wire(type, data);
    }
    public static Wire take(ResourceLocation id, FriendlyByteBuf buf) {
        try { return read(channel(id), buf, 1048576); }
        finally { buf.release(); }
    }
    public FriendlyByteBuf input() { return new FriendlyByteBuf(Unpooled.wrappedBuffer(data)); }
}
