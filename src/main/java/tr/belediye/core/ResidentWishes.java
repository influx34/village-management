package tr.belediye.core;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import tr.belediye.work.LaborService;
import com.google.gson.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.minecraft.util.RandomSource;
import tr.belediye.core.VillageData.Resident;
import tr.belediye.core.VillageEconomy.Coin;
import tr.belediye.Belediye;
import tr.belediye.CoinItem;

final class ResidentWishes {
    enum Family { GENERAL, FARM, LIVESTOCK, FISH, WOOD, STONE, BOOKS }
    record Want(Item item,int count,Coin coin,int price,Family family) {}
    private static final List<Want> GOODS=List.copyOf(VillageMarket.WISHES.values());
    static List<Want> catalog() { return GOODS; }
    private Want active;

    // Before 1.7 only the item was stored, although the old reward had already left the wallet.
    private static final class LegacyQuotes {
        static final Properties TERMS=load();
        private static Properties load() {
            try(var input=Objects.requireNonNull(ResidentWishes.class.getResourceAsStream("/belediye/wishes-1.6.1.properties"))) {
                var terms=new Properties();
                terms.load(input);
                return terms;
            } catch(java.io.IOException ex) { throw new java.io.UncheckedIOException(ex); }
        }
    }
    private static Want restore(CompoundTag n,String id) {
        if(id.isEmpty()) return null;
        var key=net.minecraft.resources.ResourceLocation.tryParse(id);
        if(key==null) return null;
        var product=net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(key).orElse(null);
        if(product==null) return null;
        var current=VillageMarket.WISHES.get(product);
        Family family=current==null?Family.GENERAL:current.family;
        if(n.contains("WishPrice")) {
            int count=n.getInt("WishCount"), price=n.getInt("WishPrice");
            for(Coin coin:Coin.values())
                if(coin.name().equals(n.getString("WishCoin")) && count>0 && price>0 && (coin==Coin.MINT || price<=64))
                    return new Want(product,count,Coin.MINT,Math.multiplyExact(price,coin.units),family);
            return null;
        }
        String old=LegacyQuotes.TERMS.getProperty(TradeCatalog.id(product));
        if(old==null) return null;
        String[] terms=old.split(",");
        return new Want(product,Integer.parseInt(terms[0]),Coin.MINT,Integer.parseInt(terms[2])*Coin.valueOf(terms[1]).units,family);
    }
    private String token="", item="", lastItem="";
    private long expires, next, occasionalAt;
    private boolean occasionalOrder;
    private boolean scheduleStarted, savingsOrder;
    private final VillageEconomy.Balances savings=new VillageEconomy.Balances();
    private static long days(ServerLevel level,int min,int max) {
        return 24000L*(min+level.random.nextInt(max-min+1));
    }
    private final CompoundTag personal=new CompoundTag();
    private long nextLeisure;
    private BlockPos playingAt, destination;
    private String playingDimension="";
    private Item displaying;
    CompoundTag save() {
        var n=new CompoundTag();
        n.putString("LastItem",lastItem); n.putString("Token",token); n.putString("Item",item); n.putLong("Expires",expires);
        if(active!=null) { n.putInt("WishCount",active.count); n.putString("WishCoin",active.coin.name()); n.putInt("WishPrice",active.price); }
        n.putLong("NextLeisure",nextLeisure);
        if(playingAt!=null) {n.putLong("PlayerPos",playingAt.asLong()); n.putString("PlayerDim",playingDimension);}
        n.putBoolean("ScheduleStarted",scheduleStarted); n.putBoolean("SavingsOrder",savingsOrder);
        n.putLong("OccasionalAt",occasionalAt); n.putBoolean("OccasionalOrder",occasionalOrder);
        n.put("ProtectedSavings",savings.save());
        n.putLong("Next",next); n.put("Goods",personal.copy()); return n;
    }
    void read(CompoundTag n) {
        token=n.getString("Token"); item=n.getString("Item"); lastItem=n.contains("LastItem")?n.getString("LastItem"):item; expires=n.getLong("Expires");
        active=restore(n,item);
        nextLeisure=n.getLong("NextLeisure");
        playingAt=n.contains("PlayerPos")?BlockPos.of(n.getLong("PlayerPos")):null;
        playingDimension=n.getString("PlayerDim");
        scheduleStarted=n.getBoolean("ScheduleStarted"); savingsOrder=n.getBoolean("SavingsOrder");
        savings.read(n.getCompound("ProtectedSavings"));savings.consolidate();
        occasionalAt=n.getLong("OccasionalAt"); occasionalOrder=n.getBoolean("OccasionalOrder");
        next=n.getLong("Next"); personal.merge(n.getCompound("Goods"));
    }
    private void change(Item item,int delta) {
        String key=VillageCatalog.key(item);
        long value=personal.getLong(key)+delta;
        if(value==0) personal.remove(key); else personal.putLong(key,value);
    }
    void leisure(ServerLevel level,Villager v,Resident r,VillageData data) {
        long now=level.getGameTime();
        if(displaying!=null) {
            if(((ResidentOutfit)v).belediye$workItem().is(displaying)) WorkerEquipment.hide(v);
            displaying=null;
        }
        if(r.order!=null || v.isTrading() || !VillageService.serving(level,v)
                || !LaborService.hasFreeTime(level,v) || VillageDawn.clock(level)>=11500) {
            destination=null;
            return;
        }
        if(playingAt!=null) {
            if(!playingDimension.equals(level.dimension().location().toString()) || !level.hasChunkAt(playingAt)) return;
            if(level.getBlockEntity(playingAt) instanceof JukeboxBlockEntity box) {
                ItemStack record=box.getItem(0);
                if(record.is(Items.MUSIC_DISC_CAT) && record.hasTag() && r.id.toString().equals(record.getTag().getString("BelediyeOwner"))) {
                    if(box.isRecordPlaying() || !approach(v,playingAt)) return;
                    if(!box.removeItem(0,1).isEmpty()) change(Items.MUSIC_DISC_CAT,1);
                }
            }
            playingAt=null; nextLeisure=now+2400; data.setDirty(); return;
        }
        if(destination!=null) {
            if(!level.hasChunkAt(destination) || !(level.getBlockEntity(destination) instanceof JukeboxBlockEntity box)
                    || !box.getItem(0).isEmpty() || now>=nextLeisure) {destination=null; return;}
            if(!approach(v,destination)) return;
            var disc=new ItemStack(Items.MUSIC_DISC_CAT);
            disc.getOrCreateTag().putString("BelediyeOwner",r.id.toString());
            box.setItem(0,disc);
            change(Items.MUSIC_DISC_CAT,-1);
            playingAt=destination; playingDimension=level.dimension().location().toString();
            destination=null; data.setDirty(); return;
        }
        if(now<nextLeisure || personal.isEmpty()) return;
        var choices=GOODS.stream().filter(w->personal.getLong(VillageCatalog.key(w.item))>0).toList();
        if(choices.isEmpty()) return;
        Item item=choices.get(level.random.nextInt(choices.size())).item;
        nextLeisure=now+(1800+level.random.nextInt(1200))/(r.life.trait==VillageLife.Trait.SOCIAL?2:1); data.setDirty();
        if(item==Items.MUSIC_DISC_CAT) {
            for(var pos:BlockPos.withinManhattan(v.blockPosition(),8,3,8)) {
                if(level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof JukeboxBlockEntity box && box.getItem(0).isEmpty()) {
                    destination=pos.immutable(); nextLeisure=now+240; break;
                }
            }
            return;
        }
        displaying=item;
        WorkerEquipment.show(v,new ItemStack(item));
        if(item.isEdible() && item!=Items.PUFFERFISH || item==Items.CAKE) {
            change(item,-1);
            level.playSound(null,v.blockPosition(),SoundEvents.GENERIC_EAT,SoundSource.NEUTRAL,.8f,1f);
            level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM,new ItemStack(item)),v.getX(),v.getEyeY()-.22,v.getZ(),8,.15,.06,.15,.02);
        }
    }
    private boolean approach(Villager v,BlockPos pos) {
        if(v.distanceToSqr(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5)<=6.25) return true;
        if(v.getNavigation().isDone()) v.getNavigation().moveTo(pos.getX()+.5,pos.getY()+1,pos.getZ()+.5,.65);
        return false;
    }
    int reservedReward(Coin coin) {
        Want wish=active;
        return wish!=null && wish.coin==coin ? wish.price : 0;
    }
    // These quantities are separate from the wallet, active request and protected savings.
    int passGoods(java.util.List<Resident> heirs,int first) {
        for(String key:new java.util.TreeSet<>(personal.getAllKeys())) {
            long count=personal.getLong(key);
            if(count<=0)continue;
            for(int i=0;i<heirs.size();i++){
                var other=heirs.get((first+i)%heirs.size()).wishes.personal;
                long share=count/heirs.size()+(i<count%heirs.size()?1:0);
                if(share>0)other.putLong(key,other.getLong(key)+share);
            }
            first=(int)((first+count%heirs.size())%heirs.size());
        }
        return first;
    }
    void showGoods(JsonArray inventory) {
        for(var w:GOODS) {
            long amount=personal.getLong(VillageCatalog.key(w.item));
            if(amount<=0) continue;
            var row=VillageService.itemView(64+GOODS.indexOf(w),new ItemStack(w.item));
            row.addProperty("count",Math.min(Integer.MAX_VALUE,amount));
            row.addProperty("personal",true);
            inventory.add(row);
        }
    }
    void expire(VillageData data,Resident r,long time) {
        Want w=active;
        if(w==null || time<expires) return;
        if(!r.hall.isEmpty())VillageJournal.of(data,r.hall).add(Math.floorDiv(time,24000L),"missed",1);
        r.wallet.cash.add(w.coin,w.price);
        active=null; item=""; token=""; data.setDirty();
    }
    private static Family production(VillageCatalog.Role role) {
        return switch(role) {
            case FISHERMAN -> Family.FISH;
            case FARMER -> Family.FARM;
            case MINER -> Family.STONE;
            case LUMBERJACK -> Family.WOOD;
            case SHEPHERD -> Family.LIVESTOCK;
            case LIBRARIAN -> Family.BOOKS;
            default -> null;
        };
    }
    private Want choose(ServerLevel level,List<Want> choices,VillageData data,Resident resident) {
        var families=new EnumMap<Family,List<Want>>(Family.class);
        for(Want w:choices) families.computeIfAbsent(w.family,key->new ArrayList<>()).add(w);
        Family own=production(resident.role);
        var others=families.keySet().stream().filter(f->f!=own && f!=Family.GENERAL).toList();
        int cross=others.isEmpty()?0:75;
        int personal=families.containsKey(Family.GENERAL)?20:0;
        int ownWeight=own!=null && families.containsKey(own)?5:0;
        int roll=level.random.nextInt(cross+personal+ownWeight);
        Family picked;
        if(roll<cross) {
            var producers=EnumSet.noneOf(Family.class);
            for(Resident neighbor:data.residents.values()) {
                if(!neighbor.hall.equals(resident.hall) || neighbor==resident) continue;
                Family source=production(neighbor.role);
                if(source!=null) producers.add(source);
            }
            var local=others.stream().filter(producers::contains).toList();
            var pool=!local.isEmpty() && level.random.nextBoolean()?local:others;
            picked=pool.get(level.random.nextInt(pool.size()));
        } else picked=roll<cross+personal?Family.GENERAL:own;
        var items=families.get(picked);
        Want selected=items.get(level.random.nextInt(items.size()));
        if(items.size()>1 && VillageCatalog.key(selected.item).equals(lastItem))
            selected=items.get(level.random.nextInt(items.size()));
        return selected;
    }
    private static Want lot(Want product,int unit,int quantity) {
        return new Want(product.item,quantity,Coin.MINT,Math.multiplyExact(unit,quantity),product.family);
    }

    static List<Want> variants(Want base) {
        var offer=VillageCatalog.offer(TradeCatalog.id(base.item));
        int unit=offer.quote(1).price();
        var variants=new ArrayList<Want>();
        for(int count=1;count<=offer.count();count++) variants.add(lot(base,unit,count));
        return List.copyOf(variants);
    }

    static Want draw(Want product,int unit,long budget,RandomSource random) {
        int maximum=(int)Math.min(product.item.getMaxStackSize(),budget/unit);
        if(maximum<1) throw new IllegalArgumentException("Unaffordable wish");
        int minimum=maximum-maximum/3;
        int quantity=minimum+random.nextInt(maximum-minimum+1);
        return lot(product,unit,quantity);
    }

    private static List<Want> affordable(List<Want> unitPrices,long budget) {
        return unitPrices.stream().filter(w->w.price<=budget).toList();
    }
    void daily(ServerLevel level,VillageData data,Resident resident) {
        refresh(level,data,resident,level.getDayTime());
    }
    private Want refresh(ServerLevel level,VillageData data,Resident r,long time) {
        expire(data,r,time);
        Want w=active;
        if(w!=null) return w;
        if(occasionalAt==0) {occasionalAt=time+days(level,8,12); data.setDirty();}
        if(!scheduleStarted) {
            next=Math.max(time,next)+r.life.shoppingDelay(days(level,2,4));
            scheduleStarted=true; data.setDirty(); return null;
        }
        if(time<next) return null;
        long cash=r.wallet.cash.get(Coin.MINT);
        long allowance=Math.max(0,cash-savings.get(Coin.MINT))/5;
        long marketDay=VillagePrices.today(level.getServer());
        var unitPrices=new ArrayList<Want>(GOODS.size());
        for(Want base:GOODS) {
            var offer=VillageCatalog.offer(TradeCatalog.id(base.item));
            unitPrices.add(lot(base,data.market.unit(r.hall,offer,marketDay),1));
        }
        var choices=affordable(unitPrices,allowance);
        occasionalOrder=choices.isEmpty() && time>=occasionalAt;
        if(occasionalOrder) {
            // Residents without fresh income can still afford an occasional small purchase.
            int cheapest=unitPrices.stream().mapToInt(Want::price).min().orElseThrow();
            allowance=Math.min(cash,Math.max(cheapest,cash/20));
            choices=affordable(unitPrices,allowance);
        }
        if(choices.isEmpty()) {
            next=time+days(level,1,2);
            if(occasionalAt>time) next=Math.min(next,occasionalAt);
            data.setDirty(); return null;
        }
        w=choose(level,choices,data,r);
        w=draw(w,w.price,allowance,level.random);
        r.wallet.cash.add(w.coin,-w.price);
        active=w; item=VillageCatalog.key(w.item); lastItem=item; token=UUID.randomUUID().toString();
        VillageJournal.of(data,r.hall).items(marketDay,"demand",TradeCatalog.id(w.item),w.count);
        expires=time+72000; next=expires+r.life.shoppingDelay(days(level,3,6)); savingsOrder=!occasionalOrder; occasionalAt=expires+days(level,8,12); data.setDirty(); return w;
    }
    private static int held(ServerPlayer p,Want w) {
        int count=0;
        for(var stack:p.getInventory().items) if(stack.is(w.item) && !stack.hasTag()) count+=stack.getCount();
        return count;
    }
    static JsonArray board(ServerPlayer p,VillageData data,List<Resident> residents) {
        var rows=new JsonArray();
        long time=p.serverLevel().getServer().overworld().getDayTime();
        for(var r:residents) {
            var state=r.wishes;
            var w=state.refresh(p.serverLevel(),data,r,time);
            if(w==null) continue;
            var row=new JsonObject();
            row.addProperty("resident",r.id.toString());row.addProperty("name",r.name);
            row.addProperty("token",state.token);row.addProperty("item",state.item);
            row.addProperty("count",w.count);row.addProperty("held",held(p,w));
            row.addProperty("reward",w.price+" "+w.coin.label);row.addProperty("days",(state.expires-time+23999)/24000);
            rows.add(row);
        }
        return rows;
    }
    static String deliver(ServerPlayer p,VillageData data,List<Resident> residents,String id,String token) {
        if(p.isSpectator()) return "Teslimat için oyuna katıl.";
        for(var r:residents) {
            if(!r.id.toString().equals(id)) continue;
            var state=r.wishes;
            var w=state.active;
            if(w==null || !state.token.equals(token) || state.expires<=p.serverLevel().getServer().overworld().getDayTime()) break;
            if(w.item==Belediye.COIN) return "Madeni para teslimat ürünü olamaz.";
            var inv=p.getInventory();
            var edits=new LinkedHashMap<Integer,ItemStack>();
            int left=w.count, coinSlot=-1, freeSlot=-1;
            for(int slot=0;slot<inv.getContainerSize();slot++) {
                var stack=inv.getItem(slot);
                if(coinSlot<0 && stack.is(Belediye.COIN)) coinSlot=slot;
                if(slot>=inv.items.size()) continue;
                if(left>0 && stack.is(w.item) && !stack.hasTag()) {
                    int take=Math.min(left,stack.getCount());
                    stack=stack.copyWithCount(stack.getCount()-take);
                    edits.put(slot,stack);
                    left-=take;
                }
                if(freeSlot<0 && stack.isEmpty()) freeSlot=slot;
            }
            if(left>0) return "Envanterinde yeterli standart ürün yok.";
            int destination=coinSlot>=0?coinSlot:freeSlot;
            if(destination<0) return "Ödülü almak için envanterinde bir yuva aç.";
            var before=CoinItem.balance(p);
            edits.put(destination,CoinItem.creditedCopy(coinSlot>=0?inv.getItem(coinSlot):ItemStack.EMPTY,w.price));
            edits.forEach(inv::setItem);
            state.complete(p.serverLevel(),data,r,w);
            data.market.trade(r.hall,VillageCatalog.offer(TradeCatalog.id(w.item)),VillagePrices.today(p.serverLevel().getServer()),-w.count);
            inv.setChanged();
            var after=CoinItem.balance(p);
            org.slf4j.LoggerFactory.getLogger("belediye").info("Wish delivery {} seller={} item={} count={} reward={} balanceBefore={} balanceAfter={}",
                    token,p.getUUID(),VillageCatalog.key(w.item),w.count,w.price,before,after);
            return r.name+" teslim aldı. Ödül: "+w.price+" "+w.coin.label+" · Bakiyen: "+after;
        }
        return "Bu istek artık açık değil.";
    }

    private void complete(ServerLevel level,VillageData data,Resident r,Want w) {
        long now=level.getServer().overworld().getDayTime();
        change(w.item,w.count);
        if(savingsOrder)savings.add(w.coin,4L*w.price);
        if(occasionalOrder) {
            long excess=savings.get(w.coin)-r.wallet.cash.get(w.coin);
            if(excess>0)savings.add(w.coin,-excess);
        }
        occasionalAt=now+days(level,8,12);
        occasionalOrder=false;savingsOrder=false;scheduleStarted=true;
        next=now+r.life.shoppingDelay(days(level,3,6));
        active=null;item="";token="";
        VillageJournal.of(data,r.hall).add(Math.floorDiv(now,24000L),"filled",1);
        data.setDirty();
    }
    // The board already holds the full reward. A player always has the first 24,000 ticks.
    static void exchange(net.minecraft.server.MinecraftServer server,VillageData data) {
        long now=server.overworld().getDayTime();
        if(VillageDawn.clock(server.overworld())>=12000)return;
        for(var group:VillageJournal.groups(data).values()) {
            if(group.stream().noneMatch(r->r.wishes.available(now)))continue;
            var present=new LinkedHashMap<Resident,Villager>();
            for(var r:group) {
                var level=VillageService.level(server,r.dimension);
                if(r.bed!=null && !r.life.baby && level!=null && level.getEntity(r.id) instanceof Villager v && v.isAlive()
                        && !v.isSleeping() && !v.isTrading() && VillageService.serving(level,v))present.put(r,v);
            }
            for(var buyer:present.keySet())if(buyer.wishes.available(now)) {
                var nearby=new ArrayList<>(present.keySet());
                nearby.removeIf(r->r==buyer || r.life.family.maternityLeave() || !r.dimension.equals(buyer.dimension));
                Collections.shuffle(nearby);
                nearby.sort(Comparator.comparingInt(r->r.life.trait==VillageLife.Trait.SOCIAL?0:1));
                buyer.wishes.fillLocally(server,data,buyer,present,nearby);
            }
        }
    }
    private boolean available(long now) {
        return active!=null && active.coin==Coin.MINT && now>=expires-48000 && now<expires;
    }
    private static int count(net.minecraft.world.Container bag,Item item) {
        int n=0;
        for(int i=0;i<bag.getContainerSize();i++) {
            var stack=bag.getItem(i);
            if(stack.is(item)&&!stack.hasTag())n+=stack.getCount();
        }
        return n;
    }
    private static void take(net.minecraft.world.Container bag,Want w) {
        int left=w.count;
        for(int i=0;left>0 && i<bag.getContainerSize();i++) {
            var stack=bag.getItem(i);
            if(stack.is(w.item)&&!stack.hasTag())left-=bag.removeItem(i,Math.min(left,stack.getCount())).getCount();
        }
        bag.setChanged();
    }
    private void fillLocally(net.minecraft.server.MinecraftServer server,VillageData data,Resident buyer,
                             Map<Resident,Villager> present,List<Resident> nearby) {
        Want w=active;
        long day=VillagePrices.today(server);
        Resident seller=null,broker=null;
        net.minecraft.world.Container source=null;
        long wholesale=Math.max(1,w.price*7L/10);
        for(var r:nearby) {
            if(r.role!=VillageCatalog.Role.MERCHANT)continue;
            MerchantSales.openDay(data,r,day);
            if(count(r.stock,w.item)>=w.count){seller=r;source=r.stock;broker=null;break;}
            if(broker==null && r.wallet.cash.get(Coin.MINT)>=wholesale && wholesale<w.price)broker=r;
        }
        if(seller==null)for(var r:nearby) {
            if(production(r.role)!=w.family || r==broker)continue;
            var bag=present.get(r).getInventory();
            // Never reach into player depots. Leave working supplies in the worker's hands.
            int reserve=(r.role==VillageCatalog.Role.FARMER||r.role==VillageCatalog.Role.SHEPHERD)?4:0;
            if(count(bag,w.item)>=w.count+reserve){seller=r;source=bag;break;}
        }
        if(seller==null)return;
        take(source,w);
        if(broker==null)VillageEconomy.receive(data,seller,Coin.MINT.item,w.price);
        else {
            broker.wallet.cash.add(Coin.MINT,-wholesale);
            VillageEconomy.receive(data,seller,Coin.MINT.item,wholesale);
            // Recover the merchant's advance and tax only the margin.
            broker.wallet.cash.add(Coin.MINT,wholesale);
            VillageEconomy.receive(data,broker,Coin.MINT.item,w.price-wholesale);
        }
        complete(server.overworld(),data,buyer,w);
        var journal=VillageJournal.of(data,buyer.hall);
        journal.add(day,"trades",1);
        journal.event(day,"trade",seller.name+(broker==null?"":" → "+broker.name)+" → "+buyer.name,
                w.count+" × "+TradeCatalog.id(w.item),w.price);
    }
}
