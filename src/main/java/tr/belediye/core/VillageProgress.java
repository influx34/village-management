package tr.belediye.core;

import tr.belediye.core.VillageCatalog.Role;
import tr.belediye.core.VillageData.Resident;

final class VillageProgress {
    private static final int[] OLD_THRESHOLDS = {0, 10, 30, 60, 100};
    private static final int[] THRESHOLDS = {0, 1000, 2250, 3750, 5750};
    static final int MAX_LEVEL = THRESHOLDS.length;
    static final int MAX_XP = THRESHOLDS[MAX_LEVEL - 1];
    static final int SALE_XP = 100;
    static final int WORK_XP = 10;
    static final int NET_COINS_PER_XP = 50;

    static int migrateLegacyXp(int xp) {
        if (xp <= 0) return 0;
        for (int rank=1; rank<OLD_THRESHOLDS.length; rank++) {
            if (xp < OLD_THRESHOLDS[rank]) {
                int oldFloor = OLD_THRESHOLDS[rank-1];
                return THRESHOLDS[rank-1] + (xp-oldFloor)*(THRESHOLDS[rank]-THRESHOLDS[rank-1])/(OLD_THRESHOLDS[rank]-oldFloor);
            }
        }
        return MAX_XP;
    }

    static void creditDelivery(VillageData data, Resident trader, long netCoins) {
        long coins = trader.xpCoinRemainder + netCoins;
        trader.xpCoinRemainder = (int)(coins % NET_COINS_PER_XP);
        award(data,trader,(int)Math.min(MAX_XP,coins / NET_COINS_PER_XP));
        data.setDirty();
    }

    static int threshold(int level) {
        return THRESHOLDS[Math.max(1,Math.min(level,MAX_LEVEL)) - 1];
    }
    static int level(Resident resident) {
        int total = resident.currentXp;
        for (int i = THRESHOLDS.length - 1; i > 0; i--) {
            if (total >= THRESHOLDS[i]) return i + 1;
        }
        return 1;
    }
    static boolean award(VillageData data, Resident resident, int amount) {
        if (resident.role == Role.NONE || amount <= 0) return false;
        int before = resident.currentXp;
        if (before >= MAX_XP) return false;
        int oldLevel = level(resident);
        resident.currentXp = Math.min(MAX_XP,before + resident.life.experience(amount));
        data.setDirty();
        return level(resident) > oldLevel;
    }
    private VillageProgress() {}
}
