package tr.belediye.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.*;
import net.minecraft.nbt.*;
import tr.belediye.core.VillageData.Resident;
import tr.belediye.core.VillageEconomy.Coin;

/** Per-desk rolling ledger. Products are counted at creation, never again at depot transfer. */
final class VillageJournal {
    private final NavigableMap<Long,CompoundTag> days=new TreeMap<>();
    private final Deque<CompoundTag> events=new ArrayDeque<>();
    private static final int[] POP={0,0,10,15,25,50};
    private static final int[] MOOD={0,0,55,60,65,70};
    private static final long[] PRICE={0,0,100000,150000,300000,1000000};
    boolean aging;
    int tier=1;
    private String name="";
    private UUID placer;
    // Membership survives logout and desk moves. Players never enter NPC work, family or bed logic.
    private final Map<UUID,String> managers=new LinkedHashMap<>();
    boolean visit(VillageData data,net.minecraft.server.level.ServerPlayer player){
        if(player.isSpectator() || !player.isAlive())return false;
        String username=player.getGameProfile().getName();
        if(username==null || username.isBlank() || username.equals(managers.get(player.getUUID())))return false;
        managers.put(player.getUUID(),username);
        data.setDirty();
        return true;
    }
    int population(int villagers){return villagers+managers.size();}
    JsonArray managerRows(){
        var rows=new JsonArray();
        for(String username:managers.values()){
            var row=new JsonObject();
            row.addProperty("name",username);
            rows.add(row);
        }
        return rows;
    }
    String name(){return name;}
    void placed(VillageData data,UUID actor){
        if(placer==null && name.isEmpty()){placer=actor;data.setDirty();}
    }
    boolean mayName(net.minecraft.server.level.ServerPlayer player){
        return name.isEmpty() && placer!=null && (player.getUUID().equals(placer)
                || VillageLife.canManage(player) && player.serverLevel().getServer().getPlayerList().getPlayer(placer)==null);
    }
    boolean nameOnce(VillageData data,net.minecraft.server.level.ServerPlayer player,String input){
        if(!mayName(player) || input==null)return false;
        String choice=input.strip().replaceAll(" +"," ");
        if(choice.codePointCount(0,choice.length())>32 || !choice.matches("[\\p{L}\\p{N}][\\p{L}\\p{M}\\p{N} .'’_-]*"))return false;
        name=choice;placer=player.getUUID();data.setDirty();return true;
    }
    final VillageHappiness morale=new VillageHappiness();
    final FamilyRecord archive=new FamilyRecord();
    void memorial(VillageData.Resident person,long day) {
        archive.remember(person,day);
        events.getFirst().putUUID("Person",person.id);
    }

