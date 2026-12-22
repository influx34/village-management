package tr.belediye.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;

public final class BelediyeClient implements ClientModInitializer {
    private static final int JSON_LIMIT = 262144;
    private static final ResourceLocation SCREEN = new ResourceLocation("belediye", "screen");
    static final ResourceLocation ACTION = new ResourceLocation("belediye", "action");
    private static final ResourceLocation MARK = new ResourceLocation("belediye", "mark");
    private boolean marking;
    private String conversation="";
    private int heartbeat;

    @Override
    public void onInitializeClient() {
        tr.belediye.mixin.SignRenderAccess.villagewake$register(tr.belediye.Belediye.SIGN_ENTITY,VillageSignRenderer::new);
        DepotChestControls.register();
        ClientPlayNetworking.registerGlobalReceiver(MARK, (client, handler, buffer, sender) -> {
            boolean active = buffer.readBoolean();
            client.execute(() -> {
                marking = active;
                if (active && client.screen instanceof BelediyeScreen) client.setScreen(null);
            });
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {marking=false;conversation="";});
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (conversation.isEmpty() || client.getConnection()==null) return;
            if (!(client.screen instanceof BelediyeScreen || client.screen instanceof OrderQuantityScreen)) {
                send("leaveResident","",conversation);
                conversation="";
            } else if (--heartbeat<=0) {
                send("keepResident","",conversation);
                heartbeat=20;
            }
        });
        UseBlockCallback.EVENT.register((player, level, hand, hit) ->
                level.isClientSide && marking && hand == InteractionHand.MAIN_HAND
                        ? InteractionResult.SUCCESS : InteractionResult.PASS);
        ClientPlayNetworking.registerGlobalReceiver(SCREEN, (client, handler, buffer, sender) -> {
            JsonObject data = JsonParser.parseString(buffer.readUtf(JSON_LIMIT)).getAsJsonObject();
            client.execute(() -> {
                if (client.player == null) return;
                if(data.has("settings")){
                    if(client.screen instanceof VillageWakeSettings settings)settings.receive(data);
                    return;
                }
                if (data.has("opening") && data.get("opening").getAsBoolean()) {
                    conversation=data.has("conversation")?data.get("conversation").getAsString():"";
                    heartbeat=20;
                    client.setScreen(new BelediyeScreen(data));
                } else if (client.screen instanceof OrderQuantityScreen quantities && quantities.accepts(data)) {
                    quantities.update(data);
                } else if (client.screen instanceof BelediyeScreen current && current.isSameContext(data)) {
                    if (data.has("interactionEnded")) client.setScreen(null);
                    else current.update(data);
                }
            });
        });
    }

    static void send(String action, String target, String value) {
        JsonObject command = new JsonObject();
        command.addProperty("action", action);
        command.addProperty("target", target);
        command.addProperty("value", value);
        FriendlyByteBuf buffer = PacketByteBufs.create();
        buffer.writeUtf(command.toString(), JSON_LIMIT);
        ClientPlayNetworking.send(ACTION, buffer);
    }
}
