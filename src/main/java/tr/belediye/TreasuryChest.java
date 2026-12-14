package tr.belediye;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Storage is accessible through municipal transactions. Hoppers and NPC work depots cannot extract it. */
public final class TreasuryChest extends HorizontalDirectionalBlock {
    @Override public boolean isPathfindable(BlockState state, BlockGetter level, BlockPos pos,
                                           net.minecraft.world.level.pathfinder.PathComputationType type) { return false; }
    public static final BooleanProperty PAIRED=BooleanProperty.create("paired");
    private static final VoxelShape SHAPE=Block.box(1,0,1,15,14,15);
    TreasuryChest() {
        super(BlockBehaviour.Properties.copy(Blocks.CHEST).noOcclusion().pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK));
        registerDefaultState(defaultBlockState().setValue(PAIRED,false).setValue(FACING,Direction.NORTH));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(FACING,PAIRED);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        return defaultBlockState().setValue(FACING,c.getHorizontalDirection().getOpposite());
    }
    @Override public void onPlace(BlockState state,Level level,BlockPos pos,BlockState previous,boolean moved) {
        super.onPlace(state,level,pos,previous,moved);
        if(!level.isClientSide) level.scheduleTick(pos,this,1);
    }
    @Override public void tick(BlockState state,ServerLevel level,BlockPos pos,net.minecraft.util.RandomSource random) {
        level.removeBlock(pos,false);
    }
    @Override public BlockState rotate(BlockState s, Rotation r) {return s.setValue(FACING,r.rotate(s.getValue(FACING)));}
    @Override public BlockState mirror(BlockState s, Mirror m) {return rotate(s,m.getRotation(s.getValue(FACING)));}
    @Override public VoxelShape getShape(BlockState s, BlockGetter w, BlockPos p, CollisionContext c) {return SHAPE;}
    @Override public InteractionResult use(BlockState state,Level level,BlockPos pos,Player p,InteractionHand hand,BlockHitResult hit) {
        if (p.isSpectator()) return InteractionResult.PASS;
        if (p instanceof ServerPlayer sp) Belediye.openTreasury(sp,pos);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
    @Override public void onRemove(BlockState old,Level level,BlockPos pos,BlockState next,boolean moved) {
        if(!old.is(next.getBlock()) && level instanceof ServerLevel sl) Treasury.removed(sl,pos);
        super.onRemove(old,level,pos,next,moved);
    }
}
