package tr.belediye.work;

import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import tr.belediye.core.WorkerEquipment;

/** Seed recognition and native planting/harvest interactions shared by all farm sizes. */
final class FarmSeeds {
    private static final Map<Item,String> ids=new IdentityHashMap<>();
    private static final Map<Block,Optional<IntegerProperty>> ageProperties=new IdentityHashMap<>();
    private static final GameProfile FARMHAND=new GameProfile(UUID.fromString("fcda3c24-6f97-4c5c-81ca-2b5696e886c2"),"BelediyeFarm");
    private static final TagKey<Block> CROPS=blockTag("crops");
    private static final TagKey<Block> DEVELOPING=blockTag("developing_crops");
    private static final TagKey<Block> WET_CROPS=blockTag("water_crops");
    private static final TagKey<Block> HARVEST_TOPS=blockTag("harvest_tops");
    private record Attempt(Item item, BlockPos pos) {}
    private static final Map<Villager,Map<Attempt,Long>> rejected=new WeakHashMap<>();
    /** A custom seed can place a block unrelated to its registry name or to the vanilla crop classes. */
    private static final class PlantedTypes extends SavedData {
        final Set<Block> blocks=java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        static PlantedTypes get(ServerLevel level) {
            return level.getDataStorage().computeIfAbsent(PlantedTypes::load,PlantedTypes::new,"belediye_ekili_turler");
        }
        static PlantedTypes load(CompoundTag data) {
            var types=new PlantedTypes();
            for(Tag element:data.getList("Blocks",Tag.TAG_STRING)) {
                ResourceLocation id=ResourceLocation.tryParse(element.getAsString());
                if(id!=null) BuiltInRegistries.BLOCK.getOptional(id).ifPresent(types.blocks::add);
            }
            return types;
        }
        @Override public CompoundTag save(CompoundTag data) {
            var list=new ListTag();
            for(Block block:blocks) list.add(StringTag.valueOf(BuiltInRegistries.BLOCK.getKey(block).toString()));
            data.put("Blocks",list);return data;
        }
    }

