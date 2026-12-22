package tr.belediye;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.AABB;
import tr.belediye.core.VillageEconomy;
import tr.belediye.work.PersonalDepots;

public final class Treasury {
    private static final List<Item> COINS=VillageEconomy.currencies();
    private Treasury() {}

    /** Retrofits existing halls when opened. Never replaces another block. */
    public static BlockPos ensureHall(ServerLevel level, BlockPos pos) {
        if (!level.getBlockState(pos).is(Belediye.DESK)) return null;
        BlockPos hall=pos.immutable();
        TreasuryData data=TreasuryData.get(level);
        var vault=data.halls.computeIfAbsent(hall,k->{
            var fresh=new TreasuryData.Vault();
            fresh.key="village/"+fresh.id;
            return fresh;
        });
        if(vault.key.isEmpty()) vault.key=level.dimension().location()+"@"+hall.asLong();
        if (!vault.deskPresent) {
            vault.deskPresent=true;
            data.setDirty();
            PersonalDepots.deskChanged(level,hall);
        }
        if(vault.chest!=null && level.hasChunkAt(vault.chest) && level.getBlockState(vault.chest).is(Belediye.TREASURY))
            level.removeBlock(vault.chest,false);
        return hall;
    }

    public static String villageKey(ServerLevel level,BlockPos pos) {
        var vault=TreasuryData.get(level).halls.get(pos);
        return vault==null || vault.key.isEmpty()?level.dimension().location()+"@"+pos.asLong():vault.key;
    }
    // The loading chunk is not available through ServerLevel yet.
    static void loadedDesk(ServerLevel level,BlockPos pos) {
        var data=TreasuryData.get(level);
        var vault=data.halls.computeIfAbsent(pos.immutable(),ignored->new TreasuryData.Vault());
        if(!vault.deskPresent || vault.key.isEmpty()) {
            if(vault.key.isEmpty()) vault.key=level.dimension().location()+"@"+pos.asLong();
            vault.deskPresent=true;
            data.setDirty();
        }
    }
    public static java.util.Map<String,BlockPos> installedDesks(ServerLevel level) {
        var result=new java.util.TreeMap<String,BlockPos>();
        TreasuryData.get(level).halls.forEach((pos,vault)->{
            if(vault.deskPresent)result.put(villageKey(level,pos),pos);
        });
        return result;
    }
    public static BlockPos location(ServerLevel level,String key) {
        for(var entry:TreasuryData.get(level).halls.entrySet())
            if(entry.getValue().deskPresent && villageKey(level,entry.getKey()).equals(key)) return entry.getKey();
        return null;
    }
    static java.util.UUID deskId(ServerLevel level,BlockPos pos) {
        var vault=TreasuryData.get(level).halls.get(pos);
        return vault==null?null:vault.id;
    }
    static void unpack(ServerLevel level,BlockPos pos,java.util.UUID id) {
        ensureHall(level,pos);
        var here=TreasuryData.get(level);
        if(here.halls.get(pos).id.equals(id)) return;
        for(var source:level.getServer().getAllLevels()) {
            var origin=TreasuryData.get(source);
            var vault=origin.packed.remove(id);
            if(vault==null) continue;
            vault.deskPresent=true;
            here.halls.put(pos.immutable(),vault);
            refill(level,pos);
            origin.setDirty();here.setDirty();
            PersonalDepots.deskChanged(level,pos);
            return;
        }
    }

    public static void openEnrollment(ServerLevel level, BlockPos desk) {
        TreasuryData data = TreasuryData.get(level);
        var vault = data.halls.get(desk);
        if (vault != null && vault.deskPresent && !vault.enrollmentOpen) {
            vault.enrollmentOpen = true;
            data.setDirty();
        }
    }

    public static void deskRemoved(ServerLevel level, BlockPos desk) {
        TreasuryData data = TreasuryData.get(level);
        var vault = data.halls.remove(desk);
        if (vault != null) {
            if(vault.key.isEmpty()) vault.key=level.dimension().location()+"@"+desk.asLong();
            if(vault.chest!=null) {data.chestToHall.remove(vault.chest);vault.chest=null;}
            vault.deskPresent = false;
            data.packed.put(vault.id,vault);
            data.setDirty();
            PersonalDepots.deskChanged(level,desk);
        }
    }

    public static BlockPos enrollmentDesk(ServerLevel level, BlockPos resident, int radius) {
        BlockPos nearest = nearestDesk(level,resident,radius);
        return nearest != null && TreasuryData.get(level).halls.get(nearest).enrollmentOpen ? nearest : null;
    }

