package tr.belediye;

import java.util.function.BiConsumer;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/** ChunkAccess.findBlocks did not yet exist. Check palettes before scanning sections. */
final class LoadedBlocks {
    private LoadedBlocks() {}
    static void scan(LevelChunk chunk, Predicate<BlockState> predicate, BiConsumer<BlockPos,BlockState> visit) {
        var sections=chunk.getSections();
        var column=chunk.getPos();
        for(int index=0;index<sections.length;index++) {
            var section=sections[index];
            if(section==null || section.hasOnlyAir() || !section.maybeHas(predicate)) continue;
            int baseY=chunk.getSectionYFromSectionIndex(index)<<4;
            for(int y=0;y<16;y++) for(int z=0;z<16;z++) for(int x=0;x<16;x++) {
                BlockState state=section.getBlockState(x,y,z);
                if(predicate.test(state)) visit.accept(new BlockPos(column.getMinBlockX()+x,baseY+y,column.getMinBlockZ()+z),state);
            }
        }
    }
}
