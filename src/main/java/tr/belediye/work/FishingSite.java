package tr.belediye.work;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;

/** Searches loaded section palettes, then checks actual paths to dry banks in distance order. */
final class FishingSite {
    private static final int LOCAL_RANGE=64;
    // Allow a full walk and stall timeout at the next bank before retrying the first.
    private static final int BLOCKED_BANK_TICKS=20*80;
    static final int FISHING_RANGE=260;
    private record Bank(BlockPos target, BlockPos shore, BlockPos feet, BlockPos from, long checkedAt, boolean fishing,FishingRoute route) {}
    private static final Map<Villager,Bank> banks=new WeakHashMap<>();
    private static final Map<Villager,Map<BlockPos,Long>> blockedBanks=new WeakHashMap<>();
    static boolean water(ServerLevel level, BlockPos pos) {
        return level.hasChunkAt(pos) && level.getBlockState(pos).is(Blocks.WATER)
                && level.getFluidState(pos).isSource() && level.isEmptyBlock(pos.above());
    }
    static boolean stand(ServerLevel level, BlockPos feet) {
        return level.hasChunkAt(feet) && level.getBlockState(feet.below()).isFaceSturdy(level,feet.below(),Direction.UP)
                && !level.getBlockCollisions(null,new net.minecraft.world.phys.AABB(feet.getX()+.2,feet.getY(),feet.getZ()+.2,
                feet.getX()+.8,feet.getY()+1.95,feet.getZ()+.8)).iterator().hasNext() && level.getFluidState(feet).isEmpty()
                && level.getFluidState(feet.above()).isEmpty();
    }
    static List<BlockPos> nearbyFeet(ServerLevel level, BlockPos p, Villager v) {
        return nearbyFeet(level,p,v,-2,1);
    }
    private static List<BlockPos> nearbyFeet(ServerLevel level,BlockPos p,Villager v,int minHeight,int maxHeight) {
        List<BlockPos> points=new ArrayList<>();
        for (Direction d:Direction.Plane.HORIZONTAL) for (int y=minHeight;y<=maxHeight;y++) {
            BlockPos f=p.relative(d).above(y);
            if (stand(level,f)) points.add(f);
        }
        points.sort(Comparator.comparingDouble(v.blockPosition()::distSqr));
        return points;
    }
    static BlockPos standBeside(ServerLevel level,BlockPos p,Villager v,boolean testPath) {
        for (BlockPos feet:nearbyFeet(level,p,v)) if (!testPath || reachable(v,feet)) return feet;
        return null;
    }
    static boolean reachable(Villager v,BlockPos feet) {
        if (v.blockPosition().equals(feet)) return true;
        var path=v.getNavigation().createPath(feet,0,LOCAL_RANGE+4);
        return path!=null && path.canReach();
    }
    static BlockPos approach(ServerLevel level,Villager v,BlockPos target) {
        Bank b=banks.get(v);
        return b!=null && !b.fishing && b.target.equals(target) ? b.feet : target;
    }
    static boolean openWater(ServerLevel level,BlockPos target) {
        return FishingWater.open(level,target);
    }
    static boolean safeBank(ServerLevel level,BlockPos feet) {
        if(!stand(level,feet)) return false;
        for(int dy=-1;dy<=1;dy++) {
            var state=level.getBlockState(feet.above(dy));
            if(state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.CACTUS) || state.is(Blocks.POWDER_SNOW)
                    || state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.WITHER_ROSE)
                    || state.is(net.minecraft.tags.BlockTags.FIRE)
                    || net.minecraft.world.level.block.CampfireBlock.isLitCampfire(state)) return false;
        }
        return true;
    }
    static BlockPos fishingBank(ServerLevel level,Villager v,BlockPos cast) {
        Bank b=banks.get(v);
        if(b==null || !b.fishing || !b.target.equals(cast) || !b.from.equals(origin(level,v,true)) || !safeBank(level,b.feet)
                || !openWater(level,cast) || !FishingWater.connected(level,b.shore,cast)) return null;
        Vec3 eye=Vec3.atBottomCenterOf(b.feet).add(0,v.getEyeHeight(),0);
        // Villagers often stop off-centre. The actual cast can be blocked even when a ray
        // from the block centre is clear; standing on that same block again won't fix it.
        if(v.blockPosition().equals(b.feet) && !FishingWater.visible(level,v,v.getEyePosition(),cast)) return null;
        return FishingWater.visible(level,v,eye,cast)?b.feet:null;
    }
    static boolean readyToCast(ServerLevel level,Villager v,BlockPos cast) {
        BlockPos feet=fishingBank(level,v,cast);
        return feet!=null && atBank(level,v,cast,feet);
    }
    static boolean atBank(ServerLevel level,Villager v,BlockPos cast,BlockPos feet) {
        return v.blockPosition().equals(feet) && FishingWater.visible(level,v,v.getEyePosition(),cast);
    }
    static BlockPos nextFishingStep(Villager v,BlockPos feet) {
        Bank bank=banks.get(v);
        return bank!=null && bank.feet.equals(feet) && bank.route!=null?bank.route.next(v):feet;
    }
    private static BlockPos origin(ServerLevel level,Villager v,boolean fishing) {
        if(!fishing) return v.blockPosition();
        var depots=PersonalDepots.assignedPositions(level,v);
        return depots.isEmpty()?v.blockPosition():depots.get(0);
    }
    static void startSurvey(ServerLevel level,Villager v) {
        // Anchor the first search when the shift begins, before the villager's idle AI can wander.
        banks.remove(v);
        blockedBanks.remove(v);
        searches.put(v,new Search(level,origin(level,v,true),true));
    }
    static boolean searching(Villager v) {
        Search search=searches.get(v);
        return search!=null && search.fishing && search.pending();
    }
    static BlockPos nearest(ServerLevel level,Villager v) {
        return nearest(level,v,p->true,true);
    }
    static BlockPos nearest(ServerLevel level,Villager v,Predicate<BlockPos> accepted) {
        return nearest(level,v,accepted,false);
    }
    private static BlockPos nearest(ServerLevel level,Villager v,Predicate<BlockPos> accepted,boolean fishing) {
        BlockPos origin=origin(level,v,fishing);
        Bank cached=banks.get(v);
        if (cached!=null && cached.fishing==fishing && (fishing?cached.from.equals(origin):cached.from.distSqr(origin)<=1)
                && (level.getGameTime()-cached.checkedAt<100 || fishing && v.blockPosition().equals(cached.feet))
                && accepted.test(cached.target) && (fishing?origin.distSqr(cached.target)<=FISHING_RANGE*FISHING_RANGE && fishingBank(level,v,cached.target)!=null:
                water(level,cached.target) && stand(level,cached.feet))) return cached.target;
        banks.remove(v);
        Search search=searches.get(v);
        long now=level.getGameTime();
        var blocked=fishing?blockedBanks.get(v):null;
        if(blocked!=null) blocked.values().removeIf(expiry->expiry<=now);
        if(search==null || search.fishing!=fishing || search.origin.distSqr(origin)>(fishing?0:16) || now>=search.expires) {
            search=new Search(level,origin,fishing);
            searches.put(v,search);
        }
        FishingWater casts=fishing?new FishingWater(level):null;
        int sections=0, paths=0, edges=0,columns=0;
        while(search.pending()) {
            Section next=search.sections.peek();
            Column column=search.columns.peek();
            double edgeDistance=search.edges.isEmpty()?Double.POSITIVE_INFINITY:search.edges.peek().distSqr(search.origin);
            if(column!=null && column.lowerBound<=edgeDistance && (next==null || column.lowerBound<=next.lowerBound)) {
                if(++columns>48) return null;
                search.columns.remove();
                search.readColumn(level,column.x,column.z);
                search.queueColumn(column.x-1,column.z);search.queueColumn(column.x+1,column.z);
                search.queueColumn(column.x,column.z-1);search.queueColumn(column.x,column.z+1);
                continue;
            }
            if(next!=null && (search.edges.isEmpty() || next.lowerBound<=search.edges.peek().distSqr(search.origin))) {
                if(++sections>16) return null;
                search.sections.remove();
                scan(level,search,next);
                continue;
            }
            if(++edges>(fishing?16:128)) return null;
            var candidates=search.edges;
            if(candidates.isEmpty()) {
                for(var queue:search.fallback) if(!queue.isEmpty()) {candidates=queue;break;}
            }
            BlockPos p=candidates.remove();
            if(!(fishing?FishingWater.surface(level,p):water(level,p)) || !accepted.test(p)) continue;
            // A bank can be above or below the water. fromBank checks the actual cast length and line of sight.
            var banksByDistance=fishing?nearbyFeet(level,p,v,-FishingWater.CAST_RANGE,FishingWater.CAST_RANGE):nearbyFeet(level,p,v);
            for(BlockPos feet:banksByDistance) {
                if(fishing && (feet.distSqr(origin)>search.range*search.range || !safeBank(level,feet))) continue;
                if(search.missed.contains(feet) || blocked!=null && blocked.containsKey(feet)) continue;
                BlockPos target=fishing?casts.fromBank(feet,p,v,search.origin,search.range):p;
                if(target==null) continue;
                boolean distant=fishing && feet.distSqr(v.blockPosition())>48*48;
                paths+=distant?12:1;
                if(paths>12) {candidates.add(p);return null;}
                FishingRoute route=fishing?FishingRoute.plan(level,v,Set.of(feet)):null;
                if(fishing?route==null:!reachable(v,feet)) {search.missed.add(feet);continue;}
                banks.put(v,new Bank(target,p,feet,origin,now,fishing,route));
                searches.remove(v);
                return target;
            }
        }
        search.expires=Math.min(search.expires,now+200);
        return null;
    }

    private record Section(int x,int y,int z,double lowerBound) {}
    private record Column(int x,int z,double lowerBound) {}
    private static final Map<Villager,Search> searches=new WeakHashMap<>();
    private static final class Search {
        final BlockPos origin;
        final PriorityQueue<Section> sections=new PriorityQueue<>(Comparator.comparingDouble(Section::lowerBound));
        final PriorityQueue<Column> columns=new PriorityQueue<>(Comparator.comparingDouble(Column::lowerBound));
        final Set<Long> visitedColumns=new HashSet<>();
        final PriorityQueue<BlockPos> edges;
        final List<PriorityQueue<BlockPos>> fallback=new ArrayList<>();
        final Map<BlockPos,Boolean> broadWater=new java.util.HashMap<>();
        final Set<BlockPos> missed=new HashSet<>();
        final boolean fishing;
        final int range;
        long expires;
        Search(ServerLevel level,BlockPos origin,boolean fishing) {
            this.origin=origin;
            this.fishing=fishing;
            range=fishing?FISHING_RANGE:LOCAL_RANGE;
            expires=Long.MAX_VALUE; // An inaccessible nearby bank must not restart a long search from the beginning.
            edges=new PriorityQueue<>(Comparator.comparingDouble(origin::distSqr));
            if(fishing) {
                for(int i=0;i<3;i++) fallback.add(new PriorityQueue<>(Comparator.comparingDouble(origin::distSqr)));
                queueColumn(origin.getX()>>4,origin.getZ()>>4);
            } else for(int x=(origin.getX()-range)>>4;x<=(origin.getX()+range)>>4;x++)
                for(int z=(origin.getZ()-range)>>4;z<=(origin.getZ()+range)>>4;z++) readColumn(level,x,z);
        }
        boolean pending() {return !columns.isEmpty() || !sections.isEmpty() || !edges.isEmpty() || fallback.stream().anyMatch(q->!q.isEmpty());}
        void queueColumn(int x,int z) {
            int bound=gap(origin.getX(),x)+gap(origin.getZ(),z);
            if(bound<=range*range && visitedColumns.add(ChunkPos.asLong(x,z))) columns.add(new Column(x,z,bound));
        }
        void readColumn(ServerLevel level,int x,int z) {
            LevelChunk chunk=level.getChunkSource().getChunkNow(x,z);
            if(chunk==null) return;
            int horizontal=gap(origin.getX(),x)+gap(origin.getZ(),z);
            int start=Math.max(level.getMinSection(),(origin.getY()-range)>>4);
            int end=Math.min(level.getMaxSection()-1,(origin.getY()+range)>>4);
            for(int y=start;y<=end;y++) {
                double bound=horizontal+gap(origin.getY(),y);
                if(bound>range*range) continue;
                LevelChunkSection sec=chunk.getSection(level.getSectionIndexFromSectionY(y));
                if(!sec.hasOnlyAir() && sec.maybeHas(fishing?FishingWater::source:s->s.is(Blocks.WATER)))
                    sections.add(new Section(x,y,z,bound));
            }
        }
        private static int gap(int axis,int section) {
            int d=Math.max(0,Math.max((section<<4)-axis,axis-(section<<4)-15));
            return d*d;
        }
    }
    private static void scan(ServerLevel level, Search search, Section box) {
        LevelChunk chunk=level.getChunkSource().getChunkNow(box.x,box.z);
        if(chunk==null) return;
        LevelChunkSection section=chunk.getSection(level.getSectionIndexFromSectionY(box.y));
        for(int y=0;y<16;y++) for(int z=0;z<16;z++) for(int x=0;x<16;x++) {
            var state=section.getBlockState(x,y,z);
            if(search.fishing) {
                if(!FishingWater.source(state) || y<15 && !FishingWater.headroom(section.getBlockState(x,y+1,z))) continue;
            } else if(!state.is(Blocks.WATER) || y<15 && !section.getBlockState(x,y+1,z).isAir()) continue;
            BlockPos p=new BlockPos((box.x<<4)+x,(box.y<<4)+y,(box.z<<4)+z);
            if(search.origin.distSqr(p)>search.range*search.range || !(search.fishing?FishingWater.surface(level,p):water(level,p))) continue;
            for(Direction d:Direction.Plane.HORIZONTAL) {
                BlockPos next=p.relative(d);
                if(level.hasChunkAt(next) && !(search.fishing?FishingWater.surface(level,next):level.getBlockState(next).is(Blocks.WATER))) {
                    int tier=search.fishing?waterTier(level,p,search.broadWater):0;
                    (tier==0?search.edges:search.fallback.get(tier-1)).add(p);break;
                }
            }
        }
    }
    // Minecraft tags ocean and river biomes. Estimate lake size from contiguous surface
    // cells so a small excavated pool inside an ocean biome stays a last resort.
    static int waterTier(ServerLevel level,BlockPos shore,Map<BlockPos,Boolean> sizes) {
        if(!broadSurface(level,shore,sizes)) return 3;
        boolean river=false;
        for(Direction direction:Direction.Plane.HORIZONTAL) {
            BlockPos water=shore;
            for(int i=0;i<=FishingWater.CAST_RANGE;i++,water=water.relative(direction)) {
                if(!FishingWater.surface(level,water)) break;
                var biome=level.getBiome(water);
                if(biome.is(net.minecraft.tags.BiomeTags.IS_OCEAN)) return 0;
                river|=biome.is(net.minecraft.tags.BiomeTags.IS_RIVER);
            }
        }
        return river?1:2;
    }
    private static boolean broadSurface(ServerLevel level,BlockPos shore,Map<BlockPos,Boolean> sizes) {
        Boolean known=sizes.get(shore);
        if(known!=null) return known;
        var seen=new HashSet<BlockPos>();
        var todo=new java.util.ArrayDeque<BlockPos>();
        seen.add(shore);todo.add(shore);
        boolean broad=false;
        while(!todo.isEmpty() && !broad) {
            for(Direction d:Direction.Plane.HORIZONTAL) {
                BlockPos next=todo.peek().relative(d);
                if(seen.contains(next) || !FishingWater.surface(level,next)) continue;
                seen.add(next);todo.add(next);
                if(seen.size()>=128 || Boolean.TRUE.equals(sizes.get(next))) {broad=true;break;}
            }
            todo.remove();
        }
        for(BlockPos p:seen) sizes.put(p,broad);
        return broad;
    }
    static void unreachable(ServerLevel level,Villager v) {
        Bank bank=banks.remove(v);
        if(bank==null)return;
        if(bank.fishing) {
            var blocked=blockedBanks.computeIfAbsent(v,unused->new java.util.HashMap<>());
            blocked.put(bank.feet,level.getGameTime()+BLOCKED_BANK_TICKS);
            if(bank.from.equals(origin(level,v,true)) && nearbyBank(level,v,bank,blocked)) return;
        }
        Search retry=new Search(level,origin(level,v,bank.fishing),bank.fishing);
        retry.missed.add(bank.feet);
        searches.put(v,retry);
    }
    // Keep the original lake/ocean preference. A fallen block or a bad approach usually
    // affects one casting spot, so try walking a few blocks along this shoreline first.
    private static boolean nearbyBank(ServerLevel level,Villager v,Bank old,Map<BlockPos,Long> blocked) {
        if(!FishingWater.surface(level,old.shore)) return false;
        var goals=new java.util.HashMap<BlockPos,Bank>();
        var casts=new FishingWater(level);
        long now=level.getGameTime();
        for(BlockPos p:BlockPos.betweenClosed(old.shore.offset(-4,0,-4),old.shore.offset(4,0,4))) {
            if(p.distSqr(old.from)>FISHING_RANGE*FISHING_RANGE || !FishingWater.connected(level,old.shore,p)) continue;
            for(Direction side:Direction.Plane.HORIZONTAL) {
                var beside=p.relative(side);
                if(FishingWater.surface(level,beside)) continue;
                for(int dy=-FishingWater.CAST_RANGE;dy<=FishingWater.CAST_RANGE;dy++) {
                    var feet=beside.above(dy);
                    if(goals.containsKey(feet) || blocked.getOrDefault(feet,0L)>now
                            || feet.distSqr(old.from)>FISHING_RANGE*FISHING_RANGE || !safeBank(level,feet)) continue;
                    var target=casts.fromBank(feet,p,v,old.from,FISHING_RANGE);
                    if(target!=null) goals.put(feet,new Bank(target,p.immutable(),feet,old.from,now,true,null));
                }
            }
        }
        if(goals.isEmpty()) return false;
        var route=FishingRoute.plan(level,v,goals.keySet());
        if(route==null) return false;
        var choice=goals.get(route.destination());
        if(choice==null) return false;
        banks.put(v,new Bank(choice.target,choice.shore,choice.feet,choice.from,now,true,route));
        searches.remove(v);
        return true;
    }
    private FishingSite() {}
}
