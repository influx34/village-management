package tr.belediye.platform;

import java.util.Collection;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.network.Connection;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;

/** Installed by the physical client's setup hook, never by a dedicated server. */
public final class ForgeClientHooks {
    private ForgeClientHooks() {}

    public interface ClientModInitializer {
        void onInitializeClient();
    }

    @FunctionalInterface
    public interface Event<T> {
        void register(T callback);
    }

    public static final class ClientTickEvents {
        private ClientTickEvents() {}
        public static final Event<Consumer<Minecraft>> END_CLIENT_TICK = callback ->
                MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent event) -> {
                    if (event.phase == TickEvent.Phase.END) callback.accept(Minecraft.getInstance());
                });
    }

    public static final class ClientPlayConnectionEvents {
        private ClientPlayConnectionEvents() {}
        public static final Event<BiConsumer<Connection, Minecraft>> DISCONNECT = callback ->
                MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) ->
                        callback.accept(event.getConnection(), Minecraft.getInstance()));
    }

    @FunctionalInterface
    public interface AfterInit {
        void accept(Minecraft client, Screen screen, int width, int height);
    }

    public static final class ScreenEvents {
        private ScreenEvents() {}
        public static final Event<AfterInit> AFTER_INIT = callback -> {
            MinecraftForge.EVENT_BUS.addListener((ScreenEvent.Init.Post event) -> {
                Screen screen = event.getScreen();
                // A new initialization (including resize) replaces the screen's widget list.
                Screens.chest = screen instanceof ContainerScreen ? event : null;
                callback.accept(Minecraft.getInstance(), screen, screen.width, screen.height);
            });
            MinecraftForge.EVENT_BUS.addListener((ScreenEvent.Closing event) -> {
                if (Screens.chest != null && Screens.chest.getScreen() == event.getScreen()) Screens.chest = null;
            });
            MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> Screens.chest = null);
        };
    }

    public static final class Screens {
        private Screens() {}
        // The server supplies the depot owner after init. Use Forge's original widget callbacks
        // so a late update or a page change updates input, narration and rendering together.
        private static ScreenEvent.Init.Post chest;

        public static Buttons getButtons(ContainerScreen screen) {
            return new Buttons(chest != null && chest.getScreen() == screen ? chest : null);
        }

        public record Buttons(ScreenEvent.Init.Post init) {
            public void add(Button button) {
                if (init != null) init.addListener(button);
            }
            public void removeAll(Collection<Button> buttons) {
                if (init != null) buttons.forEach(init::removeListener);
            }
        }
    }
}
