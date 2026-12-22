package tr.belediye.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import tr.belediye.client.JadeGrowth;

/** Only replace Jade's own growth row. Its visibility setting still controls the row. */
@Pseudo
@Mixin(targets="snownee.jade.addon.vanilla.MobGrowthProvider",remap=false)
abstract class JadeGrowthMixin {
    @Inject(method={
            "appendTooltip(Lsnownee/jade/api/ITooltip;Lsnownee/jade/api/EntityAccessor;Lsnownee/jade/api/config/IPluginConfig;)V",
            "appendTooltip(Lmcp/mobius/waila/api/ITooltip;Lmcp/mobius/waila/api/EntityAccessor;Lmcp/mobius/waila/api/config/IPluginConfig;)V"
    },at=@At("HEAD"),cancellable=true,remap=false,require=0)
    private void belediye$growth(@Coerce Object tooltip,@Coerce Object accessor,@Coerce Object config,CallbackInfo ci) {
        if(JadeGrowth.append(tooltip,accessor))ci.cancel();
    }
}
