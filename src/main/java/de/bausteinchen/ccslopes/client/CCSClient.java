package de.bausteinchen.ccslopes.client;

import de.bausteinchen.ccslopes.CCSRegistry;
import de.bausteinchen.ccslopes.CopycatSlopes;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

@EventBusSubscriber(modid = CopycatSlopes.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class CCSClient {
    private CCSClient() {}

    @SubscribeEvent
    public static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(CCSRegistry.PLANNER_MENU.get(), PlannerScreen::new);
    }
}
