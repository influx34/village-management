package tr.belediye.client;

import static tr.belediye.client.VillageLabels.tr;

import com.google.gson.JsonObject;
import java.util.function.IntConsumer;
import net.minecraft.client.gui.GuiGraphics;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;
import tr.belediye.core.VillageCatalog.Offer;

/** A modal list so scrolling through quantities never turns the product catalogue page. */
final class OrderQuantityScreen extends Screen {
    private static final int W=72, ROW=17;
    private final BelediyeScreen parent;
    private final int step,size,anchorX,anchorY,current;
    private final IntConsumer select;
    private int left,top,first,visible,cursor;
    private boolean dragging;

    OrderQuantityScreen(BelediyeScreen parent,Offer offer,int current,int x,int y,IntConsumer select) {
        super(Component.literal(tr("ui.order_quantity")));
        this.parent=parent;
        step=offer.quantityStep();
        size=Math.min(64,offer.count())/step;
        this.current=current;
        this.anchorX=x;this.anchorY=y;this.select=select;
        cursor=current/step-1;
        first=cursor;
    }

    @Override protected void init() {
        if(parent.width!=width || parent.height!=height) parent.resize(minecraft,width,height);
        left=Mth.clamp(anchorX,2,width-W-2);
        int below=Math.max(0,(height-anchorY-22)/ROW);
        int above=Math.max(0,(anchorY-4)/ROW);
        boolean downward=below>=Math.min(7,size) || below>=above;
        visible=Math.max(1,Math.min(Math.min(size,7),downward?below:above));
        top=Mth.clamp(downward?anchorY+19:anchorY-visible*ROW-2,1,Math.max(1,height-visible*ROW-3));
        first=Mth.clamp(first,0,size-visible);
        for(int i=0;i<visible;i++) {
            int index=first+i;
            int value=(index+1)*step;
            var b=new DeskSkin.Key(left+1,top+1+i*ROW,size>visible?W-9:W-2,ROW,
                    Integer.toString(value),()->choose(value),false);
            addRenderableWidget(b);
            if(index==cursor) setFocused(b);
        }
    }
    private void choose(int value) {
        minecraft.setScreen(parent);
        select.accept(value);
    }
    boolean accepts(JsonObject next) {return parent.isSameContext(next);}
    void update(JsonObject next) {
        if(next.has("interactionEnded")) minecraft.setScreen(null);
        else parent.update(next);
    }
    private void scrollTo(int index) {
        int next=Mth.clamp(index,0,size-visible);
        if(first==next) return;
        first=next;
        cursor=Mth.clamp(cursor,first,first+visible-1);
        rebuildWidgets();
    }
    @Override public boolean mouseScrolled(double x,double y,double delta) {
        if(delta!=0) scrollTo(first+(delta<0?1:-1)*Math.max(1,(int)Math.round(Math.abs(delta))));
        return true;
    }
    private void dragBar(double y) {
        int track=visible*ROW;
        int thumb=Math.max(9,track*visible/size);
        scrollTo((int)Math.round((size-visible)*(y-top-1-thumb/2.0)/Math.max(1,track-thumb)));
    }
    @Override public boolean mouseClicked(double x,double y,int button) {
        if(x<left || x>=left+W || y<top || y>=top+visible*ROW+2) {onClose();return true;}
        if(button==0 && x>=left+W-8 && size>visible) {dragging=true;dragBar(y);return true;}
        return super.mouseClicked(x,y,button);
    }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy) {
        if(dragging && button==0){dragBar(y);return true;}
        return super.mouseDragged(x,y,button,dx,dy);
    }
    @Override public boolean mouseReleased(double x,double y,int button) {
        dragging=false;
        if(button==0&&getFocused() instanceof DeskSkin.Tile tile){
            setDragging(false);tile.onRelease(x,y);return true;
        }
        return super.mouseReleased(x,y,button);
    }
    @Override public boolean keyPressed(int key,int scan,int mods) {
        int dest=switch(key) {
            case GLFW.GLFW_KEY_DOWN -> cursor+1;
            case GLFW.GLFW_KEY_UP -> cursor-1;
            case GLFW.GLFW_KEY_PAGE_DOWN -> cursor+visible;
            case GLFW.GLFW_KEY_PAGE_UP -> cursor-visible;
            case GLFW.GLFW_KEY_HOME -> 0;
            case GLFW.GLFW_KEY_END -> size-1;
            default -> -1;
        };
        if(dest>=0 || key==GLFW.GLFW_KEY_UP || key==GLFW.GLFW_KEY_PAGE_UP) {
            cursor=Mth.clamp(dest,0,size-1);
            first=Mth.clamp(first,Math.max(0,cursor-visible+1),Math.min(cursor,size-visible));
            rebuildWidgets();return true;
        }
        return super.keyPressed(key,scan,mods);
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){minecraft.setScreen(parent);}
    @Override public void render(GuiGraphics g,int mx,int my,float delta) {
        parent.render(g,-1000,-1000,delta);
        g.pose().pushPose();
        g.pose().translate(0,0,450);
        int bottom=top+visible*ROW+2;
        g.fill(left,top,left+W,bottom,0xffd9cdb3);
        g.renderOutline(left,top,W,bottom-top,0xff63533d);
        if(size>visible) {
            int track=visible*ROW, thumb=Math.max(9,track*visible/size);
            int y=top+1+(track-thumb)*first/(size-visible);
            g.fill(left+W-6,y,left+W-2,y+thumb,0xff546e57);
        }
        super.render(g,mx,my,delta);
        int chosen=current/step-1-first;
        if(chosen>=0 && chosen<visible) g.fill(left+2,top+2+chosen*ROW,left+4,top+(chosen+1)*ROW,0xff87c187);
        g.pose().popPose();
    }
}
