package tr.belediye.work;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import tr.belediye.core.WorkerEquipment;
import tr.belediye.mixin.FishingHookAccess;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.util.RandomSource;

public final class JobOperations {
    public record WorkResult(List<ItemStack> drops, String status, boolean worked) {
        public WorkResult(List<ItemStack> drops, String status) { this(drops,status,true); }
    }
    private record Pose(BlockPos target, long start, long finish, boolean breaking, boolean fishing, boolean recovering, boolean mining) {}
    private static final Map<Villager, Pose> poses = new WeakHashMap<>();
    static {
        ServerTickEvents.END_WORLD_TICK.register(level -> {
            var iterator = poses.entrySet().iterator();
            while (iterator.hasNext()) {
                var entry = iterator.next();
                Villager v = entry.getKey();
                if (v.level() != level) continue;
                if (tr.belediye.ResidentConversation.paused(v) || tr.belediye.core.ResidentBeds.missing(level,v)) continue;
                Pose pose = entry.getValue();
                long now=level.getGameTime();
                if(pose.mining && !MiningFooting.ready(level,v,pose.target)) {
                    level.destroyBlockProgress(v.getId(),pose.target,-1);
                    var shift=WorkData.get(level.getServer()).shifts.get(v.getUUID());
                    if(shift!=null) shift.finishTick=0;
                    WorkerEquipment.hide(v);
                    iterator.remove();
                    continue;
                }
                if (!v.isAlive() || v.isRemoved() || v.isSleeping() || v.getBrain().isActive(Activity.PANIC)
                        || v.getBrain().isActive(Activity.HIDE) || v.getBrain().isActive(Activity.RAID)
                        || v.getBrain().hasMemoryValue(MemoryModuleType.NEAREST_HOSTILE) || now>pose.finish) {
                    if (pose.breaking) level.destroyBlockProgress(v.getId(),pose.target,-1);
                    WorkerEquipment.hide(v);
                    iterator.remove();
                } else if (pose.fishing) {
                    holdPosition(v);
                } else if (pose.breaking) {
                    long elapsed=now-pose.start, remaining=pose.finish-now;
                    if (elapsed>0 && (remaining==3 || elapsed%8==0 && remaining>8))
                        WorkerEquipment.swing(v);
                    long duration=Math.max(1,pose.finish-pose.start);
                    int stage=(int)Math.min(9,10*elapsed/duration);
                    if (elapsed==0 || stage!=Math.min(9,10*(elapsed-1)/duration))
                        level.destroyBlockProgress(v.getId(),pose.target,stage);
                }
            }
        });
    }
    private JobOperations() {}

    private record Approach(net.minecraft.world.entity.ai.memory.WalkTarget walk, int until,
                            net.minecraft.server.level.ServerPlayer customer,boolean center) {}
    private static final Map<Villager,Approach> approaches=new WeakHashMap<>();

    public static void walkForWork(Villager v, net.minecraft.world.entity.ai.memory.WalkTarget walk,int ticks) {
        approaches.put(v,new Approach(walk,v.tickCount+ticks,null,false));
        v.getBrain().setMemory(MemoryModuleType.WALK_TARGET,walk);
    }

    static void walkToMiningSide(Villager v,BlockPos feet) {
        var walk=new net.minecraft.world.entity.ai.memory.WalkTarget(feet,.62F,0);
        approaches.put(v,new Approach(walk,v.tickCount+20,null,true));
        v.getBrain().setMemory(MemoryModuleType.WALK_TARGET,walk);
    }

    public static boolean attendingCustomer(Villager v) {
        var current=approaches.get(v);
        return current!=null && current.customer!=null && v.tickCount<current.until && canAttend(v,current.customer);
    }

    private static boolean canAttend(Villager v,net.minecraft.server.level.ServerPlayer customer) {
        return customer.level()==v.level() && customer.isAlive() && !customer.isRemoved()
                && !customer.isSpectator() && v.distanceToSqr(customer)<=64 && v.hasLineOfSight(customer);
    }

    public static boolean walkingForWork(Villager v) {
        var current=approaches.get(v);
        return current!=null && current.walk!=null && v.tickCount<current.until;
    }

