package tr.belediye.compat;

import java.lang.reflect.Method;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import tr.belediye.VillageText;
import tr.belediye.core.ResidentOutfit;
import tr.belediye.core.VillageCatalog;

/** Resolve only public optional APIs and only when their handler actually runs. */
public final class OptionalHooks {
    private OptionalHooks() {}
    public static final String KEY="BelediyeDepotWorkerId";
    private static final String CARRY="tschipp.carryon.common.carry.";
    private static final ClassValue<Method> CONTENT=new ClassValue<>() {
        protected Method computeValue(Class<?> type) {
            try {return type.getMethod("getContentNbt");}
            catch(ReflectiveOperationException e){throw new IllegalStateException(e);}
        }
    };
    public static CompoundTag content(Object data) {
        try {return data==null?null:(CompoundTag)CONTENT.get(data.getClass()).invoke(data);}
        catch(ReflectiveOperationException e){throw new IllegalStateException(e);}
    }
    public static UUID owner(Player player) {
        try {
            var method=Class.forName(CARRY+"CarryOnDataManager").getMethod("getCarryData",Player.class);
            var tag=content(method.invoke(null,player));
            return decode(tag);
        } catch(ReflectiveOperationException e){throw new IllegalStateException(e);}
    }
    public static UUID decode(CompoundTag tag) {
        if(tag==null)return null;
        Object raw=tag.getString(KEY);
        if(raw instanceof java.util.Optional<?> opt)raw=opt.orElse(null);
        if(!(raw instanceof String id)||id.length()!=36)return null;
        try{return UUID.fromString(id);}catch(IllegalArgumentException invalid){return null;}
    }
    private static final ClassValue<Method[]> JADE=new ClassValue<>() {
        protected Method[] computeValue(Class<?> type) {
            for(String prefix:new String[]{"snownee.jade.api.","mcp.mobius.waila.api."}) {
                try {
                    var accessor=Class.forName(prefix+"EntityAccessor");
                    if(accessor.isAssignableFrom(type))return new Method[]{accessor.getMethod("getEntity"),
                        Class.forName(prefix+"ITooltip").getMethod("add",Component.class)};
                } catch(ReflectiveOperationException ignored){}
            }
            return new Method[0];
        }
    };
    public static boolean label(Object tooltip,Object accessor) {
        var methods=JADE.get(accessor.getClass());
        if(methods.length==0)return false;
        try {
            if(!(methods[0].invoke(accessor) instanceof ResidentOutfit r))return false;
            var label=VillageText.component(VillageCatalog.roleLabel(r.belediye$outfit()));
            String wealth=r.belediye$wealth();
            if(wealth!=null&&!wealth.isBlank())label.append(" (").append(VillageText.component(wealth)).append(")");
            methods[1].invoke(tooltip,label);
            return true;
        }catch(ReflectiveOperationException e){return false;}
    }
}
