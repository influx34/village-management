package tr.belediye.mixin;

import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraftforge.fml.config.ConfigTracker;
import net.minecraftforge.versions.forge.ForgeVersion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Forge 59.0.5 puts the FML cleanup call in showGui instead of onServerExit.
 * A headless server can otherwise finish saving and keep its JVM alive.
 * Match the dedicated-server exit path used in 60.1.18, once, only if still needed.
 */
@Mixin(DedicatedServer.class)
abstract class Forge59ExitMixin {
    @Unique private boolean belediye$closedTracker;

    @Inject(method = "onServerExit()V", at = @At("TAIL"))
    private void belediye$finishHeadlessExit(CallbackInfo ci) {
        if (belediye$closedTracker || !"59.0.5".equals(ForgeVersion.getVersion())) return;
        if (((DedicatedServer) (Object) this).hasGui()) return;
        var tracker = ConfigTracker.INSTANCE;
        var common = tracker.fileMap().get("forge-common.toml");
        if (common == null || common.getConfigData() == null) return;
        belediye$closedTracker = true;
        tracker.forceUnload();
    }
}
