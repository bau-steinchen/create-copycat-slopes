package de.bausteinchen.ccslopes.compat.jei;

import java.util.ArrayList;
import java.util.List;

import de.bausteinchen.ccslopes.CopycatSlopes;
import de.bausteinchen.ccslopes.client.PlannerScreen;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;

/** Lets players drag blocks from JEI into the material slots of the planner. Only loaded when JEI is present. */
@JeiPlugin
public class CCSJeiPlugin implements IModPlugin {
    @Override
    public ResourceLocation getPluginUid() {
        return ResourceLocation.fromNamespaceAndPath(CopycatSlopes.MOD_ID, "jei");
    }

    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        registration.addGhostIngredientHandler(PlannerScreen.class, new GhostHandler());
    }

    private static final class GhostHandler implements IGhostIngredientHandler<PlannerScreen> {
        @Override
        public <I> List<Target<I>> getTargetsTyped(PlannerScreen screen, ITypedIngredient<I> ingredient, boolean doStart) {
            List<Target<I>> out = new ArrayList<>();
            ItemStack stack = ingredient.getItemStack().orElse(ItemStack.EMPTY);
            if (!(stack.getItem() instanceof BlockItem))
                return out;
            List<Rect2i> areas = screen.ghostSlotAreas();
            for (int i = 0; i < areas.size(); i++) {
                final int slot = i;
                final Rect2i area = areas.get(i);
                out.add(new Target<>() {
                    @Override public Rect2i getArea() { return area; }
                    @Override public void accept(I ignored) { screen.acceptGhost(slot, stack); }
                });
            }
            return out;
        }

        @Override
        public void onComplete() {}
    }
}
