package de.bausteinchen.ccslopes;

import de.bausteinchen.ccslopes.compat.railways.TrackReplaceHook;
import de.bausteinchen.ccslopes.network.CCSNetwork;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;

@Mod(CopycatSlopes.MOD_ID)
public class CopycatSlopes {
    public static final String MOD_ID = "create_copycat_slopes";

    public CopycatSlopes(IEventBus modBus, ModContainer container) {
        CCSRegistry.register(modBus);
        modBus.addListener(CCSNetwork::register);
        modBus.addListener(CopycatSlopes::creativeTabs);
        modBus.addListener(TrackReplaceHook::check);
        container.registerConfig(ModConfig.Type.SERVER, CCSConfig.SPEC);
    }

    private static void creativeTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES)
            event.accept(CCSRegistry.TRACK_BED_PLANNER.get());
    }
}
