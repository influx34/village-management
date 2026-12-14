package tr.belediye.work;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;

final class PenBreeding {
    private record Refusal(ItemStack feed,long until) {}
    private static final Map<Animal,Refusal> refusals=new WeakHashMap<>();

    static boolean ready(Animal a) {return a.getAge()==0 && !a.isInLove() && a.canFallInLove();}

    private static int food(Container chest,Animal animal,int reserved) {
        if(chest==null) return -1;
        var refusal=refusals.get(animal);
        long now=animal.level().getGameTime();
        for(int slot=0;slot<chest.getContainerSize();slot++) {
            var feed=chest.getItem(slot);
            if(slot==reserved && feed.getCount()<2) continue;
            if(feed.isEmpty() || !animal.isFood(feed)) continue;
            if(refusal!=null && now<refusal.until && ItemStack.isSameItemSameTags(refusal.feed,feed)) continue;
            return slot;
        }
        return -1;
    }

    record Feeding(int slot,boolean hasMate,boolean completesPair) {}

    static Feeding plan(Animal animal,List<Mob> herd,Container chest) {
        int slot=food(chest,animal,-1);
        boolean hasMate=false;
        int possible=-1;
        for(Mob mob:herd) {
            if(!(mob instanceof Animal partner) || partner==animal || partner.getType()!=animal.getType()
                    || partner.getAge()!=0 || !partner.isInLove() && !ready(partner)
                    || !compatible(animal,partner)) continue;
            hasMate=true;
            if(slot<0) break;
            if(partner.isInLove()) return new Feeding(slot,true,true);
            if(possible>=0) continue;
            // Leave one valid portion for the second animal, even when only one accepts an alternative feed.
            if(food(chest,partner,slot)>=0) possible=slot;
            else if(food(chest,partner,-1)==slot) possible=food(chest,animal,slot);
        }
        return new Feeding(possible,hasMate,false);
    }

    private static boolean compatible(Animal animal,Animal partner) {
        // Vanilla and many mods test isInLove inside canMate. Preview only the love counters on
        // the server thread. setInLoveTime does not send hearts or modify the feeding player.
        int first=animal.getInLoveTime(),second=partner.getInLoveTime();
        try {
            if(first==0) animal.setInLoveTime(1);
            if(second==0) partner.setInLoveTime(1);
            return animal.canMate(partner) || partner.canMate(animal);
        } finally {
            if(first==0) animal.setInLoveTime(first);
            if(second==0) partner.setInLoveTime(second);
        }
    }

    static JobOperations.WorkResult feed(ServerLevel level,Villager worker,Animal animal,Container chest,int slot) {
        var unit=chest.getItem(slot).copyWithCount(1);
        var interaction=PenInteraction.use(level,worker,animal,unit.copy());
        var hand=interaction.hand();
        var returns=new ArrayList<>(interaction.outputs());
        boolean spent=hand.isEmpty() || !ItemStack.isSameItemSameTags(unit,hand);
        if(spent) {
            chest.removeItem(slot,1);
            chest.setChanged();
            if(!hand.isEmpty()) returns.add(hand.copy());
        }
        if(animal.isInLove()) {
            refusals.remove(animal);
            return new JobOperations.WorkResult(returns,"Hayvan çiftleşmesi için beslendi.");
        }
        // A mod can accept feed to heal the animal or decline it until a custom condition holds.
        refusals.put(animal,new Refusal(unit,level.getGameTime()+600));
        if(spent || !returns.isEmpty()) return new JobOperations.WorkResult(returns,"Hayvan yemi aldı. Çiftleşmeye hazır olması bekleniyor.");
        return JobOperations.empty("Hayvan şu anda çiftleşme yemini kabul etmiyor.");
    }
    private PenBreeding() {}
}
