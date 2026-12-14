package tr.belediye.work;

import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;

/** Run one normal server-side interaction and collect only products created by that call. */
final class PenInteraction {
    private static final GameProfile SHEPHERD=new GameProfile(UUID.fromString("97846905-55c5-4236-ad48-3bf79fc60403"),"BelediyeDairy");
    record Result(InteractionResult action,ItemStack hand,List<ItemStack> outputs) {}
    private PenInteraction() {}

    static Result use(ServerLevel level,Villager worker,Mob animal,ItemStack input) {
        return use(level,worker,animal,input,null);
    }

    static Result use(ServerLevel level,Villager worker,Mob animal,ItemStack input,Runnable onPass) {
        FakePlayer actor=FakePlayer.get(level,SHEPHERD);
        var inventory=actor.getInventory();
        // A mod may give its product to the player by dropping it at the player's feet.
        var bounds=animal.getBoundingBox().minmax(worker.getBoundingBox()).inflate(2);
        var existing=new HashSet<>(level.getEntitiesOfClass(ItemEntity.class,bounds));
        actor.moveTo(worker.getX(),worker.getY(),worker.getZ(),worker.getYRot(),worker.getXRot());
        actor.setItemInHand(InteractionHand.MAIN_HAND,input.copyWithCount(1));
        try {
            // Fabric invokes this callback in the network packet handler, outside Player.interactOn.
            InteractionResult action=UseEntityCallback.EVENT.invoker().interact(actor,level,InteractionHand.MAIN_HAND,animal,null);
            if(action==InteractionResult.PASS) action=actor.interactOn(animal,InteractionHand.MAIN_HAND);
            if(action==InteractionResult.PASS && onPass!=null && animal.isAlive()) onPass.run();
            ItemStack hand=actor.getMainHandItem().copy();
            actor.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
            List<ItemStack> outputs=new ArrayList<>();
            for(int i=0;i<inventory.getContainerSize();i++)
                if(!inventory.getItem(i).isEmpty()) outputs.add(inventory.removeItemNoUpdate(i));
            for(ItemEntity drop:level.getEntitiesOfClass(ItemEntity.class,bounds,e->e.isAlive() && !existing.contains(e))) {
                outputs.add(drop.getItem().copy());drop.discard();
            }
            return new Result(action,hand,outputs);
        } finally {
            inventory.clearContent();
            if(actor.isPassenger()) actor.stopRiding();
            if(actor.containerMenu!=actor.inventoryMenu) actor.closeContainer();
        }
    }
}
