package tr.belediye.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Button and hover text used before the vanilla Button builder and Tooltip class. */
class ClassicButton extends Button {
    private Component tooltip;
    private int delay;
    private long hoverStart;

    ClassicButton(int x,int y,int w,int h,Component label,OnPress press) {
        super(x,y,w,h,label,press);
    }
    ClassicButton(int x,int y,int w,int h,Component label) {
        this(x,y,w,h,label,ignored -> {});
    }

    int getX() { return x; }
    int getY() { return y; }
    void setTooltip(Component value) { tooltip=value; }
    void setTooltipDelay(int ms) { delay=ms; }
    @Override public void render(PoseStack pose,int mx,int my,float partial) {
        super.render(pose,mx,my,partial);
        if (!visible || !isHoveredOrFocused() || tooltip==null) {
            hoverStart=0;
            return;
        }
        long now=Util.getMillis();
        if (hoverStart==0) hoverStart=now;
        var mc=Minecraft.getInstance();
        if (now-hoverStart >= delay && mc.screen!=null) {
            int wrap=Math.max(64,Math.min(300,mc.screen.width-30));
            mc.screen.renderTooltip(pose,mc.font.split(tooltip,wrap),mx,my);
        }
    }
    static Builder builder(Component text,OnPress press) { return new Builder(text,press); }
    static final class Builder {
        private final Component text;
        private final OnPress press;
        private Component hint;
        private int x,y,width,height;
        Builder(Component text,OnPress press) {this.text=text;this.press=press;}
        Builder bounds(int x,int y,int w,int h) {this.x=x;this.y=y;width=w;height=h;return this;}
        Builder tooltip(Component value) {hint=value;return this;}
        ClassicButton build() {
            var button=new ClassicButton(x,y,width,height,text,press);
            button.setTooltip(hint);
            return button;
        }
    }
}
