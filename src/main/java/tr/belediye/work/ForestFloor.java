package tr.belediye.work;

import java.util.ArrayDeque;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

/** Loaded, connected outdoor ground between the two marked forest corners. Heights are ground block Y values. */
final class ForestFloor {
    static final int EXPLICIT=Integer.MIN_VALUE, LEGACY=Integer.MAX_VALUE;
    private static final int[] STEPS={0,-1,1};
    private final BlockPos lo,hi;
    final BlockPos scanLo,scanHi;
    private final int width;
    private final int[] heights;
    private final ArrayDeque<BlockPos> edge=new ArrayDeque<>();
    private final long started;
    final boolean anchored;

    static boolean ground(ServerLevel level,BlockPos p) {
        var state=level.getBlockState(p);
        if(state.is(BlockTags.DIRT) || state.is(BlockTags.SAND) || state.is(Blocks.GRAVEL)
                || state.is(Blocks.DIRT_PATH) || state.is(Blocks.FARMLAND) || state.is(Blocks.SNOW_BLOCK)
                || state.is(Blocks.MUD) || state.is(Blocks.MANGROVE_ROOTS) || state.is(Blocks.MUDDY_MANGROVE_ROOTS)) return true;
        return (state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(Blocks.NETHERRACK) || state.is(Blocks.END_STONE))
                && level.getBlockState(p.below()).isFaceSturdy(level,p.below(),Direction.UP);
    }
    static boolean marker(ServerLevel level,BlockPos p) {
        if(ground(level,p)) return true;
        var block=level.getBlockState(p);
        if(block.isAir()) return false;
        for(Direction side:Direction.Plane.HORIZONTAL) {
            var near=p.relative(side);
            if(level.hasChunkAt(near) && (ground(level,near) || ground(level,near.below()))) return true;
        }
        return false;
    }
    // Motion-blocking height ignores leaves. A growing crown or trunk may also sit over the forest floor.
    private static boolean outdoors(ServerLevel level,BlockPos foot) {
        int top=level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,foot.getX(),foot.getZ());
        var p=new BlockPos.MutableBlockPos();
        for(int y=foot.getY();y<top;y++) {
            p.set(foot.getX(),y,foot.getZ());
            var state=level.getBlockState(p);
            if(state.isAir() || state.canBeReplaced() || state.is(BlockTags.LEAVES)) continue;
            if(!TreeFamilies.log(level,state) || TreeOrigins.get(level).isPlaced(p)) return false;
        }
        return true;
    }
    static ForestFloor forSearch(ServerLevel level,WorkData.Shift shift,BlockPos lo,BlockPos hi) {
        if(shift==null || !lo.equals(shift.lo) || !hi.equals(shift.hi)) return null;
        if(shift.forestTop==EXPLICIT) return null;
        if(shift.forestFloor!=null && level.getGameTime()-shift.forestFloor.started<=600)
            return shift.forestFloor.anchored?shift.forestFloor:null;
        if(shift.forestTop==LEGACY) {
            // 0.12.3 stored only the 32-high box. A solid upper corner can be an explicit vertical marker.
            for(int x:new int[]{lo.getX(),hi.getX()}) for(int z:new int[]{lo.getZ(),hi.getZ()}) {
                var corner=new BlockPos(x,hi.getY(),z);
                if(level.hasChunkAt(corner) && level.getBlockState(corner).isFaceSturdy(level,corner,Direction.UP)) {
                    shift.forestFloor=null;return null;
                }
            }
        }
        shift.forestFloor=new ForestFloor(level,lo,hi,shift.forestTop==LEGACY?lo.getY():shift.forestTop);
        return shift.forestFloor.anchored?shift.forestFloor:null;
    }
    static ForestFloor forAction(WorkData.Shift shift,BlockPos low,BlockPos high) {
        if(shift==null || shift.forestFloor==null || !shift.forestFloor.anchored) return null;
        var floor=shift.forestFloor;
        return low.equals(floor.lo) && high.equals(floor.hi) || low.equals(floor.scanLo) && high.equals(floor.scanHi) ? floor : null;
    }
    private ForestFloor(ServerLevel level,BlockPos lo,BlockPos hi,int highCorner) {
        this.lo=lo;this.hi=hi;
        // The two original corner heights and the root's ground must fit together in a 32-block selection.
        scanLo=lo.atY(Math.max(level.getMinBuildHeight(),highCorner-30));
        scanHi=hi.atY(Math.min(level.getMaxBuildHeight()-1,lo.getY()+32));
        width=hi.getX()-lo.getX()+1;
        heights=new int[width*(hi.getZ()-lo.getZ()+1)];
        Arrays.fill(heights,EXPLICIT);
        started=level.getGameTime();
        for(int x:new int[]{lo.getX(),hi.getX()}) for(int z:new int[]{lo.getZ(),hi.getZ()}) {
            var lowCorner=new BlockPos(x,lo.getY(),z);
            // Players often mark a log, fence or stone border. Seed the adjacent interior terrain as well.
            for(BlockPos near:BlockPos.betweenClosed(lowCorner.offset(-2,0,-2),lowCorner.offset(2,0,2))) {
                tryGround(level,near);
                if(highCorner!=lo.getY()) tryGround(level,near.atY(highCorner));
            }
        }
        anchored=!edge.isEmpty();
    }
    private int index(BlockPos p) {return (p.getZ()-lo.getZ())*width+p.getX()-lo.getX();}
    private boolean horizontal(BlockPos p) {
        return p.getX()>=lo.getX() && p.getX()<=hi.getX() && p.getZ()>=lo.getZ() && p.getZ()<=hi.getZ();
    }
    private void tryGround(ServerLevel level,BlockPos near) {
        if(!horizontal(near) || heights[index(near)]!=EXPLICIT || !level.hasChunkAt(near)) return;
        for(int delta:STEPS) {
            var p=near.offset(0,delta,0);
            if(p.getY()+1<scanLo.getY() || p.getY()+1>scanHi.getY() || !ground(level,p) || !outdoors(level,p.above())) continue;
            heights[index(p)]=p.getY();edge.addLast(p.immutable());return;
        }
    }
    // Paid for by ForestSearch's shared round-robin budget. Never resolve a whole large forest in one tick.
    boolean advance(ServerLevel level) {
        for(int i=0;i<48 && !edge.isEmpty();i++) {
            var p=edge.removeFirst();
            for(Direction side:Direction.Plane.HORIZONTAL) tryGround(level,p.relative(side));
        }
        return edge.isEmpty();
    }
    boolean contains(BlockPos root) {
        return horizontal(root) && heights[index(root)]==root.getY()-1;
    }
    int rootY(int x,int z) {return heights[(z-lo.getZ())*width+x-lo.getX()]+1;}
    boolean live(ServerLevel level,BlockPos root) {
        return contains(root) && level.hasChunkAt(root) && ground(level,root.below()) && outdoors(level,root);
    }
}
