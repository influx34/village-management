package tr.belediye.work;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import tr.belediye.mixin.AttachedFruitAccess;

/** From 1.20.3 the attached stem names the fruit, including third-party gourds. */
final class StemFruit {
    private static final Set<Block> FRUITS = fruitBlocks();

    private static Set<Block> fruitBlocks() {
        Set<Block> fruits = new HashSet<>();
        for (Block block : BuiltInRegistries.BLOCK) {
            if (block instanceof AttachedFruitAccess stem)
                BuiltInRegistries.BLOCK.getOptional(stem.belediye$fruit()).ifPresent(fruits::add);
        }
        return Set.copyOf(fruits);
    }

    static boolean isFruit(BlockState state) { return FRUITS.contains(state.getBlock()); }
    static boolean matches(BlockState stem, BlockState fruit) {
        return stem.getBlock() instanceof AttachedFruitAccess access
            && BuiltInRegistries.BLOCK.getKey(fruit.getBlock()).equals(access.belediye$fruit().location());
    }

    private StemFruit() {}
}
