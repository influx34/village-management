package tr.belediye.work;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.AttachedStemBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Each stem needs a second, level cell where vanilla can generate its fruit. */
final class GourdBeds {
    private final ServerLevel level;
    private final BlockPos lo, hi;
    private final FarmPlot plot;
    private final boolean alongX;
    private final Set<BlockPos> reserved=new HashSet<>();

    GourdBeds(ServerLevel level,FarmPlot plot) {
        this.level=level;this.plot=plot;lo=plot.lo;hi=plot.hi;
        alongX=hi.getX()-lo.getX()>=hi.getZ()-lo.getZ();
        var stems=new ArrayList<BlockPos>();
        // Most plots have no stems. Check loaded section palettes before enumerating their cells.
        int lowY=Math.max(level.getMinBuildHeight(),plot.bottom), highY=plot.top;
        for(int x=lo.getX()>>4;x<=hi.getX()>>4;x++) for(int z=lo.getZ()>>4;z<=hi.getZ()>>4;z++) {
            var chunk=level.getChunkSource().getChunkNow(x,z);
            if(chunk==null) continue;
            for(int y=lowY>>4;y<=highY>>4;y++) {
                var section=chunk.getSection(level.getSectionIndexFromSectionY(y));
                if(!section.maybeHas(GourdBeds::isStem)) continue;
                for(BlockPos p:BlockPos.betweenClosed(Math.max(lo.getX(),x<<4),Math.max(lowY,y<<4),Math.max(lo.getZ(),z<<4),
                        Math.min(hi.getX(),(x<<4)+15),Math.min(highY,(y<<4)+15),Math.min(hi.getZ(),(z<<4)+15))) {
                    var state=section.getBlockState(p.getX()&15,p.getY()&15,p.getZ()&15);
                    if(!isStem(state) || !inside(p)) continue;
                    if(state.getBlock() instanceof StemBlock) stems.add(p.immutable());
                    else if(state.getBlock() instanceof AttachedStemBlock) {
                        var fruit=p.relative(state.getValue(AttachedStemBlock.FACING));
                        if(inside(fruit)) reserved.add(fruit);
                    }
                }
            }
        }
        for(BlockPos stem:stems) {
            BlockPos room=roomFor(stem);
            if(room!=null) reserved.add(room);
        }
    }
    static boolean isStem(BlockState state) {
        return state.getBlock() instanceof StemBlock || state.getBlock() instanceof AttachedStemBlock;
    }
    int row(BlockPos p) {return alongX?p.getZ()-lo.getZ():p.getX()-lo.getX();}
    int along(BlockPos p) {return alongX?p.getX()-lo.getX():p.getZ()-lo.getZ();}
    boolean reserved(BlockPos p) {return reserved.contains(p);}
    private boolean inside(BlockPos p) {
        return plot.contains(p);
    }
    private boolean available(BlockPos p) {
        if(!inside(p) || reserved(p) || !level.hasChunkAt(p) || !level.isEmptyBlock(p)) return false;
        BlockState soil=level.getBlockState(p.below());
        return soil.is(Blocks.FARMLAND) || soil.is(BlockTags.DIRT);
    }
    BlockPos roomFor(BlockPos p) {
        Direction paired=alongX?Direction.EAST:Direction.SOUTH;
        if((along(p)&1)!=0) paired=paired.getOpposite();
        BlockPos next=p.relative(paired);
        if(available(next)) return next;
        for(Direction side:Direction.Plane.HORIZONTAL) {
            if(side==paired) continue;
            next=p.relative(side);
            if(available(next)) return next;
        }
        return null;
    }
}
