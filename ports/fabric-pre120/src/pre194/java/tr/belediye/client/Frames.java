package tr.belediye.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.GuiComponent;

final class Frames {
    private Frames() {}
    static void outline(PoseStack stack,int x,int y,int width,int height,int color) {
        GuiComponent.fill(stack,x,y,x+width,y+1,color);
        GuiComponent.fill(stack,x,y+height-1,x+width,y+height,color);
        GuiComponent.fill(stack,x,y+1,x+1,y+height-1,color);
        GuiComponent.fill(stack,x+width-1,y+1,x+width,y+height-1,color);
    }
}
