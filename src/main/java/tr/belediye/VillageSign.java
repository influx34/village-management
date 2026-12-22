package tr.belediye;

import net.minecraft.core.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.shapes.*;
import static net.minecraft.world.level.block.state.properties.DoubleBlockHalf.*;

public final class VillageSign extends HorizontalDirectionalBlock implements EntityBlock {
    public static final EnumProperty<DoubleBlockHalf> HALF=BlockStateProperties.DOUBLE_BLOCK_HALF;
    VillageSign(){
        super(BlockBehaviour.Properties.copy(Blocks.SPRUCE_PLANKS).noOcclusion()
                .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK));
        registerDefaultState(stateDefinition.any().setValue(FACING,Direction.NORTH).setValue(HALF,LOWER));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){builder.add(FACING,HALF);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){
        var pos=c.getClickedPos();var l=c.getLevel();
        if(pos.getY()+1>=l.getMaxBuildHeight() || !l.getBlockState(pos.above()).canBeReplaced(c))return null;
        return defaultBlockState().setValue(FACING,c.getHorizontalDirection().getOpposite());
    }
    @Override public boolean canSurvive(BlockState state,LevelReader level,BlockPos pos){
        var base=level.getBlockState(pos.below());
        return state.getValue(HALF)==LOWER?base.isFaceSturdy(level,pos.below(),Direction.UP)
                :base.is(this) && base.getValue(HALF)==LOWER;
    }
    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,LivingEntity owner,ItemStack stack){
        level.setBlock(pos.above(),state.setValue(HALF,UPPER),Block.UPDATE_ALL);
        if(level instanceof net.minecraft.server.level.ServerLevel world && level.getBlockEntity(pos) instanceof VillageSignEntity sign)
            sign.refresh(world);
    }
    @Override public BlockState updateShape(BlockState s,Direction d,BlockState other,LevelAccessor level,BlockPos pos,BlockPos neighbor){
        if(d==(s.getValue(HALF)==LOWER?Direction.UP:Direction.DOWN)){
            if(!other.is(this) || other.getValue(HALF)==s.getValue(HALF))return Blocks.AIR.defaultBlockState();
            return s.setValue(FACING,other.getValue(FACING));
        }
        if(d==Direction.DOWN && !canSurvive(s,level,pos))return Blocks.AIR.defaultBlockState();
        return super.updateShape(s,d,other,level,pos,neighbor);
    }
    @Override public void playerWillDestroy(Level level,BlockPos pos,BlockState state,Player player){
        if(!level.isClientSide && player.isCreative() && state.getValue(HALF)==UPPER && level.getBlockState(pos.below()).is(this))
            level.setBlock(pos.below(),Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL|Block.UPDATE_SUPPRESS_DROPS);
        super.playerWillDestroy(level,pos,state,player);
    }
    @Override public VoxelShape getShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext ctx){
        boolean x=state.getValue(FACING).getAxis()==Direction.Axis.X;
        return x?box(4,0,0,12,16,16):box(0,0,4,16,16,12);
    }
    @Override public BlockState rotate(BlockState s,Rotation r){return s.setValue(FACING,r.rotate(s.getValue(FACING)));}
    @Override public BlockState mirror(BlockState s,Mirror mirror){return rotate(s,mirror.getRotation(s.getValue(FACING)));}
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){
        return state.getValue(HALF)==LOWER?new VillageSignEntity(pos,state):null;
    }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level world,BlockState state,BlockEntityType<T> type){
        if(world.isClientSide || type!=Belediye.SIGN_ENTITY)return null;
        return (level,pos,block,entity)->{
            if((level.getGameTime()+pos.asLong())%20==0 && entity instanceof VillageSignEntity sign)
                sign.refresh((net.minecraft.server.level.ServerLevel)level);
        };
    }
}
