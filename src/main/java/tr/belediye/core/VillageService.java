package tr.belediye.core;

import tr.belediye.VillageText;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.item.Item;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import tr.belediye.Treasury;
import tr.belediye.work.CustomerAccess;
import tr.belediye.core.VillageCatalog.Offer;
import tr.belediye.core.VillageCatalog.Role;
import tr.belediye.core.VillageData.Book;
import tr.belediye.core.VillageData.Order;
import tr.belediye.core.VillageData.Resident;

public final class VillageService {
    public static final int REGISTRATION_RADIUS = 256;

    private static final TicketType<UUID> RECALL_TICKET = TicketType.create("belediye_recall", UUID::compareTo, 200);
    record Recall(UUID buyer, String dim, ChunkPos chunk, String hall, BlockPos desk, long ends) {}
    private VillageService() {}
    public record SignInfo(String name,int tier,int population){}
    public static SignInfo signInfo(ServerLevel level,String hall){
        var data=VillageData.get(level.getServer());
        var journal=data.journals.get(hall);
        if(journal==null)return new SignInfo("",1,0);
        int count=0;
        for(var r:data.residents.values())if(hall.equals(r.hall))count++;
        return new SignInfo(journal.name(),journal.tier,journal.population(count));
    }

    private static String dimension(ServerLevel level) { return level.dimension().location().toString(); }
    static String hallKey(ServerLevel level, BlockPos pos) { return Treasury.villageKey(level,pos); }
    public static void placed(ServerPlayer player,BlockPos desk){
        var data=VillageData.get(player.serverLevel().getServer());
        VillageJournal.of(data,hallKey(player.serverLevel(),desk)).placed(data,player.getUUID());
    }
    public static boolean visitDesk(ServerPlayer player,BlockPos desk){
        var level=player.serverLevel();
        if(!level.getBlockState(desk).is(tr.belediye.Belediye.DESK))return false;
        var data=VillageData.get(level.getServer());
        return VillageJournal.of(data,hallKey(level,desk)).visit(data,player);
    }
    public static boolean needsName(ServerPlayer player,BlockPos desk){
        var data=VillageData.get(player.serverLevel().getServer());
        return VillageJournal.of(data,hallKey(player.serverLevel(),desk)).mayName(player);
    }
    public static boolean nameTown(ServerPlayer player,BlockPos desk,String identity,String value){
        var data=VillageData.get(player.serverLevel().getServer());
        var hall=hallKey(player.serverLevel(),desk);
        return hall.equals(identity) && VillageJournal.of(data,hall).nameOnce(data,player,value);
    }
    private static long now(MinecraftServer server) { return server.overworld().getGameTime(); }
    private static String residentName(Villager v,Resident saved) {
        if (WorkerEquipment.showingWarning(v,saved)) return saved.name;
        if (v.hasCustomName()) return v.getCustomName().getString();
        if (saved!=null && !saved.name.isBlank()) return saved.name;
        return VillagerNames.generate(v.getUUID());
    }

    public static void nameChild(ServerLevel level,Villager first,Villager second,Villager child) {
        if(child==null || first==second)return;
        var residents=VillageData.get(level.getServer()).residents;
        var a=residentName(first,residents.get(first.getUUID()));
        var b=residentName(second,residents.get(second.getUUID()));
        Resident parentA=residents.get(first.getUUID()),parentB=residents.get(second.getUUID());
        var familyA=parentA==null?new Family(first.getUUID(),a):parentA.life.family;
        var familyB=parentB==null?new Family(second.getUUID(),b):parentB.life.family;
        if(!child.hasCustomName()) {
            var names=new java.util.TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
            String hall=parentA!=null && !parentA.hall.isEmpty()?parentA.hall:parentB==null?"":parentB.hall;
            for(var r:residents.values())if(r.hall.equals(hall)||r.life.descendant(first.getUUID())
                    ||r.life.descendant(second.getUUID()))names.add(r.name);
            boolean female=familyA.female;
            child.setCustomName(Component.literal(VillagerNames.child(child.getUUID(),female?b:a,female?a:b,names)));
        }
        VillageLife.parentage(child,first.getUUID(),second.getUUID(),a+" + "+b,
                Family.inherit(child.getUUID(),familyA.phenotype(first.getUUID()),familyB.phenotype(second.getUUID())),
                VillageLife.inheritTrait(child.getUUID(),parentA==null?VillageLife.initialTrait(first.getUUID()):parentA.life.trait,
                        parentB==null?VillageLife.initialTrait(second.getUUID()):parentB.life.trait));
    }
    public static void babyLoaded(ServerLevel level,Villager child) {
        VillageLife.baby(level,child);
    }
    public static void appearance(ServerLevel level,Villager v) {
        var data=VillageData.get(level.getServer());
        var r=data.residents.get(v.getUUID());
        if(r==null)return;
        long today=VillageDawn.today(level.getServer());
        r.life.syncChild(data,v,today);
        Family.sync(v,r,today);
    }
    public static int wage(ServerLevel level,Villager v) {
        var r=VillageData.get(level.getServer()).residents.get(v.getUUID());
        return r==null?1800:r.life.wage();
    }
    public static int workDuration(ServerLevel level,Villager v,int duration) {
        var data=VillageData.get(level.getServer());
        var r=data.residents.get(v.getUUID());
        if(r==null || r.hall.isEmpty())return duration;
        var journal=VillageJournal.of(data,r.hall);
        int bonus=r.life.speed()+2*journal.tier+journal.morale.speed();
        return bonus==0?duration:Math.max(1,(duration*100+v.getRandom().nextInt(100+bonus))/(100+bonus));
    }
    public static void produced(ServerLevel level,Villager v,ItemStack stack) {
        if(stack.isEmpty())return;
        var data=VillageData.get(level.getServer());
        var r=data.residents.get(v.getUUID());
        if(r==null||r.hall.isEmpty())return;
        VillageJournal.of(data,r.hall).items(VillagePrices.today(level.getServer()),"output",TradeCatalog.id(stack.getItem()),stack.getCount());
        data.setDirty();
    }
    static ServerLevel level(MinecraftServer server, String dim) {
        ResourceLocation id = ResourceLocation.tryParse(dim);
        return id == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
    }

