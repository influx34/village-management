package tr.belediye.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import tr.belediye.work.PersonalDepots;
import tschipp.carryon.common.carry.CarryOnData;

@Pseudo
@Mixin(targets="tschipp.carryon.common.carry.CarryOnData",remap=false)
abstract class CarryDataMixin {
    @Inject(method="setBlock",at=@At("RETURN"),remap=false)
    private void belediye$packDepot(BlockState state,BlockEntity block,CallbackInfo ci) {
        if(state.getBlock() instanceof ChestBlock && block!=null && block.getLevel() instanceof ServerLevel world) {
            var owner=PersonalDepots.carrierOwner(world,block.getBlockPos());
            if(owner!=null) ((CarryOnData)(Object)this).getContentNbt().putUUID("BelediyeDepotWorker",owner);
        }
    }
}
