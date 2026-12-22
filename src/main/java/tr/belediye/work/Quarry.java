package tr.belediye.work;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.world.level.chunk.LevelChunk;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import tr.belediye.core.WorkerEquipment;

/** A quarry keeps one stair tread per layer, walking around the perimeter as it descends. */
final class Quarry {
    private record Site(BlockPos lo,BlockPos hi,BlockPos target,BlockPos stand,FishingRoute route) {}
    // A route can expire before a large layer has been searched. Remember the actual
    // faces tested on this layer, independently of movement and path retry timers.
    private static final class Cursor {
        final BlockPos lo,hi;
        final Item pick;
        final Set<BlockPos> tested=new HashSet<>();
        final java.util.LinkedHashSet<BlockPos> gaps=new java.util.LinkedHashSet<>();
        final java.util.NavigableSet<Integer> deferred=new java.util.TreeSet<>();
        BlockPos repair;
        int workSinceCheck;
        int lastCompleted=Integer.MAX_VALUE;
        int y;
        boolean skipped;
        Cursor(BlockPos lo,BlockPos hi,Item pick) {
            this.lo=lo; this.hi=hi; this.pick=pick;
            y=hi.getY();
        }
        void layer(int next) {
            if(y!=next) {
                tested.clear();
                gaps.clear();
                repair=null;
            }
            y=next;
        }
    }
    private record Climb(BlockPos column,int y,BlockPos exit,long until) {}
    private static final Map<Villager,Site> sites=new WeakHashMap<>();
    private static final Map<Villager,Cursor> cursors=new WeakHashMap<>();
    private static final Map<Villager,Climb> climbs=new WeakHashMap<>();
    static {
        ServerTickEvents.END_WORLD_TICK.register(level->{
            var it=climbs.entrySet().iterator();
            while(it.hasNext()) {
                var e=it.next();
                Villager v=e.getKey(); Climb c=e.getValue();
                if(v.level()!=level) continue;
                if (tr.belediye.ResidentConversation.paused(v)) continue;
                if(!v.isAlive() || v.isRemoved() || v.isSleeping() || (level.getGameTime()>c.until && v.onGround() && c.exit==null)
                        || !v.blockPosition().closerThan(c.column.atY(v.blockPosition().getY()),2.5)) { it.remove(); continue; }
                // Rise above the rim before moving sideways; below it the shaft wall blocks the step off.
                boolean atHeight=c.exit!=null ? v.getY()>=c.y-.001 : Math.abs(v.getY()-c.y)<.16;
                if(atHeight && (c.exit==null || settledOverLedge(level,v,c))) {
                    v.setDeltaMovement(Vec3.ZERO);
                    v.resetFallDistance();
                    it.remove(); continue;
                }
                BlockPos toward=atHeight && c.exit!=null ? c.exit : c.column;
                double dx=(toward.getX()+.5-v.getX())*.22;
                double dz=(toward.getZ()+.5-v.getZ())*.22;
                double dy=atHeight?Math.max(-.08,Math.min(.12,c.y+.02-v.getY())):v.getY()<c.y?.19:-.13;
                if(c.exit!=null && !FishingSite.safeBank(level,c.exit)
                        || !dryStep(level,v.getBoundingBox().expandTowards(dx,dy,dz))) {
                    it.remove();
                    v.setDeltaMovement(Vec3.ZERO);
                    v.resetFallDistance();
                    var shift=WorkData.get(level.getServer()).shifts.get(v.getUUID());
                    if(shift!=null) shaftBlocked(shift);
                    continue;
                }
                // A miner entering the shaft first slides over its lip, then lowers himself.
                v.getNavigation().stop();
                v.setDeltaMovement(Vec3.ZERO);
                v.resetFallDistance();
                v.move(MoverType.SELF,new Vec3(dx,dy,dz));
                v.resetFallDistance();
            }
        });
    }
    private static boolean dryStep(ServerLevel level,AABB box) {
        var inside=box.deflate(1.0e-6);
        for(var p:BlockPos.betweenClosed(BlockPos.containing(inside.minX,inside.minY,inside.minZ),
                BlockPos.containing(inside.maxX,inside.maxY,inside.maxZ))) {
            if(!level.hasChunkAt(p) || !level.getFluidState(p).isEmpty()) return false;
        }
        return true;
    }
    private static void shaftBlocked(WorkData.Shift s) {
        s.activity="blocked";
        s.stairNotice="Kuyu çıkışı güvenli değil. Kuru bir geçiş ve sağlam bir sahanlık arıyor.";
    }
    private static boolean settledOverLedge(ServerLevel level,Villager v,Climb climb) {
        BlockPos exit=climb.exit;
        return exit!=null && Math.abs(v.getX()-exit.getX()-.5)<.18 && Math.abs(v.getZ()-exit.getZ()-.5)<.18
                && FishingSite.safeBank(level,exit);
    }
    static BlockPos nearest(ServerLevel level,BlockPos lo,BlockPos hi,Villager v) {
        ItemStack tool=WorkerEquipment.tool(level,v);
        if(tool.isEmpty()) return null;
        ItemStack shovel=WorkerEquipment.tool(level,v,"shovel");
        WorkData data=WorkData.get(level.getServer());
        var shift=data.shifts.get(v.getUUID());
        var findings=shift==null?null:shift.oreFindings;
        if(findings!=null) findings.verify(level,data,tool);
        var unavailable=misses.computeIfAbsent(v,key->new HashMap<>());
        unavailable.values().removeIf(miss->miss.until<=level.getGameTime());
        List<Patch> chunks=new ArrayList<>();
        for(int x=lo.getX()>>4;x<=hi.getX()>>4;x++) for(int z=lo.getZ()>>4;z<=hi.getZ()>>4;z++) {
            LevelChunk chunk=level.getChunkSource().getChunkNow(x,z);
            if(chunk!=null) chunks.add(new Patch(chunk,Math.max(lo.getX(),x<<4),Math.min(hi.getX(),(x<<4)+15),
                    Math.max(lo.getZ(),z<<4),Math.min(hi.getZ(),(z<<4)+15)));
        }
        if(chunks.isEmpty()) return null;
        Cursor cursor=cursors.get(v);
        if(cursor==null || !cursor.lo.equals(lo) || !cursor.hi.equals(hi) || cursor.pick!=tool.getItem()) {
            if(cursor!=null) unavailable.clear();
            cursor=new Cursor(lo,hi,tool.getItem());
            cursors.put(v,cursor);
        }
        int top=cursor.y;
        int budget=8192;
        int noticeChecks=0;
        int fluidChecks=0;
        boolean assigned=shift!=null && lo.equals(shift.lo) && hi.equals(shift.hi);
        for(int sy=Math.min(level.getMaxSection()-1,top>>4);sy>=level.getMinSection();sy--) {
            int si=level.getSectionIndexFromSectionY(sy);
            List<Patch> patches=chunks.stream().filter(p->{
                var section=p.chunk.getSection(si);
                return !section.hasOnlyAir() && section.maybeHas(Quarry::natural);
            }).toList();
            if(patches.isEmpty()) continue;
            for(int y=Math.min(top,(sy<<4)+15);y>=(sy<<4);y--) {
                cursor.layer(y);
                if(budget<=0) return continueSearch(shift,y);
                budget-=(hi.getX()-lo.getX()+1)*(hi.getZ()-lo.getZ()+1);
                BlockPos tread=tread(lo,hi,y);
                List<BlockPos> candidates=new ArrayList<>();
                for(Patch p:patches) {
                    var section=p.chunk.getSection(si);
                    for(int x=p.minX;x<=p.maxX;x++) for(int z=p.minZ;z<=p.maxZ;z++) {
                        var state=section.getBlockState(x&15,y&15,z&15);
                        if(!natural(state)) continue;
                        BlockPos pos=new BlockPos(x,y,z);
                        if(pos.equals(tread) || cursor.tested.contains(pos)) continue;
                        if(QuarryStairs.protectedStep(level,v,pos)) {
                            cursor.deferred.add(y);
                            continue;
                        }
                        var miss=unavailable.get(pos);
                        if(miss!=null) {
                            if(miss.noSide) {cursor.skipped=true;cursor.deferred.add(y);}
                            continue;
                        }
                        // Buried rock is never a reachable work face. Read its neighbors from this chunk first.
                        if(!open(p.chunk.getBlockState(pos.above())) && !horizontalOpening(level,p.chunk,pos)) continue;
                        if(state.requiresCorrectToolForDrops() && !JobOperations.miningTool(tool,shovel,state).isCorrectToolForDrops(state)) {
                            if(findings!=null && OreTypes.contains(state) && findings.needsSample(state.getBlock(),pos)
                                    && noticeChecks<8 && eligible(level,pos,state,v,lo,hi)) {
                                noticeChecks++;
                                if(canSeeOre(level,v,pos) || FishingRoute.quarry(level,v,MiningFooting.sides(level,v,pos),lo,hi)!=null) {
                                    findings.record(state.getBlock(),pos);
                                    data.setDirty();
                                } else unavailable.put(pos,new Miss(level.getGameTime()+60,false));
                            }
                        } else candidates.add(pos);
                    }
                }
                if(!candidates.isEmpty() && assigned) {
                    if(!QuarryStairs.ready(level,v,shift,y)) {
                        if(shift.activity.equals("blocked")) cursors.remove(v);
                        return null;
                    }
                }
                BlockPos here=v.blockPosition(),fixing=cursor.repair;
                // Prefer the current stance to walking onto our next target. The full
                // collision, sightline and escape checks are still mandatory in plan().
                candidates.sort(Comparator.comparingInt((BlockPos p)->{
                    if(p.equals(fixing)) return -1;
                    return Math.abs(p.getX()-here.getX())+Math.abs(p.getZ()-here.getZ())==1
                            && here.getY()>=p.getY()-2 && here.getY()<=p.getY()+1 ? 0:1;
                }).thenComparingDouble(here::distSqr));
                boolean blocked=false;
                for(BlockPos pos:candidates) {
                    if(!eligible(level,pos,level.getBlockState(pos),v,lo,hi)) {
                        blocked=true;
                        if(assigned && touchesFluid(level,pos)) {
                            if(fluidChecks>=2) return continueSearch(shift,y);
                            fluidChecks++;
                            if(QuarryStairs.tryDrain(level,v,shift,pos)) return null;
                            cursor.tested.add(pos);
                            cursor.skipped=true;
                        }
                        continue;
                    }
                    Site site=plan(level,v,pos,lo,hi);
                    if(site!=null) {
                        if(shift!=null) shift.stairNotice="";
                        cursor.tested.clear();
                        cursor.gaps.clear();
                        cursor.repair=null;
                        cursor.skipped=false;
                        sites.put(v,site);
                        return pos;
                    }
                    cursor.tested.add(pos);
                    cursor.skipped=true;
                    if(assigned) cursor.gaps.add(pos);
                    if(++noticeChecks>=8) break;
                }
                if(noticeChecks>=8) return continueSearch(shift,y);
                // Only build after exhausting the ordinary walking options. Keep the
                // repair target across ticks so a long approach can actually finish.
                int attempts=0;
                var gaps=cursor.gaps.iterator();
                while(gaps.hasNext()) {
                    if(attempts++>=2) return continueSearch(shift,y);
                    BlockPos gap=gaps.next();
                    gaps.remove();
                    if(assigned && eligible(level,gap,level.getBlockState(gap),v,lo,hi)
                            && QuarryStairs.tryBridge(level,v,shift,gap)) {
                        cursor.repair=gap;
                        cursor.tested.remove(gap);
                        return null;
                    }
                }
                if(blocked || !cursor.tested.isEmpty()) cursor.deferred.add(y);
            }
        }
        cursors.remove(v);
        if(cursor.skipped && shift!=null) {
            shift.activity="blocked";
            shift.stairNotice=MiningFooting.NO_SIDE;
        }
        return null;
    }
    // A new floor can expose a safe side of an old ledge. Revisit only levels
    // that were actually skipped, not the entire pit after every block.
    static void mined(Villager worker,BlockPos pos) {
        Cursor c=cursors.get(worker);
        if(c==null) return;
        boolean changedLayer=pos.getY()<c.lastCompleted;
        c.lastCompleted=pos.getY();
        c.deferred.remove(pos.getY());
        if(c.deferred.isEmpty() || c.deferred.last()<=pos.getY()) return;
        if(++c.workSinceCheck>=10 || changedLayer) {
            c.workSinceCheck=0;
            c.layer(c.deferred.pollLast());
        }
    }
    private static BlockPos continueSearch(WorkData.Shift shift,int y) {
        if(shift!=null) {
            shift.activity="working";
            shift.stairNotice="Erişilebilir başka bir kazı noktası arıyor (Y="+y+").";
        }
        return null;
    }
    private static boolean open(BlockState state) {
        return state.isAir() || state.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock;
    }
    private static boolean touchesFluid(ServerLevel level,BlockPos target) {
        for(Direction side:Direction.values()) {
            var pos=target.relative(side);
            if(level.hasChunkAt(pos) && !level.getFluidState(pos).isEmpty()) return true;
        }
        return false;
    }
    private static Site plan(ServerLevel level,Villager v,BlockPos target,BlockPos lo,BlockPos hi) {
        if(MiningFooting.ready(level,v,target) && QuarryStairs.exitFrom(level,v,v.blockPosition(),target,lo,hi))
            return new Site(lo,hi,target,v.blockPosition(),null);
        var sides=MiningFooting.sides(level,v,target);
        while(!sides.isEmpty()) {
            var route=FishingRoute.quarry(level,v,sides,lo,hi);
            if(route==null) break;
            BlockPos feet=route.destination();
            if(QuarryStairs.exitFrom(level,v,feet,target,lo,hi)) return new Site(lo,hi,target,feet,route);
            if(!sides.remove(feet)) break;
        }
        return null;
    }
    private static boolean canSeeOre(ServerLevel level,Villager v,BlockPos pos) {
        Vec3 center=Vec3.atCenterOf(pos);
        if(v.distanceToSqr(center)>9) return false;
        var from=v.blockPosition();
        if(!level.hasChunksAt(Math.min(from.getX(),pos.getX()),Math.min(from.getZ(),pos.getZ()),
                Math.max(from.getX(),pos.getX()),Math.max(from.getZ(),pos.getZ()))) return false;
        var ray=new net.minecraft.world.level.ClipContext(v.getEyePosition(),center,
                net.minecraft.world.level.ClipContext.Block.OUTLINE,net.minecraft.world.level.ClipContext.Fluid.NONE,v);
        var hit=level.clip(ray);
        return hit.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK && hit.getBlockPos().equals(pos);
    }
    private record Patch(LevelChunk chunk,int minX,int maxX,int minZ,int maxZ) {}
    private record Miss(long until,boolean noSide) {}
    private static final Map<Villager,Map<BlockPos,Miss>> misses=new WeakHashMap<>();
    static void replan(Villager worker) { sites.remove(worker); }
    static void afterRepair(Villager worker) {
        cursors.remove(worker);
        misses.remove(worker);
        sites.remove(worker);
    }
    static void unreachable(ServerLevel level,Villager v,BlockPos target) {
        if(target!=null) {
            // Outlive the shift's six-second retry delay, even across full scan passes.
            misses.computeIfAbsent(v,k->new HashMap<>()).put(target,new Miss(level.getGameTime()+400,true));
            Cursor cursor=cursors.get(v);
            if(cursor!=null && cursor.y==target.getY()) {
                cursor.tested.add(target);
                cursor.skipped=true;
            }
        }
        sites.remove(v);
        climbs.remove(v);
    }
    private static boolean horizontalOpening(ServerLevel level,LevelChunk chunk,BlockPos p) {
        for(Direction side:Direction.Plane.HORIZONTAL) {
            BlockPos n=p.relative(side);
            if(chunk.getPos().x==(n.getX()>>4) && chunk.getPos().z==(n.getZ()>>4)) {
                if(open(chunk.getBlockState(n))) return true;
            } else if(level.hasChunkAt(n) && open(level.getBlockState(n))) return true;
        }
        return false;
    }
    static boolean natural(BlockState s) {
        return !s.hasBlockEntity() && (s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.BASE_STONE_NETHER)
                || s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(Blocks.GRAVEL) || s.is(Blocks.CLAY)
                || s.is(Blocks.CALCITE) || s.is(Blocks.DRIPSTONE_BLOCK) || s.is(Blocks.SANDSTONE)
                || s.is(Blocks.RED_SANDSTONE) || s.is(Blocks.COBBLESTONE) || s.is(Blocks.COBBLED_DEEPSLATE)
                || OreTypes.contains(s));
    }
    static boolean canRemove(ServerLevel level,BlockPos pos,BlockState state,Villager v,BlockPos lo,BlockPos hi) {
        return MiningFooting.ready(level,v,pos) && eligible(level,pos,state,v,lo,hi);
    }
    private static boolean eligible(ServerLevel level,BlockPos pos,BlockState state,Villager v,BlockPos lo,BlockPos hi) {
        if(lo==null || hi==null || !natural(state) || !state.getFluidState().isEmpty() || state.getDestroySpeed(level,pos)<0 || pos.getX()<lo.getX() || pos.getX()>hi.getX()
                || pos.getZ()<lo.getZ() || pos.getZ()>hi.getZ() || pos.getY()>hi.getY()
                || pos.equals(tread(lo,hi,pos.getY())) || QuarryStairs.protectedStep(level,v,pos)
                || level.getBlockState(pos.above()).getBlock() instanceof FallingBlock) return false;
        if(!level.getEntitiesOfClass(LivingEntity.class,new AABB(pos.above()),other->other!=v && other.isAlive()).isEmpty()) return false;
        for(Direction side:Direction.values()) {
            BlockPos beside=pos.relative(side);
            if(!level.hasChunkAt(beside) || !level.getFluidState(beside).isEmpty()) return false;
        }
        return true;
    }
    static BlockPos tread(BlockPos lo,BlockPos hi,int y) {
        int w=hi.getX()-lo.getX(), d=hi.getZ()-lo.getZ();
        if(w<1 || d<1) return null;
        int index=Math.floorMod(hi.getY()-y,2*(w+d));
        if(index<w) return new BlockPos(lo.getX()+index,y,lo.getZ());
        index-=w;
        if(index<d) return new BlockPos(hi.getX(),y,lo.getZ()+index);
        index-=d;
        if(index<w) return new BlockPos(hi.getX()-index,y,hi.getZ());
        return new BlockPos(lo.getX(),y,hi.getZ()-(index-w));
    }
    static BlockPos approach(ServerLevel level,Villager v,BlockPos target) {
        Site site=sites.get(v);
        if(site==null || !site.target.equals(target)) {
            var shift=WorkData.get(level.getServer()).shifts.get(v.getUUID());
            if(shift==null || shift.lo==null || shift.hi==null) return null;
            site=plan(level,v,target,shift.lo,shift.hi);
        } else if(!MiningFooting.safe(level,site.stand,target) || site.route==null && !v.blockPosition().equals(site.stand)) {
            site=plan(level,v,target,site.lo,site.hi);
        }
        if(site==null) {sites.remove(v);return null;}
        sites.put(v,site);
        return site.route==null ? site.stand : site.route.next(v);
    }
    static boolean atWorkFace(ServerLevel level,Villager v,BlockPos target) {
        Site site=sites.get(v);
        return site!=null && site.target.equals(target) && site.stand.equals(v.blockPosition())
                && MiningFooting.ready(level,v,target);
    }
    static boolean leave(ServerLevel level,Villager v,BlockPos destination) {
        var s=WorkData.get(level.getServer()).shifts.get(v.getUUID());
        if(s==null || !"miner".equals(s.role) || s.lo==null || s.hi==null || destination==null) return false;
        boolean shaft=s.lo.getX()==s.hi.getX() && s.lo.getZ()==s.hi.getZ();
        Climb active=climbs.get(v);
        if(!shaft) climbs.remove(v);
        else if(active!=null && active.exit!=null) {
            climbs.put(v,new Climb(active.column,active.y,active.exit,level.getGameTime()+24));
            return true;
        }
        BlockPos pos=v.blockPosition();
        if(v.getY()>=destination.getY()-.25 || shaft && v.getY()>=s.hi.getY()+.75) return false;
        if(shaft) {
            int offset=Math.abs(pos.getX()-s.lo.getX())+Math.abs(pos.getZ()-s.lo.getZ());
            if(offset>1) return false;
            if(offset==1) {
                BlockPos column=s.lo.atY(pos.getY());
                if(!level.getBlockState(column).getCollisionShape(level,column).isEmpty()
                        || !level.getBlockState(column.above()).getCollisionShape(level,column.above()).isEmpty()) return false;
            }
        } else if(pos.getX()<s.lo.getX() || pos.getX()>s.hi.getX() || pos.getZ()<s.lo.getZ() || pos.getZ()>s.hi.getZ()) return false;
        if(!shaft) {
            var entrance=tread(s.lo,s.hi,s.hi.getY());
            if(entrance==null) entrance=pos.atY(s.hi.getY());
            var landing=QuarryStairs.landing(level,s,entrance);
            if(v.getY()>=landing.top().getY()+.75) return false;
            var route=FishingRoute.quarry(level,v,landing.exits(),s.lo,s.hi);
            if(route==null && landing.top().getY()>s.hi.getY()
                    && !QuarryStairs.ready(level,v,s,s.hi.getY()-1)) return true;
            if(route!=null) JobOperations.walkForWork(v,new net.minecraft.world.entity.ai.memory.WalkTarget(route.next(v),.65F,0),20);
            s.stairNotice=route==null?"Maden çıkışına yürünebilir merdiven arıyor.":"Merdivenden yüzeye çıkıyor.";
            return true;
        }
        if(destination.distSqr(pos)<144 && FishingSite.reachable(v,destination)) return false;
        // One-column shafts cannot fit stairs. Climb the excavated shaft in physical, collision-tested increments.
        BlockPos column=s.lo.atY(pos.getY());
        if(!pos.equals(column) || level.noCollision(v,v.getBoundingBox().move(0,.2,0))) {
            int top=Math.min(destination.getY(),s.hi.getY()+1);
            if(!QuarryStairs.dryShaft(level,column,top,null)) {shaftBlocked(s);return true;}
            BlockPos exit=column.atY(top);
            if(!FishingSite.safeBank(level,exit)) {
                exit=FishingSite.nearbyFeet(level,exit,v).stream().filter(p->p.getY()>=top-1 && p.getY()<=top)
                        .filter(p->FishingSite.safeBank(level,p))
                        .min(Comparator.comparingDouble(destination::distSqr)).orElse(null);
            }
            if(exit==null) {shaftBlocked(s);return true;}
            climbs.put(v,new Climb(column,top,exit,level.getGameTime()+24)); return true;
        }
        return false;
    }
    static boolean assisted(Villager v) {return climbs.containsKey(v);}
    private Quarry() {}
}