    /** Keep home, meeting, panic and rest memories. Work and workstation acquisition belong to the municipality. */
    public static void tickVillager(Villager villager) {
        if (villager.isBaby() || !villager.isAlive() || !(villager.level() instanceof ServerLevel level)) return;
        boolean vanillaJob = villager.getVillagerData().getProfession() != VillagerProfession.NITWIT;
        if (!vanillaJob && villager.tickCount > 2 && villager.tickCount % 20 != 0) return;
        VillageData data = VillageData.get(level.getServer());
        Resident r = initialize(data, level, villager);
        if(r.life.age>=VillageLife.LIFESPAN && r.life.retired && !r.hall.isEmpty() && VillageJournal.of(data,r.hall).aging) {
            villager.kill();
            return;
        }
        ((ResidentOutfit)villager).belediye$setWealth(VillageEconomy.wealthStatus(r,villager));
        WorkerEquipment.tick(level,villager,r,data);
        if(villager.tickCount%20==0 && (r.hall.isEmpty() || r.bed!=null)) r.wishes.leisure(level,villager,r,data);
        if (r.hall.isEmpty() && (villager.tickCount <= 2 || villager.tickCount % 100 == 0)) {
            BlockPos desk = Treasury.enrollmentDesk(level, villager.blockPosition(), REGISTRATION_RADIUS);
            if (desk != null) enroll(level, data, villager, r, desk);
        }
        if(r.life.family.maternityLeave() || !r.hall.isEmpty() && r.bed==null)return;
        if(villager.tickCount%20==0 && !r.hall.isEmpty() && (r.role==Role.LIBRARIAN || r.role==Role.MERCHANT)
                && serving(level,villager) && !villager.isTrading()
                && !tr.belediye.work.WorkStatus.finishingPreviousShift(level,villager,r.role.id())
                && CustomerAccess.seekDryGround(level,villager)) return;
        if (r.order != null && !r.order.parcel.isEmpty() && villager.tickCount % 20 == 0) {
            approachBuyer(level, villager, r.order);
        }
    }
    static boolean serving(ServerLevel level,Villager villager) {
        return (!level.dimensionType().hasSkyLight() || !VillageDawn.restTime(level,0))
                && !villager.isSleeping() && !villager.getBrain().isActive(Activity.PANIC)
                && !villager.getBrain().isActive(Activity.HIDE) && !villager.getBrain().isActive(Activity.RAID)
                && !villager.getBrain().hasMemoryValue(MemoryModuleType.NEAREST_HOSTILE);
    }
    public static void browseBooks(ServerPlayer player,Villager librarian) {
        var level=player.serverLevel();
        var resident=VillageData.get(level.getServer()).residents.get(librarian.getUUID());
        if(resident!=null && resident.bed!=null && !resident.life.family.maternityLeave() && resident.role==Role.LIBRARIAN && serving(level,librarian)
                && player.distanceToSqr(librarian)<=64 && librarian.hasLineOfSight(player))
            tr.belediye.work.JobOperations.attendCustomer(librarian,player);
    }
    private record BlockedBuyerPath(Order order,BlockPos buyer,BlockPos worker,long expires) {}
    private static final Map<Villager,BlockedBuyerPath> blockedBuyerPaths=new java.util.WeakHashMap<>();
    static boolean buyerPathBlocked(ServerLevel level,Villager v,Order order,ServerPlayer buyer) {
        var blocked=blockedBuyerPaths.get(v);
        return blocked!=null && blocked.order==order && blocked.expires>=level.getGameTime()
                && blocked.buyer.equals(buyer.blockPosition()) && blocked.worker.equals(v.blockPosition());
    }
    private static void approachBuyer(ServerLevel level, Villager villager, Order order) {
        blockedBuyerPaths.remove(villager);
        ServerPlayer buyer = level.getServer().getPlayerList().getPlayer(order.buyer);
        if (!serving(level,villager) || buyer==null || buyer.level()!=level || !buyer.isAlive()
                || buyer.isSpectator() || villager.distanceToSqr(buyer)>256) {
            tr.belediye.work.JobOperations.releaseFocus(villager);
            return;
        }
        if(villager.distanceToSqr(buyer)<=9 && villager.hasLineOfSight(buyer)) {
            tr.belediye.work.JobOperations.attendCustomer(villager,buyer);
            return;
        }
        if(!CustomerAccess.approach(level,villager,buyer)) {
            blockedBuyerPaths.put(villager,new BlockedBuyerPath(order,buyer.blockPosition(),villager.blockPosition(),level.getGameTime()+20));
            tr.belediye.work.JobOperations.releaseFocus(villager);
        }
    }
    static Resident initialize(VillageData data, ServerLevel level, Villager villager) {
        Resident r = data.residents.get(villager.getUUID());
        VillagerProfession original = villager.getVillagerData().getProfession();
        String name = residentName(villager,r);
        if (r == null) {
            r = new Resident(villager.getUUID(), name, dimension(level), villager.blockPosition(), Role.fromVanilla(original));
            r.life.family.newFounder=!villager.hasCustomName() && !villager.isBaby();
            if (r.role == Role.LIBRARIAN) {
                for (MerchantOffer offer : villager.getOffers()) {
                    ItemStack item = offer.getResult();
                    if (item.is(Items.ENCHANTED_BOOK) && offer.getBaseCostA().is(Items.EMERALD)) {
                        r.books.add(new Book(item.getHoverName().getString(), Math.max(1, offer.getBaseCostA().getCount()), item.copy()));
                    }
                }
            }
            data.residents.put(r.id, r);
            data.setDirty();
        }
        if(r.life.baby) {
            r.life.syncChild(data,villager,VillageDawn.today(level.getServer()));
            if(r.life.baby)return r;
        }
        if (original != VillagerProfession.NITWIT) {
            villager.releasePoi(MemoryModuleType.JOB_SITE);
            villager.releasePoi(MemoryModuleType.POTENTIAL_JOB_SITE);
            villager.getBrain().eraseMemory(MemoryModuleType.JOB_SITE);
            villager.getBrain().eraseMemory(MemoryModuleType.POTENTIAL_JOB_SITE);
            villager.getBrain().eraseMemory(MemoryModuleType.SECONDARY_JOB_SITE);
            villager.setVillagerData(villager.getVillagerData().setProfession(VillagerProfession.NITWIT));
            villager.refreshBrain(level);
        }
        BlockPos pos = villager.blockPosition();
        if (!r.name.equals(name) || !r.dimension.equals(dimension(level))
                || (r.lastPos.getX() >> 4) != (pos.getX() >> 4) || (r.lastPos.getZ() >> 4) != (pos.getZ() >> 4)) {
            r.name = name; r.dimension = dimension(level); r.lastPos = pos.immutable();
            data.setDirty();
        }
        VillageEconomy.advance(data,r,VillageEconomy.day(level.getServer()));
        VillageEconomy.collectCarried(data,r,villager.getInventory());
        ((ResidentOutfit)villager).belediye$setOutfit(r.role.id());
        Family.sync(villager,r,VillageDawn.today(level.getServer()));
        return r;
    }
    public static boolean onMaternityLeave(ServerLevel level,Villager villager) {
        var resident=VillageData.get(level.getServer()).residents.get(villager.getUUID());
        return resident!=null && resident.life.family.maternityLeave();
    }
    public static String roleId(ServerLevel level, Villager villager) {
        Resident r = VillageData.get(level.getServer()).residents.get(villager.getUUID());
        return r == null ? Role.NONE.id() : r.role.id();
    }
    public static boolean isRegistered(ServerLevel level, Villager villager) {
        Resident r = VillageData.get(level.getServer()).residents.get(villager.getUUID());
        return r != null && !r.hall.isEmpty();
    }
    // An old save can contain a sleeping resident physically displaced from their bed.
    // Resolve by saved sleep position without loading any additional chunks.
    public static Villager sleepingResident(ServerLevel level,BlockPos head,BlockPos foot) {
        for(var r:VillageData.get(level.getServer()).residents.values()) {
            if(r.hall.isEmpty() || !(level.getEntity(r.id) instanceof Villager v) || !v.isAlive()) continue;
            if(v.getSleepingPos().filter(p->p.equals(head) || p.equals(foot)).isPresent()) return v;
        }
        return null;
    }
    public static void recordCompletedJob(ServerLevel level,Villager villager,String description) {
        var data=VillageData.get(level.getServer());
        var r=data.residents.get(villager.getUUID());
        if(r!=null && !r.lastJob.equals(description)) {
            r.lastJob=description;
            data.setDirty();
        }
    }
    public static void creditWork(ServerLevel level, Villager villager) {
        creditWork(level,villager,VillageProgress.WORK_XP);
    }
    public static void creditWork(ServerLevel level, Villager villager, int points) {
        VillageData data = VillageData.get(level.getServer());
        Resident r = data.residents.get(villager.getUUID());
        if (r == null || r.hall.isEmpty() || r.role == Role.NONE || r.role == Role.LIBRARIAN || r.role == Role.MERCHANT) return;
        VillageProgress.award(data,r,points);
    }
    public static int professionLevel(ServerLevel level,Villager villager) {
        Resident r=VillageData.get(level.getServer()).residents.get(villager.getUUID());
        return r==null?1:VillageProgress.level(r);
    }
    private static void registerNearby(ServerLevel level, BlockPos desk, VillageData data) {
        Treasury.openEnrollment(level, desk);
        List<Villager> nearby = level.getEntitiesOfClass(Villager.class, new AABB(desk).inflate(REGISTRATION_RADIUS),
                v -> v.isAlive() && !v.isBaby() && v.blockPosition().distSqr(desk) <= REGISTRATION_RADIUS * REGISTRATION_RADIUS);
        // Count existing identities first. Anonymous newcomers then fill the smaller group.
        nearby=new ArrayList<>(nearby);
        nearby.sort(Comparator.comparing((Villager v)->!v.hasCustomName()).thenComparing(Villager::getUUID));
        for (Villager v : nearby) {
            Resident resident = initialize(data, level, v);
            if (resident.hall.isEmpty() && desk.equals(Treasury.enrollmentDesk(level, v.blockPosition(), REGISTRATION_RADIUS))) {
                enroll(level, data, v, resident, desk);
            }
        }
    }
    private static void enroll(ServerLevel level, VillageData data, Villager villager, Resident resident, BlockPos desk) {
        var hall=hallKey(level,desk);
        Family.enrollFounder(data,resident,hall,villager.hasCustomName());
        VillageEconomy.register(data, resident, hall, VillageEconomy.day(level.getServer()));
        VillageJournal.of(data,hall).morale.start(data,VillageDawn.today(level.getServer()));
        if(resident.life.last==Long.MIN_VALUE && !resident.life.baby && VillageJournal.of(data,hall).aging) {
            resident.life.last=VillageDawn.today(level.getServer());
            data.setDirty();
        }
        if (!villager.hasCustomName()) villager.setCustomName(Component.literal(resident.name));
        Family.sync(villager,resident,VillageDawn.today(level.getServer()));
    }
    private static List<Resident> roster(VillageData data, String hall) {
        return data.residents.values().stream().filter(r -> !r.life.baby && r.hall.equals(hall))
                .sorted(Comparator.comparing((Resident r) -> r.name).thenComparing(r -> r.id)).toList();
    }
    private static boolean idleMerchant(Resident r) { return r.role == Role.MERCHANT && r.order == null && r.bed!=null && !r.life.family.maternityLeave(); }
    private static String merchantQuote(Resident r,MinecraftServer server) {return r.id+"/"+VillageProgress.level(r)+"/"+VillagePrices.today(server)+"/"+VillageData.get(server).market.revision(r.hall);}
    static void finish(VillageData data, Resident r, MinecraftServer server) {
        Order order = r.order;
        if (order == null || !order.parcel.isEmpty()) return;
        long tick=now(server);
        if(order.syncLeave(r.life.family.maternityLeave() || (!r.hall.isEmpty() && r.bed==null),tick))data.setDirty();
        if(order.frozenTicks>=0 || tick<order.due)return;
        Offer offer = TradeCatalog.orderDefinition(order.offer);
        order.parcel = MerchantParcel.create(server, r, offer.item());
        r.lastJob=order.quantity+" × "+offer.item().getDescriptionId()+" siparişini hazırladı.";
        data.working.remove(r.id);
        data.setDirty();
        ServerPlayer buyer = server.getPlayerList().getPlayer(order.buyer);
        if (buyer != null) buyer.sendSystemMessage(VillageText.key("notice.ready",r.name,offer.item().getDescription()));
    }
    private static void residentFields(JsonObject out,Resident r,ServerLevel level,Villager villager) {
        r.life.fields(out);
        out.addProperty("id", r.id.toString());
        out.addProperty("name", r.name);
        out.addProperty("model",r.life.family.model(r));
        out.addProperty("wealth",VillageEconomy.wealthStatus(r,villager));
        out.addProperty("role", r.role.label);
        out.addProperty("roleId", r.role.id());
        out.addProperty("icon", VillageCatalog.key(r.role.icon));
        var current=WorkOverview.forResident(level,villager,r);
        out.addProperty("status",current.description()+(r.nextRole==Role.NONE?"":" · Sonraki meslek: "+r.nextRole.label));
        out.addProperty("registered", !r.hall.isEmpty());
        out.addProperty("bed", r.bed==null?"":r.bed.head().toShortString());
        if(r.life.baby)out.addProperty("adultIn",r.life.daysToAdult(VillageDawn.today(level.getServer())));
        out.addProperty("hasOrder",r.order != null);
        out.addProperty("queuedRoleId",r.nextRole == Role.NONE ? "" : r.nextRole.id());
        int rank = VillageProgress.level(r);
        if (r.role==Role.MERCHANT && !r.hall.isEmpty()) {
            out.addProperty("orderReady",idleMerchant(r));
            out.addProperty("nextMerchant",r.name);
            out.addProperty("merchantLevel",VillageProgress.level(r));
            out.addProperty("merchantBalance",r.wallet.cash.get(VillageEconomy.Coin.MINT));
            out.addProperty("merchantQuote",merchantQuote(r,level.getServer()));
            if (r.order != null) out.addProperty("nextAvailableSeconds",(r.order.remaining(now(level.getServer()))+19)/20);
        }
        int total = r.currentXp;
        int floor = VillageProgress.threshold(rank);
        out.addProperty("level",rank);
        out.addProperty("maxLevel",VillageProgress.MAX_LEVEL);
        out.addProperty("totalXp",total);
        out.addProperty("xp",total - floor);
        out.addProperty("xpNeeded",VillageProgress.threshold(rank + 1) - floor);
    }
    public static boolean merchantAtHall(ServerLevel level, Villager villager, BlockPos desk) {
        var r=VillageData.get(level.getServer()).residents.get(villager.getUUID());
        return r!=null && r.role==Role.MERCHANT && hallKey(level,desk).equals(r.hall);
    }
    public static JsonObject liveResidentFields(ServerPlayer player,Villager v) {
        var level=player.serverLevel();
        var r=VillageData.get(level.getServer()).residents.get(v.getUUID());
        var fields=new JsonObject();
        if(r==null) return fields;
        residentFields(fields,r,level,v);
        fields.addProperty("canCollect",!r.life.family.maternityLeave() && r.order!=null && !r.order.parcel.isEmpty() && r.order.buyer.equals(player.getUUID()));
        return fields;
    }
    private static JsonObject rosterEntry(ServerLevel level, Resident r) {
        var world=level(level.getServer(),r.dimension);
        var entity=world==null?null:world.getEntity(r.id);
        var fields=new JsonObject();
        residentFields(fields,r,level,entity instanceof Villager v?v:null);
        return fields;
    }
    public static JsonArray liveRoster(ServerLevel level, BlockPos desk) {
        JsonArray rows=new JsonArray();
        for(var r:roster(VillageData.get(level.getServer()),hallKey(level,desk))) rows.add(rosterEntry(level,r));
        return rows;
    }
    public static JsonObject hallSnapshot(ServerPlayer player, BlockPos desk) {
        ServerLevel level = player.serverLevel();
        VillageData data = VillageData.get(level.getServer());
        registerNearby(level, desk, data);
        refundPlayer(data, player);
        String hall = hallKey(level,desk);
        JsonObject out = new JsonObject();
        out.addProperty("view","hall");
        out.addProperty("nameRequired",VillageJournal.of(data,hall).mayName(player));
        out.addProperty("townId",hall);
        out.addProperty("weddingGift",VillageEconomy.weddingGift());
        out.addProperty("title","Köy Belediyesi");
        JsonArray residents = new JsonArray(), roles = new JsonArray(), catalog = new JsonArray();
        for (Resident r : roster(data,hall)) residents.add(rosterEntry(level,r));
        for (Role role : Role.values()) {
            if (role == Role.NONE) continue;
            JsonObject entry = new JsonObject();
            entry.addProperty("id",role.id()); entry.addProperty("name",role.label);
            entry.addProperty("equipment",WorkerEquipment.needs(role));
            entry.addProperty("icon",VillageCatalog.key(role.icon)); roles.add(entry);
        }
        Set<String> discovered = data.discoveries.getOrDefault(hall, Set.of());
        discovered.stream().sorted().forEach(catalog::add);
        out.addProperty("exchangeRates",VillageEconomy.exchangeRates());
        out.add("wishes",ResidentWishes.board(player,data,roster(data,hall)));
        var all=data.residents.values().stream().filter(r->r.hall.equals(hall)).toList();
        long familyDay=VillageDawn.today(level.getServer());
        var journal=VillageJournal.of(data,hall);
        out.add("managers",journal.managerRows());
        var stats=journal.report(data,all,VillagePrices.today(level.getServer()),true);
        stats.addProperty("upgradeWallet",tr.belediye.CoinItem.balance(player).toString());
        var balance=data.treasuries.get(hall);
        stats.addProperty("balance",balance==null?0:balance.get(VillageEconomy.Coin.MINT));
        out.add("stats",stats);
        var family=new JsonArray();
        for(var person:all) {
            var row=FamilyRecord.person(person);
            person.life.family.describe(data,person,row,familyDay);
            row.addProperty("jobIcon",person.life.baby?"minecraft:milk_bucket":person.life.retired?"minecraft:clock":
                    person.role==VillageCatalog.Role.NONE?"minecraft:name_tag":VillageCatalog.key(person.role.icon));
            ResidentBeds.describe(level,person,row);
            family.add(row);
        }
        out.add("family",family);
        out.add("roles",roles); out.add("residents",residents); out.add("catalog",catalog);
        journal.archive.append(out);
        return out;
    }
    static JsonObject itemView(int slot, ItemStack stack) {
        JsonObject item = new JsonObject();
        item.addProperty("slot",slot); item.addProperty("icon",VillageCatalog.key(stack.getItem()));
        item.addProperty("item",VillageCatalog.key(stack.getItem())); VillageText.itemLabel(item,stack);
        item.addProperty("count",stack.getCount());
        return item;
    }
    public static JsonObject residentSnapshot(ServerPlayer player, Villager villager) {
        MinecraftServer server = player.serverLevel().getServer();
        VillageData data = VillageData.get(server);
        Resident r = initialize(data, player.serverLevel(), villager);
        refundPlayer(data, player);
        finish(data,r,server);
        JsonObject out = new JsonObject();
        out.addProperty("view","resident"); out.addProperty("title",r.name);
        residentFields(out,r,player.serverLevel(),villager);
        VillageEconomy.appendView(out,r);
        JsonArray inventory = new JsonArray(), books = new JsonArray();
        WorkerEquipment.appendView(player,r,out,inventory); r.wishes.showGoods(inventory);
        for (int slot = 0; slot < villager.getInventory().getContainerSize(); slot++) {
            ItemStack stack = villager.getInventory().getItem(slot);
            if (!stack.isEmpty()) inventory.add(itemView(slot,stack));
        }
        boolean ready = r.order != null && !r.order.parcel.isEmpty();
        if (ready) {
            JsonObject parcel = itemView(35,r.order.parcel);

            inventory.add(parcel);
        }
        if (r.role == Role.MERCHANT && !r.hall.isEmpty()) {
            JsonArray catalog = new JsonArray();
            data.discoveries.getOrDefault(r.hall,Set.of()).stream().sorted().forEach(catalog::add);
            out.add("catalog",catalog);
            out.add("quickSales",MerchantSales.view(player,data,r));
            long day=VillagePrices.today(server);
            var changes=new JsonObject();
            for(String id:data.discoveries.getOrDefault(r.hall,Set.of())) {
                var offer=VillageCatalog.offer(id);
                if(offer==null) continue;
                int unit=data.market.unit(r.hall,offer,day);
                if(unit!=offer.quote(1).price()) changes.addProperty(id,unit);
            }
            out.add("marketUnits",changes);
            out.add("marketPressure",data.market.snapshot(r.hall,day));
            for(int i=0;i<r.stock.getContainerSize();i++){
                var stack=r.stock.getItem(i);
                if(!stack.isEmpty()) inventory.add(itemView(8+i,stack));
            }
        }
        if (r.role == Role.LIBRARIAN && (r.hall.isEmpty() || r.bed!=null)) {
            Map<String,Book> imported = LibrarianCatalog.legacyOffers(r);
            int level = VillageProgress.level(r);
            int available=MarketPayment.available(player,tr.belediye.Belediye.COIN);
            for (var edition : LibrarianCatalog.editions()) {
                if (edition.rank() > level) continue;
                Book legacy = imported.get(edition.id());
                JsonObject row = new JsonObject();
                row.addProperty("id",edition.id()); row.addProperty("name",edition.name());
                row.addProperty("enchantment",edition.enchantmentId()); row.addProperty("rank",edition.rank());
                row.addProperty("price",Math.multiplyExact(legacy == null ? edition.price() : legacy.price(),VillageEconomy.Coin.EMERALD.units));
                row.addProperty("currency",VillageCatalog.key(tr.belediye.Belediye.COIN));
                if(row.get("price").getAsInt()>available) {
                    var alternative=LibrarianCatalog.affordableEdition(edition,imported,available);
                    if(alternative!=null) row.addProperty("alternative",alternative);
                }
                books.add(row);
            }
        }
        int slot=42;
        for(var item:inventory)if(item.getAsJsonObject().has("slot"))slot=Math.max(slot,item.getAsJsonObject().get("slot").getAsInt()+1);
        for(var stack:r.inherited)inventory.add(itemView(slot++,stack));
        out.add("inventory",inventory); out.add("books",books);
        out.addProperty("inventorySlots",36);
        out.addProperty("canCollect",!r.life.family.maternityLeave() && ready && r.order.buyer.equals(player.getUUID()));
        // Keep private inventories out of every other villager's profile.
        var family=new JsonArray();
        var self=FamilyRecord.person(r);
        long day=VillageDawn.today(server);
        r.life.family.describe(data,r,self,day);
        family.add(self);
        if(!r.hall.isEmpty()){
            int room=249000-out.toString().length()-self.toString().length();
            for(var other:data.residents.values()){
                if(r.id.equals(other.id)||!r.hall.equals(other.hall))continue;
                var row=FamilyRecord.person(other);
                other.life.family.describe(data,other,row,day);
                row.remove("kin");
                room-=row.toString().length()+1;
                if(room<0){out.addProperty("historyLimited",true);break;}
                family.add(row);
            }
        }
        out.add("family",family);
        if(!r.hall.isEmpty() && data.journals.containsKey(r.hall))data.journals.get(r.hall).archive.append(out);
        return out;
    }

