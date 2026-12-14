package tr.belediye.mixin;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import tr.belediye.compat.OptionalHooks;

@Pseudo
@Mixin(targets="snownee.jade.addon.vanilla.VillagerProfessionProvider",remap=false)
abstract class OptionalJade {
    @Inject(method="appendTooltip(Lsnownee/jade/api/ITooltip;Lsnownee/jade/api/EntityAccessor;Lsnownee/jade/api/config/IPluginConfig;)V",
        at=@At("HEAD"),cancellable=true,remap=false,require=0)
    private void belediye$label(@Coerce Object tooltip,@Coerce Object accessor,@Coerce Object config,CallbackInfo ci) {
        if(OptionalHooks.label(tooltip,accessor))ci.cancel();
    }
}
