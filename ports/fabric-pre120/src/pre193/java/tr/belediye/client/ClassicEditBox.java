package tr.belediye.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

final class ClassicEditBox extends EditBox {
    private Component hint;
    ClassicEditBox(Font font,int x,int y,int width,int height,Component label) {
        super(font,x,y,width,height,label);
    }
    void setY(int value) { y=value; }
    void setHint(Component text) { hint=text; }
    @Override public void renderButton(PoseStack pose,int mx,int my,float partial) {
        setSuggestion(hint!=null && getValue().isEmpty() ? hint.getString() : null);
        super.renderButton(pose,mx,my,partial);
    }
}
