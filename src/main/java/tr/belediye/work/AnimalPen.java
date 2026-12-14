package tr.belediye.work;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.EggItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import tr.belediye.core.WorkerEquipment;

final class AnimalPen {
    private enum Action { FINISH_PAIR, GATHER, SHEAR, FEED, MILK, TRY_SHEARS, TRY_BUCKET }
    private record Task(Entity target,Action action,int slot) {
        int priority() {return Math.min(action.ordinal(),Action.MILK.ordinal());}
        long lastAttempt() {
            return priority()==Action.MILK.ordinal()?PenProducts.lastAttempt((Mob)target,action==Action.TRY_SHEARS):0;
        }
    }
    private record FullHerd(String species,PenBounds bounds) {
        boolean contains(ServerLevel level,Mob animal) {return species.equals(PenLivestock.id(animal)) && bounds.contains(level,animal.position());}
    }
    private static final Map<Villager,Task> assigned=new WeakHashMap<>();
    private record Miss(BlockPos block,long until) {}
    private static final Map<Villager,Map<java.util.UUID,Miss>> misses=new WeakHashMap<>();
    private static final TagKey<Item> PRODUCTS=TagKey.create(Registries.ITEM,new ResourceLocation("belediye","pen_products"));
    static Map<String,Integer> population(ServerLevel level,BlockPos lo,BlockPos hi) {
        Map<String,Integer> counts=new HashMap<>();
        PenBounds area=new PenBounds(lo,hi);
        for(Mob animal:PenLivestock.in(level,area,a->true)) counts.merge(PenLivestock.id(animal),1,Integer::sum);
        return counts;
    }
    private static boolean selectedProduct(ServerLevel level,PenBounds pen,ItemEntity drop,Set<String> species) {
        ItemStack item=drop.getItem();
        if(item.is(Items.EGG)) return species.contains("minecraft:chicken");
        if(item.is(Items.SCUTE)) return species.contains("minecraft:turtle");
        for(String type:species) {
            var key=new ResourceLocation(type);
            var tag=TagKey.create(Registries.ITEM,new ResourceLocation("belediye","pen_products/"+key.getNamespace()+"/"+key.getPath()));
            if(item.is(tag))return true;
        }
        if (item.getItem() instanceof EggItem || item.is(PRODUCTS)) {
            var herd=PenLivestock.in(level,pen,a->true);
            return !herd.isEmpty() && herd.stream().allMatch(a->species.contains(PenLivestock.id(a)));
        }
        return false;
    }
    static BlockPos find(ServerLevel level,BlockPos min,BlockPos max,Villager v,Container depots) {
        assigned.remove(v);
        Container chest=FarmSupplies.available(v,depots);
        var shift=WorkData.get(level.getServer()).shifts.get(v.getUUID());
        if(shift==null || shift.species.isEmpty())return null;
        PenBounds pen=new PenBounds(min,max);
        List<Task> options=new ArrayList<>();
        for(ItemEntity drop:level.getEntitiesOfClass(ItemEntity.class,pen.search,e->pen.contains(level,e.position()) && product(level,pen,e,shift.species))) {
            options.add(new Task(drop,Action.GATHER,-1));
        }
        var herd=PenLivestock.in(level,pen,a->shift.species.contains(PenLivestock.id(a)));
        var fullHerds=fullHerds(level,pen);
        int bucket=emptyBucket(chest);
        var skipped=misses.get(v);
        if(skipped!=null) skipped.values().removeIf(m->m.until<=level.getGameTime());
        var availableHerd=herd.stream().filter(a->!skipped(skipped,a)).toList();
        boolean needsFeed=false,needsPartner=false,needsBucket=false,atLimit=false;
        for(Mob animal:herd) {
            if(PenProducts.canShear(level,animal))
                options.add(new Task(animal,PenProducts.knownShearing(animal)?Action.SHEAR:Action.TRY_SHEARS,-1));
            if(bucket<0 && PenProducts.knownMilking(animal) && PenProducts.canMilk(level,animal)) needsBucket=true;
            if(animal instanceof Animal a && PenBreeding.ready(a) && fullHerds.stream().anyMatch(limit->limit.contains(level,a))) atLimit=true;
            if(animal instanceof Animal breeder && PenBreeding.ready(breeder) && fullHerds.stream().noneMatch(limit->limit.contains(level,breeder))) {
                var feeding=PenBreeding.plan(breeder,availableHerd,chest);
                if(!feeding.hasMate()) needsPartner=true;
                else if(feeding.slot()<0) needsFeed=true;
                else options.add(new Task(breeder,feeding.completesPair()?Action.FINISH_PAIR:Action.FEED,feeding.slot()));
            }
            if(bucket>=0 && PenProducts.canMilk(level,animal))
                options.add(new Task(animal,PenProducts.knownMilking(animal)?Action.MILK:Action.TRY_BUCKET,bucket));
        }
        // Feed before routine milking to give the pair a chance to meet with their own AI.
        // Rotate routine product interactions across individuals: a cow with unlimited milk
        // must not prevent a newly selected animal from ever getting a chance with either tool.
        Task chosen=options.stream().filter(t->!skipped(skipped,t.target))
                .min(Comparator.comparingInt(Task::priority).thenComparingLong(Task::lastAttempt).thenComparing(Task::action)
                .thenComparingDouble(t->v.distanceToSqr(t.target))).orElse(null);
        if(chosen==null) {
            shift.penWaitReason=!options.isEmpty()?"Hayvana veya ürüne giden yol kapalı.":
                    herd.isEmpty()?"Ağılda seçilen türlerden hayvan bulunamadı.":
                    needsFeed?"Çiftleştirme için çobanın üzerinde veya sandıkta çifte yetecek uygun yem gerekiyor.":
                    needsPartner?"Ağılda çiftleşmeye hazır uygun bir eş bekleniyor.":
                    needsBucket?"Sağım için sandıkta boş kova gerekiyor.":
                    atLimit?"Sürü hedefi doldu. Toplanacak ürün bekleniyor.":
                    "Hayvanlar henüz çiftleşmeye, kırkıma veya sağıma hazır değil.";
            return null;
        }
        assigned.put(v,chosen);
        return chosen.target.blockPosition();
    }
    private static boolean skipped(Map<java.util.UUID,Miss> failures,Entity target) {
        Miss miss=failures==null?null:failures.get(target.getUUID());
        return miss!=null && miss.block.equals(target.blockPosition());
    }
    static String currentGoal(Villager v) {
        var task=assigned.get(v);
        if(task==null) return "Ağıldaki hayvanlarla ilgilenmek";
        return switch(task.action) {
            case GATHER -> "Ağıldaki ürünü toplamak";
            case SHEAR, TRY_SHEARS -> "Hayvanı kırkmak";
            case MILK, TRY_BUCKET -> "Hayvanı sağmak";
            case FEED -> "Hayvanı çiftleşme için beslemek";
            case FINISH_PAIR -> "Bekleyen hayvanın eşini beslemek";
        };
    }
    static BlockPos liveTarget(ServerLevel level,Villager v,BlockPos lo,BlockPos hi) {
        Task task=assigned.get(v);
        if(task==null || lo==null || hi==null || !task.target.isAlive() || task.target.level()!=level
                || !new PenBounds(lo,hi).contains(level,task.target.position())) return null;
        return task.target.blockPosition();
    }
    static BlockPos approach(ServerLevel level,Villager v,BlockPos target) {
        BlockPos step=WorkApproach.next(level,v,target);
        if(step==null) unreachable(level,v);
        return step;
    }
    static void unreachable(ServerLevel level,Villager v) {
        Task task=assigned.remove(v);
        if(task!=null) misses.computeIfAbsent(v,unused->new HashMap<>()).put(task.target.getUUID(),
                new Miss(task.target.blockPosition(),level.getGameTime()+200));
    }
    private static boolean product(ServerLevel level,PenBounds pen,ItemEntity e,Set<String> species) {
        return e.isAlive() && !e.hasPickUpDelay() && e.getOwner()==null && selectedProduct(level,pen,e,species);
    }
    private static List<FullHerd> fullHerds(ServerLevel level,PenBounds workArea) {
        List<FullHerd> full=new ArrayList<>();
        String dimension=level.dimension().location().toString();
        for(var shift:WorkData.get(level.getServer()).shifts.values()) {
            if(shift.herdTargets.isEmpty() || !dimension.equals(shift.dimension) || shift.lo==null) continue;
            PenBounds area=new PenBounds(shift.lo,shift.hi);
            if(!area.search.intersects(workArea.search)) continue;
            boolean loaded=animalsLoaded(level,shift.lo,shift.hi);
            Map<String,Integer> count=new HashMap<>(),courtship=new HashMap<>();
            if(loaded) for(Mob a:PenLivestock.in(level,area,mob->true)) {
                String id=PenLivestock.id(a);
                count.merge(id,1,Integer::sum);
                if(a instanceof Animal breeder && breeder.isInLove()) courtship.merge(id,1,Integer::sum);
            }
            // Two adults in love reserve a birth. A lone fed adult can still receive a mate.
            shift.herdTargets.forEach((id,target)->{
                if(!loaded || (long)count.getOrDefault(id,0)+courtship.getOrDefault(id,0)/2>=target) full.add(new FullHerd(id,area));
            });
        }
        return full;
    }
    private static boolean animalsLoaded(ServerLevel level,BlockPos lo,BlockPos hi) {
        for(int x=lo.getX()>>4;x<=hi.getX()>>4;x++) for(int z=lo.getZ()>>4;z<=hi.getZ()>>4;z++)
            if(!level.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(x,z))) return false;
        return true;
    }
    private static int emptyBucket(Container chest) {
        for(int i=0;i<chest.getContainerSize();i++) if(chest.getItem(i).is(Items.BUCKET)) return i;
        return -1;
    }
    static ItemStack hand(ServerLevel level,Villager v) {
        Task task=assigned.get(v);
        if(task==null) return ItemStack.EMPTY;
        if(task.action==Action.SHEAR || task.action==Action.TRY_SHEARS) return WorkerEquipment.tool(level,v);
        if(task.action==Action.MILK || task.action==Action.TRY_BUCKET) return WorkerEquipment.bucket(level,v);
        if(task.action==Action.FEED || task.action==Action.FINISH_PAIR) {
            Container c=FarmSupplies.available(v,PersonalDepots.container(level,v));
            if(task.slot>=0 && task.slot<c.getContainerSize()) {
                ItemStack feed=c.getItem(task.slot);
                if(((Animal)task.target).isFood(feed)) return feed.copyWithCount(1);
            }
        }
        return ItemStack.EMPTY;
    }
    static JobOperations.WorkResult perform(ServerLevel level,BlockPos min,BlockPos max,BlockPos target,Villager v,Container depots) {
        Task t=assigned.remove(v);
        Container chest=FarmSupplies.available(v,depots);
        var shift=WorkData.get(level.getServer()).shifts.get(v.getUUID());
        if(shift==null || shift.species.isEmpty())return JobOperations.empty("Bakılacak hayvan türünü seç.");
        if(min==null || max==null || t==null || !t.target.isAlive() || t.target.level()!=level)
            return JobOperations.empty("Hayvan veya ürün yer değiştirdi.");
        PenBounds bounds=new PenBounds(min,max);
        if(!bounds.contains(level,t.target.position()) || !t.target.blockPosition().equals(target) || v.distanceToSqr(t.target)>16)
            return JobOperations.empty("Hayvan veya ürün yer değiştirdi.");
        v.getLookControl().setLookAt(t.target);
        WorkerEquipment.swing(v);
        if(t.action==Action.GATHER && t.target instanceof ItemEntity egg && product(level,bounds,egg,shift.species)) {
            ItemStack collected=egg.getItem().copy();
            egg.discard();
            return new JobOperations.WorkResult(List.of(collected),"Ağıldaki ürün toplandı.");
        }
        if(!(t.target instanceof Mob animal) || !PenLivestock.contains(animal) || !shift.species.contains(PenLivestock.id(animal)))
            return JobOperations.empty("Seçilen hayvana ulaşılamıyor.");
        if(t.action==Action.SHEAR || t.action==Action.TRY_SHEARS) return PenProducts.shear(level,v,animal);
        if((t.action==Action.FEED || t.action==Action.FINISH_PAIR) && animal instanceof Animal breeder && PenBreeding.ready(breeder)) {
            if(fullHerds(level,bounds).stream().anyMatch(limit->limit.contains(level,animal)))
                return JobOperations.empty("Sürü hedefi için yeni çiftleştirmeye ara verildi.");
            var herd=PenLivestock.in(level,bounds,a->a.getType()==breeder.getType() && !skipped(misses.get(v),a));
            var feeding=PenBreeding.plan(breeder,herd,chest);
            if(!feeding.hasMate()) return JobOperations.empty("Uygun bir eş bekleniyor.");
            if(feeding.slot()<0) return JobOperations.empty("Çifte yetecek yem bekleniyor.");
            return PenBreeding.feed(level,v,breeder,chest,feeding.slot());
        }
        if(t.action==Action.MILK || t.action==Action.TRY_BUCKET) return PenProducts.milk(level,v,animal,chest,emptyBucket(chest));
        return JobOperations.empty("Ağılda uygun iş veya malzeme bekleniyor.");
    }
    private AnimalPen() {}
}
