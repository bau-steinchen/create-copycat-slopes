package de.bausteinchen.ccslopes.roller;

import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import com.simibubi.create.content.trains.track.TrackMaterial;
import com.simibubi.create.infrastructure.config.AllConfigs;

import de.bausteinchen.ccslopes.CCSConfig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.ItemHandlerHelper;

/** Gives back the tracks a roller has replaced. Call it only after the new tracks were taken out, to have more room. */
public final class ReplacedTracks {
    private ReplacedTracks() {}

    /** Puts the tracks into the storage of the roller's carriage and drops what does not fit. */
    public static void giveBack(MovementContext context, TrackMaterial material, int count) {
        if (CCSConfig.returnReplacedTracks())
            store(context, material, count);
    }

    /** Same, but not optional. */
    static void store(MovementContext context, TrackMaterial material, int count) {
        if (context.world.isClientSide)
            return;
        for (int left = count; left > 0;) {
            ItemStack stack = material.asStack();
            if (stack.isEmpty())
                return;
            stack.setCount(Math.min(left, stack.getMaxStackSize()));
            left -= stack.getCount();
            collectOrDrop(context, stack);
        }
    }

    /**
     * Same as Create's {@code MovementBehaviour#collectOrDropItem}. Not called directly because it is missing in 6.0.8,
     * and its older name {@code dropItem} is about to be removed.
     */
    private static void collectOrDrop(MovementContext context, ItemStack stack) {
        ItemStack rest = AllConfigs.server().kinetics.moveItemsToStorage.get()
                ? ItemHandlerHelper.insertItem(context.contraption.getStorage().getAllItems(), stack, false) : stack;
        Vec3 pos = context.position;
        if (rest.isEmpty() || pos == null)
            return;
        ItemEntity dropped = new ItemEntity(context.world, pos.x, pos.y, pos.z, rest);
        dropped.setDeltaMovement(context.motion.add(0, 0.5, 0).scale(context.world.random.nextFloat() * 0.3));
        context.world.addFreshEntity(dropped);
    }
}
