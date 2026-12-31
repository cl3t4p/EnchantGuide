package enchantguide.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.IEventBus;

public final class ClientSetup {
    // No default key: the pack already uses nearly all of them.
    private static final KeyMapping OPEN=new KeyMapping("key.enchantguide.open",InputConstants.UNKNOWN.getValue(),"key.categories.enchantguide");

    public static void init(IEventBus bus) {
        bus.addListener((RegisterKeyMappingsEvent e) -> e.register(OPEN));
        bus.addListener((RegisterClientReloadListenersEvent e) -> e.registerReloadListener((ResourceManagerReloadListener)manager -> Texts.clear()));
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent e) -> {
            if(e.phase!=TickEvent.Phase.END) return;
            while(OPEN.consumeClick()) if(Minecraft.getInstance().screen==null) open();
        });
    }
    public static void open() { Minecraft.getInstance().setScreen(new GuideScreen()); }
}
