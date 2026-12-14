package tr.belediye.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.Hopper;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import tr.belediye.work.PersonalDepots;
import tr.belediye.work.DepotHopper;

@Mixin(HopperBlockEntity.class)
abstract class DepotHopperMixin implements DepotHopper {
    @Unique private static final Container belediye$closedDepot=new SimpleContainer(0);
    @Shadow private boolean isOnCooldown() { throw new AssertionError(); }
    @Shadow private void setCooldown(int ticks) { throw new AssertionError(); }

    @Override public void belediye$retryTransfer() {
        if (!isOnCooldown()) setCooldown(1);
    }

    @Unique private static boolean belediye$isDepot(Level level,BlockPos pos) {
        return level instanceof ServerLevel world && world.hasChunkAt(pos)
                && world.getBlockState(pos).getBlock() instanceof ChestBlock && PersonalDepots.isClaimed(world,pos);
    }

    // Lithium caches adjacent inventories and can transfer without calling getContainerAt.
    @Inject(method="ejectItems",at=@At("HEAD"),cancellable=true)
    private static void belediye$protectOutput(Level level,BlockPos pos,BlockState state,Container hopper,CallbackInfoReturnable<Boolean> callback) {
        if (belediye$isDepot(level,pos.relative(state.getValue(HopperBlock.FACING)))) callback.setReturnValue(false);
    }

    @Inject(method="suckInItems",at=@At("HEAD"),cancellable=true)
    private static void belediye$protectIntake(Level level,Hopper hopper,CallbackInfoReturnable<Boolean> callback) {
        BlockPos source=BlockPos.containing(hopper.getLevelX(),hopper.getLevelY()+1,hopper.getLevelZ());
        if (belediye$isDepot(level,source)) callback.setReturnValue(false);
    }

    @Inject(method="getContainerAt(Lnet/minecraft/world/level/Level;DDD)Lnet/minecraft/world/Container;",at=@At("HEAD"),cancellable=true)
    private static void belediye$protectDepot(Level level,double x,double y,double z,CallbackInfoReturnable<Container> callback) {
        if (belediye$isDepot(level,BlockPos.containing(x,y,z))) callback.setReturnValue(belediye$closedDepot);
    }
}
