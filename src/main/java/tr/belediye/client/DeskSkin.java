package tr.belediye.client;

import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.Util;

final class DeskSkin {
    static final int INK=0xff342a1e,GREEN=0xff254a3c,MUTED=0xff715e43,GOLD=0xffce9f56,
            IVORY=0xfffff6db,PALE=0xffd4e8d2,BRIGHT=0xffffd478;
    static String fit(Font f,String text,int w){
        return f.width(text)<=w?text:f.plainSubstrByWidth(text,Math.max(1,w-f.width("…")))+"…";
    }
    static void frame(GuiGraphics g,int x,int y,int w,int h,int cap,int foot){
        int r=x+w,b=y+h;
        g.fill(x+3,y+4,r+4,b+5,0x720d211a);
        g.fill(x-1,y-1,r+1,b+1,0xff142f25);
        g.fill(x,y,r,b,0xfff1e5c8);
        for(int j=y+cap+6;j<b-foot;j+=13)
            for(int i=x+7;i<r-1;i+=13)g.fill(i,j,i+1,j+1,0xffe9dbbc);
        g.fill(x,y,r,y+cap,GREEN);
        g.fill(x+1,y+1,r-1,y+2,0xff416552);
        g.fill(x,y+cap-2,r,y+cap,GOLD);
        if(foot>0){
            g.fill(x,b-foot,r,b,0xffe9d7af);
            g.fill(x,b-foot,r,b-foot+1,0xffbc9c65);
        }
        g.renderOutline(x,y,w,h,GOLD);
    }
    static void plate(GuiGraphics g,int x,int y,int w,int h,boolean green,boolean hover,boolean pressed,boolean enabled){
        int r=x+w,b=y+h;
        if(!pressed)g.fill(x+1,y+2,r+1,b+2,green?0x660d2119:0x59835623);
        g.fill(x,y,r,b,green?(pressed?0xff204437:hover?0xff38674f:0xff305846):enabled?IVORY:0xffe9dfca);
        g.renderOutline(x,y,w,h,hover?0xffebb553:green?0xff142e25:0xffa38656);
        int shine=green?0xff527d64:0xfffffbed;
        int shade=green?0xff244438:0xffecdbb3;
        g.fill(x+1,y+1,r-1,y+2,pressed?shade:shine);
        g.fill(x+1,b-2,r-1,b-1,pressed?shine:shade);
    }
    static void avatar(GuiGraphics g,JsonObject r,int x,int y,int size){
        boolean dead=r.has("death");
        g.fill(x,y,x+size,y+size,dead?0xffd4cdbd:0xfff3deb2);
        g.renderOutline(x,y,size,size,dead?0xffa39c87:0xffcfac71);
        if(r.has("model")){
            String role=FamilyGraph.flag(r,"baby")?"none":FamilyGraph.str(r,"roleId");
            FamilyModel.portrait(g,r.get("model").getAsInt(),role,dead,x+1,y+1,size-2,size-2);
        }else {
            var f=Minecraft.getInstance().font;
            if(dead){
                int a=x+size/2,b=y+size/2;
                g.fill(a-4,b-5,a+4,b+6,0xff756e60);
                g.fill(a-5,b-4,a+5,b+6,0xff918c7f);
                g.fill(a-3,b-2,a+3,b-1,0xffefe5d1);
                g.fill(a-2,b,a+2,b+1,0xffefe5d1);
                g.fill(a-7,b+5,a+7,b+7,0xff746c5e);
            }else g.drawString(f,"?",x+(size-f.width("?"))/2,y+size/2-4,MUTED,false);
        }
    }
    abstract static class Tile extends Button {
        private long until;
        private boolean held;
        Tile(int x,int y,int w,int h,Component text,OnPress action){
            super(x,y,w,h,text,action,DEFAULT_NARRATION);
        }
        @Override public void onClick(double x,double y){
            held=true;until=Util.getMillis()+75;
        }
        void cancel(){held=false;until=0;}
        @Override public void onRelease(double x,double y){
            boolean apply=held&&active&&visible&&isMouseOver(x,y);
            held=false;
            if(apply)super.onClick(x,y);
        }
        boolean pressed(){return active&&(Util.getMillis()<until||held&&isHovered());}
        int offset(){return pressed()?1:0;}
    }
    static final class Key extends Tile {
        private final boolean primary;
        Key(int x,int y,int w,int h,String text,Runnable action,boolean primary){
            super(x,y,w,h,Component.literal(text),b->action.run());
            this.primary=primary;
        }
        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float delta){
            int x=getX(),y=getY()+offset(),w=getWidth(),h=getHeight();
            boolean hot=active&&isHoveredOrFocused(),green=active&&(primary||hot);
            plate(g,x,y,w,h,green,hot,pressed(),active);
            Font f=Minecraft.getInstance().font;
            String s=fit(f,getMessage().getString(),w-4);
            g.drawString(f,s,x+(w-f.width(s))/2,y+(h-8)/2,green?hot?BRIGHT:IVORY:active?INK:MUTED,false);
        }
    }
}
