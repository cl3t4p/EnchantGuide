package enchantguide;

import enchantguide.client.ClientSetup;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod(EnchantGuide.ID)
public final class EnchantGuide {
    public static final String ID="enchantguide";
    private static final DeferredRegister<Item> ITEMS=DeferredRegister.create(ForgeRegistries.ITEMS,ID);
    public static final RegistryObject<Item> GUIDE=ITEMS.register("guide",() -> new GuideItem(new Item.Properties().stacksTo(1)));

    public EnchantGuide() {
        var bus=FMLJavaModLoadingContext.get().getModEventBus();
        ITEMS.register(bus);
        bus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if(e.getTabKey()==CreativeModeTabs.TOOLS_AND_UTILITIES) e.accept(GUIDE);
        });
        if(FMLEnvironment.dist==Dist.CLIENT) ClientSetup.init(bus);
    }
}
