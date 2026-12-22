package tr.belediye;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import tr.belediye.core.VillageService;
import tr.belediye.core.VillageService.SignInfo;

/** Stable town identity follows a carried desk. Only the three public fields leave the server. */
public final class VillageSignEntity extends BlockEntity {
    private static final SignInfo EMPTY=new SignInfo("",0,0);
    private String hall="";
    private SignInfo info=EMPTY;
    public VillageSignEntity(BlockPos pos,BlockState state){super(Belediye.SIGN_ENTITY,pos,state);}
    public SignInfo info(){return info;}
    void refresh(ServerLevel level){
        if(hall.isEmpty()){
            var desk=Treasury.nearestDesk(level,worldPosition,260);
            if(desk==null)return;
            hall=Treasury.villageKey(level,desk);
            setChanged();
        }
        var next=Treasury.location(level,hall)==null?EMPTY:VillageService.signInfo(level,hall);
        if(next.equals(info))return;
        info=next;
        setChanged();
        level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),2);
    }
    private void fields(CompoundTag tag){
        tag.putString("Settlement",info.name());
        tag.putInt("Tier",info.tier());
        tag.putInt("Residents",info.population());
    }
    @Override protected void saveAdditional(CompoundTag tag){
        super.saveAdditional(tag);
        tag.putString("Hall",hall);
        fields(tag);
    }
    @Override public void load(CompoundTag tag){
        super.load(tag);
        hall=tag.getString("Hall");
        info=new SignInfo(tag.getString("Settlement"),Math.max(0,Math.min(5,tag.getInt("Tier"))),tag.getInt("Residents"));
    }
    @Override public CompoundTag getUpdateTag(){var tag=new CompoundTag();fields(tag);return tag;}
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
}
