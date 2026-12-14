package tr.belediye.work;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.Container;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import tr.belediye.core.WorkerEquipment;

final class FarmerJobs {
    private enum Task { FILL_BED, CLEAR_GRASS, REPLACE_STONE, REPAIR_BED, PLOW, REPLANT_BED, SOW_ALTERNATIVE, PLANT, HARVEST, HARVEST_FRUIT, HARVEST_CUSTOM, CHANNEL, FETCH, IRRIGATE }
    private record Plan(Task task, BlockPos pos, Item seed) {
        Plan(Task task,BlockPos pos) {this(task,pos,null);}
    }
    private static final Map<Villager,Plan> plans=new WeakHashMap<>();
    private static final Map<Villager,Map<BlockPos,Long>> missed=new WeakHashMap<>();

    static String currentGoal(Villager v) {
        var plan=plans.get(v);
        if(plan==null) return "Tarlayla ilgilenmek";
        return switch(plan.task) {
            case FILL_BED -> "Hasarlı tarla yatağına toprak koymak";
            case FETCH -> "Su almak";
            case CHANNEL, IRRIGATE -> "Tarlayı sulamak";
            case HARVEST, HARVEST_CUSTOM, HARVEST_FRUIT -> "Olgun ürünü hasat etmek";
            case PLOW, REPAIR_BED -> "Toprağı çapalamak";
            case CLEAR_GRASS -> "Ekim yerini temizlemek";
            case REPLACE_STONE -> "Taşı kazıp yerine toprak koymak";
            case PLANT, REPLANT_BED, SOW_ALTERNATIVE -> "Tohum ekmek";
        };
    }
    static BlockPos approach(ServerLevel level,Villager v,BlockPos target) {
        Plan plan=plans.get(v);
        return plan!=null && plan.task==Task.FETCH
                ? FishingSite.approach(level,v,target) : WorkApproach.farm(level,v,target);
    }

    static void unreachable(ServerLevel level,Villager v,BlockPos target) {
        var plan=plans.remove(v);
        if(plan!=null && plan.task==Task.FETCH) FishingSite.unreachable(level,v);
        else if(target!=null) missed.computeIfAbsent(v,key->new java.util.HashMap<>()).put(target,level.getGameTime()+200);
    }
    static final List<String> CROPS=List.of("wheat","carrot","potato","beetroot","pumpkin","melon");
    private static final List<Item> SEEDS=List.of(Items.WHEAT_SEEDS,Items.CARROT,Items.POTATO,Items.BEETROOT_SEEDS,Items.PUMPKIN_SEEDS,Items.MELON_SEEDS);
    private record Seed(String id,Item item,boolean custom,boolean stem,int slot) {}

    static JsonArray cropOptions(Container supplies,String selected) {
        var options=new JsonArray();
        addOption(options,"auto","minecraft:wheat_seeds");
        for(int i=0;i<CROPS.size();i++) addOption(options,CROPS.get(i),BuiltInRegistries.ITEM.getKey(SEEDS.get(i)).toString());
        boolean includesSelected=false;
        for(Seed seed:stock("auto",supplies)) {
            if(!seed.custom) continue;
            addOption(options,seed.id,BuiltInRegistries.ITEM.getKey(seed.item).toString());
            if(seed.id.equals(selected)) includesSelected=true;
        }
        // Keep a valid preference visible even after its last seed has been planted.
        if(!includesSelected && FarmSeeds.isCustom(selected)) addOption(options,selected,selected);
        return options;
    }
    private static void addOption(JsonArray options,String id,String icon) {
        var row=new JsonObject();row.addProperty("id",id);row.addProperty("icon",icon);options.add(row);
    }

