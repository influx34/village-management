package tr.belediye.work;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.grower.AbstractTreeGrower;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.foliageplacers.FoliagePlacer.FoliageSetter;

/** Describe the actual sapling, trunks and leaf species from a single in-world growth call. */
public final class TreeGrowth {
    private static final ThreadLocal<TreeGrowth> active=new ThreadLocal<>();
    private final List<Set<BlockPos>> trunks=new ArrayList<>();
    private final Set<Block> leaves=new HashSet<>();
    private final BlockPos start;
    private int radius=1,height=1;
    private TreeGrowth(BlockPos start) {this.start=start;}
    private void include(BlockPos p) {
        radius=Math.max(radius,Math.max(Math.abs(p.getX()-start.getX()),Math.abs(p.getZ()-start.getZ())));
        height=Math.max(height,p.getY()-start.getY()+1);
    }

    public static boolean grow(AbstractTreeGrower grower,ServerLevel level,ChunkGenerator generator,BlockPos pos,BlockState sapling,RandomSource random) {
        TreeGrowth previous=active.get(), growth=new TreeGrowth(pos);
        var nearby=new HashSet<BlockPos>();
        for(var cell:BlockPos.betweenClosed(pos.offset(-3,0,-3),pos.offset(3,0,3)))
            if(level.hasChunkAt(cell) && level.getBlockState(cell).is(sapling.getBlock())) nearby.add(cell.immutable());
        active.set(growth);
        try {
            boolean grew=grower.growTree(level,generator,pos,sapling,random);
            if(grew) {
                var origins=TreeOrigins.get(level);
                if(!growth.trunks.isEmpty()) {
                    for(var tree:growth.trunks) tree.forEach(growth::include);
                    nearby.removeIf(p->level.getBlockState(p).is(sapling.getBlock()));
                    int side=(int)Math.sqrt(nearby.size());
                    long xs=nearby.stream().map(BlockPos::getX).distinct().count(),zs=nearby.stream().map(BlockPos::getZ).distinct().count();
                    origins.measure(sapling.getBlock(),new TreeFamilies.Space(growth.radius,growth.height,
                            side*side==nearby.size() && xs==side && zs==side?Math.max(1,side):1));
                }
                var info=new TreeOrigins.Species(sapling.getBlock(),Set.copyOf(growth.leaves));
                for(var tree:growth.trunks) origins.remember(tree,info);
            }
            return grew;
        } finally {
            if(previous==null) active.remove();else active.set(previous);
        }
    }
    public static void trunk(ServerLevel level,Set<BlockPos> wood) {
        TreeGrowth growth=active.get();
        if(growth!=null) growth.trunks.add(wood);
        else TreeOrigins.get(level).remember(wood);
    }
    public static FoliageSetter observeLeaves(FoliageSetter original) {
        TreeGrowth growth=active.get();
        if(growth==null) return original;
        return new FoliageSetter() {
            @Override public void set(BlockPos pos,BlockState state) {
                original.set(pos,state);growth.include(pos);
                if(state.hasProperty(LeavesBlock.DISTANCE) && state.hasProperty(LeavesBlock.PERSISTENT)) growth.leaves.add(state.getBlock());
            }
            @Override public boolean isSet(BlockPos pos) {return original.isSet(pos);}
        };
    }
}
