package tr.belediye.work;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.schedule.Activity;
import java.util.List;
import tr.belediye.core.WorkerEquipment;
import tr.belediye.core.VillageService;

/** A snapshot never starts a job or loads an entity's chunk. */
public record WorkStatus(String state,String description,String currentGoal,String waitReason) {
    public static final WorkStatus MATERNITY=waiting("maternity","Doğuma kadar dinlenmek","Doğum izninde");
    public static final WorkStatus NO_BED=waiting("blocked","Belediye masasında beklemek","Köylüye yatak ata.");
    public static final WorkStatus BED_ROUTE=waiting("blocked","Atanmış yatağa gitmek","Yatağa ulaşılamıyor. Yolu aç veya yatağı değiştir.");
    public static final WorkStatus SHELTER=waiting("blocked","Golem düzeneğinde kalmak","Korunan bölme. Yatak ataması bekliyor.");
    public static final WorkStatus DESK_ROUTE=waiting("blocked","Belediye masasına gitmek","Masaya yol yok. Köylüye yatak ata veya yolu aç.");
    static final String NEEDS_DEPOT = "Köylüye sandık ata.";
    public boolean attention() {return state.equals("blocked") || state.equals("ready");}
    public static WorkStatus active(String state,String goal) {return new WorkStatus(state,goal,goal,"");}
    public static WorkStatus waiting(String state,String goal,String reason) {return new WorkStatus(state,reason,goal,reason);}
    private static String at(String goal,BlockPos pos) {
        return pos==null?goal:goal+" ("+pos.toShortString()+")";
    }
    public static WorkStatus interruption(Villager v) {
        if(v.level() instanceof ServerLevel level && !level.isPositionEntityTicking(v.blockPosition()))
            return waiting("inactive","Köylünün bulunduğu bölgede göreve dönmek","Bölge yüklü. Köylülerin burada hareket edebilmesi için bölgenin etkinleşmesini bekliyor.");
        if(v.getBrain().isActive(Activity.PANIC) || v.getBrain().isActive(Activity.HIDE)
                || v.getBrain().isActive(Activity.RAID) || v.getBrain().hasMemoryValue(MemoryModuleType.NEAREST_HOSTILE))
            return waiting("waiting","Güvenli bir yere gitmek","Tehlike geçene kadar göreve ara verdi.");
        if(v.isSleeping()) return waiting("resting","Yatağında dinlenmek","Sabah uyanmak üzere yatağında uyuyor.");
        return null;
    }

    public static WorkStatus forWorker(ServerLevel level,Villager v,String role) {
        return forWorker(level,v,role,PersonalDepots.assignedPositions(level,v));
    }

    /** A resident can still be delivering products from a shift after their profession changed. */
    public static boolean finishingPreviousShift(ServerLevel level,Villager v,String role) {
        var s=WorkData.get(level.getServer()).shifts.get(v.getUUID());
        return s!=null && s.unloading && s.dimension.equals(level.dimension().location().toString())
                && LaborService.hasDeliveryCargo(v,s,role);
    }

