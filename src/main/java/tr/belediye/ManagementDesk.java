package tr.belediye;

import net.minecraft.core.BlockPos;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import tr.belediye.core.VillageService;

public final class ManagementDesk extends HorizontalDirectionalBlock implements net.minecraft.world.level.block.EntityBlock {
    @Override public DeskEntity newBlockEntity(BlockPos pos,BlockState state) {return new DeskEntity(pos,state);}
    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,net.minecraft.world.entity.LivingEntity placer,net.minecraft.world.item.ItemStack stack) {
        super.setPlacedBy(level,pos,state,placer,stack);
        if(level instanceof ServerLevel world && level.getBlockEntity(pos) instanceof DeskEntity desk) {
            desk.attach(world);
            if(placer instanceof ServerPlayer p)tr.belediye.core.VillageService.placed(p,pos);
        }
    }
    @Override public void playerWillDestroy(Level level,BlockPos pos,BlockState state,Player player) {
        if(level instanceof ServerLevel world && level.getBlockEntity(pos) instanceof DeskEntity desk) desk.attach(world);
        super.playerWillDestroy(level,pos,state,player);
    }
    private static final VoxelShape SHAPE = Shapes.or(
            Block.box(0, 11, 0, 16, 14, 16), Block.box(1, 0, 1, 4, 11, 4),
            Block.box(12, 0, 1, 15, 11, 4), Block.box(1, 0, 12, 4, 11, 15),
            Block.box(12, 0, 12, 15, 11, 15), Block.box(3, 14, 4, 13, 15, 12));

    ManagementDesk() {
        super(BlockBehaviour.Properties.copy(Blocks.CARTOGRAPHY_TABLE).noOcclusion().pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite());
    }
    @Override public boolean isPathfindable(BlockState state, BlockGetter level, BlockPos pos,
                                           net.minecraft.world.level.pathfinder.PathComputationType type) { return false; }
    @Override public BlockState rotate(BlockState s, Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }
    @Override public BlockState mirror(BlockState s, Mirror m) { return rotate(s, m.getRotation(s.getValue(FACING))); }
    @Override public VoxelShape getShape(BlockState s, BlockGetter w, BlockPos p, CollisionContext c) { return SHAPE; }
    @Override public InteractionResult use(BlockState s, Level world, BlockPos pos, Player p,
                                          InteractionHand hand, BlockHitResult hit) {
        if (p.isSpectator()) return InteractionResult.PASS;
        if (p instanceof ServerPlayer sp) Belediye.openDesk(sp, pos);
        return InteractionResult.sidedSuccess(world.isClientSide);
    }
    @Override public void onPlace(BlockState state,Level world,BlockPos pos,BlockState old,boolean moved) {
        super.onPlace(state,world,pos,old,moved);
        if(!old.is(this) && world instanceof ServerLevel level) Treasury.ensureHall(level,pos);
    }
    @Override public void onRemove(BlockState old, Level world, BlockPos pos, BlockState next, boolean moved) {
        if (!old.is(next.getBlock()) && world instanceof ServerLevel level) VillageService.removeHall(level, pos);
        super.onRemove(old, world, pos, next, moved);
    }
}
