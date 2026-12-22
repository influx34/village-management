package tr.belediye.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.saveddata.SavedData;
import tr.belediye.core.VillageCatalog.Role;

final class VillageData extends SavedData {
    static final String KEY = "belediye_village";
    final Map<UUID, Resident> residents = new LinkedHashMap<>();
    final Map<ResidentBeds.Address,UUID> bedOwners=new HashMap<>();
    final Map<String, Set<String>> discoveries = new HashMap<>();
    final Map<UUID, List<ItemStack>> refunds = new HashMap<>();
    // Indexed by the permanent hall key, including when a desk is being carried.
    final Map<String,java.util.Deque<ItemStack>> returnedTools=new HashMap<>();
    final Map<UUID,VillageEconomy.Balances> orderPurses = new HashMap<>();
    final Set<UUID> working = new HashSet<>();
    final Map<String,VillageJournal> journals=new HashMap<>();
    final VillagePrices market=new VillagePrices();
    final Map<UUID, VillageService.Recall> recalls = new HashMap<>();
    final Map<String,VillageEconomy.Balances> treasuries = new HashMap<>();
    final VillageTaxLedger taxLedger = new VillageTaxLedger();
    long observedEconomyDay = Long.MIN_VALUE;
    long observedFamilyDay = Long.MIN_VALUE;
    long accountingDay = Long.MIN_VALUE;

    static VillageData get(MinecraftServer server) {
        var data=server.overworld().getDataStorage().computeIfAbsent(VillageData::load, VillageData::new, KEY);
        data.accountingDay=VillagePrices.today(server);
        return data;
    }
    static final class Resident {
        final UUID id;
        final VillageLife life;
        String name, dimension, hall = "", lastJob = "";
        BlockPos lastPos;
        ResidentBeds.Address bed;
        boolean bedWarned,waiting;
        transient BlockPos waitingSpot;
        transient long nextDeskRoute;
        transient boolean deskBlocked;
        transient boolean farmShelter;
        transient long shelterReview;
        Role role, nextRole = Role.NONE;
        UUID nextRolePayer;
        int nextRolePrice;
        String nextRoleHall = "";
        final ResidentWishes wishes = new ResidentWishes();
        final List<ItemStack> inherited = new ArrayList<>();
        final net.minecraft.world.SimpleContainer stock=new net.minecraft.world.SimpleContainer(27);
        long stockDay=Long.MIN_VALUE;
        final VillageEconomy.Wallet wallet = new VillageEconomy.Wallet();
        long merchantPayDay=Long.MIN_VALUE;
        WorkerEquipment.Kit equipment = new WorkerEquipment.Kit();
        WorkerEquipment.Kit reservedEquipment = new WorkerEquipment.Kit();
        String warningName = "", originalName = "";
        boolean originalNameVisible;
        final List<Book> books = new ArrayList<>();
        int currentXp;
        int xpCoinRemainder;
        Order order;
        Resident(UUID id, String name, String dim, BlockPos pos, Role role) {
            this.id = id; this.life=new VillageLife(id,name); this.name = name; this.dimension = dim; this.lastPos = pos.immutable(); this.role = role;
        }
    }
    record Book(String name, int price, ItemStack stack) {}
    static final class Order {
        final String offer;
        final UUID buyer;
        long due;
        // World days may skip while the merchant's preparation clock runs in game ticks.
        long frozenTicks=-1;
        long remaining(long now){return frozenTicks>=0?frozenTicks:Math.max(0,due-now);}
        boolean syncLeave(boolean leave,long now) {
            if(leave==(frozenTicks>=0))return false;
            if(leave) frozenTicks=remaining(now);
            else {due=now+frozenTicks;frozenTicks=-1;}
            return true;
        }
        final Item paidItem;
        final int paidAmount;
        final MarketPayment tender;
        int quantity;
        boolean priced;
        int impact;
        long priceDay;
        String purchaseHall = "";
        ItemStack parcel = ItemStack.EMPTY;
        Order(String offer, UUID buyer, long due) {
            this(offer,buyer,due,VillageCatalog.offer(offer).currency(),VillageCatalog.offer(offer).price());
        }
        Order(String offer, UUID buyer, long due,Item paidItem,int paidAmount) {
            this(offer,buyer,due,paidItem,paidAmount,MarketPayment.single(paidItem,paidAmount));
        }
        Order(String offer, UUID buyer, long due,Item currency,int price,MarketPayment tender) {
            this(offer,buyer,due,currency,price,tender,TradeCatalog.orderDefinition(offer).count());
        }
        Order(String offer, UUID buyer, long due,Item currency,int price,MarketPayment tender,int quantity) {
            this.offer=offer; this.buyer=buyer; this.due=due; this.paidItem=currency; this.paidAmount=price;
            this.tender=tender; this.quantity=quantity;
        }
    }

