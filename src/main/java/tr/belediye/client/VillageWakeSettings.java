package tr.belediye.client;

import com.google.gson.JsonObject;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import static tr.belediye.client.VillageLabels.tr;

/** World settings live outside the desk. Only the server can confirm a change. */
public final class VillageWakeSettings extends Screen {
    private final Screen parent;
    private final boolean available;
    private JsonObject snapshot;
    private int page;
    private boolean waiting;
    public VillageWakeSettings(Screen parent,boolean available) {
        super(Component.translatable("belediye.settings.title"));
        this.parent=parent;
        this.available=available;
    }
    @Override public void onClose(){minecraft.setScreen(parent);}
    @Override public boolean isPauseScreen(){return !waiting;}
    private int pageRows(){return Math.max(1,(height-115)/28);}
    private int radius(){return Math.min(202,width/2-8);}

    @Override protected void init() {
        if(available && snapshot==null && !waiting)request("","");
        else rebuild();
    }
    private void request(String hall,String value) {
        waiting=true;
        rebuild();
        BelediyeClient.send("settings",hall,value);
    }
    void receive(JsonObject data) {
        snapshot=data;
        waiting=false;
        rebuild();
    }
    private void rebuild(){
        clearWidgets();
        int center=width/2;
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE,b->onClose())
                .bounds(center-50,height-27,100,20).build());
        if(snapshot==null)return;
        var rows=snapshot.getAsJsonArray("settings");
        int size=pageRows(),count=rows.size();
        page=Math.min(page,Math.max(0,(count-1)/size));
        if(count>size){
            addRenderableWidget(Button.builder(Component.literal("<"),b->{page--;rebuild();})
                    .bounds(center-80,height-27,24,20).build()).active=page>0&&!waiting;
            addRenderableWidget(Button.builder(Component.literal(">"),b->{page++;rebuild();})
                    .bounds(center+56,height-27,24,20).build()).active=(page+1)*size<count&&!waiting;
        }
        for(int i=0;i<size && page*size+i<count;i++){
            var row=rows.get(page*size+i).getAsJsonObject();
            boolean enabled=row.get("aging").getAsBoolean();
            String id=row.get("id").getAsString();
            var label=Component.literal(tr(enabled?"town.enabled":"town.disabled"));
            addRenderableWidget(Button.builder(label,b->request(id,enabled?"off":"on"))
                    .bounds(center+radius()-125,54+28*i,119,20).build()).active=!waiting && snapshot.get("allowed").getAsBoolean();
        }
    }
    @Override public void render(GuiGraphics g,int mx,int my,float dt){
        renderBackground(g);
        int x=width/2,r=radius();
        g.fill(x-r,10,x+r,33,0xff25493e);
        g.drawCenteredString(font,title,x,17,0xffffefcb);
        g.drawCenteredString(font,tr("settings.world"),x,39,0xfff0d6a0);
        if(!available){
            var lines=font.split(Component.translatable(minecraft.level==null ?
                    "belediye.settings.join_world":"belediye.settings.unavailable"),2*r-24);
            int y=Math.max(61,(height-lines.size()*12)/2);
            for(var line:lines){g.drawCenteredString(font,line,x,y,0xfff1e7d5);y+=12;}
            super.render(g,mx,my,dt);
            return;
        }
        String note="settings.wait";
        if(snapshot!=null) {
            var rows=snapshot.getAsJsonArray("settings");
            note=!snapshot.get("allowed").getAsBoolean()?"town.admin":rows.isEmpty()?"settings.empty":
                    waiting?"settings.saving":"settings.hint";
            for(int i=0;i<pageRows() && page*pageRows()+i<rows.size();i++){
                var row=rows.get(page*pageRows()+i).getAsJsonObject();
                int y=52+i*28;
                g.fill(x-r,y,x+r,y+24,0xffeaddbf);
                g.fill(x-r,y,x-r+3,y+24,row.get("aging").getAsBoolean()?0xff4f985d:0xff967855);
                String pos=row.get("position").getAsString();
                String dim=row.get("dimension").getAsString();
                String name=switch(dim) {
                    case "overworld","the_nether","the_end" -> tr("settings."+dim);
                    default -> dim;
                }+" · "+pos;
                if(font.width(name)>2*r-140)name=pos;
                g.drawString(font,font.plainSubstrByWidth(name,2*r-140),x-r+8,y+8,0xff352d21,false);
            }
        }
        g.drawCenteredString(font,tr(note),x,height-47,0xfff1e7d5);
        super.render(g,mx,my,dt);
    }
}