    /** Settings never create a desk session or accept an arbitrary hall key supplied by a client. */
    public static JsonObject settings(ServerPlayer player,String target,String value) {
        var out=new JsonObject();
        var rows=new JsonArray();
        out.add("settings",rows);
        boolean allowed=player.isAlive() && !player.isSpectator() && VillageLife.canManage(player);
        out.addProperty("allowed",allowed);
        if(!allowed)return out;
        var server=player.serverLevel().getServer();
        var data=VillageData.get(server);
        for(var level:server.getAllLevels()){
            for(var entry:Treasury.installedDesks(level).entrySet()){
                var hall=entry.getKey();
                if(hall.equals(target) && ("on".equals(value)||"off".equals(value)))
                    VillageLife.toggle(data,hall,"on".equals(value),VillageDawn.today(server));
                var ledger=data.journals.get(hall);
                var row=new JsonObject();
                row.addProperty("id",hall);
                row.addProperty("dimension",level.dimension().location().getPath());
                row.addProperty("position",entry.getValue().toShortString());
                row.addProperty("aging",ledger!=null && ledger.aging);
                rows.add(row);
            }
        }
        return out;
    }
    public static String hallAction(ServerPlayer player, BlockPos desk, String action, String target, String value) {
        MinecraftServer server = player.serverLevel().getServer();
        VillageData data = VillageData.get(server);
        String hall = hallKey(player.serverLevel(), desk);
        registerNearby(player.serverLevel(), desk, data);
        if ("refresh".equals(action)) return "";
        if ("upgrade".equals(action)) {
            String message=target.startsWith(hall+"|") ? VillageJournal.of(data,hall).upgrade(data,hall,player,
                    VillageDawn.today(server),target.substring(hall.length()+1),value) : "upgrade_changed";
            if(!message.equals("upgraded"))player.sendSystemMessage(VillageText.key("town."+message));
            return "";
        }
        if ("sellWish".equals(action)) return ResidentWishes.deliver(player,data,roster(data,hall),target,value);
        if ("discover".equals(action)) {
            Set<String> unlocked = data.discoveries.computeIfAbsent(hall, key -> new HashSet<>());
            List<String> additions = new ArrayList<>();
            for (int slot=0;slot<player.getInventory().getContainerSize();slot++) {
                ItemStack stack=player.getInventory().getItem(slot);
                if (stack.isEmpty() || !TradeCatalog.discoverable(stack.getItem())) continue;
                String id=TradeCatalog.id(stack.getItem());
                if (unlocked.add(id)) additions.add(id);
            }
            if (additions.isEmpty()) return "Envanterinde kataloğa eklenebilecek yeni bir örnek bulunamadı.";
            data.setDirty();
            tr.belediye.Belediye.shareDiscoveries(player,desk,unlocked);
            return "Keşif defterine " + additions.size() + " yeni eşya kaydedildi.";
        }
        if ("order".equals(action)) return "Sipariş vermek için bir tüccarla konuş."; 
        Resident r;
        try { r = data.residents.get(UUID.fromString(target)); }
        catch (IllegalArgumentException e) { return "Köylü seçimi geçersiz."; }
        if (r == null || !hall.equals(r.hall)) return "Bu köylü belediyeye kayıtlı değil.";
        if (r.life.baby)return "Köylü henüz bebek.";
        if ("marry".equals(action))return Family.marry(data,r,value,VillageDawn.today(server),player);
        if ("summon".equals(action)) return recall(data,player,desk,r);
        if (r.life.retired)return "Bu köylü emekli.";
        Role previous = r.role;
        String result = ProfessionAssignment.request(data,r,player.getUUID(),action,value,
                (role,fee) -> WorkerEquipment.reserve(data,r,player,role,fee));
        if (r.role != previous) {
            if(data.returnedTools.containsKey(r.hall)) Treasury.collectReturns(server,r.hall);
            VillageEconomy.fundMerchant(data,r,VillageEconomy.day(server),true);
            tr.belediye.work.LaborService.professionChanged(server,r.id);
            ServerLevel world=level(server,r.dimension);
            if (world!=null && world.getEntity(r.id) instanceof Villager worker)
                ((ResidentOutfit)worker).belediye$setOutfit(r.role.id());
        }
        return result;
    }
    static String orderFrom(ServerPlayer player, Resident trader, String target, String value) {
        if(trader.bed==null && !trader.hall.isEmpty())return tr.belediye.work.WorkStatus.NO_BED.description();
        if(trader.life.family.maternityLeave())return tr.belediye.work.WorkStatus.MATERNITY.description();
        if(player.isSpectator()) return "Teslimat için oyuna katıl.";
        if (trader.role != Role.MERCHANT || trader.hall.isEmpty()) return "Köye kayıtlı bir tüccarla konuş.";
        if (!idleMerchant(trader)) return "Bu tüccarın devam eden bir siparişi var.";
        MinecraftServer server = player.serverLevel().getServer();
        VillageData data = VillageData.get(server);
        String hall = trader.hall;
        Offer offer = VillageCatalog.offer(target);
        if (offer == null) return "Bu ürün katalogda yok.";
        if (offer.librarianOnly()) return "Büyülü kitap satın almak için kütüphaneciyle konuş.";
        if (!data.discoveries.getOrDefault(hall,Set.of()).contains(target))
            return "Önce bu üründen bir örneği belediyeye tanıt.";
        String[] requested=value.split("[|]",-1);
        if (!requested[0].isEmpty() && !merchantQuote(trader,server).equals(requested[0]))
            return "Siparişi alacak tüccar veya seviyesi değişti. Güncel süreyi kontrol ederek tekrar sipariş ver.";
        VillageCatalog.Quote quote;
        if (requested.length > 3) return "Sipariş bilgisi geçersiz.";
        int quantity=offer.count();
        try {
            // Clients predating the quantity selector ordered the entire advertised lot.
            if(requested.length==3)quantity=Integer.parseInt(requested[2]);
            quote=VillagePrices.order(data.market.snapshot(hall,VillagePrices.today(server)),offer,quantity);
        } catch (IllegalArgumentException invalidQuantity) {
            return "Bu ürün için 1 ile "+offer.count()+" arasında bir adet seç.";
        }
        var coin=VillageEconomy.Coin.of(quote.currency());
        int price=quote.price();
        String preference=requested.length>=2?requested[1]:"";
        var tender=MarketPayment.plan(player,coin,price,preference,ItemStack.EMPTY);
        if (tender==null) return "Ödeme yapılamadı. Madeni para bakiyeni kontrol et.";
        if(tender.returnsSameCoin(offer.item())) return MarketPayment.SAME_COIN;
        var order=new Order(offer.id(),player.getUUID(),now(server)+offer.deliveryTicks(VillageProgress.level(trader)),
                coin.item,price,tender,quote.quantity());
        tender.take(player);
        trader.order=order;
        trader.order.purchaseHall = hall;
        data.market.purchase(order,offer,VillagePrices.today(server));
        data.working.add(trader.id);
        data.setDirty();
        return trader.name + " siparişini aldı.";
    }