    @Override public CompoundTag save(CompoundTag root) {
        root.put("MarketPrices",market.save());
        var records=new CompoundTag();
        journals.forEach((hall,ledger)->records.put(hall,ledger.save()));
        root.put("Journals",records);
        ListTag people = new ListTag();
        for (Resident resident : residents.values()) {
            CompoundTag n = new CompoundTag();
            n.putUUID("Id", resident.id);
            n.put("Life",resident.life.save());
            if(resident.bed!=null){
                n.putString("BedWorld",resident.bed.world());
                n.putLong("BedHead",resident.bed.head().asLong());
            }
            if(!resident.inherited.isEmpty()){
                var items=new ListTag();
                for(var stack:resident.inherited)items.add(stack.save(new CompoundTag()));
                n.put("Inherited",items);
            }
            n.putString("Name", resident.name);
            n.putString("Dim", resident.dimension);
            n.putLong("Pos", resident.lastPos.asLong());
            n.putString("Hall", resident.hall);
            n.putString("Role", resident.role.id());
            if(!resident.lastJob.isEmpty()) n.putString("LastJob",resident.lastJob);
            n.put("Wallet",resident.wallet.save()); n.put("Wishes",resident.wishes.save());
            if(resident.merchantPayDay!=Long.MIN_VALUE) n.putLong("MerchantPayDay",resident.merchantPayDay);
            n.put("Equipment",resident.equipment.save());
            if(!resident.stock.isEmpty()) {
                n.put("MarketStock",resident.stock.createTag());
                n.putLong("MarketStockDay",resident.stockDay);
            }
            n.put("ReservedEquipment",resident.reservedEquipment.save());
            if (!resident.warningName.isEmpty()) {
                n.putString("WarningName",resident.warningName);
                n.putString("OriginalName",resident.originalName);
                n.putBoolean("OriginalNameVisible",resident.originalNameVisible);
            }
            n.putInt("CurrentXp",resident.currentXp);
            n.putInt("ProfessionXpVersion",2);
            if (resident.xpCoinRemainder != 0) n.putInt("XpCoinRemainder",resident.xpCoinRemainder);
            n.putString("NextRole", resident.nextRole.id());
            if (resident.nextRolePayer != null) {
                n.putUUID("NextRolePayer", resident.nextRolePayer);
                n.putInt("NextRolePrice", resident.nextRolePrice);
                n.putString("NextRoleHall", resident.nextRoleHall);
            }
            ListTag books = new ListTag();
            for (Book book : resident.books) {
                CompoundTag b = new CompoundTag();
                b.putString("Name", book.name());
                b.putInt("Price", book.price());
                b.put("Stack", book.stack().save(new CompoundTag()));
                books.add(b);
            }
            n.put("Books", books);
            if (resident.order != null) {
                Order order = resident.order;
                CompoundTag o = new CompoundTag();
                o.putString("Offer", order.offer);
                o.putUUID("Buyer", order.buyer);
                o.putLong("Due", order.due);
                if(order.frozenTicks>=0)o.putLong("MaternityTicks",order.frozenTicks);
                o.putString("PaidItem",VillageCatalog.key(order.paidItem));
                o.putInt("PaidAmount",order.paidAmount);
                o.put("PhysicalTender",order.tender.save());
                o.putInt("Quantity",order.quantity);
                o.putBoolean("Priced",order.priced);
                o.putInt("Impact",order.impact);o.putLong("PriceDay",order.priceDay);
                o.putString("PurchaseHall",order.purchaseHall);
                if (!order.parcel.isEmpty()) o.put("Parcel", order.parcel.save(new CompoundTag()));
                n.put("Order", o);
            }
            people.add(n);
        }
        root.put("Residents", people);
        CompoundTag treasury=new CompoundTag();
        treasuries.forEach((hall,balance) -> treasury.put(hall,balance.save()));
        root.put("Treasuries",treasury);
        root.put("TaxLedger",taxLedger.save());
        CompoundTag unlocks = new CompoundTag();
        discoveries.forEach((hall, items) -> {
            ListTag list = new ListTag();
            items.forEach(id -> list.add(StringTag.valueOf(id)));
            unlocks.put(hall, list);
        });
        root.put("Discoveries", unlocks);
        CompoundTag debts = new CompoundTag();
        refunds.forEach((buyer, items) -> {
            ListTag list = new ListTag();
            items.forEach(item -> list.add(item.save(new CompoundTag())));
            debts.put(buyer.toString(), list);
        });
        root.put("Refunds", debts);
        var returns=new CompoundTag();
        returnedTools.forEach((hall,items)->{
            var stacks=new ListTag();
            for(var stack:items)stacks.add(stack.save(new CompoundTag()));
            returns.put(hall,stacks);
        });
        root.put("ReturnedTools",returns);
        CompoundTag purses=new CompoundTag();
        orderPurses.forEach((buyer,coins)->purses.put(buyer.toString(),coins.save()));
        root.put("OrderPurses",purses);
        return root;
    }

