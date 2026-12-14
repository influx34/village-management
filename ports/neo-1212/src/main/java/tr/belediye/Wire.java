package tr.belediye;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import tr.belediye.platform.ForgeNetwork;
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
    public static void register(RegisterPayloadHandlersEvent event) {
        var registration=event.registrar("1");
        inbound(registration,"action", 2048);
        inbound(registration,"assign_depot", 21);
        inbound(registration,"release_depot", 21);
        outbound(registration,"mark", 1);
        outbound(registration,"seek_depot", 0);
        outbound(registration,"chest_staff", 1048576);
        outbound(registration,"screen", 3 * 262144 + 5);
    }
    public static Type<Wire> channel(ResourceLocation id) { return new Type<>(id); }
    private static void inbound(PayloadRegistrar registration,String id, int max) {
        var type = channel(Belediye.id(id));
        registration.playToServer(type, codec(type,max), ForgeNetwork::receiveServer);
    }
    private static void outbound(PayloadRegistrar registration,String id, int max) {
        var type = channel(Belediye.id(id));
        registration.playToClient(type, codec(type,max), ForgeNetwork::receiveClient);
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
