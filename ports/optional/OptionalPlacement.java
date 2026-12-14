package tr.belediye.mixin;
import java.util.function.BiFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import tr.belediye.DeskEntity;
import tr.belediye.compat.OptionalHooks;
import tr.belediye.work.PersonalDepots;

@Pseudo
@Mixin(targets="tschipp.carryon.common.carry.PlacementHandler",remap=false)
abstract class OptionalPlacement {
    @ModifyVariable(method="tryPlaceBlock",at=@At("HEAD"),argsOnly=true,ordinal=0,remap=false)
    private static BiFunction<BlockPos,BlockState,Boolean> belediye$check(BiFunction<BlockPos,BlockState,Boolean> check,
            ServerPlayer player,BlockPos clicked,Direction side,BiFunction<BlockPos,BlockState,Boolean> original) {
        var id=OptionalHooks.owner(player);
        if(id==null)return check;
        return (pos,state)->PersonalDepots.canPlaceCarried(player,id,pos,state) && (check==null || check.apply(pos,state));
    }
    @Inject(method="tryPlaceBlock",at=@At(value="INVOKE",target="Ltschipp/carryon/common/carry/CarryOnData;clear()V"),remap=false)
    private static void belediye$restore(ServerPlayer player,BlockPos placed,Direction side,
            BiFunction<BlockPos,BlockState,Boolean> check,CallbackInfoReturnable<Boolean> ci) {
        var world=player.serverLevel();
        if(world.getBlockEntity(placed) instanceof DeskEntity desk)desk.attach(world);
        var id=OptionalHooks.owner(player);
        if(id!=null)PersonalDepots.placedCarried(world,id,placed);
    }
}