    static boolean reachedWorkStep(Villager v) {
        var current=approaches.get(v);
        if(current==null || current.walk==null || v.tickCount>=current.until || !v.onGround()) return false;
        var feet=current.walk.getTarget().currentBlockPosition();
        if(v.blockPosition().distManhattan(feet)>current.walk.getCloseEnoughDist()) return false;
        return !current.center || v.position().distanceToSqr(Vec3.atBottomCenterOf(feet))<=.01;
    }

    public static void attendCustomer(Villager v,net.minecraft.server.level.ServerPlayer customer) {
        releaseFocus(v);
        holdPosition(v);
        approaches.put(v,new Approach(null,v.tickCount+30,customer,false));
    }

    public static void releaseFocus(Villager v) {
        var old=approaches.remove(v);
        if(old!=null && old.walk!=null && v.getBrain().getMemory(MemoryModuleType.WALK_TARGET).orElse(null)==old.walk) {
            v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            v.getNavigation().stop();
        }
    }

    // Apply the current job after the villager brain selects its social look and stroll targets.
    public static void focusAfterBrain(Villager v) {
        Pose pose=poses.get(v);
        Approach approach=approaches.get(v);
        if(pose==null && approach==null) return;
        var brain=v.getBrain();
        if(v.isSleeping() || brain.isActive(Activity.PANIC) || brain.isActive(Activity.HIDE)
                || brain.isActive(Activity.RAID) || brain.hasMemoryValue(MemoryModuleType.NEAREST_HOSTILE)) {
            releaseFocus(v);
            clearWorkTool(v);
            return;
        }
        if(pose!=null && v.level().getGameTime()<=pose.finish) {
            holdPosition(v);
            var look=new net.minecraft.world.entity.ai.behavior.BlockPosTracker(pose.target);
            brain.setMemory(MemoryModuleType.LOOK_TARGET,look);
            v.getLookControl().setLookAt(look.currentPosition());
        } else if(approach!=null) {
            if(v.tickCount>=approach.until) { releaseFocus(v); return; }
            if(approach.customer!=null) {
                var customer=approach.customer;
                if(!canAttend(v,customer)) {
                    releaseFocus(v);
                    return;
                }
                holdPosition(v);
                var gaze=new net.minecraft.world.entity.ai.behavior.EntityTracker(customer,true);
                brain.setMemory(MemoryModuleType.LOOK_TARGET,gaze);
                v.getLookControl().setLookAt(customer);
                return;
            }
            var walk=approach.walk;
            var target=walk.getTarget();
            if(v.blockPosition().distManhattan(target.currentBlockPosition())>walk.getCloseEnoughDist()) {
                if(brain.getMemory(MemoryModuleType.WALK_TARGET).orElse(null)!=walk)
                    brain.setMemory(MemoryModuleType.WALK_TARGET,walk);
            } else {
                holdPosition(v);
                if(approach.center) {
                    Vec3 center=Vec3.atBottomCenterOf(target.currentBlockPosition());
                    if(v.position().subtract(center).horizontalDistanceSqr()>.01)
                        v.getMoveControl().setWantedPosition(center.x,center.y,center.z,walk.getSpeedModifier());
                }
            }
            brain.setMemory(MemoryModuleType.LOOK_TARGET,target);
            v.getLookControl().setLookAt(target.currentPosition());
        }
    }

    // Idle strolls can start between work ticks. Keep the cast in place until the bite or an interruption.
    private static void holdPosition(Villager v) {
        if (v.getBrain().hasMemoryValue(MemoryModuleType.WALK_TARGET)) v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
        if (!v.getNavigation().isDone()) v.getNavigation().stop();
    }

