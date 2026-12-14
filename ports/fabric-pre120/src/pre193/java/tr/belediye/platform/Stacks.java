package tr.belediye.platform;

import net.minecraft.world.item.ItemStack;

public final class Stacks {
    private Stacks() {}
    public static ItemStack copy(ItemStack original, int count) {
        if (original.isEmpty() || count<=0) return ItemStack.EMPTY;
        var result=original.copy();
        result.setCount(count);
        return result;
    }
}
