package tr.belediye.core;

import java.util.List;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import tr.belediye.core.VillageData.Resident;
import tr.belediye.work.LaborService;

/** Personal items stay in a resident's read-only inventory even if the heir is unloaded or a child. */
final class Inheritance {
    private final List<Resident> heirs;
    private int first;
    private Inheritance(List<Resident> heirs) {this.heirs=heirs;}

    static void returnEquipment(MinecraftServer server,VillageData data,Resident from,Villager villager) {
        if(from.hall.isEmpty())return;
        // Never copy the render hand, a pending assignment or the buyer's parcel.
        from.equipment.returnToHall(data,from.hall);
        for(var armor:villager.getArmorSlots())
            if(!armor.isEmpty())data.returnedTools.computeIfAbsent(from.hall,k->new java.util.ArrayDeque<>()).add(armor.copy());
        if(data.returnedTools.containsKey(from.hall))tr.belediye.Treasury.collectReturns(server,from.hall);
    }

    static void transfer(MinecraftServer server,Resident from,Villager villager,List<Resident> heirs) {
        var estate=new Inheritance(heirs);
        estate.first=from.wishes.passGoods(heirs,0);
        estate.contents(villager.getInventory());
        for(var stack:from.inherited)estate.share(stack);
        for(var stack:LaborService.carriedAtDeath(server,from.id))estate.share(stack);
        if(from.stockDay==VillagePrices.today(server))estate.contents(from.stock);
    }
    private void contents(Container contents) {
        for(int i=0;i<contents.getContainerSize();i++)share(contents.getItem(i));
    }
    private void share(ItemStack source) {
        if(source.isEmpty())return;
        int count=source.getCount(),size=heirs.size();
        // Rotate the remainder so indivisible tools don't all go to the same child.
        for(int i=0;i<Math.min(count,size);i++){
            var target=heirs.get((first+i)%size).inherited;
            var part=source.copy();
            part.setCount(count/size+(i<count%size?1:0));
            for(var stack:target) {
                if(!ItemStack.isSameItemSameTags(stack,part))continue;
                int move=Math.min(part.getCount(),stack.getMaxStackSize()-stack.getCount());
                if(move>0){stack.grow(move);part.shrink(move);}
                if(part.isEmpty())break;
            }
            if(!part.isEmpty())target.add(part);
        }
        first=(first+count)%size;
    }
}
