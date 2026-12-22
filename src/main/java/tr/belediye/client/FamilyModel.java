package tr.belediye.client;

import java.io.InputStreamReader;
import java.util.*;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.VillagerModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.npc.Villager;
import tr.belediye.client.FamilyMesh.Box;
import tr.belediye.client.FamilyMesh.Face;
import tr.belediye.core.ResidentOutfit;

/** Local-space voxel meshes shared with the Blender preview. Positions measured in sixteenths. */
public final class FamilyModel {
    private static final List<Map<String,Part>> MODELS=load();
    // Only the torso changes with pregnancy. Cache each rigid piece across identical looks.
    private static final class Part {
        final List<Box> boxes;
        final Face[][] stages;
        Part(List<Box> boxes){
            this.boxes=List.copyOf(boxes);
            stages=new Face[boxes.stream().anyMatch(b->b.band()>=0)?10:1][];
            stages[0]=FamilyMesh.bake(boxes,0);
        }
        Face[] faces(int stage){
            int index=stages.length==1?0:stage;
            if(stages[index]==null)stages[index]=FamilyMesh.bake(boxes,index);
            return stages[index];
        }
    }
    private static final int[][] FACES={{0,1,3,2,0,0,-1},{4,6,7,5,0,0,1},{0,2,6,4,-1,0,0},{1,5,7,3,1,0,0},{2,3,7,6,0,-1,0},{0,4,5,1,0,1,0}};
    private static ResourceLocation white;
    private record Portrait(int model,int dye,boolean memorial){}
    private static final Map<Portrait,ResourceLocation> portraits=new HashMap<>();
    public static void portrait(net.minecraft.client.gui.GuiGraphics g,int index,int x,int y){
        portrait(g,index,"none",false,x,y,18,21);
    }
    static void portrait(net.minecraft.client.gui.GuiGraphics g,int index,String role,boolean memorial,int x,int y,int width,int height){
        if(index<0||index>=MODELS.size())return;
        var texture=portraits.computeIfAbsent(new Portrait(index,palette(role),memorial),k->{
            var t=new DynamicTexture(28,34,true);
            var shape=MODELS.get(k.model());
            // Orthographic front view of the same mesh and cloth palette used in the world.
            for(var group:List.of("body","arm-1","arm1","head")){
                var part=shape.get(group);
                if(part==null)continue;
                var boxes=new ArrayList<>(part.boxes);
                boxes.sort(Comparator.comparingDouble(Box::y).reversed());
                for(var b:boxes){
                    int rgb=b.dye()>0?k.dye():b.color();
                    float tone=b.dye()>0?b.dye():1;
                    int red=Math.min(255,(int)((rgb>>16)*tone)),green=Math.min(255,(int)((rgb>>8&255)*tone)),blue=Math.min(255,(int)((rgb&255)*tone));
                    if(k.memorial())red=green=blue=(red*3+green*6+blue)/10;
                    int pixel=0xff000000|(blue<<16)|(green<<8)|red;
                    for(int row=Math.max(0,Math.round((35-b.z()-b.h())*2));row<Math.min(34,Math.round((35-b.z())*2));row++)
                        for(int col=Math.max(0,Math.round((7+b.x())*2));col<Math.min(28,Math.round((7+b.x()+b.w())*2));col++)
                            t.getPixels().setPixelRGBA(col,row,pixel);
                }
            }
            t.upload();
            return Minecraft.getInstance().getTextureManager().register("belediye_face",t);
        });
        g.blit(texture,x,y,width,height,0,0,28,34,28,34);
    }
    private static List<Map<String,Part>> load(){
        var models=new ArrayList<Map<String,Part>>();
        var parts=new HashMap<List<Box>,Part>();
        try(var in=new InputStreamReader(Objects.requireNonNull(FamilyModel.class.getResourceAsStream("/assets/belediye/family_models.json")),java.nio.charset.StandardCharsets.UTF_8)){
            for(var shape:JsonParser.parseReader(in).getAsJsonArray()){
                Map<String,List<Box>> groups=new LinkedHashMap<>();
                for(var part:shape.getAsJsonArray()){
                    var a=part.getAsJsonArray();
                    String bone=a.get(0).getAsString(),c=a.get(1).getAsString();
                    int band=bone.startsWith("waist")?Integer.parseInt(bone.substring(5)):-1;
                    boolean cloth=c.startsWith("@");
                    groups.computeIfAbsent(band<0?bone:"body",k->new ArrayList<>()).add(new Box(
                        cloth?0:Integer.parseInt(c,16),cloth?Float.parseFloat(c.substring(1)):0,
                        a.get(2).getAsFloat(),a.get(3).getAsFloat(),a.get(4).getAsFloat(),
                        a.get(5).getAsFloat(),a.get(6).getAsFloat(),a.get(7).getAsFloat(),band));
                }
                var baked=new LinkedHashMap<String,Part>();
                groups.forEach((name,boxes)->baked.put(name,parts.computeIfAbsent(boxes,Part::new)));
                models.add(baked);
            }
        }catch(java.io.IOException e){throw new IllegalStateException(e);}
        if(models.size()!=ResidentOutfit.MODEL_COUNT || models.size()>ResidentOutfit.STAGE_STRIDE)
            throw new IllegalStateException("Unexpected family model count: "+models.size());
        return models;
    }
    private static ResourceLocation white(){
        if(white==null){
            var t=new DynamicTexture(1,1,false);
            t.getPixels().setPixelRGBA(0,0,-1);t.upload();
            white=Minecraft.getInstance().getTextureManager().register("belediye_family",t);
        }
        return white;
    }
    private static int palette(String role){
        return switch(role){
            case "fisherman" -> 0x457fb5;
            case "farmer" -> 0xb78a3a;
            case "miner" -> 0x394658;
            case "lumberjack" -> 0x96502b;
            case "merchant" -> 0x77a845;
            case "shepherd" -> 0xddd7c5;
            case "librarian" -> 0x7d51a2;
            default -> 0xc09767;
        };
    }
    public static boolean active(Villager v){
        int a=((ResidentOutfit)v).belediye$appearance();
        return a>=0 && a%ResidentOutfit.STAGE_STRIDE<MODELS.size() && a/ResidentOutfit.STAGE_STRIDE<=9;
    }
    public static void draw(Villager v,VillagerModel<?> model,PoseStack pose,MultiBufferSource buffers,int light,float walk,float speed,float age){
        if(v.isInvisible())return;
        var outfit=(ResidentOutfit)v;
        int a=outfit.belediye$appearance(),index=a%ResidentOutfit.STAGE_STRIDE,stage=a/ResidentOutfit.STAGE_STRIDE;
        var target=buffers.getBuffer(RenderType.entityCutoutNoCull(white()));
        boolean baby=ResidentOutfit.childModel(index);
        int dye=palette(baby?"none":outfit.belediye$outfit()),overlay=LivingEntityRenderer.getOverlayCoords(v,0);
        pose.pushPose();
        model.root().translateAndRotate(pose);
        pose.translate(0,1.5,0);
        float unit=(baby?1.53f:1f)/16;
        pose.scale(unit,unit,unit);
        for(var group:MODELS.get(index).entrySet()){
            String part=group.getKey();
            boolean head=part.equals("head"),arm=part.startsWith("arm");
            if(arm&&WorkerArms.working(v))continue;
            pose.pushPose();
            if(head){
                pose.translate(0,baby?-12:-21,0);
                var h=model.getHead();
                pose.mulPose(Axis.YP.rotation(h.yRot));pose.mulPose(Axis.XP.rotation(h.xRot));
                pose.mulPose(Axis.ZP.rotation(h.zRot));
                if(baby)pose.scale(.77f,.77f,.77f);
                pose.translate(0,21,0);
            }else{
                if(baby)pose.scale(.64f,.58f,.64f);
                if(!part.equals("body")){
                    int side=part.endsWith("-1")?-1:1;
                    float pivot=arm?19:9;
                    float swing=(float)Math.cos(walk*.6662f)*speed*side*(arm?-.95f:1.32f);
                    if(arm)swing-=.04f+.03f*(float)Math.sin(age*.09f);
                    pose.translate(0,-pivot,0);pose.mulPose(Axis.XP.rotation(swing));pose.translate(0,pivot,0);
                }
            }
            for(var face:group.getValue().faces(stage))emit(face,pose.last(),target,dye,light,overlay);
            pose.popPose();
        }
        pose.popPose();
    }
    private static void emit(Face f,PoseStack.Pose p,VertexConsumer out,int dye,int light,int overlay){
        int c=f.dye()>0?dye:f.color();
        float factor=f.dye()>0?f.dye():1;
        int r=Math.min(255,(int)((c>>16)*factor)),g=Math.min(255,(int)((c>>8&255)*factor)),blue=Math.min(255,(int)((c&255)*factor));
        int[] face=FACES[f.side()];
        for(int i=0;i<4;i++){
            int j=face[i];
            out.vertex(p.pose(),(j&1)==0?f.left():f.right(),(j&2)==0?-f.bottom():-f.top(),(j&4)==0?f.front():f.back())
                .color(r,g,blue,255).uv(.5f,.5f).overlayCoords(overlay).uv2(light)
                .normal(p.normal(),face[4],face[5],face[6]).endVertex();
        }
    }
}