    public static String residentAction(ServerPlayer player, Villager villager, String action, String target, String value) {
        MinecraftServer server = player.serverLevel().getServer();
        VillageData data = VillageData.get(server);
        Resident r = initialize(data,player.serverLevel(),villager);
        finish(data,r,server);
        if ("refresh".equals(action)) return "";
        if(!r.hall.isEmpty() && r.bed==null && ("collect".equals(action)||"buy".equals(action)))
            return tr.belediye.work.WorkStatus.NO_BED.description();
        if(r.life.family.maternityLeave() && ("collect".equals(action)||"buy".equals(action)))
            return tr.belediye.work.WorkStatus.MATERNITY.description();
        if ("order".equals(action)) return orderFrom(player,r,target,value);
        if ("quickSell".equals(action)) return MerchantSales.sell(player,data,r,target,value);
        if ("gearRepair".equals(action) || "gearSwap".equals(action))
            return WorkerEquipment.action(player,villager,r,action,target,value);
        if ("collect".equals(action)) {
            if (!target.equals(r.id.toString()) || r.order == null || !r.order.buyer.equals(player.getUUID())) return "Sana ait sipariş yok.";
            if (r.order.parcel.isEmpty()) return "Sipariş hâlâ hazırlanıyor.";
            if (!canReceive(player,r.order.parcel)) return "Envanterinde siparişe yer aç.";
            var parcel=r.order.parcel.copy();
            while(!parcel.isEmpty()) player.getInventory().add(parcel.split(parcel.getMaxStackSize()));
            r.lastJob=r.order.quantity+" × "+TradeCatalog.orderDefinition(r.order.offer).item().getDescriptionId()+" siparişini teslim etti.";
            if(!VillageEconomy.isMoneyExchange(r.order.parcel.getItem())) {
                if(!r.order.priced)data.market.trade(r.order.purchaseHall,TradeCatalog.orderDefinition(r.order.offer),VillagePrices.today(server),r.order.quantity);
                long netCoins = r.order.tender.settle(data,r,r.order.purchaseHall);
                VillageProgress.creditDelivery(data,r,netCoins);
            }
            r.order = null;
            tr.belediye.work.JobOperations.releaseFocus(villager);
            if (r.nextRole != Role.NONE) {
                ProfessionAssignment.apply(data,r,r.nextRole);
                if(data.returnedTools.containsKey(r.hall)) Treasury.collectReturns(server,r.hall);
                VillageEconomy.fundMerchant(data,r,VillageEconomy.day(server),true);
                ((ResidentOutfit)villager).belediye$setOutfit(r.role.id());
                tr.belediye.work.LaborService.professionChanged(server,r.id);
            }
            data.setDirty();
            return "Siparişini teslim aldın.";
        }
        if (!"buy".equals(action) || r.role != Role.LIBRARIAN) return "Bu işlem kullanılamıyor.";
        var edition = LibrarianCatalog.edition(target);
        if (edition == null) return "Kitap seçimi geçersiz.";
        if (edition.rank() > VillageProgress.level(r)) return "Kütüphanecinin seviyesi bu kitap için henüz yeterli değil.";
        Book legacy = LibrarianCatalog.legacyOffers(r).get(target);
        ItemStack book = legacy == null ? edition.createBook() : legacy.stack().copyWithCount(1);
        int price = legacy == null ? edition.price() : legacy.price();
        var advertised=VillageEconomy.Coin.EMERALD;
        var tender=MarketPayment.plan(player,advertised,price,value,book);
        if(tender==null) {
            if(MarketPayment.plan(player,advertised,price,value,ItemStack.EMPTY)!=null) return "Envanterinde kitap için yer aç.";
            return "Ödeme yapılamadı. Madeni para bakiyeni kontrol et.";
        }
        tender.take(player);
        player.getInventory().add(book);
        r.lastJob=edition.name()+" kitabını sattı.";
        tender.settle(data,r,r.hall);
        boolean leveled = VillageProgress.award(data,r,VillageProgress.SALE_XP);
        String notice = edition.name() + " kitabını satın aldın.";
        return leveled ? notice + " " + r.name + " " + VillageProgress.level(r) + ". seviyeye ulaştı." : notice;
    }
    private static boolean has(ServerPlayer player, Item item, int count) {
        for (int idx=0; idx < player.getInventory().getContainerSize(); idx++) {
            ItemStack stack = player.getInventory().getItem(idx);
            if (stack.is(item)) count -= stack.getCount();
            if (count <= 0) return true;
        }
        return false;
    }
    public static boolean pay(ServerPlayer player, Item item, int count) {
        return tr.belediye.CoinItem.pay(player,Math.multiplyExact((long)count,VillageEconomy.copperValue(item)));
    }
    static boolean canReceive(Player player, ItemStack item) {
        int left = item.getCount();
        for (ItemStack existing : player.getInventory().items) {
            if(item.is(tr.belediye.Belediye.COIN) && existing.is(tr.belediye.Belediye.COIN)) return true;
            int remaining = existing.getCount();
            if (remaining==0) left -= item.getMaxStackSize();
            else if (ItemStack.isSameItemSameTags(existing,item)) left -= item.getMaxStackSize() - remaining;
            if (left <= 0) return true;
        }
        return false;
    }
    static void returnLegacyCoins(VillageData data, ServerPlayer player) {
        var account = data.orderPurses.get(player.getUUID());
        if (account == null) return;
        var inv = player.getInventory();
        boolean pending = false;
        for (var coin : VillageEconomy.Coin.values()) {
            long remaining = account.get(coin);
            for (int slot = 0; remaining > 0 && slot < inv.items.size(); slot++) {
                var stack = inv.getItem(slot);
                if (!stack.isEmpty() && (!stack.is(coin.item) || stack.hasTag())) continue;
                int space = coin.item.getMaxStackSize() - stack.getCount();
                int count = (int)Math.min(space, remaining);
                if (count <= 0) continue;
                if (stack.isEmpty()) inv.setItem(slot, new ItemStack(coin.item, count));
                else stack.grow(count);
                account.add(coin, -count);
                remaining -= count;
                inv.setChanged();
                data.setDirty();
            }
            pending |= remaining > 0;
        }
        if (!pending) {
            data.orderPurses.remove(player.getUUID());
            data.setDirty();
        }
    }

