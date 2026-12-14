package tr.belediye.core;

import net.minecraft.world.item.ItemStack;

/** Municipal appearance synchronized with clients by vanilla entity tracking. */
public interface ResidentOutfit {
    String belediye$outfit();
    String belediye$wealth();
    void belediye$setWealth(String label);
    void belediye$setOutfit(String role);
    ItemStack belediye$workItem();
    void belediye$setWorkItem(ItemStack stack);
    long belediye$workSwingStart();
    void belediye$setWorkSwingStart(long gameTime);
}
