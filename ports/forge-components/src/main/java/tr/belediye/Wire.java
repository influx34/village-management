package tr.belediye;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.util.Map;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** A detached message. The discriminator on the Forge channel fixes its direction. */
public record Wire(ResourceLocation id, byte[] data) {
    private record Bounds(int min, int max) {
        boolean accepts(int size) { return min <= size && size <= max; }
    }
    private static final Map<ResourceLocation,Bounds> REQUESTS=Map.of(
            Belediye.id("action"), new Bounds(1,2048),
            Belediye.id("assign_depot"), new Bounds(17,21),
            Belediye.id("release_depot"), new Bounds(17,21));
    private static final Map<ResourceLocation,Bounds> UPDATES=Map.of(
            Belediye.id("mark"), new Bounds(1,1),
            Belediye.id("seek_depot"), new Bounds(0,0),
            Belediye.id("chest_staff"), new Bounds(2,1048576-64),
            Belediye.id("screen"), new Bounds(2,3*262144+5));
    public static ResourceLocation channel(ResourceLocation id) { return id; }
    public static boolean accepts(ResourceLocation id,boolean request) {
        return (request ? REQUESTS : UPDATES).containsKey(id);
    }
    private static Wire copy(ResourceLocation id,FriendlyByteBuf buf,boolean request) {
        Bounds bounds=(request ? REQUESTS : UPDATES).get(id);
        if(bounds==null || !bounds.accepts(buf.readableBytes()))
            throw new DecoderException("Unexpected Village Management message");
        byte[] data=new byte[buf.readableBytes()];
        buf.readBytes(data);
        return new Wire(id,data);
    }
    public static Wire read(FriendlyByteBuf buf,boolean request) {
        var id=ResourceLocation.tryParse(buf.readUtf(32));
        if(id==null || !accepts(id,request)) throw new DecoderException("Invalid message id");
        if(request) {
            int start=buf.readerIndex();
            if (id.getPath().equals("action")) buf.readUtf(1024);
            else { buf.readVarInt(); buf.readUUID(); }
            if(buf.isReadable()) throw new DecoderException("Unexpected trailing data");
            buf.readerIndex(start);
        }
        return copy(id,buf,request);
    }
    public void write(FriendlyByteBuf buf) {
        buf.writeUtf(id.toString(),32);
        buf.writeBytes(data);
    }
    public static Wire take(ResourceLocation id,FriendlyByteBuf buf) {
        try { return copy(id,buf,REQUESTS.containsKey(id)); }
        finally { buf.release(); }
    }
    public FriendlyByteBuf input() { return new FriendlyByteBuf(Unpooled.wrappedBuffer(data)); }
}
