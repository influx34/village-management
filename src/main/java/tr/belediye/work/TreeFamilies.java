package tr.belediye.work;

import java.util.HashMap;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.TreeConfiguration;
import net.minecraft.world.level.levelgen.feature.stateproviders.SimpleStateProvider;

/** Read declared tree families from the world's feature registry. Conventional names cover custom generators. */
public final class TreeFamilies {
    private static final Map<MinecraftServer,TreeFamilies> catalogs=Collections.synchronizedMap(new WeakHashMap<>());
    private final Map<Block,Set<Block>> foliage=new HashMap<>();

    record Space(int radius,int height,int group) {
        Space max(Space other) {
            return new Space(Math.max(radius,other.radius),Math.max(height,other.height),Math.max(group,other.group));
        }
    }
    private int widest=8;
    static int largestRadius(ServerLevel level) {return Math.max(catalog(level).widest,TreeOrigins.get(level).largestRadius);}
    private final Map<Block,Space> declared=new HashMap<>();
    private final Set<Block> inspected=new HashSet<>();
    private Space resolve(ServerLevel level,Block plant) {
        if(plant instanceof tr.belediye.mixin.SaplingGrowerAccess access && inspected.add(plant)) {
            var registry=level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE);
            var grower=access.belediye$grower();
            var random=RandomSource.create(51);
            var seen=new HashSet<net.minecraft.resources.ResourceKey<?>>();
            for(int i=0;i<32;i++) {
                boolean mega=i%2==1 && grower instanceof tr.belediye.mixin.MegaTreeFeatureAccess;
                var key=mega?((tr.belediye.mixin.MegaTreeFeatureAccess)grower).belediye$mega(random)
                        :((tr.belediye.mixin.TreeFeatureAccess)grower).belediye$feature(random,i%4<2);
                if(key==null || !seen.add(key)) continue;
                var feature=registry.get(key);
                if(feature!=null && feature.config() instanceof TreeConfiguration tree)
                    declared.merge(plant,dimensions(tree,random,mega?2:1),Space::max);
            }
            var size=declared.get(plant);
            if(size!=null) widest=Math.max(widest,size.radius());
        }
        return declared.get(plant);
    }
    private static Space dimensions(TreeConfiguration tree,RandomSource random,int side) {
        int height=1,radius=2;
        for(int i=0;i<32;i++) {
            int h=tree.trunkPlacer.getTreeHeight(random);
            height=Math.max(height,h+3);
            radius=Math.max(radius,tree.foliagePlacer.foliageRadius(random,h)+2);
            for(int y=0;y<=h;y++) radius=Math.max(radius,tree.minimumSize.getSizeAtHeight(h,y));
        }
        return new Space(radius,height,side);
    }
    static boolean knownSpace(ServerLevel level,Block plant) {return catalog(level).resolve(level,plant)!=null || TreeOrigins.get(level).measured.containsKey(plant);}
    static Space space(ServerLevel level,Block sapling) {
        var data=TreeOrigins.get(level);
        Space base=catalog(level).resolve(level,sapling);
        var observed=data.measured.get(sapling);
        if(base==null) return observed!=null?observed:new Space(8,32,1);
        return observed==null?base:base.max(observed);
    }
    private TreeFamilies(ServerLevel level) {
        var random=RandomSource.create(0);
        for(var feature:level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE)) {
            if(feature.feature()!=Feature.TREE || !(feature.config() instanceof TreeConfiguration tree)
                    || !(tree.trunkProvider instanceof SimpleStateProvider trunk)
                    || !(tree.foliageProvider instanceof SimpleStateProvider leaves)) continue;
            Block wood=trunk.getState(random,BlockPos.ZERO).getBlock();
            Block plant=sapling(wood);
            if(plant!=null) declared.merge(plant,dimensions(tree,random,1),Space::max);
            foliage.computeIfAbsent(wood,key->new HashSet<>()).add(leaves.getState(random,BlockPos.ZERO).getBlock());
        }
        allow(Blocks.OAK_SAPLING,5,14,1);
        allow(Blocks.BIRCH_SAPLING,3,11,1);
        allow(Blocks.JUNGLE_SAPLING,8,34,2);
        allow(Blocks.SPRUCE_SAPLING,5,34,2);
        allow(Blocks.DARK_OAK_SAPLING,5,12,2);
        allow(Blocks.ACACIA_SAPLING,6,14,1);
        allow(Blocks.CHERRY_SAPLING,7,14,1);
        allow(Blocks.MANGROVE_PROPAGULE,7,18,1);
        for(var space:declared.values()) widest=Math.max(widest,space.radius());
    }
    private void allow(Block plant,int r,int h,int group) {
        declared.merge(plant,new Space(r,h,group),Space::max);
    }
    private static TreeFamilies catalog(ServerLevel level) {
        return catalogs.computeIfAbsent(level.getServer(),server->new TreeFamilies(level));
    }
    private static String familyPath(String path,String kind) {
        if(path.endsWith("_"+kind)) return path.substring(0,path.length()-kind.length()-1);
        if(path.startsWith(kind+"_")) return path.substring(kind.length()+1);
        return "";
    }
    private static String trunkFamily(String path) {
        String family=familyPath(path,"log");
        return family.isEmpty()?familyPath(path,"stem"):family;
    }
    public static boolean log(ServerLevel level,BlockState state) {
        if(state.hasBlockEntity()) return false;
        if(state.is(BlockTags.OVERWORLD_NATURAL_LOGS)) return true;
        ResourceLocation id=BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if(id.getNamespace().equals("minecraft")) return false;
        if(catalog(level).foliage.containsKey(state.getBlock())) return true;
        String path=id.getPath();
        if(path.startsWith("stripped_") || path.endsWith("_wood") || path.endsWith("_hyphae")) return false;
        return state.is(BlockTags.LOGS) || state.hasProperty(RotatedPillarBlock.AXIS) && !trunkFamily(path).isEmpty();
    }
    static boolean matchingLeaf(ServerLevel level,Block log,Block leaf) {
        if(catalog(level).foliage.getOrDefault(log,Set.of()).contains(leaf)) return true;
        var wood=BuiltInRegistries.BLOCK.getKey(log);
        var crown=BuiltInRegistries.BLOCK.getKey(leaf);
        String family=trunkFamily(wood.getPath());
        return !family.isEmpty() && wood.getNamespace().equals(crown.getNamespace()) && family.equals(familyPath(crown.getPath(),"leaves"));
    }
    static Block sapling(Block wood) {
        var id=BuiltInRegistries.BLOCK.getKey(wood);
        String family=trunkFamily(id.getPath());
        if(family.isEmpty()) return null;
        for(String path:new String[]{family+"_sapling","sapling_"+family}) {
            var plant=BuiltInRegistries.BLOCK.getOptional(new ResourceLocation(id.getNamespace(),path)).orElse(null);
            if(plant!=null && plant.asItem() instanceof BlockItem && (plant instanceof SaplingBlock || plant.asItem().builtInRegistryHolder().is(ItemTags.SAPLINGS))) return plant;
        }
        return null;
    }
}
