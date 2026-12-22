package tr.belediye.work;

import tr.belediye.VillageText;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import tr.belediye.core.ResidentBeds;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import tr.belediye.Belediye;
import tr.belediye.core.VillageService;
import tr.belediye.core.VillageDawn;
import tr.belediye.core.WorkerEquipment;
import tr.belediye.core.VillageEconomy;
import tr.belediye.work.WorkData.Shift;

public final class LaborService {
    private static final Set<String> WORKERS = Set.of("farmer","miner","lumberjack","fisherman","shepherd");
    private static final int SHIFT_SECONDS = 600;
    private static final int FOREST_WIDTH = 96;
    private static final int FOREST_HEIGHT = 40;
    private record Selection(UUID worker, String dimension, String role, BlockPos first,ResidentBeds.Address previous,String name) {
        Selection(UUID worker,String dimension,String role,BlockPos first){this(worker,dimension,role,first,null,"");}
    }
    private static final Map<UUID,Selection> marks = new HashMap<>();
    private LaborService() {}

    public static void register() {
        FarmSeeds.register();
        FieldBeds.register();
        MineProducts.register();
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (!(player instanceof ServerPlayer sp))return InteractionResult.PASS;
            if(hand==InteractionHand.MAIN_HAND && marks.containsKey(sp.getUUID())){
                select(sp,hit.getBlockPos());
                return InteractionResult.SUCCESS;
            }
            return ResidentBeds.blocked(sp,hit.getBlockPos())?InteractionResult.FAIL:InteractionResult.PASS;
        });
    }
    public static void disconnect(UUID player) { marks.remove(player); }
    public static void beginBed(ServerPlayer p,Villager v){
        beginBed(p,v.getUUID(),v.getName().getString());
    }
    public static void beginBed(ServerPlayer p,java.util.UUID id,String name){
        var level=p.serverLevel();
        marks.put(p.getUUID(),new Selection(id,dim(level),"bed",null,
                ResidentBeds.address(level,id),name));
        marking(p,true);
        p.sendSystemMessage(VillageText.key("bed.prompt",name));
    }
    private static void marking(ServerPlayer p, boolean enabled) {
        var buf = PacketByteBufs.create(); buf.writeBoolean(enabled);
        ServerPlayNetworking.send(p,Belediye.id("mark"),buf);
    }
    private static String dim(ServerLevel level) { return level.dimension().location().toString(); }
    private static String coord(BlockPos p) { return p.getX() + ", " + p.getY() + ", " + p.getZ(); }
    private static void tell(ServerPlayer p, String text) { p.sendSystemMessage(VillageText.component(text)); }
    private static void select(ServerPlayer p, BlockPos clicked) {
        Selection mark = marks.get(p.getUUID());
        ServerLevel level = p.serverLevel();
        if("bed".equals(mark.role)){
            boolean cancel=p.isShiftKeyDown() || !mark.dimension.equals(dim(level)) || p.isSpectator();
            if(!cancel && !(level.getBlockState(clicked).getBlock() instanceof net.minecraft.world.level.block.BedBlock)){
                p.displayClientMessage(VillageText.key("bed.prompt",mark.name),true);
                return;
            }
            marks.remove(p.getUUID());marking(p,false);
            var result=cancel?"bed.cancel":ResidentBeds.choose(p,mark.worker,mark.previous,clicked);
            p.sendSystemMessage(VillageText.key(result,mark.name));
            return;
        }
        if (p.isShiftKeyDown() || !mark.dimension.equals(dim(level)) || p.isSpectator()
                || !(level.getEntity(mark.worker) instanceof Villager v) || !v.isAlive()
                || !mark.role.equals(VillageService.roleId(level,v))) {
            marks.remove(p.getUUID()); marking(p,false); tell(p,"Alan seçimi iptal edildi."); return;
        }
        BlockPos pos = clicked.immutable();
        if (p.distanceToSqr(Vec3.atCenterOf(pos)) > 64 || !level.getWorldBorder().isWithinBounds(pos)) return;
        pos = workCorner(level,mark.role,pos);
        if (mark.first == null) {
            marks.put(p.getUUID(),new Selection(mark.worker,mark.dimension,mark.role,pos));
            tell(p,"İlk köşe kaydedildi. Karşı köşeye sağ tıkla.");
            return;
        }
        if (!validArea(mark.role,mark.first,pos)) {
            tell(p,areaLimitMessage(mark.role));
            return;
        }
        configureArea(level,v,mark.role,mark.first,pos);
        marks.remove(p.getUUID()); marking(p,false);
        tell(p,PersonalDepots.positions(level,v).isEmpty() ? "Çalışma alanı kaydedildi. Köylüye sandık ata." : "Çalışma alanı kaydedildi.");
    }

    static BlockPos workCorner(ServerLevel level, String role, BlockPos hit) {
        if (role.equals("farmer")) return FarmerJobs.cropCorner(level,hit);
        if (role.equals("shepherd") && level.getBlockState(hit).isFaceSturdy(level,hit,net.minecraft.core.Direction.UP))
            return hit.above();
        return hit;
    }
    public static String configure(ServerPlayer p, Villager v, BlockPos a, BlockPos b, BlockPos depot) {
        ServerLevel level=p.serverLevel();
        String role=VillageService.roleId(level,v);
        if (v.level()!=level || !WORKERS.contains(role) || !VillageService.isRegistered(level,v))
            return "Önce belediyeye kayıtlı bir işçi seç.";
        if (!role.equals("fisherman") && !validArea(role,a,b)) return areaLimitMessage(role);
        String error=PersonalDepots.assign(p,v,depot);
        if (!error.isEmpty()) return error;
        if (!role.equals("fisherman")) configureArea(level,v,role,a,b);
        return "Çalışma alanı ve ürün sandığı kaydedildi.";
    }
    private static boolean validArea(String role,BlockPos a,BlockPos b) {
        int width=role.equals("lumberjack") ? FOREST_WIDTH : role.equals("farmer") ? 40 : 24;
        int height=role.equals("lumberjack") ? FOREST_HEIGHT : role.equals("farmer") ? 24 : 16;
        return Math.abs(a.getX()-b.getX())<width && Math.abs(a.getZ()-b.getZ())<width
                && (role.equals("miner") || Math.abs(a.getY()-b.getY())<height);
    }
    private static String areaLimitMessage(String role) {
        return switch(role) {
            case "lumberjack" -> "Oduncunun alanı en fazla "+FOREST_WIDTH+" × "+FOREST_WIDTH+" blok genişliğinde ve "+FOREST_HEIGHT+" blok yüksekliğinde olabilir.";
            case "farmer" -> "Çiftçinin alanı en fazla 40 × 40 blok genişliğinde ve 24 blok yüksekliğinde olabilir.";
            case "miner" -> "Maden tabanı en fazla 24 × 24 blok olabilir.";
            default -> "Alan en fazla 24 × 16 × 24 blok olabilir.";
        };
    }
    // Two ground markers describe the forest floor. Older worlds saved shallow selections verbatim.
    static BlockPos forestCeiling(BlockPos lo,BlockPos hi,boolean groundCorners) {
        return groundCorners || hi.getY()-lo.getY()<=1 ? hi.atY(lo.getY()+FOREST_HEIGHT-1) : hi;
    }
    private static void configureArea(ServerLevel level,Villager v,String role,BlockPos a,BlockPos b) {
        JobOperations.clearWorkTool(v);
        WorkData data=WorkData.get(level.getServer());
        Shift s=data.shifts.computeIfAbsent(v.getUUID(),ignored->new Shift());
        var lo=new BlockPos(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ()));
        var hi=new BlockPos(Math.max(a.getX(),b.getX()),Math.max(a.getY(),b.getY()),Math.max(a.getZ(),b.getZ()));
        if (role.equals("lumberjack")) {
            boolean ground=ForestFloor.marker(level,a) && ForestFloor.marker(level,b);
            s.forestTop=ground || hi.getY()-lo.getY()<=1 ? hi.getY() : ForestFloor.EXPLICIT;
            s.forestFloor=null;
            hi=forestCeiling(lo,hi,ground);
        }
        if(!lo.equals(s.lo) || !hi.equals(s.hi) || !dim(level).equals(s.dimension)) {
            s.tempSteps.clear();
            s.farmPlot=null;
            s.fieldBeds.clear();
            s.oreFindings.clear();s.cutLeaves.clear();s.fallenSaplings.clear();
        }
        s.lo=lo; s.hi=hi;
        s.stumps.keySet().removeIf(pos -> s.forestTop==ForestFloor.EXPLICIT ? !LumberjackJobs.inside(pos,s.lo,s.hi)
                : pos.getX()<s.lo.getX() || pos.getX()>s.hi.getX() || pos.getZ()<s.lo.getZ() || pos.getZ()>s.hi.getZ());
        s.saplingTarget=null;s.nextSaplingSearch=0;
        s.role=role; s.dimension=dim(level); resetTarget(s); s.rethink(); data.setDirty();
    }
    public static boolean hasShift(net.minecraft.server.MinecraftServer server,UUID id) {
        var shift=WorkData.get(server).shifts.get(id);
        return shift!=null && shift.remaining>0;
    }
    public static boolean activeForRepair(ServerLevel level,Villager worker,String role) {
        var s=WorkData.get(level.getServer()).shifts.get(worker.getUUID());
        return s!=null && !s.paused && s.remaining>0 && s.role.equals(role) && s.dimension.equals(dim(level));
    }
    public static void beginMaternityLeave(net.minecraft.server.MinecraftServer server,UUID id) {
        suspendWork(server,id);
    }
    public static void suspendWork(net.minecraft.server.MinecraftServer server,UUID id) {
        // Only cancel work in progress. Paid time, manual pause, tools, cargo and plans survive.
        var s=WorkData.get(server).shifts.get(id);
        if(s!=null) {
            resetTarget(s);
            s.rethink();
            s.tendingUntil=-1;
            s.tendingSaplings=false;
            s.saplingTarget=null;
            s.deliveryTarget=null;
            s.deliveryTrail.clear();
            s.deliverySeconds=0;
        }
        for(var level:server.getAllLevels())if(level.getEntity(id) instanceof Villager v) {
            JobOperations.clearWorkTool(v);
            JobOperations.releaseFocus(v);
        }
    }
    public static void retire(net.minecraft.server.MinecraftServer server,UUID id) {
        professionChanged(server,id);
        var shift=WorkData.get(server).shifts.get(id);
        if(shift!=null)shift.remaining=0;
    }
    /** Inventory overflow is kept in the shift record. Never read assigned chests or held display tools. */
    public static java.util.List<ItemStack> carriedAtDeath(net.minecraft.server.MinecraftServer server,UUID id) {
        var shift=WorkData.get(server).shifts.get(id);
        if(shift==null)return java.util.List.of();
        var carried=new java.util.ArrayList<>(shift.cargo);
        carried.add(shift.stepStock);
        carried.addAll(shift.extraStepStock);
        return carried;
    }
    public static void professionChanged(net.minecraft.server.MinecraftServer server, UUID id) {
        WorkData data=WorkData.get(server);
        Shift shift=data.shifts.get(id);
        if (shift==null) return;
        for (ServerLevel level:server.getAllLevels())
            if (shift.dimension.equals(dim(level)) && level.getEntity(id) instanceof Villager worker)
                JobOperations.clearWorkTool(worker);
        if(!shift.stepStock.isEmpty()) shift.cargo.add(shift.stepStock);
        shift.cargo.addAll(shift.extraStepStock);shift.extraStepStock.clear();shift.stepStock=ItemStack.EMPTY;
        shift.tempSteps.clear();
        shift.lo=null; shift.hi=null; shift.farmPlot=null; shift.role=""; shift.paused=true;
        shift.fieldBeds.clear();
        shift.oreFindings.clear();
        shift.replant=false;
        shift.forestTop=ForestFloor.EXPLICIT;shift.forestFloor=null;
        shift.saplingTarget=null;shift.tendingSaplings=false;shift.nextSaplingSearch=0;
        shift.cutLeaves.clear();shift.fallenSaplings.clear();shift.stumps.clear();
        shift.species.clear();shift.herdTargets.clear();shift.tendingUntil=-1;
        shift.unloading=true; resetTarget(shift); shift.rethink(); data.setDirty();
    }
    public static String action(ServerPlayer p, Villager v, String action) {
        return action(p,v,action,"");
    }
    public static String action(ServerPlayer p, Villager v, String action,String value) {
        ServerLevel level=p.serverLevel();
        String role=VillageService.roleId(level,v);
        if (!WORKERS.contains(role) || !VillageService.isRegistered(level,v)) return "Önce belediyeye kayıtlı bir işçi seç.";
        if((action.equals("workPay")||action.equals("workResume")) && VillageService.onMaternityLeave(level,v))
            return WorkStatus.MATERNITY.description();
        if((action.equals("workPay")||action.equals("workResume")) && tr.belediye.core.ResidentBeds.missing(level,v))
            return WorkStatus.NO_BED.description();
        if (action.equals("workChest")) return PersonalDepots.begin(p,v);
        if (action.equals("workMark")) {
            if (role.equals("fisherman")) return "Balıkçı "+FishingSite.FISHING_RANGE+" blok içinde ilk sandığını merkez alır ve okyanus kıyısına öncelik verir.";
            marks.put(p.getUUID(),new Selection(v.getUUID(),dim(level),role,null));
            marking(p,true);
            String instructions=switch (role) {
                case "farmer" -> "Tarlanın karşılıklı iki köşesine sağ tıkla. Çiftçi önceden ektiğin ürünleri olgunlaştıkça kendisi hasat eder.";
                case "shepherd" -> "Ağılın karşılıklı iki köşesine sağ tıkla. Yerdeki köşeler ağılın içindeki engebeleri de kapsar.";
                case "miner" -> "Kazı alanının yüzeyinde karşılıklı iki köşeye sağ tıkla. Madenci bu sınırlar içinde aşağı doğru kazar.";
                case "lumberjack" -> "Ormanın tabanında karşılıklı iki köşeye sağ tıkla. Oduncu kökü alanda olan ağaçları keser. Dallar sınırı aşabilir.";
                default -> "Çalışma alanının karşılıklı iki köşesine sağ tıkla.";
            };
            tell(p,instructions+" Eğilerek sağ tıklamak iptal eder.");
            if (role.equals("lumberjack")) tell(p,areaLimitMessage(role));
            return "";
        }
        WorkData data=WorkData.get(level.getServer());
        Shift s=data.shifts.computeIfAbsent(v.getUUID(),unused->new Shift());
        if (role.equals("miner") && action.startsWith("workMine")) {
            if (!mayChooseSpecies(p,s)) return "Ürün filtresini bu madencinin yöneticisi ayarlayabilir.";
            return s.mineProducts.update(level,action,value);
        }
        if (action.equals("workReplant") && role.equals("lumberjack")) {
            if (!mayChooseSpecies(p,s)) return "Fidan dikimini bu oduncunun yöneticisi ayarlayabilir.";
            if (!value.equals("on") && !value.equals("off")) return "Geçersiz fidan dikimi tercihi.";
            s.replant=value.equals("on");s.rethink();
            s.saplingTarget=null;s.nextSaplingSearch=0;
            resetTarget(s);
            JobOperations.clearWorkTool(v);
            data.setDirty();
            return s.replant?"Fidan dikimi açıldı. Kestiği ağaçlardan düşen fidanları toplayıp dikecek.":"Fidan toplama kapatıldı. Taşıdığı fidanları dikecek.";
        }
        if (action.equals("workCrop") && role.equals("farmer") && ("auto".equals(value)||FarmerJobs.CROPS.contains(value)||FarmSeeds.isCustom(value))) {
            s.crop=value;resetTarget(s);s.rethink();JobOperations.clearWorkTool(v);data.setDirty();return "Ekin tercihi kaydedildi.";
        }
        if ((action.equals("workPay") || action.equals("workResume")) && PersonalDepots.positions(level,v).isEmpty()) return PersonalDepots.begin(p,v);
        if (role.equals("fisherman")) { s.role=role; s.dimension=dim(level); }
        if (!role.equals(s.role) || !dim(level).equals(s.dimension) || !role.equals("fisherman") && s.lo==null) return "Önce çalışma alanını seç.";
        if (role.equals("shepherd") && (action.equals("workSpeciesAdd") || action.equals("workSpeciesRemove"))) {
            if (!mayChooseSpecies(p,s)) return "Hayvan türlerini bu çobanın yöneticisi seçebilir.";
            if (action.equals("workSpeciesAdd")) {
                if (s.species.contains(value)) return "Bu tür zaten seçili.";
                if (s.species.size()>=VillageService.professionLevel(level,v)) return "Bu seviyedeki tür sınırına ulaştın.";
                if (!AnimalPen.population(level,s.lo,s.hi).containsKey(value)) return "Bu tür işaretli ağılda bulunamadı.";
                s.species.add(value);
            } else {
                s.species.remove(value);
                s.herdTargets.remove(value);
            }
            resetTarget(s);s.rethink();
            JobOperations.clearWorkTool(v);
            data.setDirty();
            return "Bakılacak hayvan türleri kaydedildi.";
        }
        if (role.equals("shepherd") && action.equals("workHerdTarget")) {
            if (!mayChooseSpecies(p,s)) return "Sürü hedeflerini bu çobanın yöneticisi seçebilir.";
            int separator=value.lastIndexOf('=');
            if (separator<=0 || !s.species.contains(value.substring(0,separator))) return "Önce bakılacak türü seç.";
            int target;
            try {target=Integer.parseInt(value.substring(separator+1));}
            catch (NumberFormatException ex) {return "Hayvan sayısı için geçerli bir tam sayı gir.";}
            if (target<0) return "Sürü hedefi negatif olamaz.";
            String species=value.substring(0,separator);
            if (target==0) s.herdTargets.remove(species); else s.herdTargets.put(species,target);
            resetTarget(s);s.rethink();
            JobOperations.clearWorkTool(v);
            data.setDirty();
            return target==0?"Bu türün sürü hedefi kaldırıldı.":"Sürü hedefi kaydedildi.";
        }
        if (action.equals("workPay") || action.equals("workResume")) {
            if (role.equals("shepherd") && s.species.isEmpty()) return "Önce bakılacak hayvan türünü seç.";
            String blocked=WorkerEquipment.shiftBlocker(level,v);
            if (!blocked.isEmpty()) return blocked;
        }
        if ("workPay".equals(action)) {
            if (s.remaining > Integer.MAX_VALUE-SHIFT_SECONDS) return "Yeterli vardiya kredisi var.";
            int wage=VillageService.wage(level,v);
            if (!VillageService.pay(p,tr.belediye.Belediye.COIN,wage)) return "Bir vardiyanın maaşı "+wage+" madeni para.";
            VillageEconomy.earn(level,v,tr.belediye.Belediye.COIN,wage);
            if (role.equals("fisherman") && s.target==null && (s.remaining==0 || s.paused)) FishingSite.startSurvey(level,v);
            s.remaining+=SHIFT_SECONDS; s.paused=false; s.retry=0; s.activity="working"; s.status="Vardiya başladı.";
        } else if ("workStop".equals(action)) {
            s.paused=true;
            resetTarget(s);
            v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            v.getNavigation().stop();
            JobOperations.clearWorkTool(v);
            JobOperations.releaseFocus(v);
            s.status="Vardiya duraklatıldı.";
        } else if ("workResume".equals(action)) {
            if (s.remaining<=0 && s.cargo.isEmpty()) return "Önce bir vardiya maaşı öde.";
            if (role.equals("fisherman") && s.target==null && s.paused) FishingSite.startSurvey(level,v);
            s.paused=false; s.activity="working"; s.status="Vardiya devam ediyor.";
        } else return "Bilinmeyen çalışma işlemi.";
        if(!s.paused) WorkerEquipment.shiftStarted(level,v);
        s.rethink();data.setDirty(); return s.status;
    }
    public static void appendView(ServerPlayer p, Villager v, JsonObject view) {
        Shift s=WorkData.get(p.serverLevel().getServer()).shifts.get(v.getUUID());
        if (s!=null && (!s.cargo.isEmpty() || !s.stepStock.isEmpty() || !s.extraStepStock.isEmpty())) {
            JsonArray inventory=view.getAsJsonArray("inventory");
            int slot=42;
            for (var row:inventory) if (row.getAsJsonObject().has("slot")) slot=Math.max(slot,row.getAsJsonObject().get("slot").getAsInt()+1);
            var carried=new java.util.ArrayList<>(s.cargo);
            carried.add(s.stepStock);carried.addAll(s.extraStepStock);
            for (ItemStack stack:carried) {
                if(stack.isEmpty()) continue;
                String item=BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
                JsonObject row=new JsonObject();
                row.addProperty("slot",slot++); row.addProperty("item",item);row.addProperty("icon",item);
                VillageText.itemLabel(row,stack);
            if(stack==s.stepStock || s.extraStepStock.contains(stack))row.addProperty("stairStock",true);
            row.addProperty("count",stack.getCount());inventory.add(row);
            }
        }
        String role=view.get("roleId").getAsString();
        if (!WORKERS.contains(role)) return;
        var locations=PersonalDepots.assignedPositions(p.serverLevel(),v);
        JsonObject work=workSummary(p,v,role,s,locations);
        if(role.equals("farmer")) work.add("cropOptions",FarmerJobs.cropOptions(PersonalDepots.containersAt(p.serverLevel(),locations),s==null?"auto":s.crop));
        if (role.equals("miner")) {
            MineProducts.appendView(p.serverLevel(),s,work);
            work.addProperty("maySetMineProducts",s!=null?mayChooseSpecies(p,s):
                    !p.isSpectator());
        }
        if (role.equals("shepherd")) appendHerd(work,p,v,s,work.get("marked").getAsBoolean());
        view.add("work",work);
    }

    public static JsonObject liveWorkSummary(ServerPlayer p,Villager v,String role) {
        if (!WORKERS.contains(role)) return null;
        var shift=WorkData.get(p.serverLevel().getServer()).shifts.get(v.getUUID());
        return workSummary(p,v,role,shift,PersonalDepots.assignedPositions(p.serverLevel(),v));
    }

    private static JsonObject workSummary(ServerPlayer p,Villager v,String role,Shift s,java.util.List<BlockPos> locations) {
        boolean auto=role.equals("fisherman");
        boolean marked=WorkStatus.hasArea(p.serverLevel(),s,role);
        JsonObject work=new JsonObject();
        work.addProperty("wage",VillageService.wage(p.serverLevel(),v));
        work.addProperty("marked",marked);
        work.addProperty("chest",!locations.isEmpty());
        work.addProperty("autoArea",auto);
        work.addProperty("crop",s==null?"auto":s.crop);
        if (role.equals("lumberjack")) {
            work.addProperty("replant",s!=null && s.replant);
            work.addProperty("maySetReplant",s!=null?mayChooseSpecies(p,s):!p.isSpectator());
        }
        boolean leave=VillageService.onMaternityLeave(p.serverLevel(),v);
        work.addProperty("maternityLeave",leave);
        work.addProperty("remaining",s==null?0:s.remaining); work.addProperty("active",!leave
                && !ResidentBeds.missing(p.serverLevel(),v) && s!=null && !s.paused && s.remaining>0);
        work.addProperty("paused",s!=null && s.paused); work.addProperty("registered",VillageService.isRegistered(p.serverLevel(),v));
        work.addProperty("status",WorkStatus.forWorker(p.serverLevel(),v,role,locations).description());
        work.addProperty("area",auto?FishingSite.FISHING_RANGE+" blok · sandık merkezli kıyı":marked?coord(s.lo)+" → "+coord(s.hi):"");
        if (role.equals("shepherd")) {
            work.addProperty("speciesCount",s==null?0:s.species.size());
            work.addProperty("speciesLimit",VillageService.professionLevel(p.serverLevel(),v));
        }
        JsonArray depots=new JsonArray(); locations.forEach(pos->depots.add(coord(pos))); work.add("depots",depots);
        return work;
    }
    public static JsonObject herdView(ServerPlayer p,Villager v) {
        if(!VillageService.roleId(p.serverLevel(),v).equals("shepherd")) return null;
        Shift s=WorkData.get(p.serverLevel().getServer()).shifts.get(v.getUUID());
        boolean marked=s!=null && s.lo!=null && s.hi!=null && s.role.equals("shepherd") && s.dimension.equals(dim(p.serverLevel()));
        JsonObject herd=new JsonObject();
        appendHerd(herd,p,v,s,marked);
        return herd;
    }
    private static void appendHerd(JsonObject work,ServerPlayer p,Villager v,Shift s,boolean marked) {
        Map<String,Integer> present=marked?AnimalPen.population(p.serverLevel(),s.lo,s.hi):Map.of();
        Set<String> chosen=s==null?Set.of():s.species;
        Set<String> all=new java.util.TreeSet<>(present.keySet());
        all.addAll(chosen);
        JsonArray rows=new JsonArray();
        for(String id:all) {
            JsonObject animal=new JsonObject();
            animal.addProperty("id",id);
            animal.addProperty("selected",chosen.contains(id));
            animal.addProperty("present",present.containsKey(id));
            animal.addProperty("population",present.getOrDefault(id,0));
            animal.addProperty("target",s==null?0:s.herdTargets.getOrDefault(id,0));
            rows.add(animal);
        }
        work.add("species",rows);
        work.addProperty("speciesCount",chosen.size());
        work.addProperty("speciesLimit",VillageService.professionLevel(p.serverLevel(),v));
        work.addProperty("mayChooseSpecies",s!=null && mayChooseSpecies(p,s));
    }
    private static boolean mayChooseSpecies(ServerPlayer p,Shift s) {
        return !p.isSpectator();
    }
    private static void resetTarget(Shift s) { s.target=null; s.workTrail.clear(); s.finishTick=0; s.travelSeconds=0; s.retry=0; s.continueWork=false; }
    public static void equipmentChanged(ServerLevel level,Villager worker) {
        Shift shift=WorkData.get(level.getServer()).shifts.get(worker.getUUID());
        if(shift!=null) shift.rethink();
    }
    public static boolean hasFreeTime(ServerLevel level,Villager v) {
        Shift s=WorkData.get(level.getServer()).shifts.get(v.getUUID());
        return s==null || VillageService.onMaternityLeave(level,v) || !s.unloading && (s.paused || s.remaining<=0 || "blocked".equals(s.activity));
    }
    public static void tickVillager(Villager v) {
        if (!(v.level() instanceof ServerLevel level) || v.isBaby() || !v.isAlive()) return;
        if(tr.belediye.core.ResidentBeds.missing(level,v))return;
        WorkData data=WorkData.get(level.getServer()); Shift s=data.shifts.get(v.getUUID());
        if (s==null) return;
        // Wake once after a successful action or on reaching a new waypoint. Keep idle
        // searches, stalled routes and failed jobs on their normal one-second clock.
        if (v.tickCount%20!=0 && v.tickCount!=s.finishTick && !s.continueWork
                && (s.target==null || s.finishTick!=0 || s.retry>0 || s.paused || s.unloading
                    || s.workTrail.contains(v.blockPosition()) || !JobOperations.reachedWorkStep(v))) return;
        s.continueWork=false;
        if (!s.dimension.equals(dim(level)) || !VillageService.isRegistered(level,v)
                || VillageService.onMaternityLeave(level,v)) return;
        // Old saves kept each harvest separately. Move it into the same real pockets as new output.
        for (int i=0; i<s.cargo.size();) {
            ItemStack rest=v.getInventory().addItem(s.cargo.get(i));
            if (rest.isEmpty()) s.cargo.remove(i);
            else {s.cargo.set(i,rest); i++;}
            data.setDirty();
        }
        if (v.isSleeping() || v.getBrain().isActive(Activity.PANIC) || v.getBrain().isActive(Activity.HIDE)
                || v.getBrain().isActive(Activity.RAID) || v.getBrain().hasMemoryValue(MemoryModuleType.NEAREST_HOSTILE)) {
            JobOperations.clearWorkTool(v); s.finishTick=0; s.rethink(); return;
        }
        String role=VillageService.roleId(level,v);
        if (!tr.belediye.core.WorkerEquipment.blocked(level,v).isEmpty()) {JobOperations.clearWorkTool(v);s.rethink();return;}
        if (!s.role.equals(role) && !s.unloading) return;
        var depots=PersonalDepots.positions(level,v);
        if (depots.isEmpty()) {JobOperations.clearWorkTool(v);s.activity="blocked";s.status=WorkStatus.NEEDS_DEPOT;return;}
        if (WorkStatus.NEEDS_DEPOT.equals(s.status)) {
            var current=WorkStatus.forWorker(level,v,role,depots);
            s.activity=current.state();
            s.status=current.description();
            data.setDirty();
        }
        boolean evening=evening(level,v,depots);
        if (!evening && !VillageDawn.night(level) && !s.paused && role.equals("lumberjack") && s.role.equals(role) && s.lo!=null && tendSaplings(level,v,s)) {
            s.statusTick=level.getGameTime();s.evaluatedDelivery=false;
            return;
        }
        boolean carrying=hasDeliveryCargo(v,s,role);
        if (carrying && (evening || s.remaining<=0 || !s.cargo.isEmpty() || full(v.getInventory()))) {
            if (!s.unloading) {s.unloading=true; resetTarget(s); JobOperations.clearWorkTool(v); data.setDirty();}
        }
        if (s.unloading && carrying) {
            if (role.equals("fisherman")) FishingChunks.keepActive(level,v);
            s.statusTick=level.getGameTime();s.evaluatedDelivery=true;
            deliver(level,v,s,depots);
            if(evening && s.activity.equals("blocked")) goHome(level,v,role);
            data.setDirty(); return;
        }
        if (s.unloading) {s.unloading=false;data.setDirty();}
        if (s.paused || !s.role.equals(role)) return;
        if (evening || VillageDawn.night(level)) {
            JobOperations.clearWorkTool(v);
            if(s.target!=null || s.finishTick!=0) {resetTarget(s);JobOperations.releaseFocus(v);}
            s.saplingTarget=null;
            boolean leaving=goHome(level,v,role);
            s.rethink(); s.activity="resting"; s.status=leaving?"Yatağına dönüyor.":"Gece dinleniyor."; return;
        }
        if (s.remaining<=0 || !role.equals("fisherman") && s.lo==null) return;
        if (role.equals("fisherman")) FishingChunks.keepActive(level,v);
        if (role.equals("shepherd") && s.species.isEmpty()) {s.status="Bakılacak hayvan türünü seç.";return;}
        if (role.equals("farmer")) s.tendingUntil=level.getGameTime()+20;
        if (s.retry>0) {s.retry--;return;}
        s.statusTick=level.getGameTime();s.evaluatedDelivery=false;
        if (!role.equals("fisherman") && !role.equals("lumberjack") && (!level.hasChunkAt(s.lo) || !level.hasChunkAt(s.hi))) {
            s.activity="waiting"; s.status="Çalışma alanının yüklenmesini bekliyor.";return;
        }
        if (s.target==null && s.lo!=null && (role.equals("farmer") || role.equals("lumberjack") || role.equals("shepherd"))
                && WorkCommute.toArea(level,v,s.lo,s.hi)) {
            s.activity="working";s.status="Çalışma alanına dönüyor.";return;
        }
        if(role.equals("shepherd") && s.target!=null) {
            BlockPos live=AnimalPen.liveTarget(level,v,s.lo,s.hi);
            if(!s.target.equals(live)) {
                resetTarget(s);JobOperations.clearWorkTool(v);JobOperations.releaseFocus(v);s.target=live;
            }
        }
        Container supplies=role.equals("miner") ? null : PersonalDepots.containersAt(level,depots);
        if (s.target==null) {
            s.stairNotice="";
            s.target=JobOperations.findTarget(level,role,s.lo,s.hi,v,supplies);
            if (s.target==null) {
                JobOperations.clearWorkTool(v);
                if (!s.stairNotice.isEmpty()) {s.status=s.stairNotice;return;}
                if (!role.equals("farmer")) {
                    s.activity="waiting";
                    s.status=switch(role) {
                        case "shepherd" -> s.penWaitReason.isEmpty()?"Hayvan, uygun yem veya toplanacak ürün bekliyor.":s.penWaitReason;
                        case "fisherman" -> FishingSite.FISHING_RANGE+" blok içinde sandığına göre uygun kıyı arıyor (önce okyanus).";
                        case "lumberjack" -> {
                            BlockPos root=ForestSearch.inaccessibleRoot(v);
                            if(root!=null) {
                                s.activity="blocked";
                                yield "Ağaç bulundu ("+root.toShortString()+"). Köküne ulaşabileceği bir yürüyüş yolu yok.";
                            }
                            if(hasSaplings(v.getInventory())) {
                                if(LumberjackJobs.searchPending(v,true)) yield "Taşıdığı fidanlar için dikim yeri arıyor.";
                                if(!LumberjackJobs.searchPending(v,false)) yield "Fidanlar cebinde. Alanda uygun dikim yeri veya kesilecek ağaç bekliyor.";
                            }
                            yield LumberjackJobs.searchPending(v,false)?"Çalışma alanında ağaç arıyor.":"Alanda kesilecek ağaç bekliyor.";
                        }
                        default -> "İşaretli alanda erişilebilir kazı hedefi arıyor.";
                    };
                }
                boolean searching=role.equals("lumberjack") && LumberjackJobs.searchPending(v,false)
                        || role.equals("fisherman") && FishingSite.searching(v);
                if(searching) s.activity="working";
                s.retry=searching?0:4;return;
            }
        }
        s.activity="working";
        BlockPos approach=JobOperations.approach(level,role,s.target,v);
        boolean fishing=role.equals("fisherman");
        if (approach==null) {
            JobOperations.unreachable(level,role,v,s.target);
            JobOperations.releaseFocus(v);
            resetTarget(s);
            JobOperations.clearWorkTool(v);
            v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            v.getNavigation().stop();
            if(role.equals("miner")) {
                s.activity="blocked";s.stairNotice=MiningFooting.NO_SIDE;s.status=s.stairNotice;
            } else {
                s.activity="waiting";s.status=fishing?"Av yeri değişti. Uygun bir kıyı arıyor.":"Ulaşılabilir yeni iş hedefi arıyor.";
            }
            return;
        }
        boolean arrived;
        if(role.equals("miner")) {
            arrived=Quarry.atWorkFace(level,v,s.target);
            if(!arrived) JobOperations.walkToMiningSide(v,approach);
        } else if(role.equals("lumberjack")) {
            var face=LumberjackJobs.workFace(v,s.target,v.getEyePosition());
            if(face!=null && !face.equals(s.target)) {
                JobOperations.clearWorkTool(v);
                WorkerEquipment.hide(v);
                v.getLookControl().setLookAt(Vec3.atCenterOf(face));
                WorkerEquipment.swing(v);
                level.destroyBlock(face,true,v);
                s.finishTick=0;
                return;
            }
            arrived=face!=null;
            if(!arrived) JobOperations.walkForWork(v,new WalkTarget(approach,.62F,0),20);
        } else if(role.equals("farmer") && WorkApproach.farmReach(v,s.target,v.position(),v.getEyePosition(),4.5)) {
            arrived=true;
        } else arrived=fishing?walkToFishingBank(level,v,s.target,approach):walkWithinReach(v,s.target,approach);
        if (!arrived) {
            JobOperations.clearWorkTool(v);
            s.finishTick=0;
            s.status=fishing?"Olta atacağı kıyıya gidiyor.":"İş yerine gidiyor.";
            // Following a switchback can take the miner farther from the target, yet still make progress.
            if(s.workTrail.size()<1024 && s.workTrail.add(v.blockPosition())) s.travelSeconds=0;
            if(s.travelSeconds==7) {
                WorkApproach.invalidate(v);
                if(role.equals("miner")) Quarry.replan(v);
                JobOperations.releaseFocus(v);
            }
            if (++s.travelSeconds>=25) {
                JobOperations.unreachable(level,role,v,s.target);
                resetTarget(s);JobOperations.clearWorkTool(v);s.retry=5;s.activity="blocked";s.status="Hedefe giden yol kapalı.";
            }
            return;
        }
        v.getLookControl().setLookAt(Vec3.atCenterOf(s.target));
        if (s.finishTick==0) s.finishTick=v.tickCount+VillageService.workDuration(level,v,JobOperations.workTicks(level,role,s.target,v));
        JobOperations.startWork(level,role,s.target,v,Math.max(0,s.finishTick-v.tickCount));
        s.status="Çalışıyor.";
        if (v.tickCount<s.finishTick) return;
        BlockPos workedAt=s.target;
        var minedState=role.equals("miner") ? level.getBlockState(workedAt) : null;
        var result=JobOperations.perform(level,role,workedAt,v,s.lo,s.hi,supplies);
        resetTarget(s); s.status=result.status();
        if (result.worked()) {
            if (minedState!=null) Quarry.mined(v,workedAt);
            for (ItemStack drop:result.drops()) {
                VillageService.produced(level,v,drop);
                ItemStack rest=v.getInventory().addItem(drop);
                if (!rest.isEmpty()) s.cargo.add(rest);
            }
            VillageService.recordCompletedJob(level,v,result.status()+" ("+workedAt.toShortString()+")");
            if (minedState==null) VillageService.creditWork(level,v);
            else VillageService.creditWork(level,v,OreTypes.miningXp(minedState));
            s.remaining=Math.max(0,s.remaining-(role.equals("fisherman")?6:2));
            s.continueWork=s.remaining>0;
        } else {s.activity="waiting"; s.retry=3;}
        data.setDirty();
    }

    public static int cropGrowthBonus(ServerLevel level,BlockPos crop) {
        if (VillageDawn.night(level)) return 0;
        int best=0;
        for (var entry:WorkData.get(level.getServer()).shifts.entrySet()) {
            Shift s=entry.getValue();
            if (s.tendingUntil<level.getGameTime() || s.paused || s.unloading || s.remaining<=0 || s.lo==null ||
                    !s.role.equals("farmer") || !s.dimension.equals(dim(level)) ||
                    !FarmPlot.tends(s,crop)) continue;
            if(level.getEntity(entry.getKey()) instanceof Villager v && v.isAlive() && !v.isSleeping()
                    && !VillageService.onMaternityLeave(level,v)
                    && !v.getBrain().isActive(Activity.PANIC) && !v.getBrain().isActive(Activity.HIDE)
                    && !v.getBrain().isActive(Activity.RAID) && !v.getBrain().hasMemoryValue(MemoryModuleType.NEAREST_HOSTILE)
                    && tr.belediye.core.WorkerEquipment.blocked(level,v).isEmpty())
                best=Math.max(best,2*(VillageService.professionLevel(level,v)-1));
        }
        return best;
    }
    private static boolean hasSaplings(Container bag) {
        for (int i=0;i<bag.getContainerSize();i++)
            if (LumberjackJobs.isSapling(bag.getItem(i))) return true;
        return false;
    }
    static boolean hasDeliveryCargo(Villager v,Shift s,String role) {
        return !s.cargo.isEmpty() || (role.equals("lumberjack")?hasTimberCargo(v.getInventory()):!v.getInventory().isEmpty());
    }
    static boolean evening(ServerLevel level,Villager v,java.util.List<BlockPos> depots) {
        double closest=depots.stream().mapToDouble(pos->pos.distSqr(v.blockPosition())).min().orElse(0);
        int advance=Math.min(3000,Math.max(300,(int)Math.sqrt(closest)*8));
        return level.dimensionType().hasSkyLight() && VillageDawn.restTime(level,advance);
    }
    private static boolean hasTimberCargo(Container bag) {
        for(int i=0;i<bag.getContainerSize();i++)
            if(!bag.getItem(i).isEmpty() && !LumberjackJobs.isSapling(bag.getItem(i))) return true;
        return false;
    }
    /** Finish planting the existing harvest before unloading or starting another cut. */
    private static boolean tendSaplings(ServerLevel level,Villager v,Shift s) {
        boolean carrying=hasSaplings(v.getInventory());
        s.tendingSaplings=false;
        if (!s.replant && !carrying && s.remaining<=0) return false;
        if (level.dimensionType().hasSkyLight() && VillageDawn.restTime(level,0)) {
            s.saplingTarget=null;
            if (carrying) {
                s.activity="resting";s.status="Fidanları sabah dikmek üzere dinleniyor.";s.tendingSaplings=true;
                JobOperations.clearWorkTool(v);
            }
            return carrying;
        }
        long now=level.getGameTime();
        if (s.saplingTarget==null && now<s.nextSaplingSearch) return false;
        if (LumberjackJobs.collectDrops(level,v,s.lo,s.hi)) {
            VillageService.recordCompletedJob(level,v,"Yere düşen orman ürününü topladı. ("+v.blockPosition().toShortString()+")");
            carrying=hasSaplings(v.getInventory());
            if(s.collectingForestDrop) s.saplingTarget=null;
        }
        if (s.collectingForestDrop && s.saplingTarget!=null && !LumberjackJobs.pickupAt(level,v,s.lo,s.hi,s.saplingTarget))
            s.saplingTarget=null;
        if (s.saplingTarget==null) {
            BlockPos target=carrying?LumberjackJobs.findPlanting(level,v,s.lo,s.hi):null;
            s.collectingForestDrop=target==null && !(carrying && LumberjackJobs.searchPending(v,true));
            if (s.collectingForestDrop) target=LumberjackJobs.findPickup(level,v,s.lo,s.hi);
            if (target==null) {
                if(!carrying && s.replant && s.remaining>0 && LumberjackJobs.restock(level,v,s)) {
                    resetTarget(s);
                    JobOperations.clearWorkTool(v);
                    return true;
                }
                boolean searching=carrying && LumberjackJobs.searchPending(v,true);
                s.nextSaplingSearch=now+(searching?1:carrying?60:20);
                if (searching && s.remaining<=0) {
                    JobOperations.clearWorkTool(v);
                    s.tendingSaplings=true;s.activity="working";s.status="Fidanları için dikim yeri arıyor.";
                    return true;
                }
                return false;
            }
            resetTarget(s);JobOperations.clearWorkTool(v);
            s.saplingTarget=target;s.saplingWalkFrom=v.blockPosition();s.saplingProgressAt=now;
        }
        s.tendingSaplings=true;s.activity="working";
        s.status=s.collectingForestDrop?"Alana düşen fidanı veya elmayı toplamaya gidiyor.":"Topladığı fidanları çalışma alanına dikiyor.";
        BlockPos target=s.saplingTarget;
        BlockPos feet=WorkApproach.next(level,v,target);
        if(feet==null) {
            LumberjackJobs.unreachable(v,target);s.saplingTarget=null;s.nextSaplingSearch=now;
            JobOperations.releaseFocus(v);return true;
        }
        if (walkWithinReach(v,target,feet) && (s.collectingForestDrop?LumberjackJobs.takeAt(level,v,s.lo,s.hi,target)
                :LumberjackJobs.performSaplingTask(level,v,s.lo,s.hi,target))) {
            VillageService.recordCompletedJob(level,v,(s.collectingForestDrop?"Yere düşen ürünü topladı.":"Fidan dikti.")+" ("+target.toShortString()+")");
            s.saplingTarget=null;s.nextSaplingSearch=0;
            WorkData.get(level.getServer()).setDirty();
        } else if (v.blockPosition().distSqr(s.saplingWalkFrom)>=4) {
            s.saplingWalkFrom=v.blockPosition();s.saplingProgressAt=now;
        } else if (now-s.saplingProgressAt>=120) {
            LumberjackJobs.unreachable(v,target);s.saplingTarget=null;s.nextSaplingSearch=now+20;
        }
        return true;
    }
    static boolean full(Container bag) {
        for(int i=0;i<bag.getContainerSize();i++) {
            ItemStack stack=bag.getItem(i);
            if(stack.isEmpty() || stack.getCount()<stack.getMaxStackSize()) return false;
        }
        return true;
    }
    private static boolean accepts(Container chest,Container bag,boolean keepSaplings) {
        for (int i=0;i<bag.getContainerSize();i++) {
            ItemStack item=bag.getItem(i);
            if (item.isEmpty() || keepSaplings && LumberjackJobs.isSapling(item)) continue;
            for (int j=0;j<chest.getContainerSize();j++) {
                ItemStack in=chest.getItem(j);
                if (chest.canPlaceItem(j,item) && (in.isEmpty() || ItemStack.isSameItemSameTags(item,in)
                        && in.getCount()<Math.min(in.getMaxStackSize(),chest.getMaxStackSize()))) return true;
            }
        }
        return false;
    }

    private static void deliver(ServerLevel level,Villager v,Shift s,java.util.List<BlockPos> depots) {
        long now=level.getGameTime();
        BlockPos target=null;
        boolean blockedPath=false, inaccessible=false, lacksSpace=false, unloaded=false;
        double distance=Double.MAX_VALUE;
        for (BlockPos pos:depots) {
            if (s.retryDepotAfter.getOrDefault(pos,0L)>now) {blockedPath=true;continue;}
            double nextDistance=pos.distSqr(v.blockPosition());
            if (nextDistance>=distance) continue;
            if (!level.hasChunkAt(pos)) {unloaded=true;continue;}
            Container c=PersonalDepots.container(level,v,pos);
            if (c==null) {inaccessible=true;continue;}
            if (!accepts(c,v.getInventory(),s.role.equals("lumberjack"))) {lacksSpace=true;continue;}
            if(!s.role.equals("miner") && !canWorkFrom(v,pos,v.position(),v.getEyePosition())
                    && FishingRoute.depotStep(level,v,pos)==null) {
                s.retryDepotAfter.put(pos,now+100);blockedPath=true;continue;
            }
            target=pos;distance=nextDistance;
        }
        if (target==null) {
            if(unloaded && JobOperations.leaveMine(level,v,depots.get(0))) {
                s.activity="working";
                s.status=s.stairNotice;
                return;
            }
            s.activity="blocked";
            s.deliveryTarget=null;
            if (blockedPath) s.status="Teslimat sandığına yürünebilir rota bulunamadı. Yeniden deneyecek.";
            else if (unloaded) {
                s.activity="waiting";
                s.status="Kullanabileceği diğer sandıkların bulunduğu bölgenin yüklenmesini bekliyor.";
            }
            else if (inaccessible) s.status="Atanmış sandık açılamıyor. Üstünü ve çevresini kontrol et.";
            else if (lacksSpace) s.status="Sandıkta taşıdığı ürünler için yer yok. Sandıkta yer aç.";
            else s.status="Ürünleri için bir teslimat sandığı ata.";
            return;
        }
        s.activity="working";
        if (!target.equals(s.deliveryTarget)) {s.deliveryTarget=target;s.deliveryTrail.clear();s.deliverySeconds=0;}
        if (JobOperations.leaveMine(level,v,target)) {s.status=s.stairNotice.isEmpty()?"Madenden çıkıyor.":s.stairNotice;return;}
        if (!canWorkFrom(v,target,v.position(),v.getEyePosition())) {
            BlockPos step=FishingRoute.depotStep(level,v,target);
            if(step==null) {
                s.activity="waiting";
                s.status=level.hasChunkAt(target)?"Teslimat sandığına ulaşabileceği bir rota bulamadı.":"Teslimat sandığının bulunduğu bölgenin yüklenmesini bekliyor.";
                if(depots.size()>1) s.retryDepotAfter.put(target,now+100);
                return;
            }
            JobOperations.walkForWork(v,new WalkTarget(step,.62F,0),20);
            s.status="Ürünleri sandığa taşıyor.";
            if(s.deliveryTrail.size()<1024 && s.deliveryTrail.add(v.blockPosition())) s.deliverySeconds=0;
            if(s.deliverySeconds==7) {
                FishingRoute.forgetDelivery(v);
                JobOperations.releaseFocus(v);
            }
            if (++s.deliverySeconds>=18) {
                s.activity="waiting";s.status="Sandık yolunda ilerleyemedi. Rotayı yeniden arayacak.";
                FishingRoute.forgetDelivery(v);
                s.retryDepotAfter.put(target,now+(depots.size()>1?200:60));s.deliveryTarget=null;
            }
            return;
        }
        Container c=PersonalDepots.container(level,v,target);
        if (c==null) {
            s.retryDepotAfter.put(target,now+60);
            s.activity="waiting";s.status="Sandık kullanılamıyor. Diğer sandıkları kontrol ediyor.";
            return;
        }
        int delivered=0;
        for (int i=0;i<v.getInventory().getContainerSize();i++) {
            ItemStack item=v.getInventory().getItem(i);
            int before=item.getCount();
            if (!s.role.equals("lumberjack") || !LumberjackJobs.isSapling(item)) deposit(c,item);
            delivered+=before-item.getCount();
        }
        if(delivered>0) VillageService.recordCompletedJob(level,v,delivered+" eşya sandığa bırakıldı. ("+target.toShortString()+")");
        v.getInventory().setChanged();
        s.deliveryTarget=null;
        s.status=hasDeliveryCargo(v,s,s.role)?"Kalan ürünler için başka bir sandık arıyor.":"Ürünleri sandığa bıraktı.";
    }

    private static boolean goHome(ServerLevel level,Villager v,String role) {
        // The delivery buffer is for depositing cargo, not a signal to walk to bed early.
        if (VillageDawn.seasonal(level) && !VillageDawn.restTime(level,0)) return false;
        if (NightRest.tick(level,v)) return true;
        var home=v.getBrain().getMemory(MemoryModuleType.HOME).filter(h->h.dimension().equals(level.dimension()));
        if(home.isEmpty()) return false;
        BlockPos bed=home.get().pos();
        if(JobOperations.leaveMine(level,v,bed)) return true;
        if(role.equals("fisherman")) FishingChunks.keepActive(level,v);
        if(v.blockPosition().distSqr(bed)<=9 || v.blockPosition().distSqr(bed)>FishingSite.FISHING_RANGE*FishingSite.FISHING_RANGE || !level.hasChunkAt(bed)) return false;
        BlockPos step=FishingRoute.depotStep(level,v,bed);
        if(step==null) return false;
        JobOperations.walkForWork(v,new WalkTarget(step,.62F,0),20);
        return true;
    }

    private static boolean walkToFishingBank(ServerLevel level,Villager v,BlockPos cast,BlockPos bank) {
        if (FishingSite.atBank(level,v,cast,bank)) return true;
        BlockPos step=FishingSite.nextFishingStep(v,bank);
        if (step!=null) JobOperations.walkForWork(v,new WalkTarget(step,.62F,0),20);
        return false;
    }
    static boolean approachDepot(ServerLevel level,Villager v,BlockPos chest) {
        if (canWorkFrom(v,chest,v.position(),v.getEyePosition())) return true;
        BlockPos step=FishingRoute.depotStep(level,v,chest);
        if (step!=null) JobOperations.walkForWork(v,new WalkTarget(step,.62F,0),20);
        return false;
    }
    private static boolean walkWithinReach(Villager v, BlockPos pos, BlockPos approach) {
        if (canWorkFrom(v,pos,v.position(),v.getEyePosition())) return true;
        JobOperations.walkForWork(v,new WalkTarget(approach,.62F,approach.equals(pos)?1:0),20);
        return false;
    }
    static boolean canWorkFrom(Villager v,BlockPos pos,Vec3 feet,Vec3 eye) {
        Vec3 center=Vec3.atCenterOf(pos);
        if (feet.distanceToSqr(center)<=9) {
            // An adjacent trunk's upper log can hide the centre of the bottom log, while its near face
            // is plainly accessible. Aim just inside that face as a player would.
            double x=net.minecraft.util.Mth.clamp(eye.x,pos.getX()+.02,pos.getX()+.98);
            double z=net.minecraft.util.Mth.clamp(eye.z,pos.getZ()+.02,pos.getZ()+.98);
            if (canReach(v,pos,eye,new Vec3(x,center.y,z)) || canReach(v,pos,eye,center)) return true;
        }
        return false;
    }
    private static boolean canReach(Villager v, BlockPos target, Vec3 eye, Vec3 point) {
        var hit=v.level().clip(new ClipContext(eye,point,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,v));
        return hit.getType()==HitResult.Type.MISS || hit.getBlockPos().equals(target);
    }
    private static void deposit(Container depot, ItemStack carried) {
        for (int i=0;i<depot.getContainerSize() && !carried.isEmpty();i++) {
            ItemStack in=depot.getItem(i);
            if (!depot.canPlaceItem(i,carried) || !in.isEmpty() && !ItemStack.isSameItemSameTags(in,carried)) continue;
            int take=Math.min(carried.getCount(),Math.min(depot.getMaxStackSize(),carried.getMaxStackSize())-in.getCount());
            if (take<=0) continue;
            if (in.isEmpty()) depot.setItem(i,carried.split(take)); else {in.grow(take); carried.shrink(take);}
            depot.setChanged();
        }
    }
    public static void onDeath(Villager v) {
        if (!(v.level() instanceof ServerLevel level)) return;
        WorkData data=WorkData.get(level.getServer());
        Shift s=data.shifts.remove(v.getUUID());
        if (s != null) {
            for (ServerLevel depotLevel:level.getServer().getAllLevels()) {
                if (s.dimension.equals(dim(depotLevel))) s.depots.forEach(pos->PersonalDepots.wakeAdjacentHoppers(depotLevel,pos));
            }
            data.setDirty();
        }
    }
}
