package tr.belediye.mixin;

import tr.belediye.VillageText;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.npc.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import snownee.jade.api.EntityAccessor;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IPluginConfig;
import tr.belediye.core.ResidentOutfit;
import tr.belediye.core.VillageCatalog;

@Pseudo
@Mixin(targets = "snownee.jade.addon.vanilla.VillagerProfessionProvider", remap = false)
abstract class JadeVillagerProfessionMixin {
    @Inject(method = "appendTooltip(Lsnownee/jade/api/ITooltip;Lsnownee/jade/api/EntityAccessor;Lsnownee/jade/api/config/IPluginConfig;)V", at = @At("HEAD"), cancellable = true)
    private void belediye$profession(ITooltip tooltip, EntityAccessor accessor, IPluginConfig config, CallbackInfo callback) {
        if (accessor.getEntity() instanceof Villager villager) {
            var resident=(ResidentOutfit)villager;
            tooltip.add(VillageText.component(VillageCatalog.roleLabel(resident.belediye$outfit()))
                    .append(" (").append(VillageText.component(resident.belediye$wealth())).append(")"));
            callback.cancel();
        }
    }
}
