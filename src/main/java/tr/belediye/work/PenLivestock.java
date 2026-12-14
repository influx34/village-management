package tr.belediye.work;

import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.Npc;

/** Classify the actual residents in the pen rather than listing every registered entity type. */
final class PenLivestock {
    private static final TagKey<EntityType<?>> LIVESTOCK=TagKey.create(Registries.ENTITY_TYPE,new ResourceLocation("belediye","livestock"));

    static String id(Mob mob) {return BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).toString();}

    static boolean contains(Mob mob) {
        if(mob instanceof Animal || mob.getType().is(LIVESTOCK)) return true;
        if(mob instanceof Enemy || mob instanceof Npc || BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getNamespace().equals("minecraft")) return false;
        return switch(mob.getType().getCategory()) {
            case CREATURE, AMBIENT, AXOLOTLS, WATER_CREATURE, WATER_AMBIENT, UNDERGROUND_WATER_CREATURE -> true;
            default -> false;
        };
    }

    static List<Mob> in(ServerLevel level,PenBounds bounds,Predicate<Mob> filter) {
        return level.getEntitiesOfClass(Mob.class,bounds.search,mob->mob.isAlive() && contains(mob)
                && filter.test(mob) && bounds.contains(level,mob.position()));
    }

    private PenLivestock() {}
}
