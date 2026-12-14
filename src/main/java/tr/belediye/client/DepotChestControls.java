package tr.belediye.client;

import static tr.belediye.client.VillageLabels.tr;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.network.chat.Component;
import tr.belediye.Belediye;

/** The vanilla chest menu stays open while the mayor picks a worker. */
final class DepotChestControls {
    private record Worker(UUID id,String name,boolean selected) {}
    private static final List<Button> added=new ArrayList<>();
    private static ContainerScreen current;
    private static UUID assigned;
    private static boolean canRelease, picking;
    private static String assignedName="",assignedProfession="";
    private static int page;
    private static List<Worker> workers=List.of();
    private DepotChestControls() {}

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(Belediye.id("seek_depot"),(client,handler,buf,sender) ->
                client.execute(() -> {if (client.screen instanceof BelediyeScreen) client.setScreen(null);}));
        ClientPlayNetworking.registerGlobalReceiver(Belediye.id("chest_staff"),(client,handler,buf,sender) -> {
            int id=buf.readVarInt();
            if (!buf.readBoolean()) {
                client.execute(() -> {
                    if (!(client.screen instanceof ContainerScreen screen) || screen.getMenu().containerId!=id) return;
                    if (screen==current) Screens.getButtons(screen).removeAll(added);
                    added.clear(); current=null; workers=List.of(); picking=false;
                });
                return;
            }
            UUID owner=buf.readBoolean()?buf.readUUID():null;
            String name=owner==null?"":buf.readUtf();
            boolean allowed=owner!=null && buf.readBoolean();
            int size=buf.readVarInt();
            List<Worker> candidates=new ArrayList<>();
            for (int i=0;i<size;i++) candidates.add(new Worker(buf.readUUID(),buf.readUtf(),buf.readBoolean()));
            String profession=owner!=null && buf.isReadable()?buf.readUtf():"";
            client.execute(() -> {
                if (!(client.screen instanceof ContainerScreen screen) || screen.getMenu().containerId!=id) return;
                if (current!=screen) added.clear();
                current=screen; assigned=owner; canRelease=allowed; assignedName=name; assignedProfession=VillageLabels.message(profession);
                workers=candidates.stream().map(w->new Worker(w.id(), VillageLabels.worker(w.name()), w.selected())).toList();
                page=0; picking=false;
                rebuild(screen);
            });
        });
        ScreenEvents.AFTER_INIT.register((client,screen,width,height) -> {
            if (screen==current) rebuild(current);
            else {current=null; added.clear();}
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler,client) -> {current=null;workers=List.of();added.clear();});
    }
    private static void rebuild(ContainerScreen screen) {
        var buttons=Screens.getButtons(screen);
        buttons.removeAll(added); added.clear();
        int x=screen.width/2+89, width=Math.min(130,screen.width-x-2);
        if (width<64) {width=68; x=screen.width-width-1;}
        int y=Math.max(3,screen.height/2-66);
        if (assigned!=null) {
            var font=Minecraft.getInstance().font;
            String label=assignedProfession.isEmpty()?assignedName:assignedName+" · "+assignedProfession;
            String hint=tr("ui.owner")+label;
            if (!assignedProfession.isEmpty() && font.width(label)>width-6) {
                add(screen,x,y,width,font.plainSubstrByWidth(assignedName,width-6),hint,() -> {});
                y+=20;
                label=assignedProfession;
            }
            add(screen,x,y,width,font.plainSubstrByWidth(label,width-6),hint,() -> {});
            if (canRelease) add(screen,x,y+20,width,tr("ui.unassign"),tr("ui.keep"),() -> {
                var buf=PacketByteBufs.create();
                buf.writeVarInt(screen.getMenu().containerId);
                buf.writeUUID(assigned);
                ClientPlayNetworking.send(Belediye.id("release_depot"),buf);
            });
            return;
        }
        if (!picking) {
            add(screen,x,y,width,tr("ui.assign_villager"),workers.isEmpty()?tr("ui.register_first"):tr("ui.reserve_chest"),() -> {
                for (Worker worker:workers) if (worker.selected) {send(screen,worker); return;}
                if (!workers.isEmpty()) {picking=true;rebuild(screen);}
            }).active=!workers.isEmpty();
            return;
        }
        int perPage=Math.max(1,Math.min(5,(screen.height-y-30)/20));
        int first=page*perPage;
        for (int i=first;i<Math.min(workers.size(),first+perPage);i++) {
            Worker worker=workers.get(i);
            String shortName=Minecraft.getInstance().font.plainSubstrByWidth(worker.name,width-7);
            add(screen,x,y,width,shortName,worker.name,() -> send(screen,worker)); y+=20;
        }
        if (workers.size()>perPage) {
            int half=width/2;
            add(screen,x,y,half,"‹",tr("ui.previous"),() -> {page--;rebuild(screen);}).active=page>0;
            add(screen,x+half,y,width-half,"›",tr("ui.next"),() -> {page++;rebuild(screen);}).active=first+perPage<workers.size();
            y+=20;
        }
        add(screen,x,y,width,tr("ui.cancel"),tr("ui.close_pick"),() -> {picking=false;rebuild(screen);});
    }
    private static Button add(ContainerScreen screen,int x,int y,int width,String label,String hint,Runnable action) {
        Button button=Button.builder(Component.literal(label),ignored -> action.run()).bounds(x,y,width,19)
                .tooltip(Tooltip.create(Component.literal(hint))).build();
        Screens.getButtons(screen).add(button); added.add(button); return button;
    }
    private static void send(ContainerScreen screen,Worker worker) {
        var buf=PacketByteBufs.create();buf.writeVarInt(screen.getMenu().containerId);buf.writeUUID(worker.id);
        ClientPlayNetworking.send(Belediye.id("assign_depot"),buf);
    }
}
