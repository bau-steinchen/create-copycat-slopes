package de.bausteinchen.ccslopes.item;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import de.bausteinchen.ccslopes.CCSRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/**
 * The "Track Bed Planner". All interaction starts on the client (see {@code ClientInput}), which knows exactly
 * which curve the player is looking at; the server only opens the menu and generates the schematic.
 */
public class TrackBedPlannerItem extends Item {
    public TrackBedPlannerItem(Properties properties) {
        super(properties);
    }

    public static PlannerSettings settings(ItemStack stack) {
        PlannerSettings s = stack.get(CCSRegistry.PLANNER_SETTINGS.get());
        return s == null ? PlannerSettings.defaults() : s;
    }

    @Nullable
    public static InteractionHand handHolding(Player player) {
        for (InteractionHand hand : InteractionHand.values())
            if (player.getItemInHand(hand).is(CCSRegistry.TRACK_BED_PLANNER.get()))
                return hand;
        return null;
    }

    public static ItemStack held(Player player) {
        InteractionHand hand = handHolding(player);
        return hand == null ? ItemStack.EMPTY : player.getItemInHand(hand);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.create_copycat_slopes.track_bed_planner.tooltip.1").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.create_copycat_slopes.track_bed_planner.tooltip.2").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.create_copycat_slopes.track_bed_planner.tooltip.3").withStyle(ChatFormatting.GRAY));
    }
}