    private FarmSeeds() {}
    private static TagKey<Block> blockTag(String path) {return TagKey.create(Registries.BLOCK,new ResourceLocation("belediye",path));}
    static void register() {
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((s,r,ok)->{ids.clear();rejected.clear();});
        ServerLifecycleEvents.SERVER_STOPPED.register(s->{ids.clear();rejected.clear();ageProperties.clear();});
    }
    static String cropId(ItemStack stack) {
        if(stack.isEmpty()) return "";
        return ids.computeIfAbsent(stack.getItem(),FarmSeeds::identify);
    }
    private static String identify(Item item) {
        if(item==Items.WHEAT_SEEDS) return "wheat";
        if(item==Items.CARROT) return "carrot";
        if(item==Items.POTATO) return "potato";
        if(item==Items.BEETROOT_SEEDS) return "beetroot";
        if(item==Items.PUMPKIN_SEEDS) return "pumpkin";
        if(item==Items.MELON_SEEDS) return "melon";
        var key=BuiltInRegistries.ITEM.getKey(item);
        boolean tagged=item.builtInRegistryHolder().tags().anyMatch(t->{
            var loc=t.location();
            if(loc.getNamespace().equals("belediye") && loc.getPath().equals("plantable_seeds")) return true;
            return (loc.getNamespace().equals("c") || loc.getNamespace().equals("forge") || loc.getNamespace().equals(key.getNamespace()))
                    && (loc.getPath().equals("seeds") || loc.getPath().equals("plantable_seeds") || loc.getPath().startsWith("seeds/"));
        });
        if(tagged) return key.toString();
        if(item instanceof BlockItem bi && cropBlock(bi.getBlock().defaultBlockState())) return key.toString();
        // Some mods publish neither a common seed tag nor a CropBlock. Their item still controls
        // planting at commit time; non-planting items must never consume stock on a failed attempt.
        String name=key.getPath();
        if(name.endsWith("_seeds") || name.endsWith("_seed") || name.startsWith("seeds/")) {
            if(!(item instanceof BlockItem bi) || bi.getBlock() instanceof BushBlock || age(bi.getBlock().defaultBlockState())!=null)
                return key.toString();
        }
        return "";
    }
    static boolean isCustom(String id) {
        if(id==null || !id.contains(":")) return false;
        var key=ResourceLocation.tryParse(id);
        return key!=null && BuiltInRegistries.ITEM.getOptional(key).map(item->id.equals(cropId(item.getDefaultInstance()))).orElse(false);
    }
    private static IntegerProperty age(BlockState state) {
        return ageProperties.computeIfAbsent(state.getBlock(),block->{
            var props=block.getStateDefinition();
            for(String key:List.of("age","growth","growth_stage","maturity","stage"))
                if(props.getProperty(key) instanceof IntegerProperty i) return Optional.of(i);
            return Optional.empty();
        }).orElse(null);
    }
    private static boolean cropBlock(BlockState state) {
        var b=state.getBlock();
        return b instanceof CropBlock || b instanceof StemBlock || b instanceof AttachedStemBlock || state.is(CROPS)
                || state.is(BlockTags.CROPS) || (b instanceof BushBlock && !(b instanceof SaplingBlock) && age(state)!=null);
    }
    static boolean isCrop(ServerLevel level,BlockPos pos,BlockState state) {
        if(state.is(Blocks.WHEAT) || state.is(Blocks.CARROTS) || state.is(Blocks.POTATOES) || state.is(Blocks.BEETROOTS)
                || state.is(Blocks.PUMPKIN_STEM) || state.is(Blocks.MELON_STEM)) return false;
        return cropBlock(state) || age(state)!=null && PlantedTypes.get(level).blocks.contains(state.getBlock());
    }
    static boolean prefersFarmland(ItemStack seed) {
        if(!(seed.getItem() instanceof BlockItem bi)) return false;
        var state=bi.getBlock().defaultBlockState();
        return (bi.getBlock() instanceof CropBlock || bi.getBlock() instanceof StemBlock || state.is(BlockTags.MAINTAINS_FARMLAND)
                || bi.getBlock() instanceof BushBlock && age(state)!=null)
                && !state.is(WET_CROPS) && !(bi.getBlock() instanceof NetherWartBlock) && !(bi.getBlock() instanceof SweetBerryBushBlock);
    }
    private static FakePlayer actor(ServerLevel level,Villager v) {
        var actor=FakePlayer.get(level,FARMHAND);
        if(actor.getX()!=v.getX() || actor.getY()!=v.getY() || actor.getZ()!=v.getZ()
                || actor.getYRot()!=v.getYRot() || actor.getXRot()!=v.getXRot())
            actor.moveTo(v.getX(),v.getY(),v.getZ(),v.getYRot(),v.getXRot());
        return actor;
    }
    private static BlockHitResult soilHit(BlockPos p) {return new BlockHitResult(Vec3.atBottomCenterOf(p),Direction.UP,p.below(),false);}
    static boolean canPlant(ServerLevel level,BlockPos p,Villager v,ItemStack seed) {
        if(seed.isEmpty() || !level.hasChunkAt(p) || level.isOutsideBuildHeight(p)) return false;
        var old=level.getBlockState(p);
        if(!old.isAir() && !old.is(Blocks.WATER)) return false;
        var failures=rejected.get(v);
        if(failures!=null && failures.getOrDefault(new Attempt(seed.getItem(),p),0L)>level.getGameTime()) return false;
        if(seed.getItem() instanceof BlockItem bi) {
            var base=bi.getBlock().defaultBlockState();
            if(base.is(WET_CROPS) && (!old.is(Blocks.WATER) || !old.getFluidState().isSource())) return false;
            if(!base.is(WET_CROPS) && old.is(Blocks.WATER) && base.getFluidState().getType()!=Fluids.WATER
                    && !base.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED)) return false;
            var placement=new BlockPlaceContext(actor(level,v),InteractionHand.MAIN_HAND,seed,soilHit(p));
            if(!p.equals(placement.getClickedPos())) return false;
            var state=bi.getBlock().getStateForPlacement(placement);
            return state!=null && state.canSurvive(level,p);
        }
        // A seed with its own useOn has no placement preview. Its own item code decides at planting time.
        return !cropId(seed).isEmpty() && (level.getBlockState(p.below()).isFaceSturdy(level,p.below(),Direction.UP)
                || level.getBlockState(p.below()).is(Blocks.FARMLAND));
    }
    static boolean place(ServerLevel level,BlockPos p,Villager v,ItemStack seed) {
        if(!canPlant(level,p,v,seed)) return false;
        var actor=actor(level,v);
        ItemStack one=seed.copyWithCount(1);
        BlockState before=level.getBlockState(p);
        actor.setItemInHand(InteractionHand.MAIN_HAND,one);
        try {
            // Give custom items the player's original click on the soil. BlockItem calculates its
            // own placement position; handing a custom seed that position would offset it twice.
            one.useOn(new UseOnContext(actor,InteractionHand.MAIN_HAND,soilHit(p)));
            var after=level.getBlockState(p);
            if(after.getBlock()!=before.getBlock() && !after.isAir() && !after.is(Blocks.WATER)) {
                if(!cropBlock(after) && age(after)!=null) {
                    var types=PlantedTypes.get(level);
                    if(types.blocks.add(after.getBlock())) types.setDirty();
                }
                return true;
            }
            var failures=rejected.computeIfAbsent(v,k->new java.util.HashMap<>());
            long now=level.getGameTime();
            failures.values().removeIf(expiry->expiry<=now);
            failures.put(new Attempt(seed.getItem(),p.immutable()),now+200);
            return false;
        } finally {actor.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);}
    }
    static boolean harvestable(ServerLevel level,BlockPos p,BlockState s) {
        if(s.is(DEVELOPING)) {
            BlockState top=level.getBlockState(p.above());
            return top.is(HARVEST_TOPS) && mature(top);
        }
        if(!isCrop(level,p,s) || s.getBlock() instanceof StemBlock || s.getBlock() instanceof AttachedStemBlock) return false;
        return mature(s);
    }
    static boolean harvestTop(BlockState state) { return state.is(HARVEST_TOPS); }
    static boolean harvestTopInPlot(ServerLevel level,FarmPlot plot,BlockPos root,BlockState state) {
        if(!state.is(DEVELOPING)) return false;
        BlockPos head=root.above();
        BlockState top=level.getBlockState(head);
        return plot.contains(head) && top.is(HARVEST_TOPS) && isCrop(level,head,top) && harvestable(level,head,top);
    }
    private static boolean mature(BlockState s) {
        if(s.getBlock() instanceof CropBlock crop) return crop.isMaxAge(s);
        IntegerProperty age=age(s);
        return age!=null && s.getValue(age).equals(java.util.Collections.max(age.getPossibleValues()));
    }
    static JobOperations.WorkResult harvest(ServerLevel level,BlockPos p,Villager v,BlockState s,String selected) {
        if(!level.getBlockState(p).equals(s) || !harvestable(level,p,s)) return JobOperations.empty("Ekin hasada hazır değil.");
        if(s.is(DEVELOPING)) {p=p.above();s=level.getBlockState(p);}
        var actor=actor(level,v);
        var box=new AABB(p).inflate(1);
        Set<ItemEntity> existing=new HashSet<>(level.getEntitiesOfClass(ItemEntity.class,box));
        var drops=new ArrayList<ItemStack>();
        // Perennial crops can implement a native right-click harvest that keeps their roots or vine.
        try {
            s.use(level,actor,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(p),Direction.UP,p,false));
            for(ItemEntity item:level.getEntitiesOfClass(ItemEntity.class,box)) {
                if(!existing.contains(item) && item.isAlive()) {drops.add(item.getItem().copy());item.discard();}
            }
            var inventory=actor.getInventory();
            for(int i=0;i<inventory.getContainerSize();i++) if(!inventory.getItem(i).isEmpty()) drops.add(inventory.removeItemNoUpdate(i));
        } finally {actor.getInventory().clearContent();}
        if(drops.isEmpty() && level.getBlockState(p).equals(s)) {
            var seed=s.getBlock().getCloneItemStack(level,p,s);
            drops.addAll(Block.getDrops(s,level,p,null,v,WorkerEquipment.tool(level,v,"hoe")));
            if(!level.destroyBlock(p,false,v)) return JobOperations.empty("Ekin hasadı ertelendi.");
            if(!s.is(HARVEST_TOPS) && !seed.isEmpty() && (selected.equals("auto") || selected.equals(cropId(seed)))) {
                for(var stack:drops) if(stack.is(seed.getItem()) && place(level,p,v,stack)) {stack.shrink(1);break;}
                drops.removeIf(ItemStack::isEmpty);
            }
        }
        WorkerEquipment.wear(level,v,"hoe");
        return new JobOperations.WorkResult(drops,"Olgun ekini hasat etti.");
    }
}
