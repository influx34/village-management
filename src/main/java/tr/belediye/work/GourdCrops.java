package tr.belediye.work;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.StemGrownBlock;
import net.minecraft.world.level.block.state.BlockState;
import tr.belediye.core.WorkerEquipment;

final class GourdCrops {
    private GourdCrops() {}

    static boolean harvestable(ServerLevel level, BlockPos fruit, BlockState state, FarmPlot plot) {
        if (!(state.getBlock() instanceof StemGrownBlock crop)) return false;
        Block attached = crop.getAttachedStem();
        if (!plot.contains(fruit)) return false;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos stem = fruit.relative(side);
            if (!plot.contains(stem) || !level.hasChunkAt(stem)) continue;
            var stemState = level.getBlockState(stem);
            if (stemState.is(attached) && stemState.getValue(HorizontalDirectionalBlock.FACING) == side.getOpposite()) return true;
        }
        return false;
    }

    static JobOperations.WorkResult harvest(ServerLevel level, BlockPos fruit, Villager farmer, FarmPlot plot) {
        if (!level.hasChunkAt(fruit)) return JobOperations.empty("Meyvenin yüklenmesini bekliyor.");
        var state = level.getBlockState(fruit);
        if (!harvestable(level, fruit, state, plot)) return JobOperations.empty("Meyve veya bağlı sap değişti.");
        var drops = Block.getDrops(state, level, fruit, null, farmer, WorkerEquipment.tool(level, farmer, "hoe"));
        // Vanilla updates the attached stem to a mature, fruit-bearing stem when its fruit disappears.
        if (!level.destroyBlock(fruit, false, farmer)) return JobOperations.empty("Meyve hasadı ertelendi.");
        FieldBeds.releaseBed(level,fruit);
        WorkerEquipment.wear(level, farmer, "hoe");
        return new JobOperations.WorkResult(drops, "Olgun meyveyi hasat etti.");
    }
}