    static boolean soil(BlockState s) {
        return s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.DIRT) || s.is(Blocks.COARSE_DIRT);
    }
    static boolean rock(BlockState s) {
        return s.is(Blocks.STONE) || s.is(Blocks.ANDESITE) || s.is(Blocks.GRANITE) || s.is(Blocks.DIORITE) || s.is(Blocks.DEEPSLATE);
    }
    private static boolean upperGrass(BlockState state) {
        return state.is(Blocks.TALL_GRASS) && state.getValue(DoublePlantBlock.HALF)==DoubleBlockHalf.UPPER;
    }
    static BlockPos cropCorner(ServerLevel level,BlockPos hit) {
        BlockState state=level.getBlockState(hit);
        if(soil(state) || rock(state) || state.is(Blocks.FARMLAND)) return hit.above();
        return upperGrass(state)?hit.below():hit;
    }
    private static boolean grass(BlockState state) {
        return state.is(Blocks.GRASS) || state.is(Blocks.TALL_GRASS) && state.getValue(DoublePlantBlock.HALF)==DoubleBlockHalf.LOWER;
    }
    private static boolean fieldGround(BlockState ground) {
        return soil(ground) || ground.is(Blocks.FARMLAND) || rock(ground);
    }
    private static boolean pond(ServerLevel level,BlockPos pos) {
        return level.hasChunkAt(pos) && level.getFluidState(pos).is(FluidTags.WATER);
    }
    private static boolean watered(ServerLevel l,BlockPos ground) {
        for(BlockPos p:BlockPos.betweenClosed(ground.offset(-4,0,-4),ground.offset(4,1,4))) if(pond(l,p)) return true;
        return false;
    }
    // Adjacent crops share most of the same 9x9 search. Sample each water cell once per elevation.
    private static boolean plotWater(ServerLevel l,BlockPos lo,BlockPos hi,Map<Integer,int[][]> slices,BlockPos g) {
        int[][] sum=slices.computeIfAbsent(g.getY(),y->{
            int width=hi.getX()-lo.getX()+9,depth=hi.getZ()-lo.getZ()+9;
            int[][] table=new int[width+1][depth+1];
            for(int x=1;x<=width;x++) for(int z=1;z<=depth;z++) {
                BlockPos p=new BlockPos(lo.getX()+x-5,y,lo.getZ()+z-5);
                int water=pond(l,p)||pond(l,p.above())?1:0;
                table[x][z]=water+table[x-1][z]+table[x][z-1]-table[x-1][z-1];
            }
            return table;
        });
        int x=g.getX()-lo.getX(),z=g.getZ()-lo.getZ();
        return sum[x+9][z+9]-sum[x][z+9]-sum[x+9][z]+sum[x][z]>0;
    }
    private static int slot(Container c,Item item) {
        if(c!=null) for(int i=0;i<c.getContainerSize();i++) if(c.getItem(i).is(item)) return i;
        return -1;
    }
    private record Supply(Container inventory,int slot) {
        ItemStack stack() {return inventory.getItem(slot);}
        void spendOne() {inventory.removeItem(slot,1);inventory.setChanged();}
    }
    private static Supply repairSeed(Villager worker,Container depots,Item seed) {
        if(seed==Items.AIR) return null;
        int carried=slot(worker.getInventory(),seed);
        if(carried>=0) return new Supply(worker.getInventory(),carried);
        int stored=slot(depots,seed);
        return stored<0?null:new Supply(depots,stored);
    }
    private static boolean repairableSoil(BlockState ground) {
        return ground.is(Blocks.DIRT) || ground.is(Blocks.GRASS_BLOCK);
    }
    private static boolean repairWater(ServerLevel level,BlockPos crop) {
        return level.isRainingAt(crop) || watered(level,crop.below());
    }
    private static boolean shallowHole(ServerLevel level,BlockPos crop) {
        BlockPos floor=crop.below(2);
        var support=level.getBlockState(floor);
        if(!level.isEmptyBlock(crop) || !level.isEmptyBlock(crop.below()) || !support.getFluidState().isEmpty()
                || !(soil(support) || rock(support)) || !level.getWorldBorder().isWithinBounds(floor)) return false;
        return level.isUnobstructed(Blocks.DIRT.defaultBlockState(),crop.below(),
                net.minecraft.world.phys.shapes.CollisionContext.empty());
    }
    private static Supply sowingSupply(ServerLevel level,BlockPos pos,Villager worker,Container source,Item original,GourdBeds beds,boolean beforeTilling) {
        Supply alternative=null;
        for(int i=0;i<source.getContainerSize();i++) {
            var stack=source.getItem(i);
            if(stack.isEmpty()) continue;
            boolean same=stack.getItem()==original;
            if(!same && (alternative!=null || beds.reserved(pos))) continue;
            if(FarmSeeds.cropId(stack).isEmpty()) continue;
            if(stack.getItem() instanceof BlockItem block && block.getBlock() instanceof net.minecraft.world.level.block.StemBlock
                    && beds.roomFor(pos)==null) continue;
            if(FarmSeeds.canPlant(level,pos,worker,stack) || beforeTilling && lit(level,pos) && FarmSeeds.prefersFarmland(stack)) {
                if(same) return new Supply(source,i);
                alternative=new Supply(source,i);
            }
        }
        return alternative;
    }
    private static String planRepairs(ServerLevel level,Villager worker,Container depots,WorkData.Shift shift,FarmPlot plot,GourdBeds beds,List<Plan> actions,List<BlockPos> dry) {
        String waiting="";
        for(BlockPos p:List.copyOf(shift.fieldBeds.pending())) {
            if(!plot.canRestoreRemembered(p) || !level.hasChunkAt(p)) continue;
            var ground=level.getBlockState(p.below());
            var crop=level.getBlockState(p);
            if(ground.isAir() && crop.isAir()) {
                if(!shallowHole(level,p)) waiting="Tarla yatağını onarmak için sığ ve boş bir zemin gerekiyor.";
                else if(slot(depots,Items.DIRT)<0) waiting="Eksilen tarla toprağı için sandığa toprak koy.";
                else actions.add(new Plan(Task.FILL_BED,p));
                continue;
            }
            // A source above the soil can be a rice bed. Release the dry-bed claim so its native seed can use it.
            boolean paddy=crop.is(Blocks.WATER) && crop.getFluidState().isSource();
            if(!ground.is(Blocks.FARMLAND) && !repairableSoil(ground) || paddy || crop.isSolidRender(level,p)) {
                shift.fieldBeds.forget(level,p);
                continue;
            }
            if(!crop.isAir()) {
                if(ground.is(Blocks.FARMLAND) && (crop.getBlock() instanceof CropBlock || GourdBeds.isStem(crop) || FarmSeeds.isCrop(level,p,crop))) {
                    shift.fieldBeds.waitForWater(level,p,false);
                    shift.fieldBeds.finish(level,p);
                }
                continue;
            }
            Item seed=shift.fieldBeds.seed(p);
            if(repairableSoil(ground)) {
                if(shift.fieldBeds.waitingForWater(p) && !repairWater(level,p)
                        && sowingSupply(level,p,worker,depots,seed,beds,true)==null) {
                    // Count the damaged bed as needing water, while reserving it from excavation for a channel.
                    dry.add(p);
                    waiting="Yatak tekrar kurudu. Sulama suyu veya ekilebilir tohum bekliyor.";
                } else actions.add(new Plan(Task.REPAIR_BED,p));
            } else {
                var stock=sowingSupply(level,p,worker,depots,seed,beds,false);
                if(stock!=null) {
                    Item chosen=stock.stack().getItem();
                    actions.add(new Plan(chosen==seed?Task.REPLANT_BED:Task.SOW_ALTERNATIVE,p,chosen));
                } else waiting="Boş tarla hücresi için ekime uygun tohum bekliyor.";
            }
        }
        return waiting;
    }
    private static List<Seed> stock(String selected,Container supplies) {
        var result=new ArrayList<Seed>();
        if(supplies==null) return result;
        var seen=new HashSet<Item>();
        for(int i=0;i<supplies.getContainerSize();i++) {
            ItemStack stack=supplies.getItem(i);
            if(stack.isEmpty() || !seen.add(stack.getItem())) continue;
            int index=SEEDS.indexOf(stack.getItem());
            String id=index<0?FarmSeeds.cropId(stack):CROPS.get(index);
            if(id.isEmpty() || !selected.equals("auto") && !selected.equals(id)) continue;
            boolean stem=stack.getItem() instanceof BlockItem block && block.getBlock() instanceof net.minecraft.world.level.block.StemBlock;
            result.add(new Seed(id,stack.getItem(),index<0,stem,i));
        }
        // Retain the original crop-row order regardless of chest slot order.
        result.sort(Comparator.<Seed>comparingInt(s->{int i=CROPS.indexOf(s.id);return i<0?CROPS.size():i;}).thenComparing(Seed::id));
        return result;
    }
    private static Seed plantingSeed(ServerLevel level,BlockPos pos,Villager worker,Container supplies,List<Seed> seeds,
                                     boolean hasStems,GourdBeds beds,BlockState ground) {
        if(seeds.isEmpty() || beds.reserved(pos)) return null;
        int start=beds.row(pos)+(hasStems?beds.along(pos)/2:0);
        for(int i=0;i<seeds.size();i++) {
            Seed seed=seeds.get((start+i)%seeds.size());
            boolean fits=seed.custom?FarmSeeds.canPlant(level,pos,worker,supplies.getItem(seed.slot))
                    :ground.is(Blocks.FARMLAND) && level.isEmptyBlock(pos);
            if(fits && (!seed.stem || beds.roomFor(pos)!=null)) return seed;
        }
        return null;
    }
    private static boolean lit(ServerLevel l,BlockPos p) {
        return l.getRawBrightness(p,0)>=8 || l.canSeeSky(p);
    }
    private static boolean plantable(ServerLevel l,BlockPos p) {
        return l.isEmptyBlock(p) && lit(l,p);
    }
    private static boolean trenchSafe(ServerLevel l,BlockPos ground) {
        if(!l.getBlockState(ground.below()).isFaceSturdy(l,ground.below(),Direction.UP)) return false;
        for(Direction d:Direction.Plane.HORIZONTAL) {
            BlockPos side=ground.relative(d);
            if(!l.hasChunkAt(side) || !(pond(l,side) || l.getBlockState(side).isFaceSturdy(l,side,d.getOpposite())
                    || l.getBlockState(side).is(Blocks.FARMLAND))) return false;
        }
        return true;
    }
    // Put one water cell in the middle of each strip of at most nine: one cell supplies up to 80 planted cells.
    private static int center(int value,int low,int high) {
        int length=high-low+1, strips=(length+8)/9, index=(value-low)*strips/length;
        int left=(index*length+strips-1)/strips, right=((index+1)*length+strips-1)/strips-1;
        return low+(left+right)/2;
    }
    private static BlockPos choose(Villager v,Task t,BlockPos p) {
        plans.put(v,new Plan(t,p.immutable()));return p.immutable();
    }
    static BlockPos findTarget(ServerLevel l,BlockPos lo,BlockPos hi,Villager v,Container depots) {
        plans.remove(v);
        Container c=FarmSupplies.available(v,depots);
        WorkData.Shift shift=WorkData.get(l.getServer()).shifts.get(v.getUUID());
        if(shift==null) return null;
        var seeds=stock(shift.crop,c);
        boolean hasStems=seeds.stream().anyMatch(Seed::stem);
        boolean hasCustom=seeds.stream().anyMatch(Seed::custom);
        boolean prepareField=seeds.isEmpty() || seeds.stream().anyMatch(seed->!seed.custom
                || FarmSeeds.prefersFarmland(c.getItem(seed.slot)));
        var plot=new FarmPlot(l,lo,hi);
        shift.farmPlot=plot;
        var beds=new GourdBeds(l,plot);
        int dirt=slot(c,Items.DIRT);
        boolean needsSeed=false, needsDirt=false, growing=false, needsRoom=false, needsHabitat=false;
        List<Plan> actions=new ArrayList<>();
        List<BlockPos> dry=new ArrayList<>(), channels=new ArrayList<>(), extensions=new ArrayList<>();
        shift.fieldBeds.adoptLegacy(l,plot);
        shift.fieldBeds.findMissingCrops(l,plot,beds);
        String repairStatus=planRepairs(l,v,c,shift,plot,beds,actions,dry);
        var repairs=shift.fieldBeds.pending();
        Map<Integer,int[][]> slices=new java.util.HashMap<>();
        for(int x=lo.getX();x<=hi.getX();x++) for(int z=lo.getZ();z<=hi.getZ();z++) {
            if(!l.hasChunk(x>>4,z>>4)) continue;
            boolean surfaceFound=false;
            for(int y=plot.top;y>=plot.bottom;y--) {
                BlockPos p=new BlockPos(x,y,z);
                if(!plot.contains(p)) continue;
                BlockPos g=p.below();
                BlockState above=l.getBlockState(p),ground=l.getBlockState(g);
                if(ground.is(Blocks.FARMLAND) && !above.isAir()) shift.fieldBeds.observe(l,p,above);
                if(repairs.contains(p)) {surfaceFound=true;continue;}
                if(GourdCrops.harvestable(l,p,above,plot)) {
                    actions.add(new Plan(Task.HARVEST_FRUIT,p));surfaceFound=true;continue;
                }
                if(GourdBeds.isStem(above)) {growing=true;surfaceFound=true;continue;}
                if(!above.isAir() && FarmSeeds.isCrop(l,p,above)) {
                    if(FarmSeeds.harvestable(l,p,above)) {
                        // Tall crops expose one harvest: prefer the visible top already visited in this column.
                        if(!FarmSeeds.harvestTopInPlot(l,plot,p,above)) actions.add(new Plan(Task.HARVEST_CUSTOM,p));
                    }
                    else growing=true;
                    surfaceFound=true;continue;
                }
                if(above.getBlock() instanceof CropBlock crop) {
                    if(crop.isMaxAge(above)) actions.add(new Plan(Task.HARVEST,p));
                    else growing=true;
                    surfaceFound=true;continue;
                }
                // Prepare only one surface per column, but look for existing crops at every selected height.
                boolean existingBedOnly=y>hi.getY() || y<lo.getY();
                if(surfaceFound && !existingBedOnly) continue;
                if(existingBedOnly && !(above.isAir() && ground.is(Blocks.FARMLAND))) continue;
                if(beds.reserved(p)) {surfaceFound=true;continue;}
                // A seed can require a completely different bed, including a source of water.
                boolean waterCell=above.is(Blocks.WATER) && l.getFluidState(p).isSource();
                if(hasCustom && !ground.isAir() && (waterCell || above.isAir()) && (!ground.is(Blocks.FARMLAND) || waterCell || !prepareField)) {
                    Seed special=plantingSeed(l,p,v,c,seeds,hasStems,beds,ground);
                    if(special!=null && special.custom) {
                        actions.add(new Plan(Task.PLANT,p,special.item));surfaceFound=true;continue;
                    }
                }
                if(!fieldGround(ground) || !lit(l,p)) continue;
                if(!prepareField) {needsHabitat=true;surfaceFound=true;continue;}
                if(grass(above)) {
                    if(rock(ground) && dirt<0) needsDirt=true;
                    else actions.add(new Plan(Task.CLEAR_GRASS,p));
                    surfaceFound=true;continue;
                }
                if(!above.isAir()) continue;
                if(existingBedOnly || plotWater(l,lo,hi,slices,g)) {
                    if(!existingBedOnly && trenchSafe(l,g)) {
                        channels.add(p);
                        for(Direction d:Direction.Plane.HORIZONTAL) {
                            BlockPos side=g.relative(d);
                            if(pond(l,side) && l.getFluidState(side).getAmount()>1) {extensions.add(p);break;}
                        }
                    }
                    if(ground.is(Blocks.FARMLAND)) {
                        Seed choice=plantingSeed(l,p,v,c,seeds,hasStems,beds,ground);
                        if(choice!=null) actions.add(new Plan(Task.PLANT,p,choice.item));
                        else if(seeds.isEmpty()) needsSeed=true;
                        else if(hasStems && beds.roomFor(p)==null) needsRoom=true;
                        else needsHabitat=true;
                    }
                    else if(soil(ground)) actions.add(new Plan(Task.PLOW,p));
                    else if(dirt>=0) actions.add(new Plan(Task.REPLACE_STONE,p));
                    else needsDirt=true;
                } else {
                    dry.add(p);
                    if(trenchSafe(l,g)) channels.add(p);
                }
                surfaceFound=true;
            }
        }
        var skipped=missed.get(v);
        boolean skippedAction=false;
        if(skipped!=null) {
            skippedAction=actions.removeIf(a->skipped.containsKey(a.pos));
            channels.removeIf(skipped::containsKey);
            extensions.removeIf(skipped::containsKey);
        }
        BlockPos irrigation=irrigation(l,v,c,lo,hi,dry,channels,extensions);
        if(irrigation!=null) return irrigation;
        if(!actions.isEmpty()) {
            actions.sort(Comparator.comparing(Plan::task).thenComparingDouble(a->v.blockPosition().distSqr(a.pos)));
            Plan plan=actions.get(0);plans.put(v,plan);return plan.pos;
        }
        // Finish the sweep before retrying old failures. A row of blocked cells must not starve a ripe crop.
        if(skipped!=null) skipped.values().removeIf(until->until<=l.getGameTime());
        shift.activity="blocked";
        if(skippedAction) shift.status="Kapalı tarla hücresine başka bir yaklaşma yolu bekliyor.";
        else if(!repairStatus.isEmpty()) shift.status=repairStatus;
        else if(needsSeed) {
            String restock=switch(shift.crop) {
            case "wheat" -> "Ekim için sandığa buğday tohumu koy.";
            case "beetroot" -> "Ekim için sandığa pancar tohumu koy.";
            case "carrot" -> "Ekim için sandığa havuç koy.";
            case "potato" -> "Ekim için sandığa patates koy.";
            case "pumpkin" -> "Ekim için sandığa bal kabağı tohumu koy.";
            case "melon" -> "Ekim için sandığa karpuz tohumu koy.";
            default -> shift.crop.equals("auto")?"Ekim için sandığa tohum, havuç veya patates koy.":"Seçilen tohum çiftçinin sandığında yok.";
            };
            if(growing && shift.crop.equals("auto")) shift.activity="waiting";
            shift.status=growing?"Ekili ürünlerin olgunlaşmasını bekliyor. "+restock:restock;
        }
        else if(needsDirt) shift.status="Taş zemini değiştirebilmesi için sandığa toprak koy.";
        else if(needsRoom) shift.status="Sapın yanında meyve için işaretli tarla içinde boş bir toprak veya tarım arazisi gerekli.";
        else if(needsHabitat) shift.status="Bu tohum için tarlada uygun bir ekim yeri bulunamadı.";
        else if(!dry.isEmpty()) shift.status="Tarlayı sulamak için su veya güvenli bir su kanalı gerekli.";
        else if(growing) {shift.activity="waiting";shift.status="Ekili ürünlerin olgunlaşmasını bekliyor.";}
        else shift.status="İşaretli alanda hasada hazır ürün veya ekime uygun zemin bulunamadı.";
        return null;
    }
    private static BlockPos irrigation(ServerLevel l,Villager v,Container c,BlockPos lo,BlockPos hi,List<BlockPos> dry,List<BlockPos> channels,List<BlockPos> extensions) {
        if(dry.isEmpty() || channels.isEmpty() || l.dimensionType().ultraWarm()) return null;
        var gain=new java.util.HashMap<BlockPos,Integer>();
        for(var p:new java.util.HashSet<>(dry)) {
            for(int dy=0;dy<=1;dy++) for(int dx=-4;dx<=4;dx++) for(int dz=-4;dz<=4;dz++) {
                if(dx!=0 || dy!=0 || dz!=0) gain.merge(p.offset(dx,dy,dz),1,Integer::sum);
            }
        }
        var score=Comparator.<BlockPos>comparingInt(p->-gain.getOrDefault(p,0)).thenComparingInt(p->{
            int dx=p.getX()-center(p.getX(),lo.getX(),hi.getX()),dz=p.getZ()-center(p.getZ(),lo.getZ(),hi.getZ());
            return dx*dx+dz*dz;
        }).thenComparingDouble(v.blockPosition()::distSqr);
        var cell=channels.stream().filter(p->gain.containsKey(p)).min(score).orElse(null);
        if(cell==null) return null;
        var channel=extensions.stream().filter(p->gain.containsKey(p)).min(score).orElse(null);
        if(channel!=null && gain.get(channel)>=gain.get(cell)) return choose(v,Task.CHANNEL,channel);
        if(WorkerEquipment.tool(l,v,"bucket").is(Items.WATER_BUCKET) || slot(c,Items.WATER_BUCKET)>=0) return choose(v,Task.IRRIGATE,cell);
        BlockPos source=FishingSite.nearest(l,v,p->p.getX()<lo.getX()||p.getX()>hi.getX()||p.getZ()<lo.getZ()||p.getZ()>hi.getZ());
        if(source!=null) return choose(v,Task.FETCH,source);
        return channel==null?null:choose(v,Task.CHANNEL,channel);
    }
    static ItemStack hand(ServerLevel level,Villager v,BlockPos pos) {
        Plan p=plans.get(v);
        if(p!=null && p.task==Task.FILL_BED) return Items.DIRT.getDefaultInstance();
        if(p!=null && p.task==Task.FETCH) return WorkerEquipment.bucket(level,v);
        if(p!=null && p.task==Task.IRRIGATE) {
            ItemStack carried=WorkerEquipment.bucket(level,v);
            if(carried.is(Items.WATER_BUCKET)) return carried;
            Container supplies=FarmSupplies.available(v,PersonalDepots.container(level,v));
            int full=slot(supplies,Items.WATER_BUCKET);
            return full<0?ItemStack.EMPTY:supplies.getItem(full).copyWithCount(1);
        }
        if(p!=null && p.task==Task.PLANT) {
            Container supplies=FarmSupplies.available(v,PersonalDepots.container(level,v));
            int chosen=slot(supplies,p.seed);
            return chosen<0?ItemStack.EMPTY:supplies.getItem(chosen).copyWithCount(1);
        }
        if(p!=null && (p.task==Task.REPLANT_BED || p.task==Task.SOW_ALTERNATIVE)) {
            var seed=repairSeed(v,PersonalDepots.container(level,v),p.seed);
            return seed==null?ItemStack.EMPTY:seed.stack().copyWithCount(1);
        }
        if(p!=null && (p.task==Task.REPLACE_STONE || p.task==Task.CHANNEL && rock(level.getBlockState(pos.below())))) return WorkerEquipment.tool(level,v,"pickaxe");
        return WorkerEquipment.tool(level,v,"hoe");
    }
    private static JobOperations.WorkResult sowBed(ServerLevel level,BlockPos pos,Villager worker,Container depots,WorkData.Shift shift,FarmPlot plot) {
        if(!level.getBlockState(pos.below()).is(Blocks.FARMLAND) || !level.isEmptyBlock(pos))
            return JobOperations.empty("Tarla hücresi değişti.");
        Item original=shift.fieldBeds.seed(pos);
        var supply=sowingSupply(level,pos,worker,depots,original,new GourdBeds(level,plot),false);
        if(supply==null) return JobOperations.empty("Ekime uygun tohum bekliyor.");
        Item planted=supply.stack().getItem();
        if(!FarmSeeds.place(level,pos,worker,supply.stack())) return JobOperations.empty("Tohumun ekim koşulları uygun değil.");
        supply.spendOne();
        shift.fieldBeds.planted(level,pos,planted);
        shift.fieldBeds.finish(level,pos);
        return new JobOperations.WorkResult(List.of(),planted==original?"Önceki ürünü yeniden ekti.":"Boşalan yere elindeki uygun tohumu ekti.");
    }
    static JobOperations.WorkResult perform(ServerLevel l,BlockPos p,Villager v,BlockPos lo,BlockPos hi,Container depots) {
        Container c=FarmSupplies.available(v,depots);
        Plan plan=plans.remove(v);
        if(plan==null || !p.equals(plan.pos)) return JobOperations.empty("Tarla yeniden kontrol ediliyor.");
        WorkData data=WorkData.get(l.getServer());
        WorkData.Shift s=data.shifts.get(v.getUUID());
        if(s==null || lo==null || hi==null) return JobOperations.empty("Tarla seçilmedi.");
        if(plan.task==Task.FETCH) {
            if(!FishingSite.water(l,p) || (p.getX()>=lo.getX() && p.getX()<=hi.getX() && p.getZ()>=lo.getZ() && p.getZ()<=hi.getZ())
                    || !WorkerEquipment.tool(l,v,"bucket").is(Items.BUCKET)) return JobOperations.empty("Su kaynağı değişti.");
            if(!l.setBlockAndUpdate(p,Blocks.AIR.defaultBlockState())) return JobOperations.empty("Su alınamadı.");
            WorkerEquipment.waterBucket(l,v,true);
            return new JobOperations.WorkResult(List.of(),"Sulama için kovaya su aldı.");
        }
        var plot=s.farmPlot;
        boolean repair=plan.task==Task.FILL_BED || plan.task==Task.REPAIR_BED || plan.task==Task.REPLANT_BED || plan.task==Task.SOW_ALTERNATIVE;
        if(plot==null || !plot.lo.equals(lo) || !plot.hi.equals(hi) || !repair && !plot.inMarkedLayers(p))
            s.farmPlot=plot=new FarmPlot(l,lo,hi);
        if(repair) {
            if(!plot.canRestoreRemembered(p) || !s.fieldBeds.pending().contains(p) || !l.hasChunkAt(p) || !l.isEmptyBlock(p))
                return JobOperations.empty("Onarılacak tarla hücresi değişti.");
            BlockPos soil=p.below();
            if(plan.task==Task.FILL_BED) {
                int dirt=slot(c,Items.DIRT);
                if(dirt<0 || !shallowHole(l,p) || !l.setBlockAndUpdate(soil,Blocks.DIRT.defaultBlockState()))
                    return JobOperations.empty("Tarla zemini veya toprak stoku değişti.");
                c.removeItem(dirt,1);
                c.setChanged();
                return new JobOperations.WorkResult(List.of(),"Eksilen tarla toprağını tamamladı.");
            }
            if(plan.task==Task.REPAIR_BED) {
                boolean wet=repairWater(l,p);
                boolean dryRetry=s.fieldBeds.waitingForWater(p) && !wet;
                var ground=l.getBlockState(soil);
                if(!repairableSoil(ground)) return JobOperations.empty("Toprak yeniden kontrol ediliyor.");
                if(dryRetry && sowingSupply(l,p,v,c,s.fieldBeds.seed(p),new GourdBeds(l,plot),true)==null)
                    return JobOperations.empty("Kuru yatağı yeniden çapalamak için su veya ekilebilir tohum gerekli.");
                if(!l.setBlockAndUpdate(soil,Blocks.FARMLAND.defaultBlockState()))
                    return JobOperations.empty("Toprak yeniden kontrol ediliyor.");
                s.fieldBeds.waitForWater(l,p,!wet);
                // A dry bed can revert while waiting. Spend a second hoe use only if an actual plant takes root.
                if(dryRetry) {
                    var result=sowBed(l,p,v,c,s,plot);
                    if(!result.worked()) {
                        if(l.getBlockState(soil).is(Blocks.FARMLAND) && l.isEmptyBlock(p)) l.setBlockAndUpdate(soil,ground);
                        return result;
                    }
                    WorkerEquipment.wear(l,v,"hoe");
                    return result;
                }
                WorkerEquipment.wear(l,v,"hoe");
                return new JobOperations.WorkResult(List.of(),"Bozulan tarım arazisini yeniden çapaladı.");
            }
            return sowBed(l,p,v,c,s,plot);
        }
        if(s.fieldBeds.pending().contains(p)) return JobOperations.empty("Hücreyi önce onaracak.");
        if(!plot.contains(p))
            return JobOperations.empty("Tarla sınırının dışında.");
        BlockPos g=p.below(); BlockState ground=l.getBlockState(g),state=l.getBlockState(p);
        if((p.getY()>hi.getY() || p.getY()<lo.getY()) && !(plan.task==Task.HARVEST || plan.task==Task.HARVEST_FRUIT || plan.task==Task.HARVEST_CUSTOM
                || plan.task==Task.PLANT && ground.is(Blocks.FARMLAND))) return JobOperations.empty("Tarla zemini değişti.");
        List<ItemStack> drops=new ArrayList<>();
        if(plan.task==Task.HARVEST_FRUIT) return GourdCrops.harvest(l,p,v,plot);
        if(plan.task==Task.HARVEST_CUSTOM) {
            var result=FarmSeeds.harvest(l,p,v,state,s.crop);
            if(result.worked() && l.isEmptyBlock(p) && !s.crop.equals("auto")
                    && !s.crop.equals(FarmSeeds.cropId(s.fieldBeds.seed(p).getDefaultInstance())))
                FieldBeds.releaseBed(l,p);
            return result;
        }
        if(plan.task==Task.HARVEST && state.getBlock() instanceof CropBlock crop && crop.isMaxAge(state)) {
            drops.addAll(Block.getDrops(state,l,p,null,v,WorkerEquipment.tool(l,v,"hoe")));
            ItemStack same=crop.getCloneItemStack(l,p,state);
            boolean sameCrop=s.crop.equals("auto") || s.crop.equals(FarmSeeds.cropId(same));
            ItemStack replant=sameCrop ? drops.stream().filter(it->it.is(same.getItem())).findFirst().orElse(ItemStack.EMPTY) : ItemStack.EMPTY;
            if(!l.setBlockAndUpdate(p,replant.isEmpty()?Blocks.AIR.defaultBlockState():crop.getStateForAge(0))) return JobOperations.empty("Hasat ertelendi.");
            if(!sameCrop) FieldBeds.releaseBed(l,p);
            replant.shrink(1);
            drops.removeIf(ItemStack::isEmpty); WorkerEquipment.wear(l,v,"hoe");
            return new JobOperations.WorkResult(drops,"Olgun ekini hasat etti.");
        }
        var beds=new GourdBeds(l,plot);
        if(beds.reserved(p)) return JobOperations.empty("Sapın yanında meyve için yer ayrıldı.");
        if(plan.task==Task.CLEAR_GRASS && grass(state) && fieldGround(ground) && lit(l,p)) {
            if(rock(ground) && slot(c,Items.DIRT)<0) return JobOperations.empty("Taş zemini değiştirebilmesi için sandığa toprak koy.");
            ItemStack hoe=WorkerEquipment.tool(l,v,"hoe");
            drops.addAll(Block.getDrops(state,l,p,null,v,hoe));
            // A tall grass plant is one harvest. Remove its lower half without a shape cascade, then
            // remove only its own upper half; the latter may extend above a one-layer marked field.
            if(state.is(Blocks.TALL_GRASS) && upperGrass(l.getBlockState(p.above()))) {
                if(!l.setBlock(p,Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL|Block.UPDATE_KNOWN_SHAPE))
                    return JobOperations.empty("Çimen temizlenemedi.");
                l.destroyBlock(p.above(),false,v);
                l.levelEvent(2001,p,Block.getId(state));
            } else if(!l.destroyBlock(p,false,v)) return JobOperations.empty("Çimen temizlenemedi.");
            WorkerEquipment.wear(l,v,"hoe");
            return new JobOperations.WorkResult(drops,"Ekim yerindeki çimeni temizledi.");
        }
        if(plan.task==Task.PLANT) {
            int i=slot(c,plan.seed); if(i<0) return JobOperations.empty("Seçilen tohum sandıkta yok.");
            ItemStack stack=c.getItem(i);
            String id=FarmSeeds.cropId(stack);
            if(id.isEmpty() || !s.crop.equals("auto") && !s.crop.equals(id)) return JobOperations.empty("Ekim tercihi değişti.");
            if(stack.getItem() instanceof BlockItem block && block.getBlock() instanceof net.minecraft.world.level.block.StemBlock
                    && beds.roomFor(p)==null) return JobOperations.empty("Meyve için sapın yanında boş yer gerekli.");
            if(FarmSeeds.isCustom(id)) {
                if(!FarmSeeds.canPlant(l,p,v,stack) || !FarmSeeds.place(l,p,v,stack)) return JobOperations.empty("Tohum için ekim yeri değişti.");
            } else if(!plantable(l,p) || !ground.is(Blocks.FARMLAND) || !(stack.getItem() instanceof BlockItem block)
                    || !l.setBlockAndUpdate(p,block.getBlock().defaultBlockState())) return JobOperations.empty("Ekim yapılamadı.");
            if(ground.is(Blocks.FARMLAND)) s.fieldBeds.planted(l,p,plan.seed);
            c.removeItem(i,1);c.setChanged();
            return new JobOperations.WorkResult(List.of(),"Tohumu ekti.");
        }
        if(!plantable(l,p)) return JobOperations.empty("Ekim yeri değişti.");
        if(plan.task==Task.PLOW && soil(ground) && watered(l,g) && l.setBlockAndUpdate(g,Blocks.FARMLAND.defaultBlockState())) {
            WorkerEquipment.wear(l,v,"hoe");return new JobOperations.WorkResult(List.of(),"Sulanan toprağı çapaladı.");
        }
        if(plan.task==Task.REPLACE_STONE && rock(ground)) {
            int i=slot(c,Items.DIRT);if(i<0) return JobOperations.empty("Sandıkta toprak gerekli.");
            ItemStack pick=WorkerEquipment.tool(l,v,"pickaxe");
            if(!watered(l,g) || !pick.isCorrectToolForDrops(ground)) return JobOperations.empty("Zemin veya kazma yeniden kontrol ediliyor.");
            drops.addAll(Block.getDrops(ground,l,g,null,v,pick));
            if(!l.setBlockAndUpdate(g,Blocks.DIRT.defaultBlockState())) return JobOperations.empty("Zemin değiştirilemedi.");
            l.levelEvent(2001,g,Block.getId(ground));
            c.removeItem(i,1);c.setChanged();WorkerEquipment.wear(l,v,"pickaxe");
            return new JobOperations.WorkResult(drops,"Taşı kazıp yerine toprak koydu.");
        }
        if((plan.task==Task.IRRIGATE || plan.task==Task.CHANNEL) && !l.dimensionType().ultraWarm() && trenchSafe(l,g)
                && (soil(ground)||rock(ground)||ground.is(Blocks.FARMLAND))) {
            boolean pour=plan.task==Task.IRRIGATE;
            if(!pour && Direction.Plane.HORIZONTAL.stream().noneMatch(dir->pond(l,g.relative(dir)) && l.getFluidState(g.relative(dir)).getAmount()>1))
                return JobOperations.empty("Kanala akacak su gerekli.");
            boolean carried=WorkerEquipment.tool(l,v,"bucket").is(Items.WATER_BUCKET);
            int supply=slot(c,Items.WATER_BUCKET);
            if(pour && !carried && supply<0) return JobOperations.empty("Sulama suyu gerekli.");
            drops.addAll(Block.getDrops(ground,l,g,null,v,WorkerEquipment.tool(l,v,rock(ground)?"pickaxe":"hoe")));
            if(!l.setBlockAndUpdate(g,pour?Blocks.WATER.defaultBlockState():Blocks.AIR.defaultBlockState())) return JobOperations.empty("Kanal açılamadı.");
            if(pour) {
                if(carried) WorkerEquipment.waterBucket(l,v,false);
                else {c.removeItem(supply,1);c.setChanged();drops.add(new ItemStack(Items.BUCKET));}
            }
            WorkerEquipment.wear(l,v,rock(ground)?"pickaxe":"hoe");
            return new JobOperations.WorkResult(drops,"Sulama kanalını hazırladı.");
        }
        return JobOperations.empty("Tarla yeniden kontrol ediliyor.");
    }
}