    public static BlockPos nearestDesk(ServerLevel level, BlockPos origin, int radius) {
        TreasuryData data = TreasuryData.get(level);
        BlockPos nearest = null;
        double best = (double)radius * radius;
        for (var entry : data.halls.entrySet()) {
            BlockPos desk = entry.getKey();
            double distance = origin.distSqr(desk);
            if (distance > best || (distance == best && nearest != null && desk.compareTo(nearest) >= 0)) continue;
            var vault = entry.getValue();
            if (level.hasChunkAt(desk)) {
                boolean present=level.getBlockState(desk).is(Belediye.DESK);
                if (present!=vault.deskPresent) {
                    vault.deskPresent=present;
                    if (!present) vault.enrollmentOpen=false;
                    data.setDirty();
                }
            }
            if (!vault.deskPresent) continue;
            nearest = desk;
            best = distance;
        }
        return nearest;
    }

    private static void bind(TreasuryData data,BlockPos hall,BlockPos chest) {
        BlockPos key=hall.immutable(), location=chest.immutable();
        var vault=data.halls.computeIfAbsent(key,k->new TreasuryData.Vault());
        vault.chest=location;
        data.chestToHall.put(location,key);
        data.setDirty();
    }
    public static void removed(ServerLevel level,BlockPos pos) {
        TreasuryData data=TreasuryData.get(level);
        BlockPos hall=data.chestToHall.remove(pos);
        if(hall==null) return;
        data.halls.get(hall).chest=null;
        data.setDirty();
    }

