package tr.belediye.mixin;

import java.util.function.BiFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import tr.belediye.DeskEntity;
import tr.belediye.work.PersonalDepots;
import tschipp.carryon.common.carry.CarryOnDataManager;

@Pseudo
@Mixin(targets="tschipp.carryon.common.carry.PlacementHandler",remap=false)
abstract class CarryPlacementMixin {
    @ModifyVariable(method="tryPlaceBlock",at=@At("HEAD"),argsOnly=true,ordinal=0,remap=false)
    private static BiFunction<BlockPos,BlockState,Boolean> belediye$checkArea(BiFunction<BlockPos,BlockState,Boolean> check,
            ServerPlayer player,BlockPos clicked,Direction side,BiFunction<BlockPos,BlockState,Boolean> original) {
        var tag=CarryOnDataManager.getCarryData(player).getContentNbt();
        if(tag==null || !tag.hasUUID("BelediyeDepotWorker")) return check;
        var worker=tag.getUUID("BelediyeDepotWorker");
        return (pos,state)->PersonalDepots.canPlaceCarried(player,worker,pos,state) && (check==null || check.apply(pos,state));
    }
    @Inject(method="tryPlaceBlock",at=@At(value="INVOKE",target="Ltschipp/carryon/common/carry/CarryOnData;clear()V"),remap=false)
    private static void belediye$restore(ServerPlayer player,BlockPos placed,Direction side,
            BiFunction<BlockPos,BlockState,Boolean> check,CallbackInfoReturnable<Boolean> ci) {
        var world=player.serverLevel();
        if(world.getBlockEntity(placed) instanceof DeskEntity desk) desk.attach(world);
        var tag=CarryOnDataManager.getCarryData(player).getContentNbt();
        if(tag.hasUUID("BelediyeDepotWorker")) PersonalDepots.placedCarried(world,tag.getUUID("BelediyeDepotWorker"),placed);
    }
}
