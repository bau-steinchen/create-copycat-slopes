package de.bausteinchen.ccslopes;

import java.util.function.Supplier;

import de.bausteinchen.ccslopes.item.PlannerSettings;
import de.bausteinchen.ccslopes.item.TrackBedPlannerItem;
import de.bausteinchen.ccslopes.menu.PlannerMenu;
import de.bausteinchen.ccslopes.track.TrackTarget;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class CCSRegistry {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(CopycatSlopes.MOD_ID);
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, CopycatSlopes.MOD_ID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, CopycatSlopes.MOD_ID);

    public static final Supplier<DataComponentType<PlannerSettings>> PLANNER_SETTINGS =
            COMPONENTS.registerComponentType("planner_settings",
                    b -> b.persistent(PlannerSettings.CODEC).networkSynchronized(PlannerSettings.STREAM_CODEC));

    public static final DeferredItem<TrackBedPlannerItem> TRACK_BED_PLANNER = ITEMS.registerItem("track_bed_planner",
            TrackBedPlannerItem::new, new Item.Properties().stacksTo(1));

    public static final Supplier<MenuType<PlannerMenu>> PLANNER_MENU = MENUS.register("track_bed_planner",
            () -> IMenuTypeExtension.create((id, inv, buf) -> new PlannerMenu(id, inv, TrackTarget.STREAM_CODEC.decode(buf))));

    private CCSRegistry() {}

    static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        COMPONENTS.register(modBus);
        MENUS.register(modBus);
    }
}
