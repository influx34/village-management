package tr.belediye.platform;

import io.netty.buffer.Unpooled;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.Channel;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.SimpleChannel;
import tr.belediye.Wire;

public final class ForgeNetwork {
    private ForgeNetwork() {}
    private static final SimpleChannel CHANNEL=ChannelBuilder.named(new ResourceLocation("belediye","main"))
            .networkProtocolVersion(1).acceptedVersions(Channel.VersionTest.exact(1)).simpleChannel();
    private static final Map<ResourceLocation,BiConsumer<Wire,ServerContext>> SERVER=new ConcurrentHashMap<>();
    private static final Map<ResourceLocation,BiConsumer<Wire,Connection>> CLIENT=new ConcurrentHashMap<>();
    private record Request(Wire payload) {}
    private record Update(Wire payload) {}
    public record ServerContext(ServerPlayer player) {}

    public static void register() {
        CHANNEL.messageBuilder(Request.class,0,NetworkDirection.PLAY_TO_SERVER)
                .encoder((msg,out)->msg.payload.write(out))
                .decoder(in->new Request(Wire.read(in,true)))
                .consumerMainThread((msg,ctx)->{
                    ServerPlayer sender=ctx.getSender();
                    var callback=SERVER.get(msg.payload.id());
                    if(callback!=null && sender!=null && sender.connection!=null
                            && sender.connection.getConnection()==ctx.getConnection() && ctx.getConnection().isConnected())
                        callback.accept(msg.payload,new ServerContext(sender));
                }).add();
        CHANNEL.messageBuilder(Update.class,1,NetworkDirection.PLAY_TO_CLIENT)
                .encoder((msg,out)->msg.payload.write(out))
                .decoder(in->new Update(Wire.read(in,false)))
                .consumerMainThread((msg,ctx)->{
                    var callback=CLIENT.get(msg.payload.id());
                    if(callback!=null) callback.accept(msg.payload,ctx.getConnection());
                }).add();
    }
    public static final class ServerPlayNetworking {
        public static void registerGlobalReceiver(ResourceLocation id,BiConsumer<Wire,ServerContext> callback) {
            if(!Wire.accepts(id,true) || SERVER.putIfAbsent(id,callback)!=null)
                throw new IllegalArgumentException("Invalid or duplicate server channel "+id);
        }
        public static boolean canSend(ServerPlayer player,ResourceLocation id) {
            if(player.connection==null || !Wire.accepts(id,false)) return false;
            var connection=player.connection.getConnection();
            return connection.isConnected() && (connection.isMemoryConnection() || CHANNEL.isRemotePresent(connection));
        }
        public static void send(ServerPlayer player,Wire msg) {
            if(canSend(player,msg.id())) CHANNEL.send(new Update(msg), PacketDistributor.PLAYER.with(player));
        }
    }
    public static final class ClientPlayNetworking {
        public static final class ClientContext {
            public net.minecraft.client.Minecraft client() {return net.minecraft.client.Minecraft.getInstance();}
        }
        public static void registerGlobalReceiver(ResourceLocation id,BiConsumer<Wire,ClientContext> callback) {
            if(!Wire.accepts(id,false) || CLIENT.putIfAbsent(id,(msg,connection)->{
                var ctx=new ClientContext();
                var listener=ctx.client().getConnection();
                if(listener!=null && listener.getConnection()==connection && connection.isConnected())
                    callback.accept(msg,ctx);
            })!=null) throw new IllegalArgumentException("Invalid or duplicate client channel "+id);
        }
        public static void send(Wire msg) {
            var listener=net.minecraft.client.Minecraft.getInstance().getConnection();
            if(Wire.accepts(msg.id(),true) && listener!=null && listener.getConnection().isConnected())
                CHANNEL.send(new Request(msg),PacketDistributor.SERVER.noArg());
        }
    }
    public static final class PacketByteBufs {
        public static FriendlyByteBuf create(){return new FriendlyByteBuf(Unpooled.buffer());}
    }
}
