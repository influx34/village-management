package tr.belediye.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.network.chat.Component;
import tr.belediye.VillageSign;
import tr.belediye.VillageSignEntity;
import tr.belediye.VillageText;

public final class VillageSignRenderer implements BlockEntityRenderer<VillageSignEntity> {
    private final Font font;
    public VillageSignRenderer(BlockEntityRendererProvider.Context ctx){font=ctx.getFont();}
    @Override public void render(VillageSignEntity entity,float partial,PoseStack pose,MultiBufferSource buffers,int light,int overlay){
        var info=entity.info();
        var facing=entity.getBlockState().getValue(VillageSign.FACING);
        pose.pushPose();
        pose.translate(.5,0,.5);
        pose.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
        if(info.tier()==0){
            line(pose,buffers,light,VillageText.key("sign.no_desk"),18,0xffedd4a2,.19f);
        }else{
            line(pose,buffers,light,info.name().isEmpty()?VillageText.key("sign.unnamed"):Component.literal(info.name()),21.9f,0xfffff1c5,.355f);
            line(pose,buffers,light,VillageText.key("town.tier"+info.tier()),17.95f,0xffffca62,.255f);
            line(pose,buffers,light,VillageText.key("sign.population",info.population()),14.7f,0xffc2f5d6,.235f);
        }
        pose.popPose();
    }
    private void line(PoseStack pose,MultiBufferSource buffers,int light,Component message,float y,int color,float size){
        int width=font.width(message);
        float scale=Math.min(size,16.6f/Math.max(1,width))/16f;
        pose.pushPose();
        pose.translate(0,y/16f,3.58/16.);
        pose.scale(scale,-scale,scale);
        font.drawInBatch(message,-width/2f,-4,color,false,pose.last().pose(),buffers,Font.DisplayMode.NORMAL,0,light);
        pose.popPose();
    }
}