    private static void refundPlayer(VillageData data, ServerPlayer player) {
        List<ItemStack> refunds = data.refunds.get(player.getUUID());
        if (refunds == null) return;
        Iterator<ItemStack> iter = refunds.iterator();
        while (iter.hasNext()) {
            ItemStack stack = iter.next();
            if (!canReceive(player,stack)) continue;
            player.getInventory().add(stack.copy());
            player.sendSystemMessage(VillageText.key("notice.refund",stack.getHoverName()));
            iter.remove(); data.setDirty();
        }
        if (refunds.isEmpty()) data.refunds.remove(player.getUUID());
    }
    public static void onDeath(Villager v) {
        if (!(v.level() instanceof ServerLevel level)) return;
        VillageData data = VillageData.get(level.getServer());
        if(v.isBaby())VillageLife.baby(level,v);
        Resident r = data.residents.remove(v.getUUID());
        if(r==null)r=new Resident(v.getUUID(),residentName(v,null),dimension(level),v.blockPosition(),Role.fromVanilla(v.getVillagerData().getProfession()));
        VillageLife.death(level.getServer(),data,r,v);
        ResidentBeds.release(data,r);
        data.working.remove(r.id);
        refundEscrow(data,r);
        data.setDirty();
    }
    static void refundEscrow(VillageData data,Resident r) {
        if (r.order != null) {
            data.market.cancel(r.order);
            r.order.tender.refund(data,r.order.buyer);
            r.order=null;
        }
        if (r.nextRolePayer != null && r.nextRolePrice > 0) {
            r.reservedEquipment.refund(data,r.nextRolePayer);
            data.refunds.computeIfAbsent(r.nextRolePayer,k -> new ArrayList<>()).add(tr.belediye.CoinItem.coins((long)r.nextRolePrice*VillageEconomy.Coin.GOLD.units));
            r.nextRolePayer=null;
            r.nextRolePrice=0;
            r.nextRole=Role.NONE;
            r.nextRoleHall="";
        }
        data.setDirty();
    }
    /** Refills only vacant slots of the original hall. Remaining kits survive a full or packed vault. */
    public static int refillTools(ServerLevel level,BlockPos desk,List<ItemStack> stock,Runnable markVaultDirty) {
        var data=VillageData.get(level.getServer());
        String key=hallKey(level,desk);
        var tools=data.returnedTools.get(key);
        if(tools==null)return 0;
        for(int i=0;i<stock.size() && !tools.isEmpty();i++) {
            if(!stock.get(i).isEmpty())continue;
            stock.set(i,tools.removeFirst());
            markVaultDirty.run();
            data.setDirty();
        }
        if(tools.isEmpty())data.returnedTools.remove(key);
        return tools.size();
    }
    public static void removeHall(ServerLevel level, BlockPos desk) {
        Treasury.deskRemoved(level, desk);
    }
    private static String recall(VillageData data, ServerPlayer player, BlockPos desk, Resident r) {
        ServerLevel source = level(player.serverLevel().getServer(),r.dimension);
        if (source == null) return "Köylünün bulunduğu boyuta ulaşılamadı.";
        if (source.getEntity(r.id) instanceof Villager v && v.isAlive()) return moveToPlayer(player,v);
        if (data.recalls.containsKey(r.id)) return "Köylü zaten çağrılıyor.";
        ChunkPos chunk = new ChunkPos(r.lastPos);
        source.getChunkSource().addRegionTicket(RECALL_TICKET,chunk,2,r.id);
        data.recalls.put(r.id,new Recall(player.getUUID(),r.dimension,chunk,r.hall,desk.immutable(),now(source.getServer())+160));
        return "Köylünün bulunduğu alan yükleniyor.";
    }
    private static String moveToPlayer(ServerPlayer player, Villager v) {
        if (tr.belediye.ResidentConversation.paused(v)) return "Köylü şu an meşgul";
        ServerLevel destination = player.serverLevel();
        for (int radius=1; radius<=3; radius++) {
            for (int y : new int[]{0,1,-1}) for (int dx=-radius; dx<=radius; dx++) for (int dz=-radius; dz<=radius; dz++) {
                if (Math.max(Math.abs(dx),Math.abs(dz)) != radius) continue;
                BlockPos pos = player.blockPosition().offset(dx,y,dz);
                BlockPos floor = pos.below();
                var block = destination.getBlockState(floor);
                if (!destination.getWorldBorder().isWithinBounds(pos) || !block.isFaceSturdy(destination,floor,Direction.UP)
                        || block.is(Blocks.MAGMA_BLOCK) || block.is(Blocks.CAMPFIRE) || block.is(Blocks.SOUL_CAMPFIRE)
                        || block.is(Blocks.CACTUS) || !destination.isEmptyBlock(pos) || !destination.isEmptyBlock(pos.above())) continue;
                double x=pos.getX()+0.5, z=pos.getZ()+0.5;
                if (!destination.noCollision(v,v.getBoundingBox().move(x-v.getX(),pos.getY()-v.getY(),z-v.getZ()))) continue;
                if (v.isSleeping()) v.stopSleeping();
                v.stopRiding();
                v.getNavigation().stop();
                if (v.teleportTo(destination,x,pos.getY(),z,Set.of(),v.getYRot(),v.getXRot())) return "Köylü yanına geldi.";
            }
        }
        return "Yakınında köylünün durabileceği güvenli bir yer yok.";
    }
    public static void tick(MinecraftServer server) {
        VillageData data = VillageData.get(server);
        long familyDay=VillageDawn.today(server);
        Family.tick(server,data,familyDay);
        if (data.observedFamilyDay!=familyDay) {
            data.observedFamilyDay=familyDay;
            VillageHappiness.dawn(server,data,familyDay);
        }
        VillageEconomy.tick(server,data);
        if(server.getTickCount()%200==0) ResidentWishes.exchange(server,data);
        if (!data.orderPurses.isEmpty()) {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) returnLegacyCoins(data, player);
        }
        for (UUID id : List.copyOf(data.working)) {
            Resident r = data.residents.get(id);
            if (r != null) finish(data,r,server);
        }
        var iter = data.recalls.entrySet().iterator();
        while (iter.hasNext()) {
            var entry = iter.next();
            Recall call = entry.getValue();
            ServerPlayer player = server.getPlayerList().getPlayer(call.buyer);
            Resident resident = data.residents.get(entry.getKey());
            ServerLevel source = level(server,call.dim);
            boolean valid = player != null && resident != null && resident.hall.equals(call.hall)
                    && hallKey(player.serverLevel(),call.desk).equals(call.hall) && player.blockPosition().closerThan(call.desk,10);
            if (source != null && source.getEntity(entry.getKey()) instanceof Villager v && valid && v.isAlive()) {
                player.sendSystemMessage(VillageText.component(moveToPlayer(player,v)));
            } else if (valid && now(server) < call.ends) continue;
            else if (valid) player.sendSystemMessage(VillageText.key("trade.not_found"));
            if (source != null) source.getChunkSource().removeRegionTicket(RECALL_TICKET,call.chunk,2,entry.getKey());
            iter.remove();
        }
    }
}