    static int workTicks(ServerLevel level,String role,BlockPos target,Villager worker) {
        int base=baseTicks(level,role,target,worker);
        if (!(role.equals("miner") || role.equals("lumberjack") || role.equals("fisherman"))) return base;
        int rank=tr.belediye.core.VillageService.professionLevel(level,worker);
        if (rank==1) return base;
        // Stochastic rounding preserves small bonuses on blocks that break in only a few ticks.
        int scaled=base*(100-5*(rank-1));
        return Math.max(1,(scaled+worker.getRandom().nextInt(100))/100);
    }
    static ItemStack miningTool(ItemStack pick,ItemStack shovel,BlockState state) {
        if(state.requiresCorrectToolForDrops()) {
            if(!pick.isCorrectToolForDrops(state) && !shovel.isEmpty() && shovel.isCorrectToolForDrops(state)) return shovel;
            return pick;
        }
        float handSpeed=ItemStack.EMPTY.getDestroySpeed(state);
        if(!shovel.isEmpty() && (state.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_SHOVEL)
                || shovel.getDestroySpeed(state)>Math.max(handSpeed,pick.getDestroySpeed(state)))) return shovel;
        return pick.getDestroySpeed(state)>handSpeed?pick:ItemStack.EMPTY;
    }
    private static int baseTicks(ServerLevel level,String role,BlockPos target,Villager worker) {
        ItemStack tool=role.equals("farmer")?FarmerJobs.hand(level,worker,target):WorkerEquipment.tool(level,worker);
        if (role.equals("fisherman")) return fishingTicks(tool,worker.getRandom());
        BlockState state=level.getBlockState(target);
        if (role.equals("farmer") && tool.getItem() instanceof net.minecraft.world.item.PickaxeItem)
            state=level.getBlockState(target.below());
        if(role.equals("miner")) tool=miningTool(tool,WorkerEquipment.tool(level,worker,"shovel"),state);
        int efficiency=EnchantmentHelper.getItemEnchantmentLevel(Enchantments.BLOCK_EFFICIENCY,tool);
        float speed=tool.getDestroySpeed(state);
        if (speed>1 && (role.equals("miner") || role.equals("lumberjack") ||
                role.equals("farmer") && tool.getItem() instanceof net.minecraft.world.item.PickaxeItem)) {
            if (efficiency>0) speed+=efficiency*efficiency+1;
            return Math.max(1,(int)Math.ceil(30*state.getDestroySpeed(level,target)/speed));
        }
        if(role.equals("miner")) return Math.max(1,(int)Math.ceil(30*state.getDestroySpeed(level,target)));
        return 20;
    }
    static int fishingTicks(ItemStack rod,RandomSource random) {
        int lure=EnchantmentHelper.getItemEnchantmentLevel(Enchantments.FISHING_SPEED,rod);
        // Vanilla rolls another wait when subtracting Lure leaves no positive ticks.
        int reduction=Math.min(599,lure*100);
        int ticks=Math.max(1,100-reduction)+random.nextInt(601-reduction-Math.max(1,100-reduction));
        return ticks+random.nextInt(61)+20;
    }
    static LootParams fishingParams(ServerLevel level,BlockPos cast,ItemStack rod) {
        FishingHook hook=new FishingHook(EntityType.FISHING_BOBBER,level);
        FishingHookAccess access=(FishingHookAccess)hook;
        Vec3 origin=Vec3.atCenterOf(cast).add(0,.4,0);
        hook.setPos(origin);access.belediye$setOpenWater(access.belediye$checkWater(cast));
        return new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN,origin)
                .withParameter(LootContextParams.TOOL,rod).withParameter(LootContextParams.THIS_ENTITY,hook)
                .withLuck(EnchantmentHelper.getItemEnchantmentLevel(Enchantments.FISHING_LUCK,rod)).create(LootContextParamSets.FISHING);
    }

    public static BlockPos findTarget(ServerLevel level, String role, BlockPos min, BlockPos max, Villager v) {
        return findTarget(level,role,min,max,v,null);
    }
    public static BlockPos findTarget(ServerLevel level, String role, BlockPos min, BlockPos max, Villager v, Container chest) {
        if (role.equals("fisherman")) return FishingSite.nearest(level,v);
        if (min == null || max == null) return null;
        if (role.equals("farmer")) return FarmerJobs.findTarget(level,min,max,v,chest);
        if (role.equals("miner")) return Quarry.nearest(level,min,max,v);
        if (role.equals("shepherd")) return AnimalPen.find(level,min,max,v,chest);
        return role.equals("lumberjack")?LumberjackJobs.find(level,min,max,v):null;
    }
    public static BlockPos approach(ServerLevel level, String role, BlockPos target, Villager v) {
        if ("shepherd".equals(role)) return AnimalPen.approach(level,v,target);
        if ("miner".equals(role)) return Quarry.approach(level,v,target);
        if ("lumberjack".equals(role)) return LumberjackJobs.approach(level,v,target);
        if ("fisherman".equals(role)) return FishingSite.fishingBank(level,v,target);
        if ("farmer".equals(role)) return FarmerJobs.approach(level,v,target);
        return target;
    }
    public static boolean leaveMine(ServerLevel level,Villager v,BlockPos destination) {
        return Quarry.leave(level,v,destination);
    }
    public static void unreachable(ServerLevel level,String role,Villager v,BlockPos target) {
        if (role.equals("shepherd")) AnimalPen.unreachable(level,v);
        if (role.equals("lumberjack")) LumberjackJobs.unreachable(v,target);
        if (role.equals("miner")) Quarry.unreachable(level,v,target);
        if (role.equals("farmer")) FarmerJobs.unreachable(level,v,target);
        if (role.equals("fisherman")) FishingSite.unreachable(level,v);
    }
    static void startWork(ServerLevel level, String role, BlockPos target, Villager v,int remaining) {
        if(role.equals("miner") && !MiningFooting.ready(level,v,target)) {clearWorkTool(v);return;}
        boolean breaking = role.equals("miner") || role.equals("lumberjack");
        Pose old = poses.get(v);
        long now = level.getGameTime();
        boolean first = old == null || old.recovering || !target.equals(old.target) || old.finish < now;
        if (first && old != null) clearWorkTool(v);
        ItemStack tool = switch(role) {
            case "miner" -> miningTool(WorkerEquipment.tool(level,v),WorkerEquipment.tool(level,v,"shovel"),level.getBlockState(target));
            case "shepherd" -> AnimalPen.hand(level,v);
            case "farmer" -> FarmerJobs.hand(level,v,target);
            default -> WorkerEquipment.tool(level,v);
        };
        if(role.equals("miner") && tool.isEmpty()) WorkerEquipment.showDiggingHand(v);
        else WorkerEquipment.show(v,tool);
        boolean fishing=role.equals("fisherman");
        releaseFocus(v);
        holdPosition(v);
        poses.put(v,new Pose(target,first?now:old.start,now+remaining,breaking,fishing,false,role.equals("miner")));
        v.getLookControl().setLookAt(Vec3.atCenterOf(target));
        if (first) WorkerEquipment.swing(v);
        if (first && fishing) {
            level.playSound(null,v.blockPosition(),SoundEvents.FISHING_BOBBER_THROW,SoundSource.NEUTRAL,.55F,1);
            level.sendParticles(ParticleTypes.FISHING,target.getX()+.5,target.getY()+.95,target.getZ()+.5,6,.15,.02,.15,.02);
        }
    }
    public static void clearWorkTool(Villager v) {
        Pose previous = poses.remove(v);
        if (previous != null && v.level() instanceof ServerLevel level) {
            if (previous.breaking) level.destroyBlockProgress(v.getId(),previous.target,-1);
            WorkerEquipment.hide(v);
        }
    }
    public static WorkResult perform(ServerLevel level, String role, BlockPos target, Villager v,
                                     BlockPos min, BlockPos max, Container chest) {
        WorkResult result=performAction(level,role,target,v,min,max,chest);
        Pose pose=poses.get(v);
        if (pose!=null) {
            if (result.worked() && pose.target.equals(target)) {
                if (pose.breaking) level.destroyBlockProgress(v.getId(),target,-1);
                long now=level.getGameTime();
                // Keep the grip through the next job selection, up to one scheduler interval.
                poses.put(v,new Pose(target,now,now+20,false,false,true,false));
            } else clearWorkTool(v);
        }
        return result;
    }
    private static WorkResult performAction(ServerLevel level, String role, BlockPos target, Villager v,
                                            BlockPos min, BlockPos max, Container chest) {
        if (!v.isAlive() || !level.hasChunkAt(target) || (!role.equals("fisherman") && v.distanceToSqr(Vec3.atCenterOf(target))>25)
                || !WorkerEquipment.blocked(level,v).isEmpty()) return empty("İşe veya ekipmana erişilemiyor.");
        if (role.equals("fisherman") && !FishingSite.readyToCast(level,v,target))
            return empty("Bu kıyıdan açık suya ulaşılamıyor.");
        if (role.equals("miner") && !MiningFooting.ready(level,v,target)) return empty(MiningFooting.NO_SIDE);
        if (role.equals("shepherd")) return AnimalPen.perform(level,min,max,target,v,chest);
        BlockState state = level.getBlockState(target);
        ItemStack tool = WorkerEquipment.tool(level,v);
        if (tool.isEmpty()) return empty("Ekipman gerekli.");
        if (role.equals("miner")) tool=miningTool(tool,WorkerEquipment.tool(level,v,"shovel"),state);
        if (!v.swinging) WorkerEquipment.swing(v);
        WorkResult result;
        int experience=0;
        if (role.equals("farmer")) return FarmerJobs.perform(level,target,v,min,max,chest);
        if ((role.equals("miner") && Quarry.canRemove(level,target,state,v,min,max))
                || (role.equals("lumberjack") && TreeFamilies.log(level,state))) {
            if (state.requiresCorrectToolForDrops() && !tool.isCorrectToolForDrops(state)) return empty("Bu malzeme için alet uygun değil.");
            if(role.equals("miner") && !QuarryStairs.exitAfter(level,v,target,min,max)) {
                Quarry.unreachable(level,v,target);
                return empty("Bu blok kazılırsa yüzeye dönüş yolu kapanıyor.");
            }
            List<ItemStack> drops = Block.getDrops(state,level,target,null,v,tool);
            boolean removed=role.equals("lumberjack")?LumberjackJobs.cut(level,v,target,state,min,max):level.destroyBlock(target,false,v);
            if (!removed) return empty("Blok kaldırılamadı.");
            if (EnchantmentHelper.getItemEnchantmentLevel(Enchantments.SILK_TOUCH,tool)==0) {
                if (state.getBlock() instanceof tr.belediye.mixin.OreExperienceAccess ore)
                    experience=ore.belediye$experience().sample(v.getRandom());
                else if (state.getBlock() instanceof net.minecraft.world.level.block.RedStoneOreBlock)
                    experience=1+v.getRandom().nextInt(5);
            }
            if (role.equals("miner")) {
                QuarryStairs.reserve(WorkData.get(level.getServer()).shifts.get(v.getUUID()),drops);
                drops=MineProducts.keep(level,v,state,drops.stream().filter(stack->!stack.isEmpty()).toList());
            }
            result = new WorkResult(drops,role.equals("miner")?"Blok kazıldı.":"Kütük kesildi.");
        } else if (role.equals("fisherman")) {
            LootParams params=fishingParams(level,target,tool);
            Vec3 origin=params.getParameter(LootContextParams.ORIGIN);
            List<ItemStack> caught = level.getServer().getLootData().getLootTable(BuiltInLootTables.FISHING).getRandomItems(params);
            level.sendParticles(ParticleTypes.SPLASH,origin.x,origin.y,origin.z,6,.12,.05,.12,.08);
            level.playSound(null,target,SoundEvents.FISHING_BOBBER_SPLASH,SoundSource.NEUTRAL,.4F,1);
            result = new WorkResult(caught,"Balık tutuldu.",!caught.isEmpty());
            experience=1+v.getRandom().nextInt(6);
        } else return empty("Kaynak değişti; yeni bir nokta arıyorum.");
        if (result.worked() && !tool.isEmpty()) {
            int mend=experience>0 && EnchantmentHelper.getItemEnchantmentLevel(Enchantments.MENDING,tool)>0
                    ? 2*experience : 0;
            WorkerEquipment.wear(level,v,tool,mend);
        }
        return result;
    }
    static WorkResult empty(String message) { return new WorkResult(List.of(),message,false); }
}
