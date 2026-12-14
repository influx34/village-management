package tr.belediye.mixin;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import tr.belediye.DeskEntity;
import tr.belediye.compat.OptionalHooks;
import tr.belediye.work.PersonalDepots;

@Pseudo
@Mixin(targets="tschipp.carryon.common.item.ItemCarryonBlock",remap=false)
abstract class OptionalLegacyCarry {
    @Inject(method="storeTileData",at=@At("RETURN"),remap=false)
    private static void belediye$save(BlockEntity block,Level level,BlockPos pos,BlockState state,ItemStack stack,CallbackInfoReturnable<Boolean> ci) {
        if(!ci.getReturnValueZ()||!(level instanceof ServerLevel world))return;
        var tag=stack.getOrCreateTag();
        tag.remove(OptionalHooks.KEY);
        if(state.getBlock() instanceof ChestBlock){
            var id=PersonalDepots.carrierOwner(world,pos);
            if(id!=null)tag.putString(OptionalHooks.KEY,id.toString());
        }
    }
    @Inject(method={"useOn","m_6225_"},at=@At("HEAD"),remap=false,cancellable=true,require=1)
    private void belediye$check(UseOnContext context,CallbackInfoReturnable<InteractionResult> ci){
        if(!(context.getPlayer() instanceof ServerPlayer player))return;
        var stack=context.getItemInHand();
        var id=OptionalHooks.decode(stack.getTag());

        var pos=new BlockPlaceContext(context).getClickedPos();
        stack.getOrCreateTag().putLong(OptionalHooks.KEY+"Pos",pos.asLong());
        if(id==null)return;
        try{
            var state=(BlockState)((Object)this).getClass().getMethod("getBlockState",ItemStack.class).invoke(null,stack);
            if(state==null || !PersonalDepots.canPlaceCarried(player,id,pos,state))ci.setReturnValue(InteractionResult.FAIL);
        }catch(ReflectiveOperationException e){ci.setReturnValue(InteractionResult.FAIL);}
    }
    @Inject(method={"useOn","m_6225_"},at=@At(value="INVOKE",target="Ltschipp/carryon/common/item/ItemCarryonBlock;clearTileData(Lnet/minecraft/world/item/ItemStack;)V"),remap=false,require=1)
    private void belediye$placed(UseOnContext context,CallbackInfoReturnable<InteractionResult> ci){
        if(!(context.getLevel() instanceof ServerLevel level))return;
        var stack=context.getItemInHand();
        var id=OptionalHooks.decode(stack.getTag());
        try{
            var type=(BlockState)((Object)this).getClass().getMethod("getBlockState",ItemStack.class).invoke(null,stack);
            var tag=stack.getTag();
            if(tag==null||!tag.contains(OptionalHooks.KEY+"Pos"))return;
            var pos=BlockPos.of(tag.getLong(OptionalHooks.KEY+"Pos"));
            tag.remove(OptionalHooks.KEY+"Pos");
            if(!level.getBlockState(pos).is(type.getBlock()))return;
            if(level.getBlockEntity(pos) instanceof DeskEntity desk)desk.attach(level);
            if(id!=null && type.getBlock() instanceof ChestBlock)PersonalDepots.placedCarried(level,id,pos);
            if(stack.hasTag())stack.getTag().remove(OptionalHooks.KEY);
        }catch(ReflectiveOperationException e){throw new IllegalStateException(e);}
    }
}
