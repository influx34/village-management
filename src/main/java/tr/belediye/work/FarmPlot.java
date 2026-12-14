package tr.belediye.work;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;

/** A flat outline follows an existing tilled field up and down its steps, never jumping an empty floor. */
final class FarmPlot {
    final BlockPos lo,hi;
    int bottom,top;
    private final Set<BlockPos> terraces=new HashSet<>();

    FarmPlot(ServerLevel level,BlockPos lo,BlockPos hi) {
        this.lo=lo;this.hi=hi;
        bottom=lo.getY();top=Math.min(level.getMaxBuildHeight()-1,hi.getY()+1);
        if(hi.getY()-lo.getY()>1) return;
        var frontier=new ArrayDeque<BlockPos>();
        for(int x=lo.getX();x<=hi.getX();x++) for(int z=lo.getZ();z<=hi.getZ();z++) {
            connectEdge(level,new BlockPos(x,bottom-1,z),1,frontier);
            connectEdge(level,new BlockPos(x,top+1,z),-1,frontier);
        }
        // Match the existing 16-block farm height on either side of the markers.
        int floor=Math.max(level.getMinBuildHeight(),bottom-15), ceiling=Math.min(level.getMaxBuildHeight()-1,top+15);
        while(!frontier.isEmpty()) {
            BlockPos bed=frontier.remove();
            for(Direction side:Direction.Plane.HORIZONTAL) {
                BlockPos next=bed.relative(side);
                if(!inFootprint(next)) continue;
                for(int dy=-1;dy<=1;dy++) {
                    BlockPos step=next.offset(0,dy,0);
                    if(step.getY()<floor || step.getY()>ceiling || inMarkedLayers(step) || terraces.contains(step)) continue;
                    if(tilled(level,step)) {terraces.add(step);frontier.add(step);}
                }
            }
        }
        // A melon or pumpkin grows beside its stem, sometimes on ordinary dirt.
        var fruitCells=new HashSet<BlockPos>();
        for(BlockPos p:terraces) {
            bottom=Math.min(bottom,p.getY());top=Math.max(top,p.getY());
            if(!GourdBeds.isStem(level.getBlockState(p))) continue;
            for(Direction side:Direction.Plane.HORIZONTAL) {
                BlockPos next=p.relative(side);
                if(inFootprint(next) && level.hasChunkAt(next) && level.getBlockState(next.below()).is(BlockTags.DIRT))
                    fruitCells.add(next);
            }
        }
        terraces.addAll(fruitCells);
    }

    private void connectEdge(ServerLevel level,BlockPos edge,int towardMark,ArrayDeque<BlockPos> frontier) {
        if(level.isOutsideBuildHeight(edge) || !tilled(level,edge)) return;
        for(Direction side:Direction.Plane.HORIZONTAL) {
            BlockPos neighbor=edge.relative(side).offset(0,towardMark,0);
            if(inFootprint(neighbor) && tilled(level,neighbor)) {
                terraces.add(edge);frontier.add(edge);return;
            }
        }
    }
    private static boolean tilled(ServerLevel level,BlockPos p) {
        return level.hasChunkAt(p) && level.getBlockState(p.below()).is(Blocks.FARMLAND);
    }
    private boolean inFootprint(BlockPos p) {
        return p.getX()>=lo.getX() && p.getX()<=hi.getX() && p.getZ()>=lo.getZ() && p.getZ()<=hi.getZ();
    }
    boolean inMarkedLayers(BlockPos p) {
        return p.getY()>=lo.getY() && p.getY()<=hi.getY()+1;
    }
    boolean contains(BlockPos p) {
        return inFootprint(p) && (inMarkedLayers(p) || terraces.contains(p));
    }
    // Damage can disconnect a tilled step from the rest of the terrace. Its saved bed is still part of the field.
    boolean canRestoreRemembered(BlockPos p) {
        return inFootprint(p) && (inMarkedLayers(p) || hi.getY()-lo.getY()<=1
                && p.getY()>=lo.getY()-15 && p.getY()<=hi.getY()+16);
    }
    static boolean tends(WorkData.Shift shift,BlockPos p) {
        BlockPos lo=shift.lo,hi=shift.hi;
        if(p.getX()<lo.getX() || p.getX()>hi.getX() || p.getZ()<lo.getZ() || p.getZ()>hi.getZ()) return false;
        if(p.getY()>=lo.getY() && p.getY()<=hi.getY()+1) return true;
        FarmPlot plot=shift.farmPlot;
        return plot!=null && plot.lo.equals(lo) && plot.hi.equals(hi) && plot.terraces.contains(p);
    }
}
