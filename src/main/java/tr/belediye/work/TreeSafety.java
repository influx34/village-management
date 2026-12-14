package tr.belediye.work;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;

/** A grown tree has exact membership; unrecorded wood must first look like a rooted, leaf-bearing tree. */
final class TreeSafety {
    private static final int MAX_LEGACY_LOGS=192;
    private TreeSafety() {}

    static boolean possibleBase(ServerLevel level,BlockPos pos,BlockState state) {
        if(!TreeFamilies.log(level,state)) return false;
        var history=TreeOrigins.get(level);
        if(history.isPlaced(pos)) return false;
        var group=history.group(pos);
        if(group!=null) return history.roots(group).contains(pos);
        return upright(state) && soil(level.getBlockState(pos.below()),state.getBlock());
    }
    static boolean canTarget(ServerLevel level,BlockPos pos,BlockState state,BlockPos lo,BlockPos hi) {
        return canTarget(level,pos,state,lo,hi,null);
    }
    static boolean canTarget(ServerLevel level,BlockPos pos,BlockState state,BlockPos lo,BlockPos hi,ForestFloor floor) {
        return inspect(level,pos,state,lo,hi,floor)!=null;
    }
    static BlockPos nextCut(ServerLevel level,BlockPos pos,BlockState state,BlockPos lo,BlockPos hi,ForestFloor floor) {
        var logs=inspect(level,pos,state,lo,hi,floor);
        if(logs==null) return null;
        var history=TreeOrigins.get(level);
        if(history.group(pos)==null) history.remember(logs);
        // A worker can reach the trunk at its foot. Settle one original log per stroke, retaining low access.
        BlockPos top=pos;
        for(BlockPos candidate:logs) {
            if(!level.getBlockState(candidate).is(state.getBlock()) || history.isPlaced(candidate)) continue;
            if(candidate.getY()>top.getY() || candidate.getY()==top.getY() && candidate.distSqr(pos)>top.distSqr(pos))
                top=candidate;
        }
        return top;
    }
    private static Set<BlockPos> inspect(ServerLevel level,BlockPos pos,BlockState state,BlockPos lo,BlockPos hi,ForestFloor floor) {
        if(!LumberjackJobs.inside(pos,lo,hi) || !level.hasChunkAt(pos) || !possibleBase(level,pos,state)) return null;
        var history=TreeOrigins.get(level);
        var known=history.group(pos);
        if(known!=null) {
            var roots=history.roots(known);
            for(BlockPos root:roots) if(!LumberjackJobs.inside(root,lo,hi) || floor!=null && !floor.live(level,root)) return null;
            for(BlockPos p:known) if(!level.hasChunkAt(p)) return null;
            if(history.rootsInferred(known)) {
                // An old save only recorded remaining wood. A floating branch left after a player removed a trunk is not a root.
                for(BlockPos root:roots) {
                    var foot=level.getBlockState(root);
                    if(!known.contains(root) || !upright(foot) || !soil(level.getBlockState(root.below()),foot.getBlock())) return null;
                }
                history.confirmRoots(known);
            }
            return known;
        }
        return identifyLegacy(level,pos,state.getBlock(),lo,hi,history,floor);
    }
    private static Set<BlockPos> identifyLegacy(ServerLevel level,BlockPos base,Block wood,BlockPos lo,BlockPos hi,TreeOrigins history,ForestFloor floor) {
        var logs=new HashSet<BlockPos>();
        var queue=new ArrayDeque<BlockPos>();
        var leaves=new HashSet<BlockPos>();
        var roots=new HashSet<BlockPos>();
        int top=base.getY();
        logs.add(base.immutable());queue.add(base);
        while(!queue.isEmpty()) {
            BlockPos p=queue.removeFirst();
            top=Math.max(top,p.getY());
            if(p.getY()==base.getY()) roots.add(p);
            // Trees can branch diagonally. Check immediate neighbors too, so an attached timber wall
            // cannot become part of this footprint just because a real canopy touches its roof.
            for(BlockPos near:BlockPos.betweenClosed(p.offset(-1,-1,-1),p.offset(1,1,1))) {
                if(!level.hasChunkAt(near)) return null;
                if(logs.contains(near)) continue;
                var state=level.getBlockState(near);
                if(state.is(wood)) {
                    if(near.getY()<base.getY() || history.isPlaced(near) || history.group(near)!=null || logs.size()>=MAX_LEGACY_LOGS) return null;
                    BlockPos stable=near.immutable();logs.add(stable);queue.addLast(stable);
                } else if(state.is(BlockTags.LOGS) || TreeFamilies.log(level,state) || construction(state)) {
                    return null;
                } else if(state.hasProperty(LeavesBlock.PERSISTENT) && !state.getValue(LeavesBlock.PERSISTENT)
                        && LumberjackJobs.matchingLeaf(level,wood,state)) leaves.add(near.immutable());
            }
        }
        if(top-base.getY()<2 || roots.isEmpty() || roots.size()>4) return null;
        int minX=Integer.MAX_VALUE,maxX=Integer.MIN_VALUE,minZ=Integer.MAX_VALUE,maxZ=Integer.MIN_VALUE;
        for(BlockPos p:roots) {
            if(!LumberjackJobs.inside(p,lo,hi) || floor!=null && !floor.live(level,p)
                    || !upright(level.getBlockState(p)) || !soil(level.getBlockState(p.below()),wood)) return null;
            minX=Math.min(minX,p.getX());maxX=Math.max(maxX,p.getX());
            minZ=Math.min(minZ,p.getZ());maxZ=Math.max(maxZ,p.getZ());
        }
        if(maxX-minX>1 || maxZ-minZ>1 || roots.size()!=1 && roots.size()!=4) return null;
        if(roots.size()==4 && net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(wood).getNamespace().equals("minecraft")
                && wood!=Blocks.SPRUCE_LOG && wood!=Blocks.JUNGLE_LOG && wood!=Blocks.DARK_OAK_LOG) return null;
        int crown=0;
        for(BlockPos p:leaves) if(p.getY()>=top-1 && ++crown>=3) break;
        if(crown<3) return null;
        for(BlockPos p:logs) {
            if(roots.contains(p)) continue;
            boolean core=roots.contains(p.atY(base.getY()));
            if(core && !upright(level.getBlockState(p))) return null;
            // A rooted column higher up the hillside is a neighbouring tree, not part of this crown.
            if(!core && soil(level.getBlockState(p.below()),wood)) return null;
            if(!core && (p.getY()<base.getY()+2 || leaves.stream().noneMatch(l->l.distSqr(p)<=3))) return null;
            boolean supported=false;
            for(BlockPos below:BlockPos.betweenClosed(p.offset(-1,-1,-1),p.offset(1,-1,1)))
                if(logs.contains(below)) {supported=true;break;}
            // A natural lateral limb can continue horizontally under its canopy. Each step must lead inward
            // along that log's grain toward a supporting trunk, never out along an arbitrary connected beam.
            if(!supported && !core) {
                var branch=level.getBlockState(p);
                if(branch.hasProperty(RotatedPillarBlock.AXIS)) {
                    var axis=branch.getValue(RotatedPillarBlock.AXIS);
                    int dx=axis==Direction.Axis.X?Integer.compare(Math.max(minX,Math.min(p.getX(),maxX)),p.getX()):0;
                    int dz=axis==Direction.Axis.Z?Integer.compare(Math.max(minZ,Math.min(p.getZ(),maxZ)),p.getZ()):0;
                    supported=(dx!=0 || dz!=0) && logs.contains(p.offset(dx,0,dz));
                }
            }
            if(!supported) return null;
        }
        return logs;
    }
    private static boolean upright(BlockState state) {
        return state.hasProperty(RotatedPillarBlock.AXIS) && state.getValue(RotatedPillarBlock.AXIS)==Direction.Axis.Y;
    }
    private static boolean soil(BlockState ground,Block wood) {
        return ground.is(BlockTags.DIRT) || wood==Blocks.MANGROVE_LOG && (ground.is(Blocks.MUD) || ground.is(Blocks.MANGROVE_ROOTS));
    }
    private static boolean construction(BlockState s) {
        return s.is(BlockTags.PLANKS) || s.is(BlockTags.STAIRS) || s.is(BlockTags.SLABS) || s.is(BlockTags.FENCES)
                || s.is(BlockTags.WALLS) || s.is(BlockTags.DOORS) || s.is(BlockTags.TRAPDOORS) || s.is(Blocks.GLASS)
                || s.is(Blocks.GLASS_PANE) || s.is(Blocks.COBBLESTONE) || s.is(Blocks.STONE_BRICKS)
                || s.hasBlockEntity() && !s.is(Blocks.BEE_NEST);
    }
}