    static VillageJournal of(VillageData data,String hall) {
        return data.journals.computeIfAbsent(hall,k->new VillageJournal());
    }
    private CompoundTag day(long date) {
        if(!days.isEmpty())date=Math.max(date,days.lastKey());
        days.headMap(date-29,false).clear();
        return days.computeIfAbsent(date,k->{var n=new CompoundTag();n.putLong("date",k);return n;});
    }
    void add(long date,String key,long count){
        var n=day(date);
        n.putLong(key,n.getLong(key)+count);
        // Expired orders are counted for the weekly report only.
        if(key.equals("filled"))morale.change(date,key,"",count);
    }
    void items(long date,String key,String id,int count) {
        if(count<1)return;
        add(date,key,count);
        var n=day(date);
        String index=key+"ById";
        if(!n.contains(index))n.put(index,new CompoundTag());
        var amounts=n.getCompound(index);
        amounts.putLong(id,amounts.getLong(id)+count);
    }
    void event(long date,String kind,String name,String detail,long amount) {
        switch(kind) {
            case "marriage","birth" -> morale.change(date,kind,kind.equals("marriage")?name+" + "+detail:name,10);
            case "death" -> morale.change(date,kind,name,-10);
        }
        var n=new CompoundTag();
        n.putLong("date",date);n.putString("type",kind);n.putString("name",name);
        n.putString("detail",detail);n.putLong("amount",amount);
        events.addFirst(n);
        while(events.size()>64)events.removeLast();
    }
    void describeWedding(String a,String b,JsonObject row){
        Long recorded=null;
        for(var event:events){
            if(!"marriage".equals(event.getString("type")))continue;
            String first=event.getString("name"),second=event.getString("detail");
            if(a.equals(first)&&b.equals(second)||a.equals(second)&&b.equals(first)){
                if(recorded!=null)return;
                recorded=event.getLong("date");
            }
        }
        if(recorded!=null)row.addProperty("wedding",recorded);
    }
    CompoundTag save() {
        var n=new CompoundTag();
        n.putString("TownName",name);n.putBoolean("Aging",aging);n.putInt("Tier",tier);
        if(placer!=null)n.putUUID("Placer",placer);
        var accounts=new ListTag();
        managers.forEach((id,username)->{
            var account=new CompoundTag();
            account.putUUID("Id",id);account.putString("Name",username);accounts.add(account);
        });
        n.put("Managers",accounts);
        n.put("Happiness",morale.save());
        if(!archive.empty())n.put("Memorials",archive.save());
        var records=new ListTag();days.values().forEach(v->records.add(v.copy()));
        var history=new ListTag();events.forEach(v->history.add(v.copy()));
        n.put("Records",records);n.put("Events",history);
        return n;
    }
    static VillageJournal load(CompoundTag n) {
        var j=new VillageJournal();
        j.name=n.getString("TownName");j.aging=n.getBoolean("Aging");j.tier=Math.max(1,Math.min(5,n.getInt("Tier")));
        if(n.hasUUID("Placer"))j.placer=n.getUUID("Placer");
        for(var tag:n.getList("Managers",Tag.TAG_COMPOUND)){
            var account=(CompoundTag)tag;
            if(account.hasUUID("Id") && !account.getString("Name").isBlank())
                j.managers.put(account.getUUID("Id"),account.getString("Name"));
        }
        j.morale.read(n.getCompound("Happiness"));
        j.archive.load(n);
        for(var t:n.getList("Records",Tag.TAG_COMPOUND)) {
            var row=(CompoundTag)t;
            j.days.put(row.getLong("date"),row);
        }
        for(var t:n.getList("Events",Tag.TAG_COMPOUND))j.events.addLast((CompoundTag)t);
        return j;
    }
    private static JsonArray top(Map<String,Long> counts) {
        var rows=new JsonArray();
        counts.entrySet().stream().sorted(Map.Entry.<String,Long>comparingByValue().reversed()
                .thenComparing(Map.Entry::getKey)).limit(5).forEach(entry->{
            var row=new JsonObject();row.addProperty("id",entry.getKey());row.addProperty("n",entry.getValue());
            rows.add(row);
        });
        return rows;
    }
    private static long money(Resident r) {
        long total=0;
        for(var c:Coin.values())total+=(r.wallet.cash.get(c)+r.wishes.reservedReward(c))*c.units;
        for(long owed:r.wallet.owed.values())total-=owed*Coin.GOLD.units;
        return total;
    }
    static Map<String,List<Resident>> groups(VillageData data) {
        Map<String,List<Resident>> groups=new HashMap<>();
        for(var r:data.residents.values())if(!r.hall.isEmpty())
            groups.computeIfAbsent(r.hall,k->new ArrayList<>()).add(r);
        return groups;
    }
    // Quotes identify one specific transition. A second confirmation for it must be harmless.
    String upgrade(VillageData data,String hall,net.minecraft.server.level.ServerPlayer payer,long date,
                   String requested,String quoted) {
        int next=tier+1;
        if(name.isEmpty() || next>=POP.length || payer.isSpectator() || !payer.isAlive()
                || !Integer.toString(next).equals(requested) || !Long.toString(PRICE[next]).equals(quoted))
            return "upgrade_changed";
        int population=population((int)data.residents.values().stream().filter(r->hall.equals(r.hall)).count());
        if(population<POP[next] || morale.score()<MOOD[next])return "upgrade_require";
        if(!tr.belediye.CoinItem.pay(payer,PRICE[next]))return "upgrade_funds";
        tier=next;
        event(date,"level","","",tier);
        data.setDirty();
        payer.serverLevel().getServer().getPlayerList().broadcastSystemMessage(
                tr.belediye.VillageText.key("town.celebrate"+tier,name),false);
        return "upgraded";
    }
    JsonObject report(VillageData data,List<Resident> residents,long date,boolean show) {
        int population=population(residents.size()),jobless=0;
        var roles=EnumSet.noneOf(VillageCatalog.Role.class);
        long wealth=0,output=0,fulfilled=0,expired=0;
        for(var r:residents) {
            wealth+=money(r);
            if(r.life.baby || r.life.retired)continue;
            if(r.role==VillageCatalog.Role.NONE)jobless++;else roles.add(r.role);
        }
        for(var n:days.subMap(date-6,true,date,true).values()) {
            output+=n.getLong("output");fulfilled+=n.getLong("filled");expired+=n.getLong("missed");
        }
        int happiness=morale.score();
        long average=wealth/Math.max(1,residents.size());
        if(!show)return null;
        var out=new JsonObject();
        out.addProperty("townName",name);out.addProperty("tier",tier);out.addProperty("population",population);
        out.addProperty("villagerCount",residents.size());
        out.addProperty("moraleSpeed",morale.speed());
        out.addProperty("nextPop",POP[Math.min(5,tier+1)]);out.addProperty("unemployed",jobless);
        out.addProperty("wealth",wealth);out.addProperty("average",average);out.addProperty("roles",roles.size());
        if(tier<5){
            out.addProperty("nextHappiness",MOOD[tier+1]);
            out.addProperty("upgradePrice",PRICE[tier+1]);
            out.addProperty("upgradeReady",population>=POP[tier+1] && happiness>=MOOD[tier+1]);
        }
        morale.describe(out,data,residents,data.observedFamilyDay==Long.MIN_VALUE?date:data.observedFamilyDay,aging);
        out.addProperty("filled",fulfilled);out.addProperty("missed",expired);
        out.addProperty("retireDay",VillageLife.ELDER_START);out.addProperty("lifespan",VillageLife.LIFESPAN);
        out.addProperty("pension",VillageLife.PENSION);
        out.addProperty("happiness",happiness);out.addProperty("week",output);
        var series=new JsonArray();
        Map<String,Long> made=new HashMap<>(),wanted=new HashMap<>(),weekMade=new HashMap<>(),weekWanted=new HashMap<>();
        for(int i=29;i>=0;i--) {
            var n=days.getOrDefault(date-i,new CompoundTag());
            var row=new JsonObject();row.addProperty("date",date-i);
            for(String key:List.of("output","demand","tax","trades","filled","pension","repair","estate","deposit","withdraw"))
                row.addProperty(key,n.getLong(key));
            series.add(row);
            for(String key:List.of("output","demand")) {
                var amounts=n.getCompound(key+"ById");
                for(String id:amounts.getAllKeys()) {
                    (key.equals("output")?made:wanted).merge(id,amounts.getLong(id),Long::sum);
                    if(i<7)(key.equals("output")?weekMade:weekWanted).merge(id,amounts.getLong(id),Long::sum);
                }
            }
        }
        out.add("made30",top(made));out.add("wanted30",top(wanted));
        out.add("made7",top(weekMade));out.add("wanted7",top(weekWanted));
        out.add("series",series);
        var history=new JsonArray();
        for(var n:events) {
            var entry=new JsonObject();
            for(String k:List.of("type","name","detail"))entry.addProperty(k,n.getString(k));
            for(String k:List.of("date","amount"))entry.addProperty(k,n.getLong(k));
            if(n.hasUUID("Person"))entry.addProperty("uuid",n.getUUID("Person").toString());
            history.add(entry);
        }
        out.add("history",history);
        return out;
    }
}
