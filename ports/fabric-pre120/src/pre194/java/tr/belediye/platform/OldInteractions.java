package tr.belediye.platform;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.JukeboxBlock;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;

public final class OldInteractions {
    private OldInteractions() {}

    public static boolean recall(Villager from,ServerLevel destination,double x,double y,double z) {
        if (from.getLevel()==destination) {
            from.teleportToWithTicket(x,y,z);
            return true;
        }
        if(destination.getEntity(from.getUUID())!=null) return false;
        Entity moved=from.getType().create(destination);
        if(moved==null) return false;
        moved.restoreFrom(from);
        moved.moveTo(x,y,z,from.getYRot(),from.getXRot());
        if (!destination.addFreshEntity(moved)) return false;
        from.remove(Entity.RemovalReason.CHANGED_DIMENSION);
        return true;
    }

    public static boolean play(ServerLevel level,BlockPos pos,JukeboxBlockEntity box,ItemStack disc) {
        var state=level.getBlockState(pos);
        if(!(state.getBlock() instanceof JukeboxBlock) || !box.getRecord().isEmpty()) return false;
        box.setRecord(disc.copy());
        box.playRecord();
        level.setBlock(pos,state.setValue(JukeboxBlock.HAS_RECORD,true),3);
        level.levelEvent(1010,pos,Item.getId(disc.getItem()));
        return true;
    }

    public static boolean take(ServerLevel level,BlockPos pos,JukeboxBlockEntity box) {
        var state=level.getBlockState(pos);
        if(!(state.getBlock() instanceof JukeboxBlock) || box.getRecord().isEmpty()) return false;
        box.clearContent();
        level.setBlock(pos,state.setValue(JukeboxBlock.HAS_RECORD,false),3);
        level.levelEvent(1010,pos,0);
        return true;
    }
}
