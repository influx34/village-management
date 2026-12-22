package tr.belediye.core;

import com.google.gson.JsonObject;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.phys.AABB;
import tr.belediye.VillageText;
import tr.belediye.core.VillageData.Resident;
import tr.belediye.core.VillageCatalog.Role;

/** The mother's calendar is the single source of truth, even across dimension unloads. */
final class Family {
    static final int LIMIT=3, INTERVAL=VillageLife.LIFESPAN/LIMIT, PREGNANCY=9;
    boolean female;
    boolean newFounder;
    // The original palette is inherited as a unit, independently of the child's sex.
    int inherited=-1,expectedLook=-1;
    VillageLife.Trait expectedTrait;
    UUID spouse,expected;
    String partnerName="";
    long due;
    long weddingDay=Long.MIN_VALUE;
    int children;
    boolean pending;
    final Set<UUID> grandparents=new HashSet<>();

    Family(UUID id,String name){female=VillagerNames.infer(id,name);}
    void save(CompoundTag n) {
        n.putBoolean("Female",female);
        if(newFounder)n.putBoolean("NewFounder",true);
        if(inherited>=0)n.putInt("Phenotype",inherited);
        if(expected!=null && expectedLook>=0)n.putInt("ExpectedLook",expectedLook);
        if(expected!=null && expectedTrait!=null)n.putString("ExpectedTrait",expectedTrait.name());
        if(spouse!=null){
            n.putUUID("Spouse",spouse);n.putString("Partner",partnerName);
            n.putLong("BirthDue",due);n.putInt("Born",children);
            if(weddingDay!=Long.MIN_VALUE)n.putLong("WeddingDay",weddingDay);
        }
        if(expected!=null)n.putUUID("Expected",expected);
        if(pending)n.putBoolean("AwaitingSpawn",true);
        int i=0;
        for(var id:grandparents)n.putUUID("Grand"+(i++),id);
    }
    void read(CompoundTag n){
        if(n.contains("Female"))female=n.getBoolean("Female");
        newFounder=n.getBoolean("NewFounder");
        if(n.contains("Phenotype") && n.getInt("Phenotype")>=0 && n.getInt("Phenotype")<10)inherited=n.getInt("Phenotype");
        if(n.contains("ExpectedLook") && n.getInt("ExpectedLook")>=0 && n.getInt("ExpectedLook")<10)expectedLook=n.getInt("ExpectedLook");
        if(n.contains("ExpectedTrait"))try{expectedTrait=VillageLife.Trait.valueOf(n.getString("ExpectedTrait"));}catch(IllegalArgumentException ignored){}
        if(n.hasUUID("Spouse")){
            spouse=n.getUUID("Spouse");partnerName=n.getString("Partner");
            due=n.getLong("BirthDue");children=n.getInt("Born");
            if(n.contains("WeddingDay"))weddingDay=n.getLong("WeddingDay");
        }
        if(n.hasUUID("Expected"))expected=n.getUUID("Expected");
        pending=n.getBoolean("AwaitingSpawn");
        for(int i=0;i<4;i++)if(n.hasUUID("Grand"+i))grandparents.add(n.getUUID("Grand"+i));
    }
    boolean maternityLeave() {
        // A partner can see the forecast too, but only the mother carries the expected child.
        return female && expected!=null;
    }
    int stage(long day) {
        return expected==null?0:(int)Math.min(PREGNANCY,Math.max(1,day-due+PREGNANCY+1));
    }
    static void enrollFounder(VillageData db,Resident r,String hall,boolean customName) {
        var f=r.life.family;
        if(!f.newFounder || hall.isEmpty() || !r.hall.isEmpty())return;
        f.newFounder=false;
        db.setDirty();
        if(customName || r.life.baby || r.life.first!=null || r.life.second!=null || f.spouse!=null)return;
        int balance=0;
        var taken=new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        for(var person:db.residents.values())if(hall.equals(person.hall)) {
            taken.add(VillagerNames.family(person.name));
            if(!person.life.baby)balance+=person.life.family.female?1:-1;
        }
        f.female=balance==0?VillagerNames.girl(r.id):balance<0;
        r.name=VillagerNames.founder(r.id,f.female,taken);
    }
    int phenotype(UUID id) {
        return inherited>=0?inherited:(female?5:0)+Math.floorMod(id.hashCode()>>>4,5);
    }
    static int inherit(UUID child,int first,int second) {
        // One unbiased bit of a random UUID. Sex uses its own generator and no reroll on reload.
        return child.getMostSignificantBits()<0?first:second;
    }
    int model(UUID id,boolean baby) {
        int look=phenotype(id);
        return (baby?10:0)+look+(female==(look>=5)?0:20);
    }
    int model(Resident r) {
        int index=model(r.id,r.life.baby);
        return r.life.elder()?ResidentOutfit.elderModel(index):index;
    }
    static void sync(Villager v,Resident r,long day) {
        Family f=r.life.family;
        ((ResidentOutfit)v).belediye$setAppearance(f.model(r)+ResidentOutfit.STAGE_STRIDE*f.stage(day));
    }
    static Set<UUID> ancestors(VillageData db,Resident r){
        Set<UUID> ids=new HashSet<>(r.life.family.grandparents);
        for(UUID p:new UUID[]{r.life.first,r.life.second})if(p!=null){
            ids.add(p);
            var parent=db.residents.get(p);
            if(parent!=null) {
                if(parent.life.first!=null)ids.add(parent.life.first);
                if(parent.life.second!=null)ids.add(parent.life.second);
            }
        }
        return ids;
    }
    static boolean eligible(VillageData db,Resident a,Resident b){
        if(a==null||b==null||a==b||a.hall.isEmpty()||!a.hall.equals(b.hall)||a.life.baby||b.life.baby
                ||a.life.family.female==b.life.family.female||a.life.family.spouse!=null||b.life.family.spouse!=null)return false;
        var left=ancestors(db,a);var right=ancestors(db,b);
        return !left.contains(b.id)&&!right.contains(a.id)&&Collections.disjoint(left,right);
    }
    static String marry(VillageData db,Resident a,String value,long day,net.minecraft.server.level.ServerPlayer payer){
        if(payer.isSpectator())return "Yetkin yok.";
        long gift=VillageEconomy.weddingGift();
        int sep=value.indexOf('|');
        if(sep<0||!value.substring(sep+1).equals(Long.toString(gift)))return "Takı tutarını kontrol edip tekrar onayla.";
        Resident b;
        try{b=db.residents.get(UUID.fromString(value.substring(0,sep)));}catch(IllegalArgumentException e){return "Köylü seçimi geçersiz.";}
        if(!eligible(db,a,b))return "Bu iki köylü evlenemez.";
        int common=(int)db.residents.values().stream().filter(k->k.life.descendant(a.id)&&k.life.descendant(b.id)).count();
        // The player gives the couple a gift. It is not salary, trade revenue or taxable income.
        var coin=VillageEconomy.Coin.MINT;
        long share=gift/2;
        if(a.wallet.cash.get(coin)>Long.MAX_VALUE-share || b.wallet.cash.get(coin)>Long.MAX_VALUE-share)
            return "Köylünün cüzdanında takı için yer yok.";
        if(!tr.belediye.CoinItem.pay(payer,gift))return "Takı için yeterli madeni paran yok.";
        for(var r:List.of(a,b)){
            r.wallet.cash.add(coin,share);
            var f=r.life.family;
            var other=r==a?b:a;
            f.spouse=other.id;f.partnerName=other.name;f.children=Math.min(LIMIT,common);
            f.weddingDay=day;
            if(f.female)f.due=day+INTERVAL;
        }
        VillageJournal.of(db,a.hall).event(day,"marriage",a.name,b.name,gift);
        db.setDirty();
        return "";
    }
    void describe(VillageData db,Resident r,JsonObject row,long day) {
        row.addProperty("female",female);
        row.addProperty("model",model(r));
        if(r.life.baby)row.addProperty("adultIn",r.life.daysToAdult(day));
        var kin=new com.google.gson.JsonArray();
        for(UUID k:ancestors(db,r))kin.add(k.toString());
        row.add("kin",kin);
        if(spouse==null)return;
        var other=db.residents.get(spouse);
        row.addProperty("partner",other==null?partnerName:other.name);
        row.addProperty("spouse",spouse.toString());row.addProperty("widowed",other==null);
        row.addProperty("births",children);
        if(weddingDay!=Long.MIN_VALUE)row.addProperty("wedding",weddingDay);
        else if(other!=null){
            // Legacy marriages: an already linked couple may still have a dated journal event.
            var journal=db.journals.get(r.hall);
            if(journal!=null)journal.describeWedding(r.name,other.name,row);
        }
        var mom=female?this:other==null?null:other.life.family;
        if(mom==null || mom.children>=LIMIT || (other==null&&mom.expected==null))return;
        row.addProperty("inDays",Math.max(0,mom.due-day));
        if(mom.expected!=null)row.addProperty("expecting",VillagerNames.girl(mom.expected)?"girl":"boy");
    }
    static void tick(MinecraftServer server,VillageData db,long day) {
        // Register the newborn on the exact date. Never force chunks to load for a birth.
        for(var mom:List.copyOf(db.residents.values())){
            var f=mom.life.family;
            if(!f.female||f.spouse==null||mom.life.baby||f.children>=LIMIT||day<f.due-PREGNANCY)continue;
            var dad=db.residents.get(f.spouse);
            while(f.children<LIMIT && day>=f.due-PREGNANCY){
                if(f.expected==null){
                    if(dad==null || !mom.id.equals(dad.life.family.spouse))break;
                    f.partnerName=dad.name;
                    f.expected=UUID.randomUUID();
                    db.setDirty();
                    if(day<f.due) {
                        tr.belediye.work.LaborService.beginMaternityLeave(server,mom.id);
                        VillageService.finish(db,mom,server);
                    }
                    if(day<f.due)server.getPlayerList().broadcastSystemMessage(VillageText.key(
                            VillagerNames.girl(f.expected)?"life.expect_girl":"life.expect_boy",mom.name),false);
                }
                if(f.expectedLook<0) {
                    int paternal=dad==null?Math.floorMod(f.spouse.hashCode()>>>4,5):dad.life.family.phenotype(dad.id);
                    f.expectedLook=inherit(f.expected,f.phenotype(mom.id),paternal);
                    db.setDirty();
                }
                if(f.expectedTrait==null) {
                    f.expectedTrait=VillageLife.inheritTrait(f.expected,mom.life.trait,
                            dad==null?VillageLife.initialTrait(f.spouse):dad.life.trait);
                    db.setDirty();
                }
                if(day<f.due)break;
                var used=new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
                for(var r:db.residents.values())if(mom.hall.equals(r.hall)||r.life.descendant(mom.id))used.add(r.name);
                String name=VillagerNames.child(f.expected,f.partnerName,mom.name,used);
                var baby=new Resident(f.expected,name,mom.dimension,mom.lastPos,Role.NONE);
                baby.hall=mom.hall;baby.life.born(f.due);
                var bf=baby.life.family;bf.pending=true;bf.female=VillagerNames.girl(f.expected);
                bf.inherited=f.expectedLook;
                baby.life.first=f.spouse;baby.life.second=mom.id;baby.life.parents=f.partnerName+" + "+mom.name;
                for(var parent:new Resident[]{dad,mom})if(parent!=null){
                    if(parent.life.first!=null)bf.grandparents.add(parent.life.first);
                    if(parent.life.second!=null)bf.grandparents.add(parent.life.second);
                }
                baby.life.trait=f.expectedTrait;
                long born=f.due;
                db.residents.put(baby.id,baby);
                f.expected=null;f.expectedLook=-1;f.expectedTrait=null;f.children++;f.due+=INTERVAL;
                VillageService.finish(db,mom,server);
                if(dad!=null)dad.life.family.children=f.children;
                db.setDirty();
                if(!mom.hall.isEmpty())VillageJournal.of(db,mom.hall).event(born,"birth",name,baby.life.parents,0);
                server.getPlayerList().broadcastSystemMessage(VillageText.key("life.birth",name),false);
                ResidentBeds.notifyMissing(server,baby);
            }
        }
        for(var r:List.copyOf(db.residents.values())){
            var f=r.life.family;
            if(!r.life.baby && !f.pending && !(f.female && f.spouse!=null))continue;
            var level=VillageService.level(server,r.dimension);
            Villager v=level!=null && level.getEntity(r.id) instanceof Villager loaded ? loaded : null;
            if(r.life.baby)r.life.syncChild(db,v,day);
            if(level==null)continue;
            if(f.pending)spawn(level,db,r,day);
            else if(v!=null)sync(v,r,day);
        }
    }
    private static void spawn(ServerLevel level,VillageData db,Resident baby,long day){
        if(level.getEntity(baby.id)!=null){baby.life.family.pending=false;db.setDirty();return;}
        BlockPos origin=baby.lastPos;
        for(UUID id:new UUID[]{baby.life.second,baby.life.first})
            if(id!=null&&level.getEntity(id) instanceof Villager v&&v.isAlive()){origin=v.blockPosition();break;}
        if(!baby.hall.isEmpty() && baby.bed==null){
            var desk=tr.belediye.Treasury.location(level,baby.hall);
            if(desk!=null && level.hasChunkAt(desk) && !level.hasChunkAt(origin))origin=desk;
        }
        if(!level.hasChunkAt(origin))return;
        for(var p:BlockPos.withinManhattan(origin,4,3,4)){
            if(!level.hasChunkAt(p)||!level.getWorldBorder().isWithinBounds(p)||!level.getFluidState(p).isEmpty()
                    ||!level.getBlockState(p.below()).isFaceSturdy(level,p.below(),net.minecraft.core.Direction.UP)
                    ||level.getBlockState(p.below()).is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)
                    ||!level.getBlockState(p).isAir())continue;
            double x=p.getX()+.5,y=p.getY(),z=p.getZ()+.5;
            double radius=baby.life.baby?.2:.31;
            if(!level.noCollision(new AABB(x-radius,y,z-radius,x+radius,y+(baby.life.baby?1:2),z+radius)))continue;
            var v=EntityType.VILLAGER.create(level);
            if(v==null)return;
            v.setUUID(baby.id);baby.life.syncChild(db,v,day);
            v.setCustomName(Component.literal(baby.name));v.moveTo(x,y,z,0,0);
            v.setVillagerData(v.getVillagerData().setType(net.minecraft.world.entity.npc.VillagerType.byBiome(level.getBiome(p))));
            if(level.addFreshEntity(v)){
                baby.life.family.pending=false;baby.lastPos=p.immutable();db.setDirty();
            }
            return;
        }
    }
}
