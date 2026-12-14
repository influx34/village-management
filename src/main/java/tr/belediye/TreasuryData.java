package tr.belediye;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

/** The hall owns its vault even while a player is replacing its chest. One file per dimension. */
final class TreasuryData extends SavedData {
    final Map<BlockPos, Vault> halls=new HashMap<>();
    final Map<java.util.UUID,Vault> packed=new HashMap<>();
    final Map<BlockPos, BlockPos> chestToHall=new HashMap<>();
    static final class Vault {
        java.util.UUID id=java.util.UUID.randomUUID();
        String key="";
        BlockPos chest;
        boolean starterPlaced;
        boolean deskPresent;
        boolean enrollmentOpen;
        final NonNullList<ItemStack> stock=NonNullList.withSize(27,ItemStack.EMPTY);
    }
    static TreasuryData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TreasuryData::load,TreasuryData::new,"belediye_kasalari");
    }
    @Override public CompoundTag save(CompoundTag tag) {
        ListTag list=new ListTag();
        halls.forEach((hall,vault)->{
            CompoundTag row=new CompoundTag(); row.putLong("Hall",hall.asLong());
            writeIdentity(row,vault);
            if (vault.chest!=null) row.putLong("Chest",vault.chest.asLong());
            row.putBoolean("Starter",vault.starterPlaced);
            row.putBoolean("DeskPresent",vault.deskPresent);
            row.putBoolean("EnrollmentOpen",vault.enrollmentOpen);
            ContainerHelper.saveAllItems(row,vault.stock); list.add(row);
        });
        packed.forEach((id,vault)->{
            CompoundTag row=new CompoundTag();
            writeIdentity(row,vault);
            row.putBoolean("Packed",true);
            row.putBoolean("EnrollmentOpen",vault.enrollmentOpen);
            ContainerHelper.saveAllItems(row,vault.stock); list.add(row);
        });
        tag.put("Vaults",list); return tag;
    }
    private static void writeIdentity(CompoundTag row,Vault vault) {
        row.putUUID("DeskId",vault.id);
        row.putString("VillageKey",vault.key);
    }
    private static TreasuryData load(CompoundTag tag) {
        TreasuryData data=new TreasuryData();
        for(Tag entry:tag.getList("Vaults",Tag.TAG_COMPOUND)) {
            CompoundTag row=(CompoundTag)entry; BlockPos hall=BlockPos.of(row.getLong("Hall"));
            Vault vault=new Vault(); vault.starterPlaced=row.getBoolean("Starter");
            if(row.hasUUID("DeskId")) vault.id=row.getUUID("DeskId");
            vault.key=row.getString("VillageKey");
            vault.deskPresent=row.getBoolean("DeskPresent");
            vault.enrollmentOpen=row.getBoolean("EnrollmentOpen");
            ContainerHelper.loadAllItems(row,vault.stock);
            if(row.getBoolean("Packed")) {data.packed.put(vault.id,vault);continue;}
            if(row.contains("Chest")) {
                vault.chest=BlockPos.of(row.getLong("Chest")); data.chestToHall.put(vault.chest,hall);
            }
            data.halls.put(hall,vault);
        }
        return data;
    }
}
