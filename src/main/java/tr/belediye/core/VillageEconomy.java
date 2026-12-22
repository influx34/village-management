package tr.belediye.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Iterator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import tr.belediye.core.VillageData.Resident;

/** Server-thread accounts. Amounts are counts of real Minecraft currency items, independent of XP and role. */
public final class VillageEconomy {
    enum Coin {
        GOLD("Gold",Items.GOLD_INGOT,"altın"), EMERALD("Emerald",Items.EMERALD,"zümrüt"), DIAMOND("Diamond",Items.DIAMOND,"elmas"),
        IRON("Iron",Items.IRON_INGOT,"demir"), COPPER("Copper",Items.COPPER_INGOT,"bakır"), MINT("MadeniPara",tr.belediye.Belediye.COIN,"madeni para");
        final String key;
        final Item item;
        final String label;
        final int units;
        Coin(String key,Item item,String label) {
            this.key=key; this.item=item; this.label=label;
            units=name().equals("MINT")?1:Math.multiplyExact(100,Integer.parseInt(Rates.COPPER_VALUES.getProperty(name())));
            if(units<1) throw new IllegalArgumentException("Invalid copper value for "+name());
        }
        static Coin of(Item item) {
            for(Coin coin:values()) if(coin.item==item) return coin;
            throw new IllegalArgumentException("Not a municipal currency");
        }
    }
    // The same file feeds the offline catalog generator. Saved balances always count actual items.
    private static final class Rates {
        static final Properties COPPER_VALUES=load();
        private static Properties load() {
            var values=new Properties();
            try(var input=Objects.requireNonNull(VillageEconomy.class.getResourceAsStream("/belediye/market-rates.properties"))) {
                values.load(input);
            } catch(IOException error) { throw new UncheckedIOException(error); }
            if(!"1".equals(values.getProperty("COPPER"))) throw new IllegalArgumentException("Copper must be the unit of account");
            return values;
        }
    }
    private static final java.util.List<Item> CURRENCIES=java.util.Arrays.stream(Coin.values()).map(c->c.item).toList();
    public static java.util.List<Item> currencies() { return java.util.List.of(Coin.MINT.item); }
    public static boolean isCurrency(Item item) { return CURRENCIES.contains(item); }
    public static boolean isMoneyExchange(Item item) {
        return isCurrency(item) || item==Items.COPPER_BLOCK || item==Items.IRON_BLOCK || item==Items.GOLD_BLOCK
                || item==Items.DIAMOND_BLOCK || item==Items.EMERALD_BLOCK || item==Items.GOLD_NUGGET || item==Items.IRON_NUGGET
                || "copper_nugget".equals(TradeCatalog.id(item));
    }
    public static String currencyLabel(Item item) { return Coin.of(item).label; }
    public static int copperValue(Item item) { return Coin.of(item).units; }
    public static long weddingGift() { return 9L*Coin.GOLD.units; }
    static String exchangeRates() {
        return "Ödemeler madeni parayla yapılır. 1 bakır külçesi = 100 madeni para.";
    }
    static final class Balances {
        private final long[] counts = new long[Coin.values().length];
        long get(Coin coin) { return counts[coin.ordinal()]; }
        void add(Coin coin,long delta) {
            long next=Math.addExact(get(coin),delta);
            if(next<0) throw new IllegalStateException("Currency balance would be negative");
            counts[coin.ordinal()]=next;
        }
        void consolidate() {
            for(Coin coin:Coin.values()) if(coin!=Coin.MINT && get(coin)>0) {
                add(Coin.MINT,Math.multiplyExact(get(coin),coin.units));counts[coin.ordinal()]=0;
            }
        }
        CompoundTag save() {
            CompoundTag n=new CompoundTag();
            for(Coin coin:Coin.values()) if(get(coin)>0) n.putLong(coin.key,get(coin));
            return n;
        }
        void read(CompoundTag n) {
            for(Coin coin:Coin.values()) counts[coin.ordinal()]=Math.max(0,n.getLong(coin.key));
        }
    }
    static final class Wallet {
        final Balances cash = new Balances();
        // Read-only valuation of the vanilla inventory while its entity's chunk is unloaded.
        final Balances lastCarried = new Balances();
        final Balances carryTenths = new Balances();
        final Balances waitingForHall = new Balances();
        // An unpaid dawn remains due to the hall the resident belonged to on that morning.
        final Map<String,Long> owed = new LinkedHashMap<>();
        long lastDay = Long.MIN_VALUE;
        CompoundTag save() {
            CompoundTag n=new CompoundTag();
            n.put("Cash",cash.save()); n.put("Tenths",carryTenths.save()); n.put("UnassignedTax",waitingForHall.save());
            n.put("LastCarried",lastCarried.save());
            n.putLong("LastDay",lastDay);
            ListTag debts=new ListTag();
            owed.forEach((hall,amount) -> {
                CompoundTag debt=new CompoundTag(); debt.putString("Hall",hall); debt.putLong("Gold",amount); debts.add(debt);
            });
            n.put("Debts",debts);
            return n;
        }
        void read(CompoundTag n) {
            cash.read(n.getCompound("Cash")); carryTenths.read(n.getCompound("Tenths")); waitingForHall.read(n.getCompound("UnassignedTax"));
            cash.consolidate();waitingForHall.consolidate();
            lastCarried.read(n.getCompound("LastCarried"));
            for(Coin coin:Coin.values()) {
                long extra=carryTenths.get(coin) - carryTenths.get(coin)%10;
                if(extra>0) carryTenths.add(coin,-extra);
            }
            lastDay=n.contains("LastDay") ? n.getLong("LastDay") : Long.MIN_VALUE;
            // Legacy residence debts expire when the world is loaded.
        }
    }
    private enum Fund {
        EARNED("earned"), RESERVED("escrow"), UNASSIGNED_TAX("unassigned_tax");
        final String key;
        Fund(String key) { this.key=key; }
    }
    /** Read-only server inventory owned by this resident. Even a multibillion-item purse is never expanded into a list. */
    public static final class Purse implements Container {
        private final Resident owner;
        Purse(Resident owner) { this.owner=owner; }
        private long amount(Coin coin,Fund fund) {
            return switch(fund) {
                case EARNED -> owner.wallet.cash.get(coin);
                case UNASSIGNED_TAX -> owner.wallet.waitingForHall.get(coin);
                case RESERVED -> {
                    long total=coin==Coin.MINT ? (long)owner.nextRolePrice*Coin.GOLD.units : 0;
                    if(owner.order!=null) total+=owner.order.tender.get(coin);
                    yield total;
                }
            };
        }
        private static long slots(long amount,int limit) { return amount/limit + (amount%limit==0 ? 0 : 1); }
        public long slotCount() {
            long count=0;
            for(Coin coin:Coin.values()) for(Fund fund:Fund.values()) count+=(coin==Coin.MINT?(amount(coin,fund)>0?1:0):slots(amount(coin,fund),coin.item.getMaxStackSize()));
            return count;
        }
        public ItemStack stack(long index) {
            if(index<0) return ItemStack.EMPTY;
            for(Coin coin:Coin.values()) for(Fund fund:Fund.values()) {
                long total=amount(coin,fund);
                int limit=coin.item.getMaxStackSize();
                long size=coin==Coin.MINT?(total>0?1:0):slots(total,limit);
                if(index<size) return coin==Coin.MINT?tr.belediye.CoinItem.coins(total):new ItemStack(coin.item,(int)Math.min(limit,total-index*limit));
                index-=size;
            }
            return ItemStack.EMPTY;
        }
        /** Compact entity NBT for vanilla inspection. The live account alone owns the coins; this export is never imported. */
        public CompoundTag snapshot() {
            CompoundTag out=new CompoundTag();
            out.putUUID("Owner",owner.id);
            long first=0;
            ListTag stacks=new ListTag();
            for(Coin coin:Coin.values()) for(Fund fund:Fund.values()) {
                long total=amount(coin,fund);
                if(total==0) continue;
                int limit=coin.item.getMaxStackSize();
                CompoundTag run=(coin==Coin.MINT?tr.belediye.CoinItem.coins(total):new ItemStack(coin.item,(int)Math.min(limit,total))).save(new CompoundTag());
                long length=coin==Coin.MINT?1:slots(total,limit);
                run.putString("Kind",fund.key); run.putLong("Total",total);
                run.putLong("FirstSlot",first); run.putLong("Slots",length);
                stacks.add(run); first+=length;
            }
            out.putLong("SlotCount",first); out.put("Stacks",stacks);
            return out;
        }
        @Override public int getContainerSize() { return (int)Math.min(Integer.MAX_VALUE,slotCount()); }
        @Override public boolean isEmpty() { return slotCount()==0; }
        @Override public ItemStack getItem(int slot) { return stack(slot); }
        @Override public boolean canPlaceItem(int slot,ItemStack stack) { return false; }
        @Override public boolean canTakeItem(Container from,int slot,ItemStack stack) { return false; }
        @Override public void setItem(int slot,ItemStack stack) {}
        @Override public ItemStack removeItem(int slot,int count) { return ItemStack.EMPTY; }
        @Override public ItemStack removeItemNoUpdate(int slot) { return ItemStack.EMPTY; }
        @Override public void setChanged() {}
        @Override public void clearContent() {}
        @Override public boolean stillValid(Player player) {
            return player.level() instanceof ServerLevel level && level.getEntity(owner.id) instanceof Villager v
                    && v.isAlive() && v.distanceToSqr(player)<=64;
        }
        @Override public int countItem(Item item) {
            long total=0;
            for(Coin coin:Coin.values()) if(coin.item==item) {
                for(Fund fund:Fund.values()) total+=Math.min(Integer.MAX_VALUE,amount(coin,fund));
            }
            return (int)Math.min(Integer.MAX_VALUE,total);
        }
        @Override public boolean hasAnyOf(Set<Item> items) {
            for(Coin coin:Coin.values()) if(items.contains(coin.item) && countItem(coin.item)>0) return true;
            return false;
        }
        @Override public boolean hasAnyMatching(Predicate<ItemStack> predicate) {
            for(Coin coin:Coin.values()) for(Fund fund:Fund.values()) {
                long total=amount(coin,fund);
                if(coin==Coin.MINT) {
                    if(total>0 && predicate.test(tr.belediye.CoinItem.coins(total))) return true;
                    continue;
                }
                int limit=coin.item.getMaxStackSize(), remainder=(int)(total%limit);
                if(total>=limit && predicate.test(new ItemStack(coin.item,limit))) return true;
                if(remainder>0 && predicate.test(new ItemStack(coin.item,remainder))) return true;
            }
            return false;
        }
    }
    public static Purse purse(ServerLevel level,Villager v) {
        if(v.level()!=level || v.isBaby() || !v.isAlive()) throw new IllegalArgumentException("Expected a living adult resident");
        return new Purse(VillageService.initialize(VillageData.get(level.getServer()),level,v));
    }
    public static void writePurseSnapshot(Villager v,CompoundTag entityTag) {
        if(!(v.level() instanceof ServerLevel level)) return;
        Resident owner=VillageData.get(level.getServer()).residents.get(v.getUUID());
        if(owner!=null) entityTag.put("BelediyeCuzdan",new Purse(owner).snapshot());
    }
    static long day(MinecraftServer server) { return Math.floorDiv(server.overworld().getDayTime(),24000L); }
    private static Balances treasury(VillageData data,String hall) {
        if(hall.isEmpty()) throw new IllegalArgumentException("Income tax requires a real hall");
        return data.treasuries.computeIfAbsent(hall,ignored -> new Balances());
    }
    private static void remitTax(VillageData data,Resident resident,String hall,Coin coin,long amount) {
        treasury(data,hall).add(coin,amount);
        data.taxLedger.credit(hall,resident,coin,amount);
        long day=data.accountingDay==Long.MIN_VALUE?data.observedEconomyDay:data.accountingDay;
        if(day!=Long.MIN_VALUE)VillageJournal.of(data,hall).add(day,"tax",amount*coin.units);
    }
    static void register(VillageData data,Resident r,String hall,long today) {
        if(hall.isEmpty() || !r.hall.isEmpty()) return;
        r.hall=hall;
        fundMerchant(data,r,today,true);
        r.wallet.lastDay=Math.max(r.wallet.lastDay,today);
        for(Coin coin:Coin.values()) {
            long held=r.wallet.waitingForHall.get(coin);
            if(held>0) {
                remitTax(data,r,hall,coin,held);
                r.wallet.waitingForHall.add(coin,-held);
            }
        }
        data.setDirty();
    }
    static void advance(VillageData data,Resident r,long today) {
        fundMerchant(data,r,today,false);
    }
    // A net operating allowance, separate from taxed proceeds on fulfilled orders.
    static void fundMerchant(VillageData data,Resident r,long today,boolean startingTerm) {
        if(r.role!=VillageCatalog.Role.MERCHANT || r.hall.isEmpty() || today<=r.merchantPayDay) return;
        long days=startingTerm || r.merchantPayDay==Long.MIN_VALUE ? 1 : today-r.merchantPayDay;
        r.wallet.cash.add(Coin.MINT,Math.multiplyExact(days,5000L));
        r.merchantPayDay=today;
        data.setDirty();
    }
    static void tick(MinecraftServer server,VillageData data) {
        long today=day(server);
        if(data.observedEconomyDay==today) return;
        data.observedEconomyDay=today;
        for(Resident r:data.residents.values()) {
            if(r.life.baby)continue;
            advance(data,r,today);
            if(!r.hall.isEmpty()) r.wishes.daily(server.overworld(),data,r);
            else r.wishes.expire(data,r,server.overworld().getDayTime());
        }
    }
    static void receive(VillageData data,Resident r,Item item,long gross) {
        receive(data,r,item,gross,r.hall);
    }
    static long receive(VillageData data,Resident r,Item item,long gross,String earningHall) {
        if(gross<=0) throw new IllegalArgumentException("Income must be positive");
        gross=Math.multiplyExact(gross,Coin.of(item).units);
        Coin coin=Coin.MINT;
        long previous=r.wallet.carryTenths.get(coin);
        long fraction=previous+gross%10;
        long tax=gross/10+fraction/10;
        String destination=earningHall.isEmpty() ? r.hall : earningHall;
        if(tax>0) {
            if(destination.isEmpty()) r.wallet.waitingForHall.add(coin,tax);
            else remitTax(data,r,destination,coin,tax);
        }
        r.wallet.carryTenths.add(coin,fraction%10-previous);
        r.wallet.cash.add(coin,gross-tax);
        if(coin==Coin.GOLD) settleWallet(data,r);
        data.setDirty();
        return gross-tax;
    }
    private static long settle(VillageData data,Resident r,long gold) {
        long available=gold;
        Iterator<Map.Entry<String,Long>> iter=r.wallet.owed.entrySet().iterator();
        while(available>0 && iter.hasNext()) {
            var entry=iter.next();
            long take=Math.min(available,entry.getValue());
            remitTax(data,r,entry.getKey(),Coin.GOLD,take);
            available-=take;
            long remaining=entry.getValue()-take;
            if(remaining==0) iter.remove(); else entry.setValue(remaining);
        }
        return gold-available;
    }
    private static void settleWallet(VillageData data,Resident r) {
        long paid=settle(data,r,r.wallet.cash.get(Coin.GOLD));
        if(paid>0) r.wallet.cash.add(Coin.GOLD,-paid);
    }
    static void collectCarried(VillageData data,Resident r,Container pocket) {
        if(r.wallet.owed.isEmpty()) return;
        for(int i=0;i<pocket.getContainerSize() && !r.wallet.owed.isEmpty();i++) {
            ItemStack stack=pocket.getItem(i);
            if(!stack.is(Items.GOLD_INGOT)) continue;
            int paid=(int)settle(data,r,stack.getCount());
            if(paid>0) { stack.shrink(paid); pocket.setChanged(); data.setDirty(); }
        }
    }
    public static void earn(ServerLevel level,Villager v,Item currency,int gross) {
        VillageData data=VillageData.get(level.getServer());
        Resident r=VillageService.initialize(data,level,v);
        advance(data,r,day(level.getServer()));
        receive(data,r,currency,gross);
    }
    public static long treasuryAvailable(ServerLevel level,BlockPos desk,Item currency) {
        Balances balance=VillageData.get(level.getServer()).treasuries.get(VillageService.hallKey(level,desk));
        Coin coin=Coin.of(currency);
        return balance==null ? 0 : balance.get(coin);
    }
    public static JsonObject taxReport(ServerLevel level,BlockPos desk) {
        VillageData data=VillageData.get(level.getServer());
        tick(level.getServer(),data);
        return taxReport(data,VillageService.hallKey(level,desk));
    }
    static JsonObject taxReport(VillageData data,String hall) {
        return data.taxLedger.report(hall,data.residents);
    }
    public static Set<BlockPos> registeredHalls(ServerLevel level) {
        String prefix=level.dimension().location()+"@";
        Set<BlockPos> found=new HashSet<>();
        for(Resident r:VillageData.get(level.getServer()).residents.values()) {
            BlockPos actual=tr.belediye.Treasury.location(level,r.hall);
            if(actual!=null) {found.add(actual);continue;}
            if(!r.hall.startsWith(prefix)) continue;
            try { found.add(BlockPos.of(Long.parseLong(r.hall.substring(prefix.length())))); }
            catch(NumberFormatException ignored) { /* An invalid legacy record does not identify a physical location. */ }
        }
        return Set.copyOf(found);
    }
    public static boolean treasuryWithdraw(ServerLevel level,BlockPos desk,Item currency,long amount) {
        var data=VillageData.get(level.getServer());
        String hall=VillageService.hallKey(level,desk);
        Coin coin=Coin.of(currency);
        if(!treasuryWithdraw(data,hall,coin,amount))return false;
        VillageJournal.of(data,hall).add(VillagePrices.today(level.getServer()),"withdraw",amount*coin.units);
        return true;
    }
    static boolean treasuryWithdraw(VillageData data,String hall,Coin coin,long amount) {
        if(amount<=0) return false;
        Balances balance=data.treasuries.get(hall);
        if(balance==null || balance.get(coin)<amount) return false;
        balance.add(coin,-amount); data.setDirty(); return true;
    }
    public static void treasuryDeposit(ServerLevel level,BlockPos desk,Item currency,long amount) {
        if(amount<=0) throw new IllegalArgumentException("Deposit must be positive");
        VillageData data=VillageData.get(level.getServer());
        String hall=VillageService.hallKey(level,desk);
        Coin coin=Coin.of(currency);
        treasury(data,hall).add(coin,amount); data.setDirty();
        VillageJournal.of(data,hall).add(VillagePrices.today(level.getServer()),"deposit",amount*coin.units);
    }
    static String wealthStatus(Resident resident,Villager villager) {
        long value=0;
        long topTier=100L*Coin.GOLD.units;
        boolean changed=false;
        for(Coin coin:Coin.values()) {
            long carried=resident.wallet.lastCarried.get(coin);
            if(villager!=null) {
                long observed=0;
                var bag=villager.getInventory();
                if(coin==Coin.MINT) {
                    for(int slot=0;slot<bag.getContainerSize();slot++)
                        observed=Math.min(topTier,observed+tr.belediye.CoinItem.amount(bag.getItem(slot)).min(java.math.BigInteger.valueOf(topTier)).longValue());
                } else observed=bag.countItem(coin.item);
                if(observed!=carried) {
                    resident.wallet.lastCarried.add(coin,observed-carried);
                    carried=observed;
                    changed=true;
                }
            }
            // A wallet may contain billions of ingots. Limit the count only for the wealth comparison.
            long count=Math.min(topTier,resident.wallet.cash.get(coin))+resident.wishes.reservedReward(coin)
                    +Math.min(topTier,carried);
            value+=count*coin.units;
        }
        if(changed && villager.level() instanceof ServerLevel level) VillageData.get(level.getServer()).setDirty();
        if(value>=topTier) return "Milyoner";
        if(value>=30L*Coin.GOLD.units) return "Zengin";
        if(value>=10L*Coin.GOLD.units) return "Orta gelirli";
        return "Fakir";
    }
    static void appendView(JsonObject out,Resident r) {
        Purse purse=new Purse(r);
        JsonArray wallet=new JsonArray();
        for(Coin coin:java.util.List.of(Coin.MINT)) {
            JsonObject row=new JsonObject();
            row.addProperty("icon",VillageCatalog.key(coin.item)); row.addProperty("count",purse.amount(coin,Fund.EARNED));
            row.addProperty("reserved",purse.amount(coin,Fund.RESERVED)); row.addProperty("taxPendingHall",purse.amount(coin,Fund.UNASSIGNED_TAX));
            wallet.add(row);
        }
        out.add("wallet",wallet);
        out.addProperty("purseSlots",purse.slotCount());
        out.addProperty("debtGold",r.wallet.owed.values().stream().mapToLong(Long::longValue).sum());
    }
    private VillageEconomy() {}
}
