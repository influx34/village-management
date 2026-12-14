package tr.belediye.mixin;

import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.AcquirePoi;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.behavior.OneShot;
import net.minecraft.world.entity.ai.behavior.declarative.BehaviorBuilder;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.npc.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import tr.belediye.work.NightRest;

@Mixin(AcquirePoi.class)
abstract class BedClaimMixin {
    // Occupied beds can still have free POI tickets. Don't let AcquirePoi take
    // those tickets repeatedly while NightRest already manages this villager.
    @Inject(method="create(Ljava/util/function/Predicate;Lnet/minecraft/world/entity/ai/memory/MemoryModuleType;ZLjava/util/Optional;)Lnet/minecraft/world/entity/ai/behavior/BehaviorControl;",
            at=@At("RETURN"),cancellable=true)
    private static void belediye$oneBedSearch(Predicate<Holder<PoiType>> test,MemoryModuleType<GlobalPos> memory,
            boolean adults,Optional<Byte> event,CallbackInfoReturnable<BehaviorControl<PathfinderMob>> result) {
        if(memory==MemoryModuleType.HOME && result.getReturnValue() instanceof OneShot<PathfinderMob> original)
            result.setReturnValue(BehaviorBuilder.triggerIf(mob->!(mob instanceof Villager v) || !NightRest.manages(v),original));
    }
}
