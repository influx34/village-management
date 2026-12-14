package tr.belediye.work;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.PlayerRideable;
import net.minecraft.world.entity.Saddleable;
import net.minecraft.world.entity.Shearable;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Bucketable;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.MushroomCow;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.npc.Npc;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.gameevent.GameEvent;
import tr.belediye.core.WorkerEquipment;

final class PenProducts {
    private static final TagKey<EntityType<?>> MILKABLE=tag("milkable");
    private static final TagKey<EntityType<?>> RENEWABLE_SHEARING=tag("renewable_shearing");
    private static final TagKey<EntityType<?>> NO_PRODUCT_PROBES=tag("no_product_probes");
    private record Attempt(long at,long retryAt) {}
    private static final Map<Mob,Attempt> shearing=new WeakHashMap<>(),milking=new WeakHashMap<>();
    private static final int RETRY_TICKS=600;
    private PenProducts() {}

    private static TagKey<EntityType<?>> tag(String path) {
        return TagKey.create(Registries.ENTITY_TYPE,new ResourceLocation("belediye",path));
    }
    private static boolean mayTryTool(Mob animal,ItemStack input) {
        // These interactions can saddle, ride, sit, open a trading UI, or capture the animal.
        if(BuiltInRegistries.ENTITY_TYPE.getKey(animal.getType()).getNamespace().equals("minecraft")
                || animal instanceof OwnableEntity || animal instanceof PlayerRideable || animal instanceof Saddleable
                || animal instanceof Npc || animal instanceof Bucketable || animal.getType().is(NO_PRODUCT_PROBES)) return false;
        return !(animal instanceof Animal a && a.isFood(input));
    }
    static long lastAttempt(Mob animal,boolean shear) {
        Attempt previous=(shear?shearing:milking).get(animal);
        return previous==null?Long.MIN_VALUE:previous.at;
    }
    private static boolean waiting(ServerLevel level,Mob animal,Map<Mob,Attempt> trials) {
        Attempt previous=trials.get(animal);
        return previous!=null && level.getGameTime()<previous.retryAt;
    }
    private static void record(ServerLevel level,Mob animal,Map<Mob,Attempt> trials,boolean harvested) {
        long now=level.getGameTime();
        trials.put(animal,new Attempt(now,now+(harvested?60:RETRY_TICKS)));
    }
    static boolean knownShearing(Mob mob) {return mob instanceof Shearable || mob.getType().is(RENEWABLE_SHEARING);}
    static boolean canShear(ServerLevel level,Mob mob) {
        if(mob.isBaby() || mob instanceof MushroomCow || waiting(level,mob,shearing)) return false;
        // Several modded flower/mushroom cows are converted into ordinary cows by shearing.
        if(mob instanceof Cow && !mob.getType().is(RENEWABLE_SHEARING)) return false;
        if(mob instanceof Shearable s) return s.readyForShearing();
        return mob.getType().is(RENEWABLE_SHEARING) || mayTryTool(mob,Items.SHEARS.getDefaultInstance());
    }
    static boolean knownMilking(Mob mob) {return mob instanceof Cow || mob instanceof Goat || mob.getType().is(MILKABLE);}
    static boolean canMilk(ServerLevel level,Mob mob) {
        if(mob.isBaby() || mob instanceof Bucketable || waiting(level,mob,milking)) return false;
        return knownMilking(mob) || mayTryTool(mob,Items.BUCKET.getDefaultInstance());
    }
    static JobOperations.WorkResult shear(ServerLevel level,Villager worker,Mob animal) {
        ItemStack shears=WorkerEquipment.tool(level,worker);
        if(!canShear(level,animal) || !shears.is(Items.SHEARS)) return JobOperations.empty("Hayvan kırkıma hazır değil.");
        Runnable fallback=null;
        if(animal instanceof Shearable shearable) fallback=()->{
            if(shearable.readyForShearing()) {
                shearable.shear(SoundSource.NEUTRAL);
                level.gameEvent(worker,GameEvent.SHEAR,animal.blockPosition());
            }
        };
        var result=PenInteraction.use(level,worker,animal,shears,fallback);
        var output=result.outputs();
        if(!result.hand().isEmpty() && !result.hand().is(shears.getItem())) output.add(result.hand());
        output.removeIf(stack->stack.isEmpty() || stack.is(shears.getItem()));
        boolean harvested=!output.isEmpty();
        record(level,animal,shearing,harvested);
        if(!harvested) return JobOperations.empty("Hayvan şu anda kırkım ürünü vermiyor.");
        WorkerEquipment.wear(level,worker);
        return new JobOperations.WorkResult(output,"Hayvan kırkıldı.");
    }
    static JobOperations.WorkResult milk(ServerLevel level,Villager worker,Mob animal,Container chest,int slot) {
        if(!canMilk(level,animal) || chest==null || slot<0 || slot>=chest.getContainerSize()
                || !chest.getItem(slot).is(Items.BUCKET) || !WorkerEquipment.bucket(level,worker).is(Items.BUCKET))
            return JobOperations.empty("Sağım için hayvan ve sandıktaki boş kova gerekli.");
        ItemStack bucket=chest.getItem(slot).copyWithCount(1);
        var result=PenInteraction.use(level,worker,animal,bucket);
        var output=result.outputs();
        if(!result.hand().isEmpty()) output.add(result.hand());
        // Same-item fluid containers can distinguish their full and empty states solely through NBT.
        output.removeIf(stack->stack.isEmpty() || ItemStack.isSameItemSameTags(stack,bucket));
        boolean harvested=!output.isEmpty();
        record(level,animal,milking,harvested);
        if(!harvested) return JobOperations.empty("Hayvan şu anda süt vermiyor.");
        chest.removeItem(slot,1);chest.setChanged();
        return new JobOperations.WorkResult(output,"Hayvan sağıldı.");
    }
}
