package tr.belediye.core;

import tr.belediye.VillageText;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.item.*;
import tr.belediye.core.VillageData.Resident;
import tr.belediye.core.VillageCatalog.Role;

/** The durable stacks live here; hand and inventory displays are read-only views. */
public final class WorkerEquipment {
    private WorkerEquipment() {}
    static final class Kit {
        ItemStack primary = ItemStack.EMPTY, bucket = ItemStack.EMPTY, pickaxe = ItemStack.EMPTY, shovel = ItemStack.EMPTY;
        long repairSince=Long.MIN_VALUE;
        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            if(repairSince!=Long.MIN_VALUE)tag.putLong("RepairSince",repairSince);
            if (!primary.isEmpty()) tag.put("Tool",primary.save(new CompoundTag()));
            if (!bucket.isEmpty()) tag.put("Bucket",bucket.save(new CompoundTag()));
            if (!pickaxe.isEmpty()) tag.put("Pickaxe",pickaxe.save(new CompoundTag()));
            if (!shovel.isEmpty()) tag.put("Shovel",shovel.save(new CompoundTag()));
            return tag;
        }
        static Kit load(CompoundTag tag) {
            Kit kit = new Kit();
            if(tag.contains("RepairSince"))kit.repairSince=tag.getLong("RepairSince");
            if (tag.contains("Tool")) kit.primary=ItemStack.of(tag.getCompound("Tool"));
            if (tag.contains("Bucket")) kit.bucket=ItemStack.of(tag.getCompound("Bucket"));
            if (tag.contains("Pickaxe")) kit.pickaxe=ItemStack.of(tag.getCompound("Pickaxe"));
            if (tag.contains("Shovel")) kit.shovel=ItemStack.of(tag.getCompound("Shovel"));
            return kit;
        }
        void refund(VillageData data, UUID player) {
            for (ItemStack item : List.of(primary,bucket,pickaxe,shovel)) if (!item.isEmpty())
                data.refunds.computeIfAbsent(player,id -> new ArrayList<>()).add(item);
            primary=ItemStack.EMPTY; bucket=ItemStack.EMPTY; pickaxe=ItemStack.EMPTY; shovel=ItemStack.EMPTY;
        }
        void returnToHall(VillageData data,String hall) {
            if(hall.isEmpty())return;
            for(var item:List.of(primary,bucket,pickaxe,shovel))if(!item.isEmpty())
                data.returnedTools.computeIfAbsent(hall,k->new java.util.ArrayDeque<>()).add(item.copy());
            primary=bucket=pickaxe=shovel=ItemStack.EMPTY;
            repairSince=Long.MIN_VALUE;
            data.setDirty();
        }
        boolean damaged() { return primary.isDamaged() || bucket.isDamaged() || pickaxe.isDamaged() || shovel.isDamaged(); }
        void restore() {
            repairSince=Long.MIN_VALUE;
            for (ItemStack stack : List.of(primary,bucket,pickaxe,shovel))
                if (stack.isDamaged()) stack.setDamageValue(0);
        }
    }
    static String needs(Role role) {
        return switch (role) {
            case MINER -> "Kazma"; case LUMBERJACK -> "Balta"; case FARMER -> "Çapa, boş kova ve kazma";
            case FISHERMAN -> "Olta"; case SHEPHERD -> "Makas ve boş kova"; default -> "";
        };
    }
    private static boolean matches(Role role, ItemStack item) {
        return switch (role) {
            case MINER -> item.is(ItemTags.PICKAXES) || item.getItem() instanceof PickaxeItem;
            case LUMBERJACK -> item.is(ItemTags.AXES) || item.getItem() instanceof AxeItem;
            case FARMER -> item.is(ItemTags.HOES) || item.getItem() instanceof HoeItem;
            case FISHERMAN -> item.getItem() instanceof FishingRodItem;
            case SHEPHERD -> item.getItem() instanceof ShearsItem;
            default -> false;
        };
    }
    private static int find(Inventory inv, Role role, boolean bucket,int skipA,int skipB) {
        for (int i=0;i<inv.getContainerSize();i++) {
            int slot = i == 0 ? inv.selected : i == inv.selected ? 0 : i;
            if (slot==skipA || slot==skipB) continue;
            ItemStack stack=inv.getItem(slot);
            if (bucket ? stack.is(Items.BUCKET) : matches(role,stack)) return slot;
        }
        return -1;
    }
    static String reserve(VillageData data, Resident r, ServerPlayer player, Role role, int gold) {
        Inventory inv = player.getInventory();
        boolean worker = !needs(role).isEmpty();
        boolean usesBucket=role == Role.SHEPHERD || role == Role.FARMER;
        int toolSlot = worker ? find(inv,role,false,-1,-1) : -1;
        int bucketSlot = usesBucket ? find(inv,role,true,toolSlot,-1) : -1;
        int pickSlot = role == Role.FARMER ? find(inv,Role.MINER,false,toolSlot,bucketSlot) : -1;
        if ((worker && toolSlot<0) || (usesBucket && bucketSlot<0) || (role == Role.FARMER && pickSlot<0))
            return "Atama için gereken ekipman: " + needs(role) + ".";
        if (!VillageService.pay(player,Items.GOLD_INGOT,gold))
            return "Meslek atamak için " + (1800L*gold) + " madeni para gerekiyor.";
        if (toolSlot>=0) r.reservedEquipment.primary=inv.removeItem(toolSlot,1);
        if (bucketSlot>=0) r.reservedEquipment.bucket=inv.removeItem(bucketSlot,1);
        if (pickSlot>=0) r.reservedEquipment.pickaxe=inv.removeItem(pickSlot,1);
        inv.setChanged();
        return "";
    }
    private static Resident resident(ServerLevel level,Villager v) {
        return VillageData.get(level.getServer()).residents.get(v.getUUID());
    }
    public static ItemStack tool(ServerLevel level,Villager v) {
        Resident r=resident(level,v);
        return r==null ? ItemStack.EMPTY : r.equipment.primary;
    }
    public static ItemStack bucket(ServerLevel level,Villager v) {
        Resident r=resident(level,v);
        return r==null ? ItemStack.EMPTY : r.equipment.bucket;
    }
    public static ItemStack tool(ServerLevel level,Villager v,String kind) {
        Resident r=resident(level,v);
        if (r==null) return ItemStack.EMPTY;
        if (kind.equals("shovel")) return r.equipment.shovel;
        if (kind.equals("bucket")) return r.equipment.bucket;
        if (kind.equals("pickaxe") && r.role==Role.FARMER) return r.equipment.pickaxe;
        return r.equipment.primary;
    }
    public static boolean waterBucket(ServerLevel level,Villager v,boolean filled) {
        Resident r=resident(level,v);
        if (r==null || r.role!=Role.FARMER) return false;
        ItemStack old=r.equipment.bucket;
        if (!old.is(Items.BUCKET) && !old.is(Items.WATER_BUCKET)) return false;
        if (old.is(Items.WATER_BUCKET)==filled) return true;
        ItemStack replacement=new ItemStack(filled ? Items.WATER_BUCKET : Items.BUCKET);
        if (old.hasTag()) replacement.setTag(old.getTag().copy());
        r.equipment.bucket=replacement;
        VillageData.get(level.getServer()).setDirty();
        return true;
    }
    public static void show(Villager v, ItemStack item) {
        var outfit=(ResidentOutfit)v;
        outfit.belediye$setWorkItem(item);
        if(item.isEmpty()) outfit.belediye$setWorkSwingStart(-1L);
    }
    public static void showDiggingHand(Villager v) {
        var outfit=(ResidentOutfit)v;
        outfit.belediye$setWorkItem(ItemStack.EMPTY);
        if(outfit.belediye$workSwingStart()<0) outfit.belediye$setWorkSwingStart(v.level().getGameTime());
    }
    public static boolean hasWorkPose(Villager v) {
        return !displayedTool(v).isEmpty() || ((ResidentOutfit)v).belediye$workSwingStart()>=0;
    }
    public static ItemStack displayedTool(Villager v) {
        return ((ResidentOutfit)v).belediye$workItem();
    }
    public static void swing(Villager v) {
        if (hasWorkPose(v)) ((ResidentOutfit)v).belediye$setWorkSwingStart(v.level().getGameTime());
        v.swing(InteractionHand.MAIN_HAND,true);
    }
    public static float swingPhase(Villager v,float partial) {
        long start=((ResidentOutfit)v).belediye$workSwingStart();
        if (start<0) return 0;
        // This clock keeps moving when client optimizers skip a villager's individual ticks.
        float elapsed=(v.level().getGameTime()-start)+partial;
        return elapsed>0 && elapsed<6 ? elapsed/6 : 0;
    }
    public static void hide(Villager v) { show(v,ItemStack.EMPTY); }
    private static boolean worn(ItemStack tool) {
        return tool.isDamageableItem() && tool.getMaxDamage()-tool.getDamageValue()<=1;
    }
    // One invoice per kit, priced like a manual repair. A town pays an expense,
    // not taxable income to the worker. This uses the saved hall, even far from the desk.
    private static int repairCost() { return VillageEconomy.Coin.GOLD.units; }
    private static boolean funded(VillageData data,Resident r) {
        var account=data.treasuries.get(r.hall);
        return !r.hall.isEmpty() && account!=null && account.get(VillageEconomy.Coin.MINT)>=repairCost();
    }
    public static boolean lacksRepairFunds(ServerLevel level,Villager v) {
        VillageData data=VillageData.get(level.getServer());
        Resident r=data.residents.get(v.getUUID());
        return r!=null && !warning(r).isEmpty() && !funded(data,r);
    }
    // This is only a preflight. Viewing a report or failing to pay a wage must never spend coins.
    public static String shiftBlocker(ServerLevel level,Villager v) {
        String issue=blocked(level,v);
        if(issue.isEmpty()) return issue;
        VillageData data=VillageData.get(level.getServer());
        Resident r=data.residents.get(v.getUUID());
        return r!=null && issue.equals(warning(r)) && funded(data,r) && !r.life.retired
                && !r.life.family.maternityLeave() ? "" : issue;
    }
    public static void shiftStarted(ServerLevel level,Villager v) {
        VillageData data=VillageData.get(level.getServer());
        Resident r=data.residents.get(v.getUUID());
        if(r!=null) tick(level,v,r,data,true);
    }
    static boolean needsRepair(Resident r) {
        return !r.life.baby && !r.life.retired && !r.life.family.maternityLeave()
                && !needs(r.role).isEmpty() && !warning(r).isEmpty();
    }
    static void trackRepair(VillageData data,Resident r,boolean waiting,long day) {
        if(waiting==(r.equipment.repairSince!=Long.MIN_VALUE))return;
        r.equipment.repairSince=waiting?day:Long.MIN_VALUE;
        data.setDirty();
    }
    private static String warning(Resident r) {
        if (worn(r.equipment.shovel)) return "Küreği kırılmak üzere";
        if (worn(r.equipment.pickaxe)) return "Kazması kırılmak üzere";
        if (!worn(r.equipment.primary)) return "";
        return switch (r.role) {
            case MINER -> "Kazması"; case LUMBERJACK -> "Baltası"; case FARMER -> "Çapası";
            case FISHERMAN -> "Oltası"; case SHEPHERD -> "Makası"; default -> "Ekipmanı";
        } + " kırılmak üzere";
    }
    public static String blocked(ServerLevel level,Villager v) {
        Resident r=resident(level,v);
        if (r==null || needs(r.role).isEmpty()) return "";
        if (r.equipment.primary.isEmpty() || ((r.role==Role.SHEPHERD || r.role==Role.FARMER) && r.equipment.bucket.isEmpty())
                || (r.role==Role.FARMER && r.equipment.pickaxe.isEmpty()))
            return "Eksik ekipmanı ver: " + needs(r.role) + ".";
        return warning(r);
    }
    public static void wear(ServerLevel level,Villager v) {
        wear(level,v,"primary");
    }
    public static void wear(ServerLevel level,Villager v,String kind) {
        wear(level,v,tool(level,v,kind));
    }
    public static void wear(ServerLevel level,Villager v,ItemStack held) {
        wear(level,v,held,0);
    }
    public static void wear(ServerLevel level,Villager v,ItemStack held,int mendingPoints) {
        VillageData data=VillageData.get(level.getServer());
        Resident r=data.residents.get(v.getUUID());
        if (r==null) return;
        if (!held.isDamageableItem() || worn(held)) return;
        if(r.life.trait!=VillageLife.Trait.CAREFUL || v.getRandom().nextInt(4)!=0)
            held.hurt(1,v.getRandom(),null);
        // Apply the job's Mending credit before deciding whether to bill the treasury.
        if (mendingPoints>0) held.setDamageValue(Math.max(0,held.getDamageValue()-mendingPoints));
        data.setDirty();
        if (worn(held)) tick(level,v,r,data,true);
    }
    static boolean showingWarning(Villager v,Resident r) {
        return r!=null && !r.warningName.isEmpty() && v.hasCustomName()
                && (r.warningName.equals(v.getCustomName().getString())
                    || r.warningName.equals(Component.Serializer.toJson(v.getCustomName())));
    }
    static void tick(ServerLevel level,Villager v,Resident r,VillageData data) {
        tick(level,v,r,data,false);
    }
    private static void tick(ServerLevel level,Villager v,Resident r,VillageData data,boolean onDuty) {
        String text=r.life.family.maternityLeave()?"":warning(r);
        boolean canRepair=!text.isEmpty() && !r.life.retired && v.isAlive() && !v.isBaby()
                && !needs(r.role).isEmpty() && funded(data,r);
        if (canRepair && (onDuty || tr.belediye.work.LaborService.activeForRepair(level,v,r.role.id()))
                && VillageEconomy.treasuryWithdraw(data,r.hall,VillageEconomy.Coin.MINT,repairCost())) {
            VillageJournal.of(data,r.hall).add(VillagePrices.today(level.getServer()),"repair",repairCost());
            r.equipment.restore();
            text="";
            // A later deposit can catch the worker en route after a previous failed repair.
            if(!r.warningName.isEmpty()) {
                var walk=v.getBrain().getMemory(MemoryModuleType.WALK_TARGET);
                if(walk.isPresent() && walk.get().getTarget().currentBlockPosition().equals(tr.belediye.Treasury.location(level,r.hall))) {
                    v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
                    v.getNavigation().stop();
                }
                tr.belediye.work.LaborService.equipmentChanged(level,v);
            }
        }
        boolean waiting=!text.isEmpty() && !r.life.retired && !r.hall.isEmpty() && !needs(r.role).isEmpty();
        if(waiting!=(r.equipment.repairSince!=Long.MIN_VALUE))
            trackRepair(data,r,waiting,VillageDawn.today(level.getServer()));
        boolean shown=showingWarning(v,r);
        if (text.isEmpty()) {
            if (r.warningName.isEmpty()) return;
            if (shown) v.setCustomName(r.originalName.isEmpty() ? null : Component.Serializer.fromJson(r.originalName));
            v.setCustomNameVisible(r.originalNameVisible);
            r.warningName=""; r.originalName="";
            data.setDirty(); return;
        }
        var warningLabel=Component.literal(r.name+" · ").append(VillageText.component(text));
        String label=Component.Serializer.toJson(warningLabel);
        if (!shown || !label.equals(r.warningName)) {
            if (!shown) {
                r.originalName=v.hasCustomName() ? Component.Serializer.toJson(v.getCustomName()) : "";
                if (r.warningName.isEmpty()) r.originalNameVisible=v.isCustomNameVisible();
            }
            v.setCustomName(warningLabel); v.setCustomNameVisible(true);
            r.warningName=label; data.setDirty();
        }
        if (canRepair || v.isSleeping() || (VillageDawn.seasonal(level) ? VillageDawn.night(level) : !level.isDay()) || v.getBrain().isActive(Activity.PANIC)
                || v.getBrain().isActive(Activity.HIDE) || v.getBrain().isActive(Activity.RAID)
                || v.getBrain().hasMemoryValue(MemoryModuleType.NEAREST_HOSTILE)) return;
        BlockPos desk=tr.belediye.Treasury.location(level,r.hall);
        if(desk==null) return;
        if (r.role == Role.MINER && tr.belediye.work.JobOperations.leaveMine(level,v,desk)) return;
        if (v.blockPosition().distSqr(desk)>9)
            v.getBrain().setMemory(MemoryModuleType.WALK_TARGET,new WalkTarget(desk,.65F,2));
    }
    static void appendView(ServerPlayer player,Resident r,JsonObject out,JsonArray inventory) {
        if (needs(r.role).isEmpty() && r.reservedEquipment.primary.isEmpty()) return;
        JsonArray options=new JsonArray();
        if (!needs(r.role).isEmpty()) {
            out.addProperty("requiredEquipment",needs(r.role));
            if(r.role==Role.MINER) out.addProperty("optionalEquipment","Kürek");
            out.addProperty("canRepair",r.equipment.damaged());
            Inventory inv=player.getInventory();
            for (int i=0;i<inv.getContainerSize();i++) {
                ItemStack item=inv.getItem(i);
                String kind=matchingSlot(r,item);
                if (kind.isEmpty()) continue;
                ItemStack old=owned(r,kind);
                JsonObject row=VillageService.itemView(i,item);
                String action=!old.isEmpty()?"Değiştir":kind.equals("shovel")?"Kürek ver":"Eksik ekipmanı ver";
                row.addProperty("detail",detail(item)+" · "+action);
                row.addProperty("check",fingerprint(r,i,item,old)); options.add(row);
            }
        }
        out.add("equipmentOptions",options);
        int slot=36;
        for (ItemStack item:List.of(r.equipment.primary,r.equipment.bucket,r.equipment.pickaxe,
                r.reservedEquipment.primary,r.reservedEquipment.bucket,r.reservedEquipment.pickaxe,r.equipment.shovel)) {
            if (!item.isEmpty()) {
                JsonObject row=VillageService.itemView(slot,item);
                row.addProperty("equipmentDetail",detail(item));
                inventory.add(row);
            }
            slot++;
        }
    }
    private static String detail(ItemStack item) {
        return item.isDamageableItem() ? "Dayanıklılık "+(item.getMaxDamage()-item.getDamageValue())+"/"+item.getMaxDamage() : "Ekipman";
    }
    private static String matchingSlot(Resident r,ItemStack item) {
        if ((r.role==Role.SHEPHERD || r.role==Role.FARMER) && item.is(Items.BUCKET)) return "bucket";
        if (r.role==Role.MINER && (item.is(ItemTags.SHOVELS) || item.getItem() instanceof ShovelItem)) return "shovel";
        if (matches(r.role,item)) return "primary";
        if (r.role==Role.FARMER && matches(Role.MINER,item)) return "pickaxe";
        return "";
    }
    private static ItemStack owned(Resident r,String kind) {
        return switch (kind) { case "bucket" -> r.equipment.bucket; case "pickaxe" -> r.equipment.pickaxe; case "shovel" -> r.equipment.shovel;
            default -> r.equipment.primary; };
    }
    private static String fingerprint(Resident r,int slot,ItemStack offered,ItemStack old) {
        String state=r.id+"|"+r.role+"|"+slot+"|"+offered.save(new CompoundTag())+"|"+old.save(new CompoundTag());
        return UUID.nameUUIDFromBytes(state.getBytes(StandardCharsets.UTF_8)).toString();
    }
    static String action(ServerPlayer p,Villager v,Resident r,String action,String target,String value) {
        if (needs(r.role).isEmpty()) return "Bu mesleğin çalışma ekipmanı yok.";
        VillageData data=VillageData.get(p.serverLevel().getServer());
        if (action.equals("gearRepair")) {
            if (!r.equipment.damaged()) return "Ekipman onarım gerektirmiyor.";
            if (!VillageService.pay(p,Items.GOLD_INGOT,1)) return "Onarım için 1800 madeni para gerekiyor.";
            r.equipment.restore();
            VillageEconomy.receive(data,r,Items.GOLD_INGOT,1);
            tr.belediye.work.LaborService.equipmentChanged(p.serverLevel(),v);
            tick(p.serverLevel(),v,r,data);
            data.setDirty(); return "Ekipmanın dayanıklılığı tamamen yenilendi.";
        }
        int slot;
        try { slot=Integer.parseInt(target); } catch (NumberFormatException invalid) {return "Geçersiz eşya seçimi.";}
        Inventory inv=p.getInventory();
        if (slot<0 || slot>=inv.getContainerSize()) return "Geçersiz eşya seçimi.";
        ItemStack incoming=inv.getItem(slot);
        String kind=matchingSlot(r,incoming);
        if (kind.isEmpty()) return "Bu ekipman köylünün mesleğine uygun değil.";
        ItemStack old=owned(r,kind);
        if (!fingerprint(r,slot,incoming,old).equals(value)) return "Eşyalar değişti. Güncel listeden yeniden seç.";
        if (incoming.getCount()>1 && !old.isEmpty() && !VillageService.canReceive(p,old))
            return "Geri alacağın ekipman için envanterinde yer aç.";
        ItemStack supplied=inv.removeItem(slot,1);
        switch(kind) {
            case "bucket" -> r.equipment.bucket=supplied;
            case "pickaxe" -> r.equipment.pickaxe=supplied;
            case "shovel" -> r.equipment.shovel=supplied;
            default -> r.equipment.primary=supplied;
        }
        if (!old.isEmpty()) {
            if (inv.getItem(slot).isEmpty()) inv.setItem(slot,old);
            else inv.add(old);
        }
        inv.setChanged(); data.setDirty();
        tr.belediye.work.LaborService.equipmentChanged(p.serverLevel(),v);
        tick(p.serverLevel(),v,r,data);
        return "Çalışma ekipmanı güncellendi.";
    }
}
