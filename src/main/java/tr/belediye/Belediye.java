package tr.belediye;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tr.belediye.core.VillageService;
import tr.belediye.core.VillageEconomy;
import tr.belediye.core.WorkOverview;
import tr.belediye.work.LaborService;

public final class Belediye implements ModInitializer {
    public static final CoinItem COIN = new CoinItem();
    public static final ManagementDesk DESK = new ManagementDesk();
    public static VillageSign SIGN;
    public static net.minecraft.world.level.block.entity.BlockEntityType<VillageSignEntity> SIGN_ENTITY;
    public static net.minecraft.world.level.block.entity.BlockEntityType<DeskEntity> DESK_ENTITY;
    public static final TreasuryChest TREASURY = new TreasuryChest();
    public static final ResourceLocation SCREEN = id("screen");
    public static final ResourceLocation ACTION = id("action");
    private static final Logger LOG = LoggerFactory.getLogger("villagewake");
    private static final Map<UUID, Context> sessions = new HashMap<>();
    private static int treasuryCheckAt=-1;
    private record Context(ResourceKey<Level> level, BlockPos desk, UUID resident, boolean treasury, ResidentConversation conversation) {}

    // Keep serialized IDs stable across the change of loader ID to villagewake.
    public static ResourceLocation id(String name) { return new ResourceLocation("belediye", name); }

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.ITEM,id("madeni_para"),COIN);
        LaborService.register();
        tr.belediye.work.RestBeds.register();
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_LOAD.register((entity,world)->{
            if(entity instanceof Villager child && child.isBaby())VillageService.babyLoaded(world,child);
            if(entity instanceof Villager v)VillageService.appearance(world,v);
            if (entity instanceof Villager villager && !villager.isBaby())
                ((tr.belediye.core.ResidentOutfit)villager).belediye$setOutfit(VillageService.roleId(world,villager));
        });
        tr.belediye.work.PersonalDepots.register();
        var deskId = id("yonetim_masasi");
        Registry.register(BuiltInRegistries.BLOCK, deskId, DESK);
        DESK_ENTITY=Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,deskId,
                net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder.create(DeskEntity::new,DESK).build());
        var item = Registry.register(BuiltInRegistries.ITEM, deskId, new BlockItem(DESK, new Item.Properties()));
        var signId=id("koy_levhasi");
        SIGN=new VillageSign();
        Registry.register(BuiltInRegistries.BLOCK,signId,SIGN);
        SIGN_ENTITY=Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,signId,
                net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder.create(VillageSignEntity::new,SIGN).build());
        var sign=Registry.register(BuiltInRegistries.ITEM,signId,new BlockItem(SIGN,new Item.Properties()));
        var chestId=id("belediye_kasasi");
        Registry.register(BuiltInRegistries.BLOCK,chestId,TREASURY);
        var chestItem=Registry.register(BuiltInRegistries.ITEM,chestId,new BlockItem(TREASURY,new Item.Properties()));
        ItemGroupEvents.modifyEntriesEvent(ResourceKey.create(Registries.CREATIVE_MODE_TAB,
                new ResourceLocation("minecraft", "functional_blocks"))).register(entries -> {entries.accept(item); entries.accept(sign); entries.accept(COIN);});
        ServerPlayNetworking.registerGlobalReceiver(ACTION, (server, player, handler, input, sender) -> {
            // Actions contain only short identifiers and the operation name.
            if (input.readableBytes() > 2048) return;
            String encoded = input.readUtf(1024);
            server.execute(() -> handle(player, encoded));
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            closeSession(handler.player); LaborService.disconnect(handler.player.getUUID());
        });
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents.CHUNK_LOAD.register((level,chunk) ->
                chunk.findBlocks(state->state.is(TREASURY)||state.is(DESK),(pos,state)->{
                    if(state.is(TREASURY)) level.scheduleTick(pos,TREASURY,1);
                    else {
                        var be=chunk.getBlockEntity(pos);
                        if(be==null) {be=new DeskEntity(pos.immutable(),state);chunk.setBlockEntity(be);}
                        Treasury.loadedDesk(level,pos);
                    }
                }));
        ServerPlayConnectionEvents.JOIN.register((handler,sender,server)->treasuryCheckAt=server.getTickCount()+40);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {ResidentConversation.clear();sessions.clear();treasuryCheckAt=-1;});
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % 20 == 0) { ResidentConversation.prune(); VillageService.tick(server); }
            if (treasuryCheckAt>=0 && server.getTickCount()>=treasuryCheckAt) {
                treasuryCheckAt=-1;
                for(ServerLevel world:server.getAllLevels()) {
                    for(BlockPos pos:VillageEconomy.registeredHalls(world)) {
                        if(world.hasChunkAt(pos)) Treasury.ensureHall(world,pos);
                    }
                }
            }
        });
    }

    private static void closeSession(ServerPlayer player) {
        var old=sessions.remove(player.getUUID());
        if(old!=null && old.conversation!=null) old.conversation.close();
    }

    public static void openDesk(ServerPlayer p, BlockPos desk) {
        Treasury.ensureHall(p.serverLevel(),desk);
        boolean newVisit=VillageService.visitDesk(p,desk);
        // An older desk has no saved placer. Reserve the naming right at first open, not submit.
        if(!p.isSpectator() && p.isAlive() && ServerPlayNetworking.canSend(p,SCREEN))
            VillageService.placed(p,desk);
        closeSession(p);
        sessions.put(p.getUUID(), new Context(p.level().dimension(), desk.immutable(), null,false,null));
        var snapshot=VillageService.hallSnapshot(p,desk);
        send(p,snapshot,"",true);
        if(newVisit)shareCensus(p,desk,snapshot);
    }

    private static void shareCensus(ServerPlayer visitor,BlockPos desk,JsonObject snapshot){
        // Keep personal balances, the naming dialog and pending commands private to each viewer.
        var level=visitor.serverLevel();
        var stats=snapshot.getAsJsonObject("stats");
        var counts=new JsonObject();
        for(String key:java.util.List.of("population","villagerCount","unemployed","upgradeReady"))
            if(stats.has(key))counts.add(key,stats.get(key));
        var changes=new JsonObject();
        changes.add("citizensLive",counts);
        changes.add("managers",snapshot.get("managers"));
        changes.add("family",snapshot.get("family"));
        if(snapshot.has("memorial"))changes.add("memorial",snapshot.get("memorial"));
        if(snapshot.has("historyLimited"))changes.addProperty("historyLimited",true);
        for(var viewer:level.players()){
            var ctx=sessions.get(viewer.getUUID());
            if(viewer!=visitor && ctx!=null && !ctx.treasury && ctx.resident==null && desk.equals(ctx.desk)
                    && level.dimension().equals(ctx.level) && viewer.distanceToSqr(Vec3.atCenterOf(desk))<=64)
                send(viewer,changes,"",false);
        }
    }

    public static void shareDiscoveries(ServerPlayer contributor, BlockPos desk, java.util.Set<String> discoveries) {
        ServerLevel level=contributor.serverLevel();
        var catalog=new com.google.gson.JsonArray();
        discoveries.stream().sorted().forEach(catalog::add);
        for (ServerPlayer viewer:level.players()) {
            Context context=sessions.get(viewer.getUUID());
            if (viewer==contributor || context==null || context.treasury || !level.dimension().equals(context.level)
                    ) continue;
            if (context.resident!=null) {
                if (!(level.getEntity(context.resident) instanceof Villager v) || viewer.distanceToSqr(v)>64
                        || !VillageService.merchantAtHall(level,v,desk)) continue;
            } else if (!desk.equals(context.desk) || viewer.distanceToSqr(Vec3.atCenterOf(desk))>64) continue;
            JsonObject update=new JsonObject();
            update.add("sharedCatalog",catalog);
            send(viewer,update,"",false);
        }
    }
    public static void openTreasury(ServerPlayer p,BlockPos chest) {
        closeSession(p);
        sessions.put(p.getUUID(),new Context(p.level().dimension(),chest.immutable(),null,true,null));
        send(p,Treasury.view(p,chest),"",true);
    }

    public static void openResident(ServerPlayer p, Villager v) {
        if (!ServerPlayNetworking.canSend(p,SCREEN)) return;
        var conversation=ResidentConversation.begin(p,v);
        if (conversation==null) {
            p.displayClientMessage(VillageText.key("common.busy"),true);
            return;
        }
        closeSession(p);
        sessions.put(p.getUUID(), new Context(p.level().dimension(), null, v.getUUID(),false,conversation));
        send(p, residentView(p,v), "", true);
    }

    private static JsonObject residentView(ServerPlayer p, Villager v) {
        JsonObject view=VillageService.residentSnapshot(p,v);
        LaborService.appendView(p,v,view);
        return view;
    }

    private static void handle(ServerPlayer p, String payload) {
        JsonObject message;
        try {
            message = JsonParser.parseString(payload).getAsJsonObject();
        } catch (RuntimeException invalid) {
            return;
        }
        String action = field(message, "action"), target = field(message, "target"), value = field(message, "value");
        if (action.isEmpty() || action.length() > 24 || target.length() > 160 || value.length() > 160) return;
        if(action.equals("settings")){
            if(ServerPlayNetworking.canSend(p,SCREEN))sendSnapshot(p,VillageService.settings(p,target,value));
            return;
        }
        Context ctx = sessions.get(p.getUUID());
        if (ctx == null || !p.isAlive() || p.isSpectator() || !p.level().dimension().equals(ctx.level)) return;
        if (action.equals("leaveResident") || action.equals("keepResident")) {
            if (ctx.conversation!=null && ctx.conversation.token.equals(value)) {
                if (action.equals("leaveResident")) closeSession(p);
                else if(ctx.conversation.owns()) ctx.conversation.refresh();
            }
            return;
        }
        if (ctx.conversation!=null && !ctx.conversation.owns()) {
            JsonObject closed=new JsonObject();
            closed.addProperty("interactionEnded",true);
            send(p,closed,"",false);
            closeSession(p);
            return;
        }
        ServerLevel level = p.serverLevel();
        if (ctx.treasury && (level.getBlockState(ctx.desk).is(DESK) || level.getBlockState(ctx.desk).is(TREASURY))
                && p.distanceToSqr(Vec3.atCenterOf(ctx.desk))<=64) {
            String result=action.equals("refresh")?"":Treasury.act(p,ctx.desk,action,target,value);
            send(p,Treasury.view(p,ctx.desk),result,false);
        } else if (!ctx.treasury && ctx.desk != null && level.getBlockState(ctx.desk).is(DESK)
                && p.distanceToSqr(Vec3.atCenterOf(ctx.desk)) <= 64) {
            if(action.equals("nameTown") || VillageService.needsName(p,ctx.desk)){
                boolean accepted=action.equals("nameTown") && VillageService.nameTown(p,ctx.desk,target,value);
                var view=VillageService.hallSnapshot(p,ctx.desk);
                view.addProperty("invalidName",action.equals("nameTown") && !accepted);
                send(p,view,"",false);
                return;
            }
            if(action.equals("selectBed") && tr.belediye.core.ResidentBeds.select(p,ctx.desk,target)){
                closeSession(p);
                return;
            }
            if(action.equals("openTreasury")) {
                openTreasury(p,ctx.desk);
                return;
            }
            if(action.equals("rosterLive")) {
                JsonObject snapshot=new JsonObject();
                snapshot.add("rosterLive",VillageService.liveRoster(level,ctx.desk));
                send(p,snapshot,"",false);
                return;
            }
            if (action.equals("workOverview")) {
                JsonObject snapshot = new JsonObject();
                try {
                    snapshot.add("workReport", WorkOverview.report(level, ctx.desk, Integer.parseInt(target), Integer.parseInt(value)));
                } catch (NumberFormatException invalidPage) { return; }
                send(p, snapshot, "", false);
                return;
            }
            if (action.equals("taxes")) {
                JsonObject snapshot = new JsonObject();
                snapshot.add("taxReport", VillageEconomy.taxReport(level, ctx.desk));
                send(p, snapshot, "", false);
                return;
            }
            String result = action.equals("refresh") ? "" : VillageService.hallAction(p, ctx.desk, action, target, value);
            send(p, VillageService.hallSnapshot(p, ctx.desk), result, false);
        } else if (ctx.resident != null && level.getEntity(ctx.resident) instanceof Villager resident
                && resident.isAlive() && p.distanceToSqr(resident) <= 64) {
            if(action.equals("assignBed") && VillageService.isRegistered(level,resident)){
                closeSession(p);
                LaborService.beginBed(p,resident);
                return;
            }
            if(resident.isBaby() && !action.equals("residentLive") && !action.equals("refresh"))return;
            if(action.equals("residentLive")) {
                JsonObject fields=VillageService.liveResidentFields(p,resident);
                String role=fields.get("roleId").getAsString();
                if(!role.equals(target) || !fields.get("level").getAsString().equals(value)) {
                    send(p,residentView(p,resident),"",false);
                    return;
                }
                var work=LaborService.liveWorkSummary(p,resident,role);
                if(work!=null) fields.add("work",work);
                var update=new JsonObject();
                update.add("residentLive",fields);
                send(p,update,"",false);
                return;
            }
            if(action.equals("browseBooks")) {
                VillageService.browseBooks(p,resident);
                return;
            }
            if(action.equals("herdRefresh")) {
                JsonObject herd=LaborService.herdView(p,resident);
                if(herd!=null) {
                    JsonObject update=new JsonObject();
                    update.add("herd",herd);
                    send(p,update,"",false);
                } else send(p,residentView(p,resident),"",false);
                return;
            }
            String result;
            if (action.startsWith("work")) {
                result=LaborService.action(p,resident,action,value);
                if (action.equals("workMark") && result.isEmpty()) return;
            } else result=action.equals("refresh") ? "" : VillageService.residentAction(p, resident, action, target, value);
            send(p, residentView(p,resident), result, false);
        } else {
            JsonObject closed=new JsonObject();
            closed.addProperty("interactionEnded",true);
            send(p,closed,"",false);
            closeSession(p);
            p.displayClientMessage(VillageText.key("common.closer"), true);
        }
    }

    private static String field(JsonObject object, String key) {
        return object.has(key) && object.get(key).isJsonPrimitive() ? object.get(key).getAsString() : "";
    }

    private static void send(ServerPlayer p, JsonObject snapshot, String notice, boolean opening) {
        if (!ServerPlayNetworking.canSend(p, SCREEN)) return;
        Context ctx=sessions.get(p.getUUID());
        if (ctx==null) return;
        if(ctx.conversation!=null) snapshot.addProperty("conversation",ctx.conversation.token);
        snapshot.addProperty("opening",opening);
        snapshot.addProperty("context",ctx.level.location()+"/"+(ctx.treasury?"kasa/":"")+(ctx.desk!=null ? ctx.desk.asLong() : ctx.resident));
        if (notice != null && !notice.isEmpty()) {
            snapshot.addProperty("message", notice);
            snapshot.addProperty("notice", notice);
        }
        sendSnapshot(p,snapshot);
    }
    private static void sendSnapshot(ServerPlayer p,JsonObject snapshot) {
        String json = snapshot.toString();
        if (json.length() > 262144) {
            LOG.warn("Belediye görünümü paket boyutu sınırını aştı");
            return;
        }
        var buffer = PacketByteBufs.create();
        buffer.writeUtf(json, 262144);
        ServerPlayNetworking.send(p, SCREEN, buffer);
    }
}
