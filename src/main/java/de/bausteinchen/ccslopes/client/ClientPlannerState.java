package de.bausteinchen.ccslopes.client;

import org.jetbrains.annotations.Nullable;

import de.bausteinchen.ccslopes.schematic.BedBuilder;
import de.bausteinchen.ccslopes.track.TrackTarget;

/** Client-only state: the selected track and the last computed bed (shown as ghost blocks in the world). */
public final class ClientPlannerState {
    @Nullable public static TrackTarget selected;
    @Nullable public static BedBuilder.Result preview;
    public static boolean showGhosts = true;

    private ClientPlannerState() {}

    public static void clear() {
        selected = null;
        preview = null;
    }
}
