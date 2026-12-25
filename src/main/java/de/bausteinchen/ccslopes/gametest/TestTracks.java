package de.bausteinchen.ccslopes.gametest;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackMaterial;
import com.simibubi.create.content.trains.track.TrackMaterialFactory;
import com.tterrag.registrate.util.nullness.NonNullSupplier;

import de.bausteinchen.ccslopes.CopycatSlopes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * Extra track materials for the GameTests, since Create only has one. Registered in the development environment only,
 * never in the released mod.
 */
@EventBusSubscriber(modid = CopycatSlopes.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
final class TestTracks {
    private static final ResourceLocation PHANTOM_ID = id("test_phantom");

    /** Like the phantom track of Steam 'n' Rails: an own block with the track type "railways:universal". */
    static TrackMaterial phantom;
    /** Another gauge. It has no block of its own, so only use it for checks on the material. */
    static TrackMaterial narrow;

    private TestTracks() {}

    @SubscribeEvent
    static void register(RegisterEvent event) {
        if (FMLEnvironment.production)
            return;
        event.register(Registries.BLOCK, helper -> {
            phantom = material("test_phantom", "universal",
                    () -> () -> (TrackBlock) BuiltInRegistries.BLOCK.get(PHANTOM_ID));
            narrow = material("test_narrow", "narrow_gauge", () -> AllBlocks.TRACK);
            helper.register(PHANTOM_ID, new TrackBlock(BlockBehaviour.Properties.of().noOcclusion(), phantom));
        });
        event.register(Registries.ITEM, helper -> helper.register(PHANTOM_ID,
                new BlockItem(BuiltInRegistries.BLOCK.get(PHANTOM_ID), new Item.Properties())));
    }

    private static TrackMaterial material(String name, String railwaysType,
            NonNullSupplier<NonNullSupplier<? extends TrackBlock>> block) {
        return TrackMaterialFactory.make(id(name)).lang(name).block(block)
                .particle(ResourceLocation.withDefaultNamespace("block/glass")).noRecipeGen()
                .trackType(new TrackMaterial.TrackType(ResourceLocation.fromNamespaceAndPath("railways", railwaysType), TrackBlock::new))
                .defaultModels().build();
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(CopycatSlopes.MOD_ID, path);
    }
}
