package tr.belediye;

import java.util.function.BiFunction;
import java.util.function.Supplier;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Keep the existing disk schema when switching to typed, codec-backed saved data. */
public final class GameTags {
    private GameTags() {}
    public interface Writer<T> {
        CompoundTag save(T value, CompoundTag out, HolderLookup.Provider lookup);
    }
    public static <T extends SavedData> SavedDataType<T> type(String id, Supplier<T> create,
            BiFunction<CompoundTag, HolderLookup.Provider, T> read, Writer<T> write) {
        return new SavedDataType<>(id, context -> create.get(), context -> {
            var lookup=context.level().registryAccess();
            return CompoundTag.CODEC.xmap(tag -> read.apply(tag,lookup),
                    value -> write.save(value,new CompoundTag(),lookup));
        },DataFixTypes.SAVED_DATA_COMMAND_STORAGE);
    }
    public static boolean has(CompoundTag tag,String key,int type) {
        var raw=tag.get(key);
        return raw!=null && raw.getId()==type;
    }
    public static ListTag list(CompoundTag tag,String key,int type) {
        var list=tag.getListOrEmpty(key);
        // Heterogeneous lists became legal in 1.21.5. Never cast unrelated records.
        for(Tag item:list) if(item.getId()!=type) {
            var filtered=new ListTag();
            for(Tag entry:list) if(entry.getId()==type) filtered.add(entry);
            return filtered;
        }
        return list;
    }
}
