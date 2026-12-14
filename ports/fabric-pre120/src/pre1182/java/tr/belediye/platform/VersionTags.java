package tr.belediye.platform;

import java.util.List;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.Tag;
import net.minecraft.tags.TagCollection;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

/** Tag wrappers for the pre-1.18.2 API. Look up the current collection on every use after a reload. */
public final class VersionTags {
    private VersionTags() {}
    public static Tag<Item> items(ResourceLocation key) { return lazy(ItemTags::getAllTags, key); }
    public static Tag<Block> blocks(ResourceLocation key) { return lazy(BlockTags::getAllTags, key); }
    public static Tag<EntityType<?>> entities(ResourceLocation key) { return lazy(EntityTypeTags::getAllTags, key); }
    private static <T> Tag<T> lazy(Supplier<TagCollection<T>> source, ResourceLocation key) {
        return new Tag<>() {
            @Override public boolean contains(T value) { return source.get().getTagOrEmpty(key).contains(value); }
            @Override public List<T> getValues() { return source.get().getTagOrEmpty(key).getValues(); }
        };
    }
}
