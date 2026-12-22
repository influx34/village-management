package tr.belediye.client;

import java.lang.reflect.Method;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.npc.Villager;
import tr.belediye.VillageText;
import tr.belediye.core.ResidentOutfit;

/** Jade is optional. Resolve its two public API calls once per accessor type. */
public final class JadeGrowth {
    private JadeGrowth() {}
    private record Api(Method entity,Method add) {}
    private static final ClassValue<Api> API=new ClassValue<>() {
        @Override protected Api computeValue(Class<?> type) {
            for(String prefix:new String[]{"snownee.jade.api.","mcp.mobius.waila.api."}) {
                try {
                    var accessor=Class.forName(prefix+"EntityAccessor");
                    if(accessor.isAssignableFrom(type))return new Api(accessor.getMethod("getEntity"),
                            Class.forName(prefix+"ITooltip").getMethod("add",Component.class));
                } catch(ReflectiveOperationException | LinkageError ignored) {}
            }
            return new Api(null,null);
        }
    };
    public static boolean append(Object tooltip,Object accessor) {
        var api=API.get(accessor.getClass());
        if(api.entity==null)return false;
        try {
            if(!(api.entity.invoke(accessor) instanceof Villager villager))return false;
            int days=((ResidentOutfit)villager).belediye$growthDays();
            if(days<0)return false;
            // The calendar has authority. Ignore any cached GrowingTime at adulthood.
            if(days>0 && villager.isBaby())
                api.add.invoke(tooltip,VillageText.key("jade.growth",days));
            return true;
        } catch(ReflectiveOperationException ignored) {return false;}
    }
}
