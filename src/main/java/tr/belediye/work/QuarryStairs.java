package tr.belediye.work;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import java.util.Set;
import net.minecraft.world.phys.Vec3;
import tr.belediye.core.TradeCatalog;
import tr.belediye.core.VillageCatalog;

final class QuarryStairs {
    private QuarryStairs() {}
    static boolean stone(ItemStack stack) {
        return !stack.hasTag() && (stack.is(Items.STONE) || stack.is(Items.COBBLESTONE)
            || stack.is(Items.COBBLED_DEEPSLATE) || stack.is(Items.ANDESITE) || stack.is(Items.GRANITE)
            || stack.is(Items.DIORITE) || stack.is(Items.TUFF) || stack.is(Items.DEEPSLATE));
    }
    // Keep actual drops needed to replace temporary steps, even if storage filtering excludes them.
    static void reserve(WorkData.Shift s,List<ItemStack> drops) {
        if(s==null || s.lo==null || s.hi==null || s.lo.getX()==s.hi.getX() || s.lo.getZ()==s.hi.getZ()) return;
        int needed=Math.max(4,s.tempSteps.size())-storedStone(s);
        for(ItemStack drop:drops) {
            if(needed<=0 || !stone(drop)) continue;
            int count=Math.min(needed,drop.getCount());
            needed-=count;
            var taken=drop.split(count);
            if(s.stepStock.isEmpty()) {s.stepStock=taken;continue;}
            merge(s.stepStock,taken);
            for(var stack:s.extraStepStock) merge(stack,taken);
            if(!taken.isEmpty()) s.extraStepStock.add(taken);
        }
    }
    private static void merge(ItemStack stack,ItemStack taken) {
        if(!taken.isEmpty() && ItemStack.isSameItemSameTags(stack,taken)) {
            int amount=Math.min(stack.getMaxStackSize()-stack.getCount(),taken.getCount());
            stack.grow(amount);taken.shrink(amount);
        }
    }
    private static int storedStone(WorkData.Shift s) {
        int count=stone(s.stepStock)?s.stepStock.getCount():0;
        for(var stack:s.extraStepStock) count+=stack.getCount();
        return count;
    }
    private static int cost(ItemStack stack,boolean dirt) {
        if(!stone(stack) && !(dirt && stack.is(Items.DIRT) && !stack.hasTag())) return Integer.MAX_VALUE;
        return VillageCatalog.offer(TradeCatalog.id(stack.getItem())).quote(1).price();
    }
    private static int slot(Container bag,boolean dirt) {
        int best=-1,price=Integer.MAX_VALUE;
        if(bag!=null) for(int i=0;i<bag.getContainerSize();i++) {
            int value=cost(bag.getItem(i),dirt);
            if(value<price) {best=i;price=value;}
        }
        return best;
    }
    static ItemStack cheapest(WorkData.Shift s,Villager v,boolean dirt) {
        var material=cost(s.stepStock,dirt)==Integer.MAX_VALUE?ItemStack.EMPTY:s.stepStock;
        for(var stack:s.extraStepStock)
            if(cost(stack,dirt)<cost(material,dirt)) material=stack;
        var bag=v.getInventory();
        int slot=slot(bag,dirt);
        if(slot>=0 && cost(bag.getItem(slot),dirt)<cost(material,dirt)) material=bag.getItem(slot);
        return material;
    }
    static boolean tryDrain(ServerLevel l,Villager v,WorkData.Shift s,BlockPos target) {
        return QuarryRepairs.seal(l,v,s,target);
    }
    static boolean tryBridge(ServerLevel l,Villager v,WorkData.Shift s,BlockPos target) {
        return QuarryRepairs.bridge(l,v,s,target);
    }
    static boolean protectedStep(ServerLevel l,Villager v,BlockPos pos) {
        return QuarryRepairs.protectedStep(l,v,pos);
    }
    private static Set<BlockPos> adjacentExits(ServerLevel l,WorkData.Shift s,BlockPos first) {
        var exits=new HashSet<BlockPos>();
        for(var d:Direction.Plane.HORIZONTAL) {
            var side=first.relative(d);
            if(side.getX()>=s.lo.getX() && side.getX()<=s.hi.getX() && side.getZ()>=s.lo.getZ() && side.getZ()<=s.hi.getZ()) continue;
            for(int dy=0;dy<=2;dy++) if(FishingSite.safeBank(l,side.above(dy))) exits.add(side.above(dy));
        }
        return exits;
    }
    // The selected ceiling is the limit for excavation, not necessarily street level.
    // Continue the same spiral upwards inside a pre-dug pit. Never dig above that
    // ceiling. Reconstruct the plan from the actual blocks after a reload or edit.
    record Landing(BlockPos top,Set<BlockPos> exits) {}
    static Landing landing(ServerLevel l,WorkData.Shift s,BlockPos first) {
        var exits=adjacentExits(l,s,first);
        if(!exits.isEmpty() || s.lo.getX()==s.hi.getX() || s.lo.getZ()==s.hi.getZ())
            return new Landing(first,exits);
        BlockPos prior=first;
        for(int rise=1;rise<=32;rise++) {
            var p=Quarry.tread(s.lo,s.hi,first.getY()+rise);
            if(l.isOutsideBuildHeight(p.above(2)) || !l.hasChunkAt(p) || !l.hasChunkAt(prior)
                    || !l.isEmptyBlock(prior.above(3)) || !l.isEmptyBlock(p.above()) || !l.isEmptyBlock(p.above(2))) break;
            var state=l.getBlockState(p);
            if(!state.isAir() && (state.hasBlockEntity() || !state.getFluidState().isEmpty() || !FishingSite.safeBank(l,p.above()))) break;
            if(state.isAir() && !QuarryRepairs.canExtend(l,p)) break;
            exits=adjacentExits(l,s,p);
            if(!exits.isEmpty()) {
                if(!l.isEmptyBlock(p.above(3))) exits.removeIf(e->e.getY()==p.getY()+2);
                if(!exits.isEmpty()) return new Landing(p,exits);
            }
            prior=p;
        }
        return new Landing(first,Set.of());
    }
    static boolean exitAfter(ServerLevel l,Villager v,BlockPos target,BlockPos lo,BlockPos hi) {
        return exitFrom(l,v,v.blockPosition(),target,lo,hi);
    }
    static boolean exitFrom(ServerLevel l,Villager v,BlockPos start,BlockPos target,BlockPos lo,BlockPos hi) {
        if(lo==null || hi==null || target.getY()>=hi.getY()) return true;
        BlockPos top=Quarry.tread(lo,hi,hi.getY());
        if(top==null) {
            if(start.getY()>hi.getY()) return true;
            // From a side alcove the vertical exit is in the shaft, not in the alcove ceiling.
            BlockPos column=lo.getX()==hi.getX() && lo.getZ()==hi.getZ() ? lo.atY(start.getY()) : start;
            if(Math.abs(column.getX()-start.getX())+Math.abs(column.getZ()-start.getZ())>1) return false;
            if(!dryShaft(l,column,hi.getY()+1,target)) return false;
            return FishingSite.nearbyFeet(l,column.atY(hi.getY()+1),v).stream()
                    .anyMatch(p->p.getY()>=hi.getY() && FishingSite.safeBank(l,p));
        }
        var shift=WorkData.get(l.getServer()).shifts.get(v.getUUID());
        if(shift==null || !lo.equals(shift.lo) || !hi.equals(shift.hi)) return true;
        return FishingRoute.plan(l,v,landing(l,shift,top).exits(),start,target,lo,hi)!=null;
    }
    static boolean dryShaft(ServerLevel l,BlockPos column,int exitY,BlockPos mined) {
        if(!l.hasChunkAt(column)) return false;
        for(int y=column.getY();y<=exitY+1;y++) {
            var pos=column.atY(y);
            if(!l.getFluidState(pos).isEmpty() || !pos.equals(mined) && !l.getBlockState(pos).getCollisionShape(l,pos).isEmpty()) return false;
        }
        return true;
    }
    static boolean ready(ServerLevel l,Villager v,WorkData.Shift s,int y) {
        if(s==null || s.lo==null || s.lo.getX()==s.hi.getX() || s.lo.getZ()==s.hi.getZ() || y>=s.hi.getY()) return true;
        s.stairNotice="";
        var landing=landing(l,s,Quarry.tread(s.lo,s.hi,s.hi.getY()));
        BlockPos top=landing.top();
        var entrance=landing.exits();
        if(entrance.isEmpty()) return blocked(s,"Maden girişinde yüzeye açılan güvenli bir sahanlık gerekiyor.");
        var missing=new ArrayList<BlockPos>();
        var temporary=new ArrayList<BlockPos>();
        for(int h=top.getY();h>=y;h--) {
            var pos=Quarry.tread(s.lo,s.hi,h);
            var state=l.getBlockState(pos);
            for(int i=0;i<=(h>y?2:0);i++) {
                var wet=pos.above(i);
                if(l.getFluidState(wet).isEmpty()) continue;
                if(tryDrain(l,v,s,wet)) return false;
                return blocked(s,"Merdivende güvenle kapatamadığı sıvı var. ("+wet.toShortString()+")");
            }
            if(state.isAir()) missing.add(pos);
            else {
                if(!state.isFaceSturdy(l,pos,Direction.UP) || h>y && !FishingSite.stand(l,pos.above()))
                    return blocked(s,"Maden merdiveninin üzerinde geçişi engelleyen bir blok var.");
                if(s.tempSteps.contains(pos) && temporarySoil(state)) temporary.add(pos);
            }
        }
        // Build from the accessible end. A worker at the bottom needs the lowest
        // missing tread first. A worker returning from outside starts at the rim.
        if(top.getY()>s.hi.getY() && v.getY()<top.getY()+1)
            java.util.Collections.reverse(missing);
        boolean upgrade=missing.isEmpty();
        if(upgrade && s.stepStock.is(Items.DIRT)) {
            s.stepStock=v.getInventory().addItem(s.stepStock);
            WorkData.get(l.getServer()).setDirty();
        }
        var bag=v.getInventory();
        if(upgrade) {
            int available=storedStone(s);
            for(int i=0;i<bag.getContainerSize();i++) if(stone(bag.getItem(i))) available+=bag.getItem(i).getCount();
            if(temporary.isEmpty() || available<temporary.size()) {
                BlockPos here=v.blockPosition();
                boolean outside=here.getX()<s.lo.getX() || here.getX()>s.hi.getX() || here.getZ()<s.lo.getZ() || here.getZ()>s.hi.getZ();
                if(outside && y<top.getY()-2 && here.distSqr(top)>25) {
                    var route=FishingRoute.quarry(l,v,entrance,s.lo,s.hi);
                    if(route==null || !QuarryRepairs.canApproach(v,top,l.getGameTime()))
                        return blocked(s,"Maden girişine yürünebilir yol arıyor.");
                    JobOperations.walkForWork(v,new WalkTarget(route.next(v),.62F,0),20);
                    return wait(s,"Kazıya dönmek için merdiven girişine gidiyor.");
                }
                QuarryRepairs.arrived(v,top);
                return true;
            }
            temporary.sort(java.util.Comparator.comparingDouble(v.blockPosition()::distSqr));
        }
        s.extraStepStock.removeIf(ItemStack::isEmpty);
        if(s.stepStock.isEmpty() && !s.extraStepStock.isEmpty()) s.stepStock=s.extraStepStock.remove(0);
        ItemStack material=cheapest(s,v,!upgrade);
        if(material.isEmpty()) {
            for(BlockPos p:PersonalDepots.positions(l,v)) {
                Container c=PersonalDepots.container(l,v,p);int i=slot(c,!upgrade);
                if(i<0) continue;
                if(!LaborService.canWorkFrom(v,p,v.position(),v.getEyePosition())
                        && (FishingRoute.depotStep(l,v,p)==null || !QuarryRepairs.canApproach(v,p,l.getGameTime()))) continue;
                if(LaborService.approachDepot(l,v,p)) {
                    QuarryRepairs.arrived(v,p);
                    s.stepStock=c.removeItem(i,Math.min(64,missing.size()));c.setChanged();
                    WorkData.get(l.getServer()).setDirty();
                }
                return wait(s,"Merdiveni onarmak için sandığından malzeme alıyor.");
            }
            return blocked(s,"Merdiven için ulaşabildiği bir sandıkta taş veya geçici basamaklık toprak gerekiyor.");
        }
        for(var pos:upgrade?temporary:missing) {
            boolean extending=!upgrade && pos.getY()>s.hi.getY();
            if(extending && (!l.isEmptyBlock(pos) || !QuarryRepairs.canExtend(l,pos)
                    || !QuarryRepairs.free(l,v,pos))) continue;
            if(!l.getFluidState(pos).isEmpty() || v.getBoundingBox().intersects(new net.minecraft.world.phys.AABB(pos))
                    || !l.isUnobstructed(Blocks.STONE.defaultBlockState(),pos,net.minecraft.world.phys.shapes.CollisionContext.empty())) continue;
            if(upgrade||extending?MiningFooting.ready(l,v,pos):LaborService.canWorkFrom(v,pos,v.position(),v.getEyePosition())) {
                if(!l.setBlockAndUpdate(pos,((BlockItem)material.getItem()).getBlock().defaultBlockState())) continue;
                QuarryRepairs.arrived(v,pos);
                if(material.is(Items.DIRT)) s.tempSteps.add(pos); else s.tempSteps.remove(pos);
                material.shrink(1);bag.setChanged();WorkData.get(l.getServer()).setDirty();
                if(upgrade) {
                    ItemStack rest=bag.addItem(new ItemStack(Items.DIRT));
                    if(!rest.isEmpty()) s.cargo.add(rest);
                }
                tr.belediye.core.VillageService.recordCompletedJob(l,v,
                        (upgrade?"Geçici basamağı taşla değiştirdi.":"Maden basamağını tamamladı.")+" ("+pos.toShortString()+")");
                v.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                return wait(s,extending?"Merdiveni yukarı uzatarak madenden çıkış yapıyor.":"Maden merdivenini onarıyor.");
            }
            var goals=upgrade||extending?MiningFooting.sides(l,v,pos):placementSides(l,v,pos);
            var route=FishingRoute.quarry(l,v,goals,s.lo,s.hi);
            if(route!=null && QuarryRepairs.canApproach(v,pos,l.getGameTime())) {
                if(upgrade||extending) JobOperations.walkToMiningSide(v,route.next(v));
                else JobOperations.walkForWork(v,new WalkTarget(route.next(v),.62F,0),20);
                return wait(s,"Onaracağı maden basamağına gidiyor.");
            }
        }
        return blocked(s,"Eksik maden basamağına güvenli bir yaklaşma yolu arıyor.");
    }
    private static Set<BlockPos> placementSides(ServerLevel level,Villager worker,BlockPos pos) {
        var goals=new HashSet<BlockPos>();
        for(var cell:BlockPos.betweenClosed(pos.offset(-2,-2,-2),pos.offset(2,2,2))) {
            Vec3 feet=Vec3.atBottomCenterOf(cell);
            if(!cell.equals(pos) && !cell.equals(worker.blockPosition()) && feet.distanceToSqr(Vec3.atCenterOf(pos))<=6.25
                    && FishingSite.stand(level,cell) && LaborService.canWorkFrom(worker,pos,feet,feet.add(0,worker.getEyeHeight(),0))) goals.add(cell.immutable());
        }
        return goals;
    }
    static boolean temporarySoil(net.minecraft.world.level.block.state.BlockState state) {
        return state.is(Blocks.DIRT) || state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.MYCELIUM) || state.is(Blocks.PODZOL);
    }
    private static boolean wait(WorkData.Shift s,String text) {s.activity="working";s.stairNotice=text;return false;}
    private static boolean blocked(WorkData.Shift s,String text) {s.activity="blocked";s.stairNotice=text;return false;}
}
