package tr.belediye;

import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;
import com.google.gson.JsonParser;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;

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
        int target = SharedConstants.getCurrentVersion().dataVersion().version();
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
        return tag.isEmpty() ? ItemStack.EMPTY : ItemStack.CODEC.parse(
                lookup.createSerializationContext(NbtOps.INSTANCE),upgrade(tag)).result().orElse(ItemStack.EMPTY);
    }
    public static Tag save(ItemStack stack,HolderLookup.Provider lookup) {
        return stack.isEmpty() ? new CompoundTag() : ItemStack.CODEC.encodeStart(
                lookup.createSerializationContext(NbtOps.INSTANCE),stack).getOrThrow();
    }
    public static void saveVault(CompoundTag row,NonNullList<ItemStack> items,HolderLookup.Provider lookup) {
        var out=TagValueOutput.createWithContext(ProblemReporter.DISCARDING,lookup);
        ContainerHelper.saveAllItems(out,items);
        row.merge(out.buildResult());
    }
    public static void loadVault(CompoundTag row,NonNullList<ItemStack> items,HolderLookup.Provider lookup) {
        ContainerHelper.loadAllItems(TagValueInput.create(ProblemReporter.DISCARDING,lookup,inventory(row)),items);
    }
    public static void saveStock(CompoundTag row,SimpleContainer stock,HolderLookup.Provider lookup) {
        var out=TagValueOutput.createWithContext(ProblemReporter.DISCARDING,lookup);
        stock.storeAsItemList(out.list("MarketStock",ItemStack.CODEC));
        row.merge(out.buildResult());
    }
    public static void loadStock(CompoundTag row,SimpleContainer stock,HolderLookup.Provider lookup) {
        var data=new CompoundTag();
        data.put("MarketStock",list(GameTags.list(row,"MarketStock",Tag.TAG_COMPOUND)));
        var input=TagValueInput.create(ProblemReporter.DISCARDING,lookup,data);
        stock.fromItemList(input.listOrEmpty("MarketStock",ItemStack.CODEC));
    }
    public static String toJson(Component component,HolderLookup.Provider lookup) {
        return ComponentSerialization.CODEC.encodeStart(lookup.createSerializationContext(JsonOps.INSTANCE),component).getOrThrow().toString();
    }
    public static Component fromJson(String json,HolderLookup.Provider lookup) {
        return ComponentSerialization.CODEC.parse(lookup.createSerializationContext(JsonOps.INSTANCE),
                JsonParser.parseString(json)).result().orElse(null);
    }
}
