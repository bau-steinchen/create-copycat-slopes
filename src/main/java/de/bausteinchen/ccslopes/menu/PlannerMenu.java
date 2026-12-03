package de.bausteinchen.ccslopes.menu;

import de.bausteinchen.ccslopes.CCSRegistry;
import de.bausteinchen.ccslopes.item.TrackBedPlannerItem;
import de.bausteinchen.ccslopes.track.TrackTarget;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Container menu of the planner. It only holds the player inventory, so blocks can be picked up and put into the
 * material slots. The material slots themselves are ghost slots handled by the screen (nothing is consumed).
 */
public class PlannerMenu extends AbstractContainerMenu {
    /** Layout shared with the screen. */
    public static final int WIDTH = 330;
    public static final int PREVIEW_TOP = 16;
    public static final int PREVIEW_HEIGHT = 104;
    public static final int INFO_Y = PREVIEW_TOP + PREVIEW_HEIGHT + 3;
    public static final int SETTINGS_Y = INFO_Y + 12;
    public static final int ROW = 16;
    public static final int ROWS = 6;
    public static final int MIX_Y = SETTINGS_Y + ROWS * ROW + 2;
    public static final int INV_Y = MIX_Y + 40;
    public static final int HEIGHT = INV_Y + 3 * 18 + 4 + 18 + 6;
    public static final int INV_X = 8;

    public final TrackTarget target;
    private final Inventory inventory;

    public PlannerMenu(int id, Inventory inventory, TrackTarget target) {
        super(CCSRegistry.PLANNER_MENU.get(), id);
        this.target = target;
        this.inventory = inventory;
        for (int row = 0; row < 3; row++)
            for (int col = 0; col < 9; col++)
                addSlot(new Slot(inventory, col + row * 9 + 9, INV_X + col * 18, INV_Y + row * 18));
        for (int col = 0; col < 9; col++)
            addSlot(new Slot(inventory, col, INV_X + col * 18, INV_Y + 58));
    }

    public Inventory inventory() {
        return inventory;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY; // shift-click is turned into "put into material slot" by the screen
    }

    @Override
    public boolean stillValid(Player player) {
        return TrackBedPlannerItem.handHolding(player) != null;
    }
}
