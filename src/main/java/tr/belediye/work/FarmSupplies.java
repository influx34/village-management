package tr.belediye.work;

import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.npc.Villager;

/** Live view, never a copy. Only the normal work inventory and already assigned depots participate. */
final class FarmSupplies {
    static Container available(Villager worker,Container depots) {
        var bag=worker.getInventory();
        return depots==null || depots==bag ? bag : new CompoundContainer(bag,depots);
    }

    private FarmSupplies() {}
}
