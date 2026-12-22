package tr.belediye.core;

import java.lang.reflect.Method;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/** Calendar of the last Overworld sunrise. Game ticks and wall time are not dates. */
public final class VillageDawn {
    private VillageDawn() {}
    private static final long DAY=24000L;
    private static final SeasonClock SEASONS=SeasonClock.find();
    private static boolean warned;

    public static boolean seasonal(ServerLevel level) {
        return SEASONS!=null && level==level.getServer().overworld() && !level.dimensionType().hasFixedTime();
    }

    // SeasonWake changes the actual server sky, not the raw 24,000-tick clock used
    // by vanilla schedules. Its sunrise is at 3/4 of a turn and sunset at 1/4.
    // Read the orbit directly so custom calendars, time skips and short days agree.
    public static int clock(ServerLevel level) {
        if(!seasonal(level)) return Math.floorMod(level.getDayTime(),24000);
        return Math.floorMod(Math.round(level.getTimeOfDay(1.0F)*24000F)+6000,24000);
    }

    public static boolean restTime(ServerLevel level,int advance) {
        int time=clock(level);
        return time>=12000-advance && (time<23500 || seasonal(level));
    }

    public static boolean night(ServerLevel level) {
        return seasonal(level) ? restTime(level,0) : level.isNight();
    }

    static long today(MinecraftServer server) {
        ServerLevel world=server.overworld();
        long time=world.getDayTime();
        long date=Math.floorDiv(time,DAY);
        if(SEASONS==null) return date;
        try {
            // SeasonWake returns the *next* sunrise, including after a sleep skip.
            // If it is still scheduled for this date, we're before today's sunrise.
            Object rules=SEASONS.rules.invoke(null,world);
            long next=(long)SEASONS.sunrise.invoke(rules,time);
            return next>time && Math.floorDiv(next,DAY)==date ? date-1 : date;
        } catch(ReflectiveOperationException | LinkageError ex) {
            if(!warned) {
                warned=true;
                org.slf4j.LoggerFactory.getLogger("villagewake").warn("SeasonWake clock unavailable, using Overworld date",ex);
            }
            return date;
        }
    }

    // No loader-specific dependency. Ask the server's rules on each read, so a
    // season-length/offset change and switching singleplayer worlds are both safe.
    private record SeasonClock(Method rules,Method sunrise) {
        static SeasonClock find() {
            try {
                Class<?> api=Class.forName("dev.influx.seasonwake.mc120.WorldRules",false,VillageDawn.class.getClassLoader());
                Method rules=api.getMethod("get",ServerLevel.class);
                Method sunrise=rules.getReturnType().getMethod("nextSunrise",long.class);
                return sunrise.getReturnType()==long.class ? new SeasonClock(rules,sunrise) : null;
            } catch(ReflectiveOperationException | LinkageError ignored) {return null;}
        }
    }
}
