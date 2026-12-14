package tr.belediye;

import com.mojang.serialization.Dynamic;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** Shared mod-owned records are opaque to the vanilla SavedData fixer. */
public final class StackData {
    private StackData() {}
    public static CompoundTag read(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
    }
    public static void update(ItemStack stack, java.util.function.Consumer<CompoundTag> action) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, action);
    }
    static CompoundTag upgrade(CompoundTag old) {
        if (!(old.get("Count") instanceof net.minecraft.nbt.NumericTag) || old.contains("count")) return old;
        // Unversioned legacy stacks in mod records use the 1.20.1 item format.
        int target = SharedConstants.getCurrentVersion().getDataVersion().getVersion();
        var upgraded = DataFixers.getDataFixer().update(References.ITEM_STACK,
                new Dynamic<>(NbtOps.INSTANCE, old.copy()), 3465, target);
        if (!(upgraded.getValue() instanceof CompoundTag tag) || !tag.contains("count"))
            throw new IllegalArgumentException("Cannot migrate legacy item " + old.getString("id"));
        if (old.contains("Slot")) tag.putByte("Slot", old.getByteOr("Slot",(byte)0));
        return tag;
    }
    public static ListTag list(ListTag items) {
        ListTag upgraded = new ListTag();
        for (Tag item : items) upgraded.add(upgrade((CompoundTag)item));
        return upgraded;
    }
    public static CompoundTag inventory(CompoundTag record) {
        if (!GameTags.has(record,"Items", Tag.TAG_LIST)) return record;
        CompoundTag copy = record.copy();
        copy.put("Items", list(GameTags.list(record,"Items", Tag.TAG_COMPOUND)));
        return copy;
    }
    public static ItemStack parse(HolderLookup.Provider lookup, CompoundTag tag) {
        return tag.isEmpty() ? ItemStack.EMPTY : ItemStack.parse(lookup,upgrade(tag)).orElse(ItemStack.EMPTY);
    }
    public static Tag save(ItemStack stack,HolderLookup.Provider lookup) {
        return stack.isEmpty() ? new CompoundTag() : stack.save(lookup);
    }
}
