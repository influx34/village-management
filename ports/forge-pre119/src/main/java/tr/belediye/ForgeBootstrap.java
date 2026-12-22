package tr.belediye;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import tr.belediye.platform.ForgeEvents;
import tr.belediye.platform.ForgeNetwork;

/** Forge registry events used before RegisterEvent was introduced. */
@Mod("villagewake")
public final class ForgeBootstrap {
    public ForgeBootstrap() {
        ForgeEvents.bootstrap();
        ForgeNetwork.register();
        Belediye.registerGameplay();
    }

    @Mod.EventBusSubscriber(modid = "villagewake", bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Registries {
        @SubscribeEvent
        public static void blocks(RegistryEvent.Register<Block> event) {
            Belediye.DESK = new ManagementDesk();
            Belediye.SIGN = new VillageSign();
            Belediye.TREASURY = new TreasuryChest();
            event.getRegistry().register(Belediye.DESK.setRegistryName(Belediye.id("yonetim_masasi")));
            event.getRegistry().register(Belediye.SIGN.setRegistryName(Belediye.id("koy_levhasi")));
            event.getRegistry().register(Belediye.TREASURY.setRegistryName(Belediye.id("belediye_kasasi")));
        }

        @SubscribeEvent
        public static void items(RegistryEvent.Register<Item> event) {
            Belediye.COIN = new CoinItem();
            event.getRegistry().register(Belediye.COIN.setRegistryName(Belediye.id("madeni_para")));
            event.getRegistry().register(new BlockItem(Belediye.DESK, new Item.Properties()
                    .tab(CreativeModeTab.TAB_DECORATIONS)).setRegistryName(Belediye.id("yonetim_masasi")));
            event.getRegistry().register(new BlockItem(Belediye.SIGN, new Item.Properties()
                    .tab(CreativeModeTab.TAB_DECORATIONS)).setRegistryName(Belediye.id("koy_levhasi")));
            event.getRegistry().register(new BlockItem(Belediye.TREASURY, new Item.Properties())
                    .setRegistryName(Belediye.id("belediye_kasasi")));
        }

        @SubscribeEvent
        public static void blockEntities(RegistryEvent.Register<BlockEntityType<?>> event) {
            Belediye.DESK_ENTITY = BlockEntityType.Builder.of(DeskEntity::new, Belediye.DESK).build(null);
            Belediye.SIGN_ENTITY = BlockEntityType.Builder.of(VillageSignEntity::new, Belediye.SIGN).build(null);
            event.getRegistry().register(Belediye.DESK_ENTITY.setRegistryName(Belediye.id("yonetim_masasi")));
            event.getRegistry().register(Belediye.SIGN_ENTITY.setRegistryName(Belediye.id("koy_levhasi")));
        }
    }

    @Mod.EventBusSubscriber(modid = "villagewake", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Client {
        @SubscribeEvent
        public static void setup(FMLClientSetupEvent event) {
            event.enqueueWork(() -> new tr.belediye.client.BelediyeClient().onInitializeClient());
        }
    }
}
