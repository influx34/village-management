package tr.belediye.client;

import java.util.WeakHashMap;
import net.minecraft.client.renderer.entity.state.VillagerRenderState;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import tr.belediye.core.ResidentOutfit;
import tr.belediye.core.WorkerEquipment;

/** Extract only rendering data. Never retain a villager or its world between frames. */
public record WorkerVisual(int appearance,String role, boolean working, float swing, ItemStack tool, boolean left,
                           int seed, ResourceLocation skin) {
    private static final WeakHashMap<VillagerRenderState,WorkerVisual> STATES = new WeakHashMap<>();
    public static WorkerVisual at(VillagerRenderState state) {return STATES.get(state);}
    public static void update(Villager actor, VillagerRenderState state, float partial, ResourceLocation skin) {
        boolean active = !actor.isBaby() && WorkerEquipment.hasWorkPose(actor);
        STATES.put(state,new WorkerVisual(((ResidentOutfit)actor).belediye$appearance(),((ResidentOutfit)actor).belediye$outfit(),active,
                active ? WorkerEquipment.swingPhase(actor,partial) : 0,
                active ? WorkerEquipment.displayedTool(actor).copy() : ItemStack.EMPTY,
                actor.getMainArm()==HumanoidArm.LEFT,actor.getId(),skin));
    }
}
