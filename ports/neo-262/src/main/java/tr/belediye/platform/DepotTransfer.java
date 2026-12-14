package tr.belediye.platform;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import tr.belediye.work.PersonalDepots;

/** External automation can cache the capability before a worker claims either half. */
public final class DepotTransfer implements ResourceHandler<ItemResource> {
    private final ChestBlockEntity chest;
    private final ResourceHandler<ItemResource> inventory;

    public DepotTransfer(ChestBlockEntity chest, ResourceHandler<ItemResource> inventory) {
        this.chest=chest;
        this.inventory=inventory;
    }

    private boolean locked() {
        if (chest.isRemoved() || chest.getLevel()==null) return true;
        if (!(chest.getLevel() instanceof ServerLevel level)) return false;
        return !level.getServer().isSameThread() || !level.hasChunkAt(chest.getBlockPos())
                || PersonalDepots.isClaimed(level,chest.getBlockPos());
    }

    @Override public int size() { return locked()?0:inventory.size(); }
    @Override public ItemResource getResource(int index) { return locked()?ItemResource.EMPTY:inventory.getResource(index); }
    @Override public long getAmountAsLong(int index) { return locked()?0:inventory.getAmountAsLong(index); }
    @Override public long getCapacityAsLong(int index, ItemResource resource) {
        return locked()?0:inventory.getCapacityAsLong(index,resource);
    }
    @Override public boolean isValid(int index, ItemResource resource) { return !locked() && inventory.isValid(index,resource); }
    @Override public int insert(int index, ItemResource resource, int amount, TransactionContext tx) {
        return locked()?0:inventory.insert(index,resource,amount,tx);
    }
    @Override public int extract(int index, ItemResource resource, int amount, TransactionContext tx) {
        return locked()?0:inventory.extract(index,resource,amount,tx);
    }
}
