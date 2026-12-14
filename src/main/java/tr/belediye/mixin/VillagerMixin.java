package tr.belediye.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import tr.belediye.Belediye;
import tr.belediye.core.VillageService;
import tr.belediye.core.ResidentOutfit;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import org.spongepowered.asm.mixin.Unique;
import tr.belediye.core.VillageEconomy;
import tr.belediye.work.LaborService;

@Mixin(Villager.class)
abstract class VillagerMixin extends AbstractVillager implements ResidentOutfit {
    protected VillagerMixin(EntityType<? extends AbstractVillager> type,Level level) {super(type,level);}

    @Inject(method="getBreedOffspring(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/AgeableMob;)Lnet/minecraft/world/entity/npc/Villager;", at=@At("RETURN"))
    private void belediye$inheritSurname(net.minecraft.server.level.ServerLevel level, net.minecraft.world.entity.AgeableMob mate,
                                         CallbackInfoReturnable<Villager> result) {
        if(mate instanceof Villager other)
            VillageService.nameChild(level,(Villager)(Object)this,other,result.getReturnValue());
    }
    @Unique
    private static final EntityDataAccessor<String> BELEDIYE_OUTFIT=SynchedEntityData.defineId(Villager.class,EntityDataSerializers.STRING);
    @Unique
    private static final EntityDataAccessor<ItemStack> BELEDIYE_WORK_ITEM=SynchedEntityData.defineId(Villager.class,EntityDataSerializers.ITEM_STACK);
    @Unique
    private static final EntityDataAccessor<Long> BELEDIYE_WORK_SWING=SynchedEntityData.defineId(Villager.class,EntityDataSerializers.LONG);
    @Unique private static final EntityDataAccessor<String> BELEDIYE_WEALTH=SynchedEntityData.defineId(Villager.class,EntityDataSerializers.STRING);
    @Unique private boolean belediye$advancingWorkSwing;

    @Inject(method="defineSynchedData",at=@At("TAIL"))
    private void belediye$defineOutfit(CallbackInfo callback) {
        ((Villager)(Object)this).getEntityData().define(BELEDIYE_OUTFIT,"none");
        getEntityData().define(BELEDIYE_WEALTH,"Fakir");
        getEntityData().define(BELEDIYE_WORK_ITEM,ItemStack.EMPTY);
        getEntityData().define(BELEDIYE_WORK_SWING,-1L);
    }
    public String belediye$wealth() {return getEntityData().get(BELEDIYE_WEALTH);}
    public void belediye$setWealth(String label) {getEntityData().set(BELEDIYE_WEALTH,label);}
    public String belediye$outfit() {return ((Villager)(Object)this).getEntityData().get(BELEDIYE_OUTFIT);}
    public void belediye$setOutfit(String role) {((Villager)(Object)this).getEntityData().set(BELEDIYE_OUTFIT,role);}
    public ItemStack belediye$workItem() {return getEntityData().get(BELEDIYE_WORK_ITEM);}
    public void belediye$setWorkItem(ItemStack stack) {
        if (!ItemStack.matches(belediye$workItem(),stack)) getEntityData().set(BELEDIYE_WORK_ITEM,stack.copy());
    }
    public long belediye$workSwingStart() {return getEntityData().get(BELEDIYE_WORK_SWING);}
    public void belediye$setWorkSwingStart(long tick) {getEntityData().set(BELEDIYE_WORK_SWING,tick);}

    @Inject(method="tick",at=@At("TAIL"))
    private void belediye$animateSwing(CallbackInfo callback) {
        // Unlike players and monsters, vanilla villagers never advance the swing triggered by the animation packet.
        if (swinging && (belediye$advancingWorkSwing || !belediye$workItem().isEmpty() || belediye$workSwingStart()>=0)) {
            updateSwingTime();
            belediye$advancingWorkSwing=swinging;
        } else belediye$advancingWorkSwing=false;
    }
    @Inject(method="addAdditionalSaveData",at=@At("TAIL"))
    private void belediye$saveReadOnlyPurse(CompoundTag tag,CallbackInfo callback) {
        VillageEconomy.writePurseSnapshot((Villager)(Object)this,tag);
    }
    @Inject(method = "customServerAiStep", at = @At("HEAD"))
    private void belediye$updateOccupation(CallbackInfo info) {
        Villager v=(Villager)(Object)this;
        VillageService.tickVillager(v);
        LaborService.tickVillager(v);
        if (v.level() instanceof net.minecraft.server.level.ServerLevel level)
            tr.belediye.work.NightRest.tick(level,v);
    }

    @Inject(method = "customServerAiStep", at = @At("TAIL"))
    private void belediye$focusOnWork(CallbackInfo info) {
        tr.belediye.work.JobOperations.focusAfterBrain((Villager)(Object)this);
        tr.belediye.work.NightRest.afterBrain((Villager)(Object)this);
    }

    @Inject(method="startSleeping",at=@At("HEAD"),cancellable=true)
    private void belediye$letPlayerUseBed(net.minecraft.core.BlockPos bed,CallbackInfo info) {
        if(level() instanceof net.minecraft.server.level.ServerLevel level
                && tr.belediye.work.RestBeds.reservedForPlayer(level,bed)
                && VillageService.isRegistered(level,(Villager)(Object)this)) info.cancel();
    }

    @Inject(method = "mobInteract", at = @At("HEAD"), cancellable = true)
    private void belediye$inspectResident(Player player, InteractionHand hand,
                                           CallbackInfoReturnable<InteractionResult> info) {
        Villager resident = (Villager)(Object)this;
        if (resident.isBaby()) return;
        var held = player.getItemInHand(hand);
        if (player.isSecondaryUseActive() || held.is(Items.NAME_TAG) || held.getItem() instanceof SpawnEggItem) {
            info.setReturnValue(InteractionResult.PASS);
            return;
        }
        if (hand == InteractionHand.MAIN_HAND && resident.isAlive() && !player.isSpectator()) {
            if (player instanceof ServerPlayer sp) Belediye.openResident(sp, resident);
            info.setReturnValue(InteractionResult.sidedSuccess(player.level().isClientSide));
        } else {
            info.setReturnValue(InteractionResult.PASS);
        }
    }

    @Inject(method = "die", at = @At("HEAD"))
    private void belediye$removeResident(DamageSource source, CallbackInfo info) {
        Villager v = (Villager)(Object)this;
        if (!v.level().isClientSide) {
            v.getInventory().clearContent();
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                if (!v.getItemBySlot(slot).isEmpty()) v.setItemSlot(slot, ItemStack.EMPTY);
            }
            VillageService.onDeath(v);
            LaborService.onDeath(v);
        }
    }
}