    static WorkStatus forWorker(ServerLevel level,Villager v,String role,List<BlockPos> depots) {
        if(VillageService.onMaternityLeave(level,v))return MATERNITY;
        if(tr.belediye.core.ResidentBeds.missing(level,v))return NO_BED;
        if(NightRest.unreachable(level,v))return BED_ROUTE;
        WorkStatus interruption=interruption(v);
        if(interruption!=null) return interruption;
        if(!VillageService.isRegistered(level,v))
            return waiting("blocked","Belediyeye kaydolmak","Çalışmaya başlayabilmesi için bir belediyeye kaydolmalı.");
        var s=WorkData.get(level.getServer()).shifts.get(v.getUUID());
        String equipment=WorkerEquipment.blocked(level,v);
        if(!equipment.isEmpty()) return waiting("blocked",WorkerEquipment.lacksRepairFunds(level,v)
                ? "Onarım için belediye kasasında 1.800 madeni para gerekiyor." : "Çalışma ekipmanını hazır etmek",equipment);
        if(s==null || depots.isEmpty())
            return waiting("blocked","Ürünleri için bir sandık edinmek","Ürünlerini bırakabilmesi için bir sandık ata.");
        boolean evening=LaborService.evening(level,v,depots);
        boolean daylight=!evening && !tr.belediye.core.VillageDawn.night(level);
        boolean fresh=s.statusTick>=0 && level.getGameTime()-s.statusTick<=100;
        boolean planting=daylight && !s.paused && s.tendingSaplings && fresh && role.equals("lumberjack");
        boolean delivering=!planting && (s.unloading || role.equals(s.role)
                && (evening || s.remaining<=0 || !s.cargo.isEmpty() || LaborService.full(v.getInventory())))
                && LaborService.hasDeliveryCargo(v,s,role);
        if(!delivering && !hasArea(level,s,role))
            return waiting("blocked","Çalışma alanına gitmek","Çalışma alanının iki köşesini işaretle.");
        if(!delivering && role.equals("shepherd") && s.species.isEmpty())
            return waiting("blocked","Ağıldaki hayvanları yönetmek","Ağılda bakacağı hayvan türünü seç.");
        if(!delivering && !planting) {
            if(s.remaining<=0) return waiting("blocked","Yeni vardiyaya başlamak","Vardiya için maaş bekliyor.");
            if(s.paused) return waiting("paused","Vardiyaya devam etmek","Vardiyası duraklatıldı.");
        }
        if(!daylight && !delivering) {
            String goal=s.activity.equals("resting") && JobOperations.walkingForWork(v) ? "Yatağına dönmek" : "Gece dinlenmek";
            return waiting("resting",goal,"Gündüz vardiyası sabah devam edecek.");
        }
        String goal;
        if(delivering) goal=at("Ürünleri atanmış sandığa bırakmak",s.deliveryTarget!=null && depots.contains(s.deliveryTarget)?s.deliveryTarget:null);
        else if(planting && !s.collectingForestDrop && s.saplingTarget==null && s.status.startsWith("Eksik fidan")) goal=s.status;
        else if(planting) goal=at(s.collectingForestDrop?"Düşen ürünü toplamak":"Fidanları dikmek",s.saplingTarget);
        else if(s.target!=null) goal=at(switch(role) {
            case "farmer" -> FarmerJobs.currentGoal(v);
            case "shepherd" -> AnimalPen.currentGoal(v);
            case "miner" -> "Bloğu kazmak";
            case "lumberjack" -> "Ağacı kesmek";
            case "fisherman" -> s.finishTick>0 ? "Oltadaki ısırığı almak" : "Olta atılacak kıyıya ulaşmak";
            default -> "İş yerine ulaşmak";
        },s.target);
        else if(fresh && role.equals("miner") && !s.stairNotice.isEmpty())
            goal=s.stairNotice.startsWith(MiningFooting.NO_SIDE)?"Kazı bloğunun yanında güvenli bir yere geçmek"
                    :s.activity.equals("blocked")?"Maden merdivenini kullanıma hazırlamak":s.stairNotice;
        else if(fresh && s.status.equals("Çalışma alanına dönüyor.")) goal=at("Çalışma alanına dönmek",s.lo);
        else goal=switch(role) {
            case "farmer" -> "Tarlada ekim veya hasada hazır yer bulmak";
            case "shepherd" -> "Seçilen sürünün bakımıyla ilgilenmek";
            case "miner" -> "Erişilebilir kazı hedefi bulmak";
            case "lumberjack" -> fresh && s.activity.equals("blocked") && ForestSearch.inaccessibleRoot(v)!=null
                    ? "Kesilecek ağaca ulaşmak" : "İşaretli ormanda ağaç veya dikim yeri bulmak";
            case "fisherman" -> "Balık tutulabilecek bir kıyı bulmak";
            default -> "Sonraki işe hazırlanmak";
        };
        // Only an observed decision in this work phase can identify a route, supply or harvest blocker.
        if(fresh && delivering==s.evaluatedDelivery && !NEEDS_DEPOT.equals(s.status) && !s.status.isBlank()
                && (s.activity.equals("blocked") || s.activity.equals("waiting")))
            return waiting(s.activity,goal,s.status);
        if(!delivering && s.target!=null && s.finishTick==0 && JobOperations.walkingForWork(v))
            return new WorkStatus("working","İş hedefine yürüyor · "+goal,goal,"");
        return active("working",goal);
    }

    static boolean hasArea(ServerLevel level,WorkData.Shift shift,String role) {
        return role.equals("fisherman") || shift!=null && shift.lo!=null && shift.hi!=null
                && role.equals(shift.role) && level.dimension().location().toString().equals(shift.dimension);
    }
}
