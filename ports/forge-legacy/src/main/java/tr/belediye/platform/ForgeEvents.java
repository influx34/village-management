package tr.belediye.platform;

import java.util.ArrayDeque;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.items.IItemHandlerModifiable;
import tr.belediye.work.PersonalDepots;

/** Bridges the callbacks used by the shared 1.20.1 sources to the Forge gameplay bus. */
public final class ForgeEvents {
    private ForgeEvents() {}

    // Some jobs register their handlers on first use, including during a tick.
    public static final class Hook<T> {
        private final List<T> listeners = new CopyOnWriteArrayList<>();
        public void register(T listener) { listeners.add(listener); }
    }

    public static final class ServerLifecycleEvents {
        public interface Reload {
            void complete(MinecraftServer server, ResourceManager resources, boolean success);
        }
        public static final Hook<Consumer<MinecraftServer>> SERVER_STARTING = new Hook<>();
        public static final Hook<Consumer<MinecraftServer>> SERVER_STOPPED = new Hook<>();
        public static final Hook<Reload> END_DATA_PACK_RELOAD = new Hook<>();
    }
    public static final class ServerTickEvents {
        public static final Hook<Consumer<MinecraftServer>> END_SERVER_TICK = new Hook<>();
        public static final Hook<Consumer<ServerLevel>> END_WORLD_TICK = new Hook<>();
    }
    public static final class ServerEntityEvents {
        public static final Hook<BiConsumer<Entity,ServerLevel>> ENTITY_LOAD = new Hook<>();
    }
    public static final class ServerChunkEvents {
        public static final Hook<BiConsumer<ServerLevel,LevelChunk>> CHUNK_LOAD = new Hook<>();
    }
    public static final class ServerWorldEvents {
        public static final Hook<BiConsumer<MinecraftServer,ServerLevel>> UNLOAD = new Hook<>();
    }
    public static final class ServerPlayConnectionEvents {
        public interface Join {
            void connected(ServerGamePacketListenerImpl handler, Consumer<Packet<?>> sender, MinecraftServer server);
        }
        public static final Hook<Join> JOIN = new Hook<>();
        public static final Hook<BiConsumer<ServerGamePacketListenerImpl,MinecraftServer>> DISCONNECT = new Hook<>();
    }
    public interface UseBlockCallback {
        Hook<UseBlockCallback> EVENT = new Hook<>();
        InteractionResult interact(Player player, Level level, InteractionHand hand, BlockHitResult hit);
    }
    public static final class PlayerBlockBreakEvents {
        public interface Before {
            boolean allow(Level world, Player player, BlockPos pos, BlockState state, BlockEntity entity);
        }
        public interface After {
            void removed(Level world, Player player, BlockPos pos, BlockState state, BlockEntity entity);
        }
        public static final Hook<Before> BEFORE = new Hook<>();
        public static final Hook<After> AFTER = new Hook<>();
    }

    private record Removal(ServerLevel level, Player player, BlockPos pos, BlockState state, BlockEntity entity) {}
    private static final ArrayDeque<Removal> removals = new ArrayDeque<>();

