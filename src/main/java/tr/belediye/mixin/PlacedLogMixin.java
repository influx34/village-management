package tr.belediye.mixin;

import net.minecraft.server.level.ServerLevel;
import tr.belediye.work.TreeFamilies;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import tr.belediye.work.TreeOrigins;

@Mixin(BlockItem.class)
abstract class PlacedLogMixin {
    @Inject(method="placeBlock",at=@At("RETURN"))
    private void belediye$placed(BlockPlaceContext context,BlockState state,CallbackInfoReturnable<Boolean> ci) {
        if(ci.getReturnValueZ() && context.getLevel() instanceof ServerLevel level && TreeFamilies.log(level,state))
            TreeOrigins.get(level).markPlaced(context.getClickedPos());
    }
}
