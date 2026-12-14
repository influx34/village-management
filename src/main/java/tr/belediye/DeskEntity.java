package tr.belediye;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class DeskEntity extends BlockEntity {
    private UUID id;
    public DeskEntity(BlockPos pos,BlockState state) {super(Belediye.DESK_ENTITY,pos,state);}
    public void attach(ServerLevel world) {
        if(id!=null) Treasury.unpack(world,worldPosition,id);
        else Treasury.ensureHall(world,worldPosition);
        id=Treasury.deskId(world,worldPosition);
        setChanged();
    }
    @Override public void load(CompoundTag n) {
        super.load(n);
        id=n.hasUUID("DeskId")?n.getUUID("DeskId"):null;
    }
    @Override protected void saveAdditional(CompoundTag n) {
        super.saveAdditional(n);
        if(id==null && level instanceof ServerLevel world) id=Treasury.deskId(world,worldPosition);
        if(id!=null) n.putUUID("DeskId",id);
    }
}
