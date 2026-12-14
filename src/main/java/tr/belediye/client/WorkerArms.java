package tr.belediye.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.VillagerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ShearsItem;
import tr.belediye.core.ResidentOutfit;
import tr.belediye.core.WorkerEquipment;

/** The working arms are drawn by the item layer, independently of resource-pack villager meshes. */
public final class WorkerArms {
    private static final ModelPart RIGHT=bake(false), LEFT=bake(true);
    private WorkerArms() {}

    public static boolean working(Entity entity) {
        return entity instanceof Villager v && !v.isBaby() && WorkerEquipment.hasWorkPose(v);
    }
    private static ModelPart bake(boolean mirror) {
        var parts=new MeshDefinition().getRoot();
        // Vanilla villager textures are 64x64. These are the sleeve and bare-hand UV islands.
        parts.addOrReplaceChild("upper",CubeListBuilder.create().mirror(mirror).texOffs(44,22)
                .addBox(-2,-2,-2,4,7,4),PartPose.ZERO);
        parts.addOrReplaceChild("sleeve",CubeListBuilder.create().mirror(mirror).texOffs(44,22)
                .addBox(-2,-2,-2,4,7,4,new CubeDeformation(.06f)),PartPose.ZERO);
        parts.addOrReplaceChild("cuff",CubeListBuilder.create().mirror(mirror).texOffs(44,22)
                .addBox(-2,-.3f,-2,4,2.5f,4,new CubeDeformation(.07f)),PartPose.ZERO);
        parts.addOrReplaceChild("hand",CubeListBuilder.create().mirror(mirror).texOffs(40,38)
                .addBox(-2,2,-2,4,4,4),PartPose.ZERO);
        return parts.bake(64,64);
    }

    public static void render(VillagerModel<?> model,Villager v,ItemInHandRenderer items,ItemStack tool,
                              PoseStack pose,MultiBufferSource buffers,int light,float partial,float pitch,float walk,float speed) {
        ResourceLocation skin=Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(v).getTextureLocation(v);
        ResourceLocation sleeve=JobRobe.forRole(((ResidentOutfit)v).belediye$outfit(),JobRobe.ORIGINAL);
        int overlay=LivingEntityRenderer.getOverlayCoords(v,0);
        boolean dominantLeft=v.getMainArm()==HumanoidArm.LEFT;
        float phase=WorkerEquipment.swingPhase(v,partial);
        // The raised stance winds into the cut, then settles back to ready.
        float impact=phase<.55f ? phase/.55f : (1-phase)/.45f;
        impact=Mth.clamp(impact,0,1);
        impact=impact*impact*(3-2*impact);
        pose.pushPose();
        model.root().translateAndRotate(pose);
        if(model.root().hasChild("body")) {
            ModelPart body=model.root().getChild("body");
            body.translateAndRotate(pose);
            PartPose rest=body.getInitialPose();
            pose.translate(-rest.x/16f,-rest.y/16f,-rest.z/16f);
        }
        for(HumanoidArm side:HumanoidArm.values()) {
            boolean left=side==HumanoidArm.LEFT, active=left==dominantLeft;
            float sign=left?1:-1;
            float shoulder,elbow;
            float wristRoll=0;
            if(!active) {
                shoulder=-12+5*Mth.cos(walk)*Mth.clamp(speed,0,1)-8*impact;
                elbow=-14-8*impact;
            } else if(tool.is(ItemTags.AXES)||tool.is(ItemTags.PICKAXES)) {
                shoulder=-105+84*impact;
                elbow=-35+22*impact;
            } else if(tool.is(ItemTags.HOES) || tool.is(ItemTags.SHOVELS) || tool.getItem() instanceof net.minecraft.world.item.ShovelItem) {
                shoulder=-70+48*impact;
                elbow=-29+18*impact;
            } else if(tool.getItem() instanceof FishingRodItem) {
                shoulder=-48-33*impact;
                elbow=-30+23*impact;
            } else if(tool.getItem() instanceof BucketItem) {
                shoulder=-16-27*impact;
                elbow=-23+14*impact;
                wristRoll=sign*impact*(tool.is(Items.WATER_BUCKET)?52:18);
            } else if(tool.getItem() instanceof ShearsItem) {
                shoulder=-28-32*impact;
                elbow=-34+24*impact;
                wristRoll=-sign*12*impact;
            } else {
                shoulder=-31-28*impact;
                elbow=-33+15*impact;
            }
            var limb=left?LEFT:RIGHT;
            pose.pushPose();
            pose.translate(sign*6/16f,2/16f,0);
            pose.mulPose(Axis.ZP.rotationDegrees(-sign*(active?10+4*impact:5)));
            // A raised tool passes beside the cheek, then comes inward toward its target.
            pose.mulPose(Axis.YP.rotationDegrees(active?-sign*(26-16*impact):0));
            pose.mulPose(Axis.XP.rotationDegrees(shoulder+(active?Mth.clamp(pitch,-55,55)*.15f:0)));
            if(!v.isInvisible()) {
                draw(limb.getChild("upper"),pose,buffers,skin,light,overlay);
                draw(limb.getChild("sleeve"),pose,buffers,sleeve,light,overlay);
            }
            pose.translate(0,4.5f/16,0);
            pose.mulPose(Axis.XP.rotationDegrees(elbow));
            if(!v.isInvisible()) {
                draw(limb.getChild("cuff"),pose,buffers,sleeve,light,overlay);
            }
            if(wristRoll!=0) {
                // The hand and its item turn together where the skin meets the cuff.
                pose.translate(0,2f/16,0);
                pose.mulPose(Axis.ZP.rotationDegrees(wristRoll));
                pose.translate(0,-2f/16,0);
            }
            if(!v.isInvisible()) {
                draw(limb.getChild("hand"),pose,buffers,skin,light,overlay);
            }
            if(active && !tool.isEmpty()) {
                // Pivot the third-person item inside the palm, using the same elbow and shoulder transform.
                pose.translate(0,4.5f/16,-1/16f);
                pose.mulPose(Axis.XP.rotationDegrees(-90));
                pose.mulPose(Axis.YP.rotationDegrees(180));
                items.renderItem(v,tool,left?ItemDisplayContext.THIRD_PERSON_LEFT_HAND:ItemDisplayContext.THIRD_PERSON_RIGHT_HAND,
                        left,pose,buffers,light);
            }
            pose.popPose();
        }
        pose.popPose();
    }
    private static void draw(ModelPart part,PoseStack pose,MultiBufferSource buffers,ResourceLocation texture,int light,int overlay) {
        part.render(pose,buffers.getBuffer(RenderType.entityCutoutNoCull(texture)),light,overlay);
    }
}
