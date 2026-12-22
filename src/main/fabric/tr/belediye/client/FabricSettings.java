package tr.belediye.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;

public final class FabricSettings implements ClientModInitializer {
    static VillageWakeSettings create(Screen parent) {
        var mc=Minecraft.getInstance();
        boolean connected=mc.player!=null && mc.level!=null && mc.getConnection()!=null;
        return new VillageWakeSettings(parent,connected && ClientPlayNetworking.canSend(BelediyeClient.ACTION));
    }

    @Override public void onInitializeClient() {
        if (FabricLoader.getInstance().isModLoaded("modmenu")) return;
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) ->
            dispatcher.register(literal("villagewake").then(literal("settings").executes(ctx -> {
                var mc=ctx.getSource().getClient();
                var player=mc.player;
                // Run after the chat window closes. Never reopen on a different connection.
                mc.tell(() -> {
                    if (player!=null && mc.player==player && mc.screen==null) mc.setScreen(create(null));
                });
                return 1;
            }))));
    }
}
