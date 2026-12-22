package tr.belediye.core;

import net.minecraft.world.item.ItemStack;

/** Municipal appearance synchronized with clients by vanilla entity tracking. */
public interface ResidentOutfit {
    // Adult 0–9 / 20–29, child 10–19 / 30–39, elder 40–49 / 50–59.
    // The same low six bits select the mesh in every pregnancy stage.
    int ELDER_BASE=40, MODEL_COUNT=60, STAGE_STRIDE=64;
    static int elderModel(int adult) {
        return ELDER_BASE + (adult>=20 ? 10 : 0) + adult%10;
    }
    static boolean childModel(int index) {
        return index<ELDER_BASE && index%20>=10;
    }
    String belediye$outfit();
    int belediye$appearance();
    void belediye$setAppearance(int value);
    int belediye$growthDays();
    void belediye$setGrowthDays(int days);
    String belediye$wealth();
    void belediye$setWealth(String label);
    void belediye$setOutfit(String role);
    ItemStack belediye$workItem();
    void belediye$setWorkItem(ItemStack stack);
    long belediye$workSwingStart();
    void belediye$setWorkSwingStart(long gameTime);
}
