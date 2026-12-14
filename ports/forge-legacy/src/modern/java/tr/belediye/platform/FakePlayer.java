package tr.belediye.platform;

import com.mojang.authlib.GameProfile;
import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;

/** Forge 48 removed FakePlayer. Use a survival Player only for crop and pen interactions.
 * It is never added to the world, the player list or a connection. */
public final class FakePlayer extends Player {
    private static final Map<ServerLevel,Map<UUID,WeakReference<FakePlayer>>> WORKERS = new WeakHashMap<>();

    private FakePlayer(ServerLevel level, GameProfile profile) {
        super(level, BlockPos.ZERO, 0, profile);
    }

    public static FakePlayer get(ServerLevel level, GameProfile profile) {
        if (!level.getServer().isSameThread()) throw new IllegalStateException("Worker interaction outside server thread");
        var workers = WORKERS.computeIfAbsent(level, key -> new HashMap<>());
        var ref = workers.get(profile.getId());
        FakePlayer result = ref == null ? null : ref.get();
        if (result == null) {
            result = new FakePlayer(level, profile);
            workers.put(profile.getId(), new WeakReference<>(result));
        }
        return result;
    }

    @Override public boolean isSpectator() { return false; }
    @Override public boolean isCreative() { return false; }
}