    /** A manually crafted chest links to the nearest hall with a free vault connection. */
    public static BlockPos deskFor(ServerLevel level,BlockPos pos) {
        if (!level.getBlockState(pos).is(Belediye.TREASURY)) return null;
        TreasuryData data=TreasuryData.get(level);
        BlockPos hall=data.chestToHall.get(pos);
        if(hall!=null) return hall;
        BlockPos nearest=null; double distance=Double.POSITIVE_INFINITY;
        for (BlockPos p:BlockPos.betweenClosed(pos.offset(-12,-5,-12),pos.offset(12,5,12))) {
            if (!level.hasChunkAt(p) || !level.getBlockState(p).is(Belediye.DESK)) continue;
            var candidate=data.halls.get(p);
            if(candidate!=null && candidate.chest!=null) continue;
            double d=p.distSqr(pos);
            if(d<distance) {nearest=p.immutable();distance=d;}
        }
        if(nearest!=null) bind(data,nearest,pos);
        return nearest;
    }
    public static void collectReturns(net.minecraft.server.MinecraftServer server,String key) {
        for(var level:server.getAllLevels()) {
            var pos=location(level,key);
            if(pos!=null){refill(level,pos);return;}
        }
    }
    private static int refill(ServerLevel level,BlockPos hall) {
        var data=TreasuryData.get(level);
        return tr.belediye.core.VillageService.refillTools(level,hall,data.halls.get(hall).stock,data::setDirty);
    }
    public static JsonObject view(ServerPlayer p,BlockPos chest) {
        ServerLevel level=p.serverLevel(); BlockPos hall=level.getBlockState(chest).is(Belediye.DESK)?chest:deskFor(level,chest);
        JsonObject json=new JsonObject(); json.addProperty("view","treasury"); json.addProperty("title","Belediye varlıkları");
        JsonArray coins=new JsonArray(), stock=new JsonArray(); json.add("coins",coins);json.add("stock",stock);
        json.addProperty("canWithdraw",hall!=null && !p.isSpectator()); json.addProperty("linked",hall!=null);
        if(hall==null) {
            json.addProperty("notice","Bu kasayı bağlamak için yakınına kasasız bir yönetim masası yerleştir."); return json;
        }
        for(Item coin:COINS) {
            JsonObject row=new JsonObject(); row.addProperty("icon",key(coin));
            row.addProperty("name",VillageEconomy.currencyLabel(coin)); row.addProperty("nameCurrency",true);
            row.addProperty("count",VillageEconomy.treasuryAvailable(level,hall,coin)); coins.add(row);
        }
        json.addProperty("waitingTools",refill(level,hall));
        var stacks=TreasuryData.get(level).halls.get(hall).stock;
        for(int i=0;i<stacks.size();i++) {
            ItemStack stack=stacks.get(i); if(stack.isEmpty()) continue;
            JsonObject row=new JsonObject();row.addProperty("slot",i);row.addProperty("icon",key(stack.getItem()));
            VillageText.itemLabel(row,stack);row.addProperty("count",stack.getCount());stock.add(row);
        }
        return json;
    }
    public static String act(ServerPlayer p,BlockPos chest,String action,String target,String value) {
        ServerLevel level=p.serverLevel();
        if(p.isSpectator() || !p.isAlive()) return "Kasayı açamazsın.";
        BlockPos hall=level.getBlockState(chest).is(Belediye.DESK)?chest:deskFor(level,chest); if(hall==null) return "Önce kasayı bir yönetim masasına bağla.";
        var data=TreasuryData.get(level); var vault=data.halls.get(hall);
        if(action.equals("treasuryStoreHand")) {
            refill(level,hall);
            ItemStack hand=p.getMainHandItem(); if(hand.isEmpty()) return "Yatırmak istediğin eşyayı eline al.";
            if(hand.is(Belediye.COIN)) {
                long amount;
                try { amount=CoinItem.amount(hand).longValueExact(); }
                catch(ArithmeticException ex){return "Bu miktarı bölerek yatır.";}
                if(amount<=0) return "Yatırılacak madeni para yok.";
                if(amount>Long.MAX_VALUE-VillageEconomy.treasuryAvailable(level,hall,Belediye.COIN)) return "Belediye bakiyesi için miktar çok büyük.";
                VillageEconomy.treasuryDeposit(level,hall,hand.getItem(),amount);
                hand.setCount(0); p.getInventory().setChanged(); return "Para kasaya yatırıldı.";
            }
            int before=hand.getCount();
            // Stack with like items before occupying a new warehouse slot, keeping all item NBT.
            for(ItemStack stored:vault.stock) {
                if(hand.isEmpty()) break;
                if(stored.isEmpty() || !ItemStack.isSameItemSameTags(hand,stored)) continue;
                int n=Math.min(hand.getCount(),stored.getMaxStackSize()-stored.getCount());
                stored.grow(n); hand.shrink(n);
            }
            for(int i=0;i<vault.stock.size() && !hand.isEmpty();i++)
                if(vault.stock.get(i).isEmpty()) vault.stock.set(i,hand.split(Math.min(hand.getMaxStackSize(),hand.getCount())));
            int moved=before-hand.getCount();
            if(moved==0) return "Eşya bölümü dolu.";
            data.setDirty();p.getInventory().setChanged();return moved+" eşya kasaya yatırıldı.";
        }
        if(action.equals("treasuryTakeStock")) {
            int slot=number(target);
            if(slot<0 || slot>=vault.stock.size() || vault.stock.get(slot).isEmpty()) return "Bu yuva boş.";
            ItemStack source=vault.stock.get(slot);
            if(!fits(p,source)) return "Envanterinde eşyaya yer aç.";
            p.getInventory().add(source.copy());vault.stock.set(slot,ItemStack.EMPTY);data.setDirty();
            refill(level,hall);
            return "Eşya kasadan alındı.";
        }
        if(!action.equals("treasuryTake")) return "Bilinmeyen kasa işlemi.";
        if(!key(Belediye.COIN).equals(target)) return "Geçersiz para.";
        int request=number(value);
        if(request!=1 && request!=100 && request!=1800 && request!=27000 && request!=Integer.MAX_VALUE) return "Geçersiz miktar.";
        long available=VillageEconomy.treasuryAvailable(level,hall,Belediye.COIN);
        long n=request==Integer.MAX_VALUE?available:request;
        if(n<=0 || n>available) return "Belediyede yeterli para yok.";
        if(!CoinItem.credit(p,n)) return "Envanterinde yer aç.";
        VillageEconomy.treasuryWithdraw(level,hall,Belediye.COIN,n);
        return "Ödeme kasadan alındı.";
    }
    private static int number(String value) {
        try{return Integer.parseInt(value);}catch(NumberFormatException e){return -1;}
    }
    private static String key(Item item){return BuiltInRegistries.ITEM.getKey(item).toString();}
    private static boolean fits(ServerPlayer player,ItemStack item) {
        int n=item.getCount();
        for(ItemStack existing:player.getInventory().items) {
            if(existing.isEmpty()) n-=item.getMaxStackSize();
            else if(ItemStack.isSameItemSameTags(existing,item)) n-=item.getMaxStackSize()-existing.getCount();
            if(n<=0)return true;
        }
        return false;
    }
}