    static VillageData load(CompoundTag root) {
        VillageData data = new VillageData();
        data.market.load(root);
        var returns=root.getCompound("ReturnedTools");
        for(String hall:returns.getAllKeys()) {
            for(Tag raw:returns.getList(hall,Tag.TAG_COMPOUND)) {
                var stack=ItemStack.of((CompoundTag)raw);
                if(!stack.isEmpty())data.returnedTools.computeIfAbsent(hall,k->new java.util.ArrayDeque<>()).add(stack);
            }
        }
        var records=root.getCompound("Journals");
        for(String hall:records.getAllKeys())data.journals.put(hall,VillageJournal.load(records.getCompound(hall)));
        for (Tag raw : root.getList("Residents", Tag.TAG_COMPOUND)) {
            CompoundTag n = (CompoundTag)raw;
            if (!n.hasUUID("Id")) continue;
            Resident r = new Resident(n.getUUID("Id"), n.getString("Name"), n.getString("Dim"),
                    BlockPos.of(n.getLong("Pos")), Role.from(n.getString("Role")));
            r.hall = n.getString("Hall");
            r.life.read(n.getCompound("Life"));
            // Restore the old profession of early retirees without recharging assignment fees.
            if(r.life.retired && !r.life.elder()){
                if(r.role==Role.NONE)r.role=Role.from(r.life.former);
                r.life.retired=false;r.life.former="";
            }
            for(Tag item:n.getList("Inherited",Tag.TAG_COMPOUND)){
                var stack=ItemStack.of((CompoundTag)item);
                if(!stack.isEmpty())r.inherited.add(stack);
            }
            r.lastJob=n.getString("LastJob");
            r.wallet.read(n.getCompound("Wallet")); r.wishes.read(n.getCompound("Wishes"));
            if(n.contains("MerchantPayDay")) r.merchantPayDay=n.getLong("MerchantPayDay");
            r.equipment = WorkerEquipment.Kit.load(n.getCompound("Equipment"));
            if(n.contains("MarketStockDay")){
                r.stock.fromTag(n.getList("MarketStock",Tag.TAG_COMPOUND));
                r.stockDay=n.getLong("MarketStockDay");
            }
            r.reservedEquipment = WorkerEquipment.Kit.load(n.getCompound("ReservedEquipment"));
            r.warningName = n.getString("WarningName");
            r.originalName = n.getString("OriginalName");
            r.originalNameVisible = n.getBoolean("OriginalNameVisible");
            // Earlier saves kept experience in one bucket per profession. Only the active bucket survives the migration.
            int points = n.contains("CurrentXp") ? n.getInt("CurrentXp") : n.getCompound("ProfessionXp").getInt(r.role.id());
            if (n.getInt("ProfessionXpVersion") < 2) points = VillageProgress.migrateLegacyXp(points);
            r.currentXp = r.role == Role.NONE ? 0 : Math.max(0,Math.min(VillageProgress.MAX_XP,points));
            if (r.role == Role.MERCHANT) r.xpCoinRemainder = Math.max(0,Math.min(VillageProgress.NET_COINS_PER_XP-1,n.getInt("XpCoinRemainder")));
            r.nextRole = Role.from(n.getString("NextRole"));
            if (n.hasUUID("NextRolePayer")) {
                r.nextRolePayer = n.getUUID("NextRolePayer");
                r.nextRolePrice = n.getInt("NextRolePrice");
                r.nextRoleHall = n.contains("NextRoleHall") ? n.getString("NextRoleHall") : r.hall;
            }
            for (Tag bookRaw : n.getList("Books", Tag.TAG_COMPOUND)) {
                CompoundTag b = (CompoundTag)bookRaw;
                ItemStack stack = ItemStack.of(b.getCompound("Stack"));
                if (!stack.isEmpty()) r.books.add(new Book(b.getString("Name"), Math.max(1,b.getInt("Price")), stack));
            }
            CompoundTag o = n.getCompound("Order");
            if (o.hasUUID("Buyer") && TradeCatalog.orderDefinition(o.getString("Offer")) != null) {
                String offerId=o.getString("Offer");
                var current=TradeCatalog.orderDefinition(offerId);
                ResourceLocation paidId=ResourceLocation.tryParse(o.getString("PaidItem"));
                Item currency=paidId==null ? Items.AIR : BuiltInRegistries.ITEM.get(paidId);
                // The six original offers predate payment snapshots. Restore the coin originally charged.
                if(!VillageEconomy.isCurrency(currency))
                    currency=switch(offerId) {
                        case "dirt","cobblestone","sand","oak_log" -> Items.GOLD_INGOT;
                        case "quartz_block" -> Items.EMERALD;
                        case "ender_eye" -> Items.DIAMOND;
                        default -> current.currency();
                    };
                int price=o.getInt("PaidAmount");
                // Saves predating PaidAmount charged two ingots for oak.
                int legacyPrice="oak_log".equals(offerId)?2:1;
                int quoted=price>0 || (price==0 && o.contains("PaidAmount") && o.contains("PhysicalTender",Tag.TAG_COMPOUND))
                        ? price : legacyPrice;
                MarketPayment tender=o.contains("PhysicalTender",Tag.TAG_COMPOUND)
                        ? MarketPayment.read(o.getCompound("PhysicalTender")) : MarketPayment.single(currency,quoted);
                int quantity=o.contains("Quantity")?Math.max(1,Math.min(64,o.getInt("Quantity"))):switch(offerId) {
                    case "dirt","cobblestone","sand","oak_log","quartz_block" -> 64;
                    case "ender_eye" -> 1;
                    default -> Math.min(current.item().getMaxStackSize(),current.count());
                };
                r.order = new Order(offerId,o.getUUID("Buyer"),o.getLong("Due"),currency,quoted,tender,quantity);
                if(o.contains("MaternityTicks"))r.order.frozenTicks=Math.max(0,o.getLong("MaternityTicks"));
                r.order.priced=o.getBoolean("Priced");
                r.order.impact=o.getInt("Impact");r.order.priceDay=o.getLong("PriceDay");
                r.order.purchaseHall = o.contains("PurchaseHall") ? o.getString("PurchaseHall") : r.hall;
                if (o.contains("Parcel")) r.order.parcel = ItemStack.of(o.getCompound("Parcel"));
                if (r.order.parcel.isEmpty()) data.working.add(r.id);
            }
            data.residents.put(r.id, r);
            if(!r.hall.isEmpty() && n.contains("BedHead") && !n.getString("BedWorld").isEmpty()){
                var address=new ResidentBeds.Address(n.getString("BedWorld"),BlockPos.of(n.getLong("BedHead")));
                if(data.bedOwners.putIfAbsent(address,r.id)==null)r.bed=address;
            }
        }
        CompoundTag purses=root.getCompound("OrderPurses");
        for(String buyer:purses.getAllKeys()) {
            var coins=new VillageEconomy.Balances();
            coins.read(purses.getCompound(buyer));
            data.orderPurses.put(UUID.fromString(buyer),coins);
        }
        CompoundTag treasury=root.getCompound("Treasuries");
        for(String hall:treasury.getAllKeys()) {
            VillageEconomy.Balances balance=new VillageEconomy.Balances();
            balance.read(treasury.getCompound(hall));balance.consolidate(); data.treasuries.put(hall,balance);
        }
        CompoundTag unlocks = root.getCompound("Discoveries");
        for (String hall : unlocks.getAllKeys()) {
            Set<String> set = new HashSet<>();
            for (Tag id : unlocks.getList(hall, Tag.TAG_STRING)) set.add(id.getAsString());
            data.discoveries.put(hall, set);
        }
        if (root.contains("TaxLedger",Tag.TAG_COMPOUND)) {
            data.taxLedger.read(root.getCompound("TaxLedger"));
        } else if (root.contains("Treasuries",Tag.TAG_COMPOUND)) {
            data.taxLedger.markLegacyHalls(data);
            data.setDirty();
        }
        CompoundTag debts = root.getCompound("Refunds");
        for (String player : debts.getAllKeys()) {
            List<ItemStack> items = new ArrayList<>();
            for (Tag stack : debts.getList(player, Tag.TAG_COMPOUND)) items.add(ItemStack.of((CompoundTag)stack));
            data.refunds.put(UUID.fromString(player), items);
        }
        return data;
    }
}
