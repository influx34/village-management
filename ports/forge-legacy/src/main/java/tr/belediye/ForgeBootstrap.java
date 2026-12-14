package tr.belediye;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.RegisterEvent;
import tr.belediye.platform.ForgeEvents;
import tr.belediye.platform.ForgeNetwork;

@Mod("belediye")
public final class ForgeBootstrap {
    public ForgeBootstrap() {
        var bus = FMLJavaModLoadingContext.get().getModEventBus();
        bus.addListener(ForgeBootstrap::register);
        bus.addListener(ForgeBootstrap::creativeTab);
        ForgeEvents.bootstrap();
        ForgeNetwork.register();
        Belediye.registerGameplay();
    }

    private static void register(RegisterEvent event) {
        var desk = Belediye.id("yonetim_masasi");
        var chest = Belediye.id("belediye_kasasi");
        event.register(Registries.BLOCK, registry -> {
            Belediye.DESK = new ManagementDesk();
            Belediye.TREASURY = new TreasuryChest();
            registry.register(desk, Belediye.DESK);
            registry.register(chest, Belediye.TREASURY);
        });
        event.register(Registries.ITEM, registry -> {
            Belediye.COIN = new CoinItem();
            registry.register(Belediye.id("madeni_para"), Belediye.COIN);
            registry.register(desk, new BlockItem(Belediye.DESK, new Item.Properties()));
            registry.register(chest, new BlockItem(Belediye.TREASURY, new Item.Properties()));
        });
        event.register(Registries.BLOCK_ENTITY_TYPE, registry -> {
            Belediye.DESK_ENTITY = BlockEntityType.Builder.of(DeskEntity::new, Belediye.DESK).build(null);
            registry.register(desk, Belediye.DESK_ENTITY);
        });
    }

    private static void creativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey().equals(CreativeModeTabs.FUNCTIONAL_BLOCKS)) {
            event.accept(Belediye.DESK);
            event.accept(Belediye.COIN);
        }
    }

    @Mod.EventBusSubscriber(modid = "belediye", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Client {
        @SubscribeEvent
        public static void setup(FMLClientSetupEvent event) {
            event.enqueueWork(() -> new tr.belediye.client.BelediyeClient().onInitializeClient());
        }
    }
}
