package tr.belediye.work;

import tr.belediye.VillageText;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.Vec3;
import tr.belediye.Belediye;
import tr.belediye.Treasury;
import tr.belediye.core.DepotWorkers;
import tr.belediye.core.DepotWorkers.Worker;
import tr.belediye.work.WorkData.Shift;

public final class PersonalDepots {
    public static final int RADIUS=260;
    private static final class OpenChest {
        final ChestMenu menu;
        final BlockPos pos;
        BlockPos hall;
        Worker owner;
        OpenChest(ChestMenu menu,BlockPos pos) {this.menu=menu;this.pos=pos;}
    }
    private static final Map<UUID,UUID> selected = new HashMap<>();
    private static final Map<UUID,OpenChest> open = new HashMap<>();
    private PersonalDepots() {}

    public static void register() {
        ItemStorage.SIDED.registerForBlockEntities((chest,side) ->
                chest.getLevel() instanceof ServerLevel level && isClaimed(level,chest.getBlockPos()) ? Storage.empty() : null,
                BlockEntityType.CHEST,BlockEntityType.TRAPPED_CHEST);
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount()%10!=0) return;
            open.entrySet().removeIf(entry -> {
                ServerPlayer p=server.getPlayerList().getPlayer(entry.getKey());
                OpenChest ctx=entry.getValue();
                if (p==null || p.containerMenu!=ctx.menu) return true;
                refreshControls(p,ctx,false);
                return p.containerMenu!=ctx.menu;
            });
        });
        ServerPlayConnectionEvents.DISCONNECT.register((connection,server) -> {
            selected.remove(connection.player.getUUID());
            open.remove(connection.player.getUUID());
        });
        PlayerBlockBreakEvents.BEFORE.register((world,player,pos,state,be) ->
                !(player instanceof ServerPlayer sp) || !(state.getBlock() instanceof ChestBlock) || canOpen(sp,pos));
        ServerPlayNetworking.registerGlobalReceiver(Belediye.id("release_depot"),(server,p,handler,buf,sender) -> {
            int menuId=buf.readVarInt();
            UUID expected=buf.readUUID();
            server.execute(() -> {
                OpenChest ctx=open.get(p.getUUID());
                if (ctx==null || ctx.menu.containerId!=menuId || !matches(p,ctx.menu,ctx.pos)) return;
                if (!release(p,ctx.pos,expected)) return;
                selected.remove(p.getUUID());
                refreshControls(p,ctx,true);
            });
        });
        ServerPlayNetworking.registerGlobalReceiver(Belediye.id("assign_depot"),(server,p,handler,buf,sender) -> {
            int menuId=buf.readVarInt(); UUID worker=buf.readUUID();
            server.execute(() -> {
                OpenChest ctx=open.get(p.getUUID());
                if (p.isSpectator() || ctx==null || ctx.menu.containerId!=menuId || !matches(p,ctx.menu,ctx.pos)) return;
                Worker w=DepotWorkers.find(p.serverLevel(),worker);
                String result=bind(p,w,ctx.pos);
                if (result.isEmpty()) {
                    selected.remove(p.getUUID());
                    result="Sandık "+w.name()+" adlı köylüye atandı.";
                }
                p.sendSystemMessage(VillageText.component(result));
                refreshControls(p,ctx,true);
            });
        });
    }

    public static String begin(ServerPlayer p,Villager v) {
        if (p.isSpectator() || DepotWorkers.find(p.serverLevel(),v.getUUID())==null) return "Önce kayıtlı bir işçi seç.";
        selected.put(p.getUUID(),v.getUUID());
        ServerPlayNetworking.send(p,Belediye.id("seek_depot"),PacketByteBufs.create());
        int count=assignedPositions(p.serverLevel(),v).size();
        String invitation=count==0 ? "İlk sandığı atamak için" : count+" atanmış sandığı var. Başka bir sandık eklemek için";
        p.sendSystemMessage(VillageText.component(invitation+" köylünün belediye sınırlarında bir sandık aç ve Köylüye ata düğmesine bas."));
        return "";
    }

    public static void opened(ServerPlayer p,BlockPos pos) {
        if (p.containerMenu instanceof ChestMenu menu && matches(p,menu,pos)) {
            var ctx=new OpenChest(menu,pos.immutable());
            open.put(p.getUUID(),ctx);
            refreshControls(p,ctx,true);
        }
    }
    private static boolean matches(ServerPlayer p,ChestMenu menu,BlockPos pos) {
        if (p.containerMenu!=menu || !p.isAlive() || p.distanceToSqr(Vec3.atCenterOf(pos))>64 || !menu.stillValid(p)) return false;
        var be=p.serverLevel().getBlockEntity(pos);
        return be instanceof Container c && (menu.getContainer()==c || menu.getContainer() instanceof CompoundContainer pair && pair.contains(c));
    }
    private static boolean mayRelease(ServerPlayer p,BlockPos pos) {
        var server=p.serverLevel().getServer();
        return !p.isSpectator() && canOpen(p,pos);
    }
    public static boolean release(ServerPlayer player,BlockPos pos,UUID expected) {
        ServerLevel level=player.serverLevel();
        if (!expected.equals(claim(level,pos)) || !mayRelease(player,pos)) return false;
        BlockPos other=partner(level,pos,level.getBlockState(pos));
        WorkData data=WorkData.get(level.getServer());
        for (Shift shift:data.shifts.values()) {
            if (!shift.dimension.equals(dimension(level))) continue;
            if (!pos.equals(shift.depot) && !shift.depots.contains(pos)
                    && (other==null || !other.equals(shift.depot) && !shift.depots.contains(other))) continue;
            shift.depots.remove(pos);
            if (other!=null) shift.depots.remove(other);
            if (pos.equals(shift.depot) || other!=null && other.equals(shift.depot))
                shift.depot=shift.depots.stream().findFirst().orElse(null);
            if (shift.depot==null && shift.depots.isEmpty()) shift.depotOwner=null;
            chestChanged(shift,pos,other);
        }
        data.setDirty();
        wakeAdjacentHoppers(level,pos);
        if (other!=null) wakeAdjacentHoppers(level,other);
        return true;
    }
    public static void deskChanged(ServerLevel level,BlockPos desk) {
        for (Shift shift:WorkData.get(level.getServer()).shifts.values()) {
            if (!shift.dimension.equals(dimension(level))) continue;
            for (BlockPos depot:shift.depots)
                if (desk.distSqr(depot)<=((RADIUS+1)*(RADIUS+1))) wakeAdjacentHoppers(level,depot);
        }
    }
    static void wakeAdjacentHoppers(ServerLevel level,BlockPos pos) {
        for (Direction side:Direction.values()) {
            BlockPos neighbor=pos.relative(side);
            if (level.hasChunkAt(neighbor) && level.getBlockEntity(neighbor) instanceof HopperBlockEntity hopper
                    && (side==Direction.DOWN || hopper.getBlockState().getValue(HopperBlock.FACING)==side.getOpposite())) {
                ((DepotHopper)hopper).belediye$retryTransfer();
            }
        }
    }
    private static void refreshControls(ServerPlayer p,OpenChest ctx,boolean force) {
        ServerLevel level=p.serverLevel();
        UUID assigned=claim(level,ctx.pos);
        if (!canOpen(p,assigned)) {p.closeContainer();return;}
        BlockPos hall=serviceHall(level,ctx.pos);
        Worker owner=DepotWorkers.owner(level,assigned);
        if (!force && Objects.equals(hall,ctx.hall) && Objects.equals(owner,ctx.owner)) return;
        ctx.hall=hall;
        ctx.owner=owner;
        if (!ServerPlayNetworking.canSend(p,Belediye.id("chest_staff"))) return;
        UUID preferred=selected.get(p.getUUID());
        var buf=PacketByteBufs.create();
        buf.writeVarInt(ctx.menu.containerId);
        buf.writeBoolean(ctx.hall!=null);
        if (ctx.hall==null) {
            ServerPlayNetworking.send(p,Belediye.id("chest_staff"),buf);
            return;
        }
        buf.writeBoolean(owner!=null);
        if (owner!=null) {
            buf.writeUUID(owner.id());
            buf.writeUtf(owner.name());
            buf.writeBoolean(mayRelease(p,ctx.pos));
        }
        var workers=owner==null && !p.isSpectator()?DepotWorkers.list(level,ctx.hall):List.<Worker>of();
        buf.writeVarInt(workers.size());
        for (Worker candidate:workers) {
            buf.writeUUID(candidate.id()); buf.writeUtf(candidate.name()+" · "+candidate.profession());
            buf.writeBoolean(candidate.id().equals(preferred));
        }
        // Append the profession so earlier clients can still read the original chest controls.
        if (owner!=null) buf.writeUtf(owner.profession());
        ServerPlayNetworking.send(p,Belediye.id("chest_staff"),buf);
    }

    private static BlockPos partner(ServerLevel level,BlockPos pos,BlockState state) {
        if (!(state.getBlock() instanceof ChestBlock) || state.getValue(ChestBlock.TYPE)==ChestType.SINGLE) return null;
        return pos.relative(ChestBlock.getConnectedDirection(state));
    }
    private static String dimension(ServerLevel level) {return level.dimension().location().toString();}
    /** Both blocks of a double chest must belong to the same desk's catchment. */
    public static BlockPos serviceHall(ServerLevel level,BlockPos pos) {
        if (pos==null || !level.hasChunkAt(pos) || !(level.getBlockState(pos).getBlock() instanceof ChestBlock)) return null;
        return serviceHall(level,pos,partner(level,pos,level.getBlockState(pos)));
    }
    private static BlockPos serviceHall(ServerLevel level,BlockPos pos,BlockPos other) {
        BlockPos nearest=Treasury.nearestDesk(level,pos,RADIUS);
        return nearest!=null && (other==null || nearest.equals(Treasury.nearestDesk(level,other,RADIUS))) ? nearest : null;
    }
    /** A legacy world may have multiple villagers with a shift pointing to the same chest. */
    private static UUID claim(ServerLevel level,BlockPos pos) {
        if (!level.hasChunkAt(pos)) return null;
        return claim(level,pos,partner(level,pos,level.getBlockState(pos)));
    }
    private static UUID claim(ServerLevel level,BlockPos pos,BlockPos other) {
        UUID winner=null;
        WorkData data=WorkData.get(level.getServer());
        BlockPos hall=null;
        boolean checkedHall=false;
        for (var entry:data.shifts.entrySet()) {
            Shift s=entry.getValue();
            if (!s.dimension.equals(dimension(level))) continue;
            if (pos.equals(s.depot) || s.depots.contains(pos) || other!=null && (other.equals(s.depot) || s.depots.contains(other))) {
                if (!checkedHall) {hall=serviceHall(level,pos,other);checkedHall=true;}
                if (!DepotWorkers.belongsTo(level,entry.getKey(),hall)) continue;
                if (winner==null || entry.getKey().compareTo(winner)<0) winner=entry.getKey();
            }
        }
        return winner;
    }
    public static boolean isClaimed(ServerLevel level,BlockPos pos) {return claim(level,pos)!=null;}
    public static UUID carrierOwner(ServerLevel level,BlockPos pos) {
        var other=partner(level,pos,level.getBlockState(pos));
        UUID owner=claim(level,pos,other);
        if(owner!=null) return owner;
        // A packed hall temporarily has no catchment. Its chest still carries the assignment.
        return WorkData.get(level.getServer()).shifts.entrySet().stream().filter(entry->{
            Shift s=entry.getValue();
            return s.dimension.equals(dimension(level)) && (pos.equals(s.depot)||s.depots.contains(pos)
                    || other!=null && (other.equals(s.depot)||s.depots.contains(other)));
        }).map(Map.Entry::getKey).min(UUID::compareTo).orElse(null);
    }
    public static boolean canPlaceCarried(ServerPlayer player,UUID worker,BlockPos pos,BlockState state) {
        var level=player.serverLevel();
        // A dead or retired owner must not leave the player stuck carrying a chest.
        var resident=DepotWorkers.owner(level,worker);
        if(resident==null || resident.role().equals("none")) return true;
        BlockPos other=partner(level,pos,state);
        BlockPos hall=serviceHall(level,pos,other);
        UUID neighbor=other==null?null:carrierOwner(level,other);
        if (DepotWorkers.find(level,worker)!=null && DepotWorkers.belongsTo(level,worker,hall) && (neighbor==null || neighbor.equals(worker))) return true;
        player.displayClientMessage(VillageText.key("depot.place_chest"),true);
        return false;
    }
    public static void placedCarried(ServerLevel level,UUID worker,BlockPos pos) {
        var data=WorkData.get(level.getServer());
        Shift shift=data.shifts.get(worker);
        if(shift==null || DepotWorkers.find(level,worker)==null) return;
        BlockPos other=partner(level,pos,level.getBlockState(pos));
        if(shift.depot==null) shift.depot=pos.immutable();
        shift.depots.add(pos.immutable());
        if(other!=null) shift.depots.add(other.immutable());
        chestChanged(shift,pos,other);
        wakeAdjacentHoppers(level,pos);
        if(other!=null) wakeAdjacentHoppers(level,other);
        data.setDirty();
    }
    public static boolean canOpen(ServerPlayer p,BlockPos pos) {
        return canOpen(p,claim(p.serverLevel(),pos));
    }
    private static boolean canOpen(ServerPlayer p,UUID worker) {
        return worker==null || !p.isSpectator();
    }

    public static String assign(ServerPlayer p,Villager v,BlockPos pos) {
        if (v.level()!=p.serverLevel()) return "Köylü başka bir boyutta.";
        return bind(p,DepotWorkers.find(p.serverLevel(),v.getUUID()),pos);
    }
    private static String bind(ServerPlayer p,Worker worker,BlockPos pos) {
        ServerLevel level=p.serverLevel();
        if (worker==null) return "Önce belediyeye kayıtlı bir işçi seç.";
        if (p.isSpectator())
            return "Bu işlem belediye reisine ait.";
        if (rawContainer(level,pos)==null) return "Açılabilen bir sandık seç.";
        BlockPos hall=serviceHall(level,pos);
        if (hall==null) return "Sandık, tek bir belediye masasının 260 blokluk alanında olmalı.";
        if (!DepotWorkers.belongsTo(level,worker.id(),hall)) return "Bu köylü sandığın bağlı olduğu belediyeye kayıtlı değil.";
        WorkData data=WorkData.get(level.getServer());
        UUID current=claim(level,pos);
        if (current!=null && !current.equals(worker.id())) return "Bu sandık başka bir köylüye atanmış.";
        Shift s=data.shifts.computeIfAbsent(worker.id(),ignored -> new Shift());
        if (!s.dimension.isEmpty() && !s.dimension.equals(dimension(level))) return "Çalışma düzeni başka bir boyutta.";
        // An explicit assignment supersedes dormant claims from a hall that moved away.
        BlockPos other=partner(level,pos,level.getBlockState(pos));
        for(var entry:data.shifts.entrySet()) {
            Shift previous=entry.getValue();
            if(previous==s || !previous.dimension.equals(dimension(level))) continue;
            boolean removed=previous.depots.remove(pos);
            if(other!=null) removed|=previous.depots.remove(other);
            if(pos.equals(previous.depot) || other!=null && other.equals(previous.depot)) {
                previous.depot=previous.depots.stream().findFirst().orElse(null);
                removed=true;
            }
            if(removed) chestChanged(previous,pos,other);
        }
        s.depotOwner=p.getUUID();
        s.dimension=dimension(level);
        if (s.depot==null) s.depot=pos.immutable();
        boolean changed=s.depots.add(pos.immutable());
        if (other!=null && s.depots.add(other)) changed=true;
        if (changed) chestChanged(s,pos,other);
        data.setDirty();
        for (ServerPlayer viewer:level.players()) {
            OpenChest ctx=open.get(viewer.getUUID());
            if (ctx!=null && matches(viewer,ctx.menu,ctx.pos) && !canOpen(viewer,ctx.pos)) viewer.closeContainer();
        }
        return "";
    }
    private static void chestChanged(Shift shift,BlockPos pos,BlockPos other) {
        shift.rethink();
        shift.retryDepotAfter.remove(pos);
        if(other!=null) shift.retryDepotAfter.remove(other);
        if(pos.equals(shift.deliveryTarget) || other!=null && other.equals(shift.deliveryTarget)) {
            shift.deliveryTarget=null;
            shift.deliverySeconds=0;
        }
    }
    private static Container rawContainer(ServerLevel level,BlockPos pos) {
        if (pos==null || !level.hasChunkAt(pos)) return null;
        BlockState state=level.getBlockState(pos);
        if (!(state.getBlock() instanceof ChestBlock chest)) return null;
        BlockPos other=partner(level,pos,state);
        if (other!=null && !level.hasChunkAt(other)) return null;
        return ChestBlock.getContainer(chest,state,level,pos,false);
    }
    public static List<BlockPos> positions(ServerLevel level,Villager v) {
        return assignedPositions(level,v);
    }
    /** Same ownership and catchment checks as work, without releasing stale claims from a status screen. */
    static List<BlockPos> assignedPositions(ServerLevel level,Villager v) {
        Shift s=WorkData.get(level.getServer()).shifts.get(v.getUUID());
        if (s==null || !s.dimension.equals(dimension(level))) return List.of();
        var result=new ArrayList<BlockPos>();
        var seen=new LinkedHashSet<BlockPos>();
        var positions=new LinkedHashSet<>(s.depots);
        if (s.depot!=null) positions.add(s.depot);
        for (BlockPos pos:positions) {
            if (!seen.add(pos)) continue;
            if (level.hasChunkAt(pos)) {
                BlockState state=level.getBlockState(pos);
                if (!(state.getBlock() instanceof ChestBlock)) continue;
                BlockPos other=partner(level,pos,state);
                if (!v.getUUID().equals(claim(level,pos,other))) continue;
                if (other!=null) seen.add(other);
            } else if (!DepotWorkers.belongsTo(level,v.getUUID(),Treasury.nearestDesk(level,pos,RADIUS))) continue;
            result.add(pos);
        }
        return List.copyOf(result);
    }
    public static Container container(ServerLevel level,Villager v,BlockPos pos) {
        return pos!=null && v.getUUID().equals(claim(level,pos))?rawContainer(level,pos):null;
    }
    public static Container container(ServerLevel level,Villager v) {
        return containersAt(level,positions(level,v));
    }
    static Container containersAt(ServerLevel level,List<BlockPos> assignedPositions) {
        Container combined=null;
        for (BlockPos pos:assignedPositions) {
            Container chest=rawContainer(level,pos);
            if (chest!=null) combined=combined==null?chest:new CompoundContainer(combined,chest);
        }
        return combined;
    }
    public static void removed(ServerLevel level,BlockPos pos,BlockState oldState) {
        WorkData data=WorkData.get(level.getServer());
        BlockPos other=partner(level,pos,oldState);
        UUID keep=claim(level,pos,other);
        for (var entry:data.shifts.entrySet()) {
            Shift s=entry.getValue();
            if (!s.dimension.equals(dimension(level))) continue;
            if (!s.depots.remove(pos) && !pos.equals(s.depot)) continue;
            if (other!=null && entry.getKey().equals(keep)) s.depots.add(other);
            if (pos.equals(s.depot)) s.depot=s.depots.stream().findFirst().orElse(null);
            chestChanged(s,pos,other);
            data.setDirty();
        }
    }
}
