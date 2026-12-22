package tr.belediye.core;

import com.google.gson.JsonObject;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import com.google.gson.JsonArray;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import java.util.ArrayDeque;
import tr.belediye.core.VillageData.Resident;

/** One saved score per desk. Opening a screen and replaying old journal entries cannot change it. */
final class VillageHappiness {
    private static final int PENSION=1,REPAIR=2,BEDS=4;
    private int score=50;
    private long lastDawn=Long.MIN_VALUE;
    private int issues;
    private boolean assessed;

    int score(){return score;}
    int speed(){return score<20?-30:score<40?-15:score<60?0:score<80?5:10;}
    private final ArrayDeque<CompoundTag> history=new ArrayDeque<>();
    void change(long date,String reason,String who,long points) {
        int before=score;
        score=(int)Math.max(0,Math.min(100,score+points));
        var entry=new CompoundTag();
        entry.putLong("Day",date);entry.putString("Reason",reason);entry.putString("Who",who);
        entry.putInt("Delta",score-before);entry.putInt("Total",score);
        history.addFirst(entry);
        if(history.size()>64)history.removeLast();
    }

    void start(VillageData data,long day){
        if(lastDawn!=Long.MIN_VALUE)return;
        lastDawn=day;
        data.setDirty();
    }
    void empty(){
        lastDawn=Long.MIN_VALUE;
        issues=0;assessed=false;
    }
    static void dawn(MinecraftServer server,VillageData data,long today) {
        VillageJournal.groups(data).forEach((hall,people)->{
            var mood=VillageJournal.of(data,hall).morale;
            if(mood.lastDawn==Long.MIN_VALUE){
                // Existing worlds start from a clean baseline. Never charge past shortages.
                mood.start(data,today);
                for(var r:people){
                    r.life.dawn(server,data,r,today);
                    WorkerEquipment.trackRepair(data,r,WorkerEquipment.needsRepair(r),today);
                }
                return;
            }
            if(today<=mood.lastDawn)return;
            // A time command can jump years. Beyond one lifetime settle the rest in bulk.
            long through=Math.min(today,mood.lastDawn+VillageLife.LIFESPAN);
            while(mood.lastDawn<through)mood.settle(server,data,people,mood.lastDawn+1);
            if(through<today)mood.settle(server,data,people,today);
            data.setDirty();
        });
    }
    private void settle(MinecraftServer server,VillageData data,List<Resident> people,long day){
        int flags=0;
        for(var r:people){
            if(r.life.dawn(server,data,r,day))flags|=PENSION;
            if(r.life.age>=VillageLife.LIFESPAN)continue;
            if(r.bed==null)flags|=BEDS;
            boolean worn=WorkerEquipment.needsRepair(r);
            WorkerEquipment.trackRepair(data,r,worn,day);
            if(worn && day-r.equipment.repairSince>1)flags|=REPAIR;
        }
        // Each cause counts once a day, independently of the number of affected villagers.
        long amount=-5L*Math.min(20,day-lastDawn);
        if((flags&PENSION)!=0)change(day,"pension","",amount);
        if((flags&REPAIR)!=0)change(day,"repair","",amount);
        if((flags&BEDS)!=0)change(day,"beds","",amount);
        lastDawn=day;issues=flags;assessed=true;
    }
    void describe(JsonObject row,VillageData data,List<Resident> people,long date,boolean aging){
        var list=new JsonArray();
        for(var event:history){
            var entry=new JsonObject();entry.addProperty("day",event.getLong("Day"));
            entry.addProperty("reason",event.getString("Reason"));entry.addProperty("who",event.getString("Who"));
            entry.addProperty("delta",event.getInt("Delta"));entry.addProperty("total",event.getInt("Total"));list.add(entry);
        }
        row.add("moodHistory",list);
        int beds=0,repairs=0,soon=0,pensions=0;
        for(var r:people){
            var life=r.life;
            if(life.age>=VillageLife.LIFESPAN-(aging?1:0))continue;
            if(r.bed==null)beds++;
            if(life.retired || aging && life.age==VillageLife.ELDER_START-1)pensions++;
            if(WorkerEquipment.needsRepair(r)){
                if(r.equipment.repairSince!=Long.MIN_VALUE && date>r.equipment.repairSince)repairs++;
                else soon++;
            }
        }
        var vault=people.isEmpty()?null:data.treasuries.get(people.get(0).hall);
        long funds=vault==null?0:vault.get(VillageEconomy.Coin.MINT);
        long deficit=Math.max(0,pensions*(long)VillageLife.PENSION-funds);
        row.addProperty("pensionDeficit",deficit);
        row.addProperty("needBeds",beds);row.addProperty("needRepairs",repairs);row.addProperty("soonRepairs",soon);
        row.addProperty("nextLoss",5*((deficit>0?1:0)+(beds>0?1:0)+(repairs>0?1:0)));
        row.addProperty("assessed",assessed);
        row.addProperty("shortPension",(issues&PENSION)!=0);
        row.addProperty("lateRepair",(issues&REPAIR)!=0);
        row.addProperty("shortBeds",(issues&BEDS)!=0);
        row.addProperty("dailyLoss",5*Integer.bitCount(issues));
    }
    CompoundTag save(){
        var n=new CompoundTag();
        var log=new ListTag();history.forEach(e->log.add(e.copy()));n.put("Log",log);
        n.putInt("Score",score);n.putLong("Dawn",lastDawn);
        n.putInt("Issues",issues);n.putBoolean("Assessed",assessed);
        return n;
    }
    void read(CompoundTag n){
        history.clear();
        for(var t:n.getList("Log",Tag.TAG_COMPOUND))if(history.size()<64)history.addLast((CompoundTag)t);
        if(n.contains("Score"))score=Math.max(0,Math.min(100,n.getInt("Score")));
        if(n.contains("Dawn"))lastDawn=n.getLong("Dawn");
        issues=n.getInt("Issues")&(PENSION|REPAIR|BEDS);
        assessed=n.getBoolean("Assessed");
    }
}
