package tr.belediye.client;

import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.VillagerRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import tr.belediye.core.ResidentOutfit;
import tr.belediye.core.WorkerEquipment;

/** Extract only rendering data. Never retain a villager or its world between frames. */
public record WorkerVisual(int appearance,String role, boolean working, float swing, ItemStack tool, boolean left,
                           ItemStackRenderState renderTool, ResourceLocation skin) {
    private static final WeakHashMap<VillagerRenderState,WorkerVisual> STATES = new WeakHashMap<>();
    public static WorkerVisual at(VillagerRenderState state) {return STATES.get(state);}
    public static void update(Villager actor, VillagerRenderState state, float partial, ResourceLocation skin) {
        boolean active = !actor.isBaby() && WorkerEquipment.hasWorkPose(actor);
        var previous=STATES.get(state);
        var renderTool=previous==null ? new ItemStackRenderState() : previous.renderTool();
        var tool=active ? WorkerEquipment.displayedTool(actor).copy() : ItemStack.EMPTY;
        boolean left=actor.getMainArm()==HumanoidArm.LEFT;
        if (tool.isEmpty()) renderTool.clear();
        else Minecraft.getInstance().getItemModelResolver().updateForLiving(renderTool,tool,
                left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND,left,actor);
        STATES.put(state,new WorkerVisual(((ResidentOutfit)actor).belediye$appearance(),((ResidentOutfit)actor).belediye$outfit(),active,
                active ? WorkerEquipment.swingPhase(actor,partial) : 0,tool,left,renderTool,skin));
    }
}
