package tr.belediye.core;
import net.minecraft.network.chat.Component;

import com.google.gson.JsonObject;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.Villager;
import tr.belediye.VillageText;
import tr.belediye.core.VillageData.Resident;
import tr.belediye.core.VillageEconomy.Coin;
import tr.belediye.core.VillageCatalog.Role;
import tr.belediye.work.LaborService;

final class VillageLife {
    enum Trait { INDUSTRIOUS, FRUGAL, SPENDER, GIFTED, CAREFUL, AMBITIOUS, SOCIAL }
    static final int CHILDHOOD=9, LIFESPAN=180, PENSION=500;
    static final int ELDER_START=LIFESPAN-30;
    Trait trait;
    UUID first,second;
    String parents="", former="";
    long last=Long.MIN_VALUE;
    // The deadline survives adulthood: an unloaded entity can still have a negative vanilla age.
    long adultDay=Long.MIN_VALUE;
    int age, xpRemainder;
    boolean baby,retired;
    final Family family;
    VillageLife(UUID uuid,String name) {
        family=new Family(uuid,name);
        trait=initialTrait(uuid);
    }
    static Trait initialTrait(UUID id){
        return Trait.values()[Math.floorMod(id.hashCode(),Trait.values().length)];
    }
    static Trait inheritTrait(UUID child,Trait mother,Trait father) {
        // The other half of the UUID drives appearance. The next draw only picks a non-parent trait.
        var random=new SplittableRandom(child.getLeastSignificantBits());
        int roll=random.nextInt(100);
        if(roll<35)return mother;
        if(roll<70)return father;
        var pool=Trait.values();
        int pick=random.nextInt(pool.length-(mother==father?1:2));
        for(var candidate:pool)
            if(candidate!=mother && candidate!=father && pick--==0)return candidate;
        throw new IllegalStateException("No alternative personality");
    }
    CompoundTag save() {
        var n=new CompoundTag();
        n.putString("Trait",trait.name());n.putBoolean("Baby",baby);
        n.putBoolean("Retired",retired);n.putInt("Age",age);n.putInt("XP",xpRemainder);
        n.putLong("Last",last);n.putString("Parents",parents);n.putString("Former",former);
        if(adultDay!=Long.MIN_VALUE)n.putLong("AdultDay",adultDay);
        if(first!=null)n.putUUID("First",first);
        if(second!=null)n.putUUID("Second",second);
        family.save(n);
        return n;
    }
    void read(CompoundTag n) {
        if(n.isEmpty())return;
        family.read(n);
        try{trait=Trait.valueOf(n.getString("Trait"));}catch(IllegalArgumentException ignored){}
        baby=n.getBoolean("Baby");retired=n.getBoolean("Retired");
        age=n.getInt("Age");xpRemainder=n.getInt("XP");last=n.getLong("Last");
        adultDay=n.contains("AdultDay")?n.getLong("AdultDay"):Long.MIN_VALUE;
        parents=n.getString("Parents");former=n.getString("Former");
        if(n.hasUUID("First"))first=n.getUUID("First");
        if(n.hasUUID("Second"))second=n.getUUID("Second");
    }
    void born(long day) {
        baby=true;
        adultDay=day+CHILDHOOD;
    }
    int daysToAdult(long day) {
        return adultDay==Long.MIN_VALUE ? CHILDHOOD : (int)Math.max(0,Math.min(CHILDHOOD,adultDay-day));
    }
    // Use the same Overworld day as births. Vanilla decrements Age only while the entity ticks.
    // Keep that counter safely negative until the calendar says the child has grown.
    void syncChild(VillageData db,Villager v,long day) {
        if(baby && adultDay==Long.MIN_VALUE) {
            born(day); // Existing saves have no birth date. Start once, even if the chunk is unloaded.
            db.setDirty();
        }
        if(baby && day>=adultDay) {
            baby=false;
            last=Math.max(last,adultDay);
            db.setDirty();
        }
        if(v==null)return;
        if(baby) {
            int days=daysToAdult(day);
            v.setAge(-24000*days);
            ((ResidentOutfit)v).belediye$setGrowthDays(days);
        } else if(adultDay!=Long.MIN_VALUE) {
            ((ResidentOutfit)v).belediye$setGrowthDays(0);
            if(v.isBaby())v.setAge(0);
        }
    }
    // A single threshold controls both appearance and retirement.
    boolean elder(){return !baby && age>=ELDER_START;}
    void fields(JsonObject out) {
        out.addProperty("trait",trait.name().toLowerCase(Locale.ROOT));
        out.addProperty("female",family.female);
        out.addProperty("age",age);out.addProperty("parents",parents);
        out.addProperty("elder",elder());
        out.addProperty("maternityLeave",family.maternityLeave());
        out.addProperty("baby",baby);out.addProperty("retired",retired);out.addProperty("former",former);
    }
    boolean descendant(UUID parent){return parent.equals(first)||parent.equals(second);}
    private record Birth(UUID a,UUID b,String parents,int look,Trait trait) {}
    private static final Map<Villager,Birth> births=new WeakHashMap<>();
    static void parentage(Villager child,UUID a,UUID b,String parents,int look,Trait trait) {
        births.put(child,new Birth(a,b,parents,look,trait));
    }
    static void baby(ServerLevel level,Villager child) {
        var server=level.getServer();
        var data=VillageData.get(server);
        var birth=births.remove(child);
        var id=child.getUUID();
        if(data.residents.containsKey(id))return;
        var r=new Resident(id,child.hasCustomName()?child.getCustomName().getString():VillagerNames.generate(id),
                level.dimension().location().toString(),child.blockPosition(),Role.NONE);
        if(!child.hasCustomName())child.setCustomName(Component.literal(r.name));
        r.life.born(VillageDawn.today(server));
        if(birth!=null) {
            r.life.first=birth.a;r.life.second=birth.b;r.life.parents=birth.parents;
            var a=data.residents.get(birth.a);var b=data.residents.get(birth.b);
            r.life.family.female=VillagerNames.girl(id);
            r.life.family.inherited=birth.look;
            if(a!=null)a.life.family.newFounder=false;
            if(b!=null)b.life.family.newFounder=false;
            if(a!=null)r.hall=a.hall;
            if(r.hall.isEmpty() && b!=null)r.hall=b.hall;
            r.life.trait=birth.trait;
        }
        if(r.hall.isEmpty()) {
            var desk=tr.belediye.Treasury.enrollmentDesk(level,r.lastPos,VillageService.REGISTRATION_RADIUS);
            if(desk!=null)r.hall=VillageService.hallKey(level,desk);
        }
        data.residents.put(id,r);data.setDirty();
        if(birth==null)return; // Loading an existing child is not a new birth.
        if(!r.hall.isEmpty())VillageJournal.of(data,r.hall).event(VillageDawn.today(server),"birth",r.name,r.life.parents,0);
        server.getPlayerList().broadcastSystemMessage(VillageText.key("life.birth",r.name),false);
        ResidentBeds.notifyMissing(server,r);
    }
    static boolean canManage(ServerPlayer p){
        return p.hasPermissions(2)||p.serverLevel().getServer().isSingleplayerOwner(p.getGameProfile());
    }
    static void toggle(VillageData data,String hall,boolean enabled,long today) {
        var ledger=VillageJournal.of(data,hall);
        if(ledger.aging==enabled)return;
        ledger.aging=enabled;
        for(var r:data.residents.values())if(hall.equals(r.hall))r.life.last=today;
        data.setDirty();
    }
    /** Returns true only when a pension was due and some or all of it could not be paid. */
    boolean dawn(MinecraftServer server,VillageData data,Resident r,long today) {
        if(r.hall.isEmpty()||baby)return false;
        var ledger=VillageJournal.of(data,r.hall);
        if(today<=last)return false;
        int old=age;
        long elapsed=last==Long.MIN_VALUE?0:today-last;
        if(!ledger.aging && !retired)return false;
        if(ledger.aging)age=(int)Math.min(LIFESPAN,age+elapsed);
        last=today;data.setDirty();
        if(elder() && !retired) {
            // Unfilled orders and queued assignments still belong to their players.
            VillageService.refundEscrow(data,r);
            data.working.remove(r.id);
            retired=true;former=r.role.id();r.role=Role.NONE;
            LaborService.retire(server,r.id);
            var level=VillageService.level(server,r.dimension);
            if(level!=null && level.getEntity(r.id) instanceof Villager v) {
                ((ResidentOutfit)v).belediye$setOutfit(Role.NONE.id());
                Family.sync(v,r,today);
            }
            ledger.event(today,"retire",r.name,former,0);
        }
        if(retired) {
            // Pay for living days [150,180). Pausing age freezes the clock, not an existing pension.
            long days=ledger.aging ? Math.min(age,LIFESPAN-1)-Math.max(ELDER_START-1,old)
                    : old<LIFESPAN?elapsed:0;
            var treasury=data.treasuries.get(r.hall);
            if(days>0) {
                if(treasury==null)return true;
                long pension=Math.min(treasury.get(Coin.MINT),days*PENSION);
                treasury.add(Coin.MINT,-pension);r.wallet.cash.add(Coin.MINT,pension);
                if(pension>0)ledger.add(VillagePrices.today(server),"pension",pension);
                return pension<days*PENSION;
            }
        }
        return false;
    }
    static void death(MinecraftServer server,VillageData data,Resident r,Villager villager) {
        var role=r.life.baby?VillageText.key("life.baby"):VillageText.key("role."+(r.life.retired?r.life.former:r.role.id()));
        server.getPlayerList().broadcastSystemMessage(VillageText.key("life.death",r.name,role),false);
        Inheritance.returnEquipment(server,data,r,villager);
        long amount=0;
        for(var c:Coin.values())amount+=(r.wallet.cash.get(c)+r.wishes.reservedReward(c))*c.units;
        var spouse=r.life.family.spouse==null?null:data.residents.get(r.life.family.spouse);
        var heirs=spouse!=null && spouse!=r?List.of(spouse):data.residents.values().stream().filter(k->k.life.descendant(r.id))
                .sorted(Comparator.comparing(k->k.id)).toList();
        if(!heirs.isEmpty()) {
            Inheritance.transfer(server,r,villager,heirs);
            for(int i=0;i<heirs.size();i++)heirs.get(i).wallet.cash.add(Coin.MINT,amount/heirs.size()+(i<amount%heirs.size()?1:0));
        } else if(!r.hall.isEmpty()) {
            data.treasuries.computeIfAbsent(r.hall,k->new VillageEconomy.Balances()).add(Coin.MINT,amount);
            if(amount>0)VillageJournal.of(data,r.hall).add(VillagePrices.today(server),"estate",amount);
        }
        if(!r.hall.isEmpty()) {
            var names=heirs.stream().map(k->k.name).limit(6).collect(java.util.stream.Collectors.joining(", "));
            var journal=VillageJournal.of(data,r.hall);
            long day=VillageDawn.today(server);
            journal.event(day,"death",r.name,names,amount);
            journal.memorial(r,day);
            if(data.residents.values().stream().noneMatch(other->r.hall.equals(other.hall)))journal.morale.empty();
        }
        data.setDirty();
    }
    int experience(int points) {
        if(trait!=Trait.GIFTED)return points;
        int total=points*15+xpRemainder;
        xpRemainder=total%100;
        return points+total/100;
    }
    int wage(){return trait==Trait.AMBITIOUS?2160:1800;}
    int speed(){return trait==Trait.AMBITIOUS?20:trait==Trait.INDUSTRIOUS?10:0;}
    long shoppingDelay(long delay){
        return switch(trait){case FRUGAL->delay*3/2;case SPENDER->delay/2;default->delay;};
    }
}
