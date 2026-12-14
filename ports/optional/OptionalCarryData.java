package tr.belediye.mixin;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import tr.belediye.compat.OptionalHooks;
import tr.belediye.work.PersonalDepots;

@Pseudo
@Mixin(targets="tschipp.carryon.common.carry.CarryOnData",remap=false)
abstract class OptionalCarryData {
    @Inject(method="setBlock",at=@At("RETURN"),remap=false)
    private void belediye$pack(BlockState state,BlockEntity block,CallbackInfo ci) {
        if(block!=null && state.getBlock() instanceof ChestBlock && block.getLevel() instanceof ServerLevel world){
            var id=PersonalDepots.carrierOwner(world,block.getBlockPos());
            if(id!=null)OptionalHooks.content(this).putString(OptionalHooks.KEY,id.toString());
        }
    }
    @Surrogate
    private void belediye$pack(BlockState state,BlockEntity block,ServerPlayer player,BlockPos pos,CallbackInfo ci) {
        belediye$pack(state,block,ci);
    }
}
