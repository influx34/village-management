package tr.belediye.core;

import java.util.UUID;
import java.util.function.BiFunction;
import net.minecraft.world.item.Items;
import tr.belediye.core.VillageCatalog.Role;
import tr.belediye.core.VillageData.Resident;

final class ProfessionAssignment {
    /** Validate intent and the previously displayed profession before touching the payment or experience. */
    static String request(VillageData data, Resident resident, UUID payer, String action, String selection,
                          BiFunction<Role,Integer,String> reserve) {
        Role chosen;
        if (action.equals("assign")) {
            chosen = Role.from(selection);
            if (resident.role != Role.NONE) return "Meslek değişikliği için onay gerekiyor.";
        } else if (action.equals("reassign")) {
            int separator = selection.indexOf('>');
            if (resident.role == Role.NONE || separator < 1 || !selection.substring(0,separator).equals(resident.role.id())) {
                return "Köylünün mesleği değişmiş. Güncel bilgilerle yeniden seç.";
            }
            chosen = Role.from(selection.substring(separator + 1));
        } else {
            return "Meslek değiştirilmedi.";
        }
        if (chosen == Role.NONE) return "Bir meslek seç.";
        if (chosen == resident.role) return "Bu köylü zaten " + chosen.label + ".";
        if (resident.nextRole != Role.NONE) return "Bu köylünün teslimattan sonra başlayacağı bir meslek var.";
        int fee = resident.role == Role.NONE ? 1 : 2;
        String failure=reserve.apply(chosen,fee);
        if (!failure.isEmpty()) return failure;
        if (resident.order != null) {
            resident.nextRole = chosen;
            resident.nextRolePayer = payer;
            resident.nextRolePrice = fee;
            resident.nextRoleHall = resident.hall;
            data.setDirty();
            return "Teslimattan sonra " + chosen.label + " mesleğine 1. seviyede başlayacak.";
        }
        VillageEconomy.receive(data,resident,Items.GOLD_INGOT,fee);
        apply(data,resident,chosen);
        return resident.name + " artık 1. seviye " + chosen.label + ".";
    }
    static void apply(VillageData data, Resident resident, Role chosen) {
        if (resident.nextRolePayer != null && resident.nextRolePrice > 0) {
            VillageEconomy.receive(data,resident,Items.GOLD_INGOT,resident.nextRolePrice,resident.nextRoleHall);
        }
        // Only a committed assignment changes happiness or releases the previous kit.
        // Queued jobs still use their old kit until the merchant delivers the order.
        if(!resident.hall.isEmpty() && chosen!=Role.NONE && chosen!=resident.role) {
            if(resident.role==Role.NONE)VillageJournal.of(data,resident.hall).morale.change(
                    data.observedFamilyDay==Long.MIN_VALUE?Math.max(0,data.accountingDay):data.observedFamilyDay,"job",resident.name,5);
            resident.equipment.returnToHall(data,resident.hall);
        }
        resident.currentXp = 0; resident.life.xpRemainder=0;
        resident.xpCoinRemainder = 0;
        resident.role = chosen;
        resident.equipment = resident.reservedEquipment;
        resident.reservedEquipment = new WorkerEquipment.Kit();
        resident.nextRole = Role.NONE;
        resident.nextRolePayer = null;
        resident.nextRolePrice = 0;
        resident.nextRoleHall = "";
        data.setDirty();
    }
    private ProfessionAssignment() {}
}