    public static void bootstrap() {
        var bus = MinecraftForge.EVENT_BUS;
        bus.addListener((ServerStartingEvent event) -> {
            for (var cb : ServerLifecycleEvents.SERVER_STARTING.listeners) cb.accept(event.getServer());
        });
        bus.addListener((ServerStoppedEvent event) -> {
            removals.clear();
            for (var cb : ServerLifecycleEvents.SERVER_STOPPED.listeners) cb.accept(event.getServer());
        });
        bus.addListener((OnDatapackSyncEvent event) -> {
            // A non-null target is a login sync, not new server data.
            if (event.getPlayer() != null) return;
            MinecraftServer server = event.getPlayerList().getServer();
            for (var cb : ServerLifecycleEvents.END_DATA_PACK_RELOAD.listeners)
                cb.complete(server, server.getResourceManager(), true);
        });
        bus.addListener((TickEvent.ServerTickEvent event) -> {
            if (event.phase != TickEvent.Phase.END) return;
            flushRemovals();
            for (var cb : ServerTickEvents.END_SERVER_TICK.listeners) cb.accept(event.getServer());
        });
        bus.addListener((TickEvent.LevelTickEvent event) -> {
            if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
            for (var cb : ServerTickEvents.END_WORLD_TICK.listeners) cb.accept(level);
        });
        bus.addListener((LevelEvent.Unload event) -> {
            if (!(event.getLevel() instanceof ServerLevel level)) return;
            removals.removeIf(r -> r.level == level);
            for (var cb : ServerWorldEvents.UNLOAD.listeners) cb.accept(level.getServer(), level);
        });
        bus.addListener((EntityJoinLevelEvent event) -> {
            if (!(event.getLevel() instanceof ServerLevel level)) return;
            for (var cb : ServerEntityEvents.ENTITY_LOAD.listeners) cb.accept(event.getEntity(), level);
        });
        bus.addListener((ChunkEvent.Load event) -> {
            if (!(event.getLevel() instanceof ServerLevel level) || !(event.getChunk() instanceof LevelChunk chunk)) return;
            for (var cb : ServerChunkEvents.CHUNK_LOAD.listeners) cb.accept(level, chunk);
        });
        bus.addListener((PlayerEvent.PlayerLoggedInEvent event) -> {
            if (!(event.getEntity() instanceof ServerPlayer p)) return;
            for (var cb : ServerPlayConnectionEvents.JOIN.listeners)
                cb.connected(p.connection, p.connection::send, p.serverLevel().getServer());
        });
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
            if (!(event.getEntity() instanceof ServerPlayer p)) return;
            for (var cb : ServerPlayConnectionEvents.DISCONNECT.listeners)
                cb.accept(p.connection, p.serverLevel().getServer());
        });
        bus.addListener(ForgeEvents::clickBlock);
        bus.addListener(EventPriority.LOWEST, ForgeEvents::beforeBreak);
    }

    private static void clickBlock(PlayerInteractEvent.RightClickBlock event) {
        for (var cb : UseBlockCallback.EVENT.listeners) {
            var result = cb.interact(event.getEntity(), event.getLevel(), event.getHand(), event.getHitVec());
            if (result == InteractionResult.PASS) continue;
            event.setCancellationResult(result);
            event.setCanceled(true);
            return;
        }
    }

    private static void beforeBreak(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        BlockPos pos = event.getPos().immutable();
        BlockEntity be = event.getState().hasBlockEntity() ? level.getBlockEntity(pos) : null;
        for (var cb : PlayerBlockBreakEvents.BEFORE.listeners) {
            if (!cb.allow(level, event.getPlayer(), pos, event.getState(), be)) {
                event.setCanceled(true);
                return;
            }
        }
        // Forge's BreakEvent fires before removal. FieldBeds needs the old crop type
        // and the empty space after removal. Recheck after later cancellation or replant.
        if (!PlayerBlockBreakEvents.AFTER.listeners.isEmpty())
            removals.addLast(new Removal(level, event.getPlayer(), pos, event.getState(), be));
    }

    private static void flushRemovals() {
        for (int remaining = removals.size(); remaining > 0; --remaining) {
            Removal r = removals.removeFirst();
            if (!r.level.hasChunkAt(r.pos) || !r.level.isEmptyBlock(r.pos)) continue;
            for (var cb : PlayerBlockBreakEvents.AFTER.listeners)
                cb.removed(r.level, r.player, r.pos, r.state, r.entity);
        }
    }

    // Forge pipes can cache a capability before a villager is assigned. Test the live
    // claim on every access so assigning or releasing either half works immediately.
    public static IItemHandlerModifiable protect(ChestBlockEntity chest, IItemHandlerModifiable delegate) {
        return new IItemHandlerModifiable() {
            private boolean locked() {
                if (chest.isRemoved() || chest.getLevel() == null) return true;
                if (!(chest.getLevel() instanceof ServerLevel level)) return false;
                return !level.getServer().isSameThread() || !level.hasChunkAt(chest.getBlockPos())
                        || PersonalDepots.isClaimed(level, chest.getBlockPos());
            }
            public int getSlots() { return locked() ? 0 : delegate.getSlots(); }
            public ItemStack getStackInSlot(int slot) { return locked() ? ItemStack.EMPTY : delegate.getStackInSlot(slot); }
            public void setStackInSlot(int slot, ItemStack stack) {
                if (!locked()) delegate.setStackInSlot(slot, stack);
            }
            public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                return locked() ? stack : delegate.insertItem(slot, stack, simulate);
            }
            public ItemStack extractItem(int slot, int amount, boolean simulate) {
                return locked() ? ItemStack.EMPTY : delegate.extractItem(slot, amount, simulate);
            }
            public int getSlotLimit(int slot) { return locked() ? 0 : delegate.getSlotLimit(slot); }
            public boolean isItemValid(int slot, ItemStack stack) {
                return !locked() && delegate.isItemValid(slot, stack);
            }
        };
    }
}
