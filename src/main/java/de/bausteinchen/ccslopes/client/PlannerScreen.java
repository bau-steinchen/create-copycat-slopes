package de.bausteinchen.ccslopes.client;

import static de.bausteinchen.ccslopes.menu.PlannerMenu.*;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import de.bausteinchen.ccslopes.CCSConfig;
import de.bausteinchen.ccslopes.geometry.BedSettings;
import de.bausteinchen.ccslopes.geometry.MaterialDistributor;
import de.bausteinchen.ccslopes.geometry.TrackPath;
import de.bausteinchen.ccslopes.item.PlannerSettings;
import de.bausteinchen.ccslopes.item.TrackBedPlannerItem;
import de.bausteinchen.ccslopes.menu.PlannerMenu;
import de.bausteinchen.ccslopes.network.CCSNetwork;
import de.bausteinchen.ccslopes.schematic.BedBuilder;
import de.bausteinchen.ccslopes.track.TrackPaths;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * Planner menu: 3D preview on top, settings in the middle, material mix and inventory at the bottom.
 * Every change recomputes the bed (debounced) and stores the settings on the item.
 */
public class PlannerScreen extends AbstractContainerScreen<PlannerMenu> {
    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    private static final int SUBGRADE_SLOT = PlannerSettings.SLOTS; // ghost slot index right after the mix slots
    private static final int COL_A = 6, COL_B = 168, COL_W = 156, HALF_W = 77;
    private static final int RECOMPUTE_DELAY_TICKS = 3;
    /** Width of one material column: ghost slot above, slider + number box below (wide enough for "100"). */
    private static final int MIX_COL_W = 64;
    /** Short delay so tooltips do not pop up while the mouse only passes over a widget. */
    private static final Duration TOOLTIP_DELAY = Duration.ofMillis(400);

    private PlannerSettings settings;
    private final Optional<TrackPath> path;
    private BedBuilder.Result result;
    private final PreviewRenderer preview = new PreviewRenderer();
    private int dirtyTicks = -1;
    private int dragButton = -1;
    private long lastPreviewClick;

    private EditBox nameBox;
    private IntSlider spacingSlider, countSlider, subgradeDepthSlider;
    private CycleButton<BedSettings.Side> sideButton;
    private CycleButton<Boolean> fillGapButton;
    private Button generateButton, saveButton, clearButton;
    private final IntSlider[] weightSliders = new IntSlider[PlannerSettings.SLOTS];
    private final EditBox[] weightBoxes = new EditBox[PlannerSettings.SLOTS];
    private boolean syncingBoxes;

    public PlannerScreen(PlannerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = WIDTH;
        this.imageHeight = HEIGHT;
        this.settings = TrackBedPlannerItem.settings(TrackBedPlannerItem.held(inventory.player))
                .clamped(CCSConfig.maxBedWidth());
        this.path = TrackPaths.resolve(inventory.player.level(), menu.target);
        this.inventoryLabelY = 10000; // no "Inventory" label
    }

    // ------------------------------------------------------------------ widgets

    @Override
    protected void init() {
        super.init();
        int l = leftPos, t = topPos;
        PlannerSettings.Geometry geo = settings.geometry();

        String oldName = nameBox == null ? menu.target.defaultName() : nameBox.getValue();
        nameBox = new EditBox(font, l + COL_A + 1, t + row(0), COL_W - 2, 14, tr("gui.name"));
        nameBox.setMaxLength(48);
        nameBox.setValue(oldName);
        tip(nameBox, "gui.name");
        addRenderableWidget(nameBox);

        tip(addRenderableWidget(new IntSlider(l + COL_A, t + row(1), COL_W, 14, 1, CCSConfig.maxBedWidth(), 1, geo.bedWidth(),
                v -> tr("gui.bed_width", v), v -> geometry(g -> with(g, "width", v)))), "gui.bed_width");
        tip(addRenderableWidget(new IntSlider(l + COL_A, t + row(2), COL_W, 14, -4, 4, 1, geo.bedOffset(),
                v -> v == 0 ? tr("gui.bed_offset.centred") : tr("gui.bed_offset", (v > 0 ? "+" : "") + v),
                v -> geometry(g -> with(g, "offset", v)))), "gui.bed_offset");
        tip(addRenderableWidget(new IntSlider(l + COL_A, t + row(3), COL_W, 14, 0, 8, 1, geo.bedDepth(),
                v -> tr("gui.bed_depth", v), v -> geometry(g -> with(g, "depth", v)))), "gui.bed_depth");
        tip(addRenderableWidget(new IntSlider(l + COL_A, t + row(4), COL_W, 14, 0, 4, 1, geo.clearancePx(),
                v -> tr("gui.clearance", v), v -> geometry(g -> with(g, "clearance", v)))), "gui.clearance");
        tip(addRenderableWidget(CycleButton.onOffBuilder(settings.ghostBlocks())
                .create(l + COL_A, t + row(5), HALF_W, 14, tr("gui.ghosts"), (b, v) -> { settings = settings.withGhostBlocks(v); dirty(); })), "gui.ghosts");
        tip(addRenderableWidget(CycleButton.onOffBuilder(settings.mixForFull())
                .create(l + COL_A + HALF_W + 2, t + row(5), HALF_W, 14, tr("gui.mix_full"), (b, v) -> { settings = settings.withMixForFull(v); dirty(); })), "gui.mix_full");

        tip(addRenderableWidget(CycleButton.onOffBuilder(geo.parallel())
                .create(l + COL_B, t + row(0), HALF_W, 14, tr("gui.parallel"), (b, v) -> geometry(g -> with(g, "parallel", v ? 1 : 0)))), "gui.parallel");
        sideButton = addRenderableWidget(CycleButton.<BedSettings.Side>builder(s -> tr("gui.side." + s.name().toLowerCase(Locale.ROOT)))
                .withValues(BedSettings.Side.values()).withInitialValue(geo.side())
                .create(l + COL_B + HALF_W + 2, t + row(0), HALF_W, 14, tr("gui.side"), (b, v) -> geometry(g -> withSide(g, v))));
        spacingSlider = addRenderableWidget(new IntSlider(l + COL_B, t + row(1), COL_W, 14, 3, 16, 1, geo.spacing(),
                v -> tr("gui.spacing", v), v -> geometry(g -> with(g, "spacing", v))));
        countSlider = addRenderableWidget(new IntSlider(l + COL_B, t + row(2), HALF_W, 14, 1, 3, 1, geo.parallelCount(),
                v -> tr("gui.count", v), v -> geometry(g -> with(g, "count", v))));
        fillGapButton = addRenderableWidget(CycleButton.onOffBuilder(geo.fillGap())
                .create(l + COL_B + HALF_W + 2, t + row(2), HALF_W, 14, tr("gui.fill_gap"), (b, v) -> geometry(g -> with(g, "fill_gap", v ? 1 : 0))));
        tip(addRenderableWidget(CycleButton.onOffBuilder(geo.subgrade())
                .create(l + COL_B, t + row(3), COL_W - 24, 14, tr("gui.subgrade"), (b, v) -> geometry(g -> with(g, "subgrade", v ? 1 : 0)))), "gui.subgrade");
        subgradeDepthSlider = addRenderableWidget(new IntSlider(l + COL_B, t + row(4), COL_W, 14, 1, 32, 1, geo.subgradeDepth(),
                v -> tr("gui.subgrade_depth", v), v -> geometry(g -> with(g, "subgrade_depth", v))));
        tip(addRenderableWidget(CycleButton.onOffBuilder(geo.halfLayers())
                .create(l + COL_B, t + row(5), COL_W, 14, tr("gui.half_layers"), (b, v) -> geometry(g -> with(g, "half_layers", v ? 1 : 0)))), "gui.half_layers");

        for (int i = 0; i < PlannerSettings.SLOTS; i++) {
            final int slot = i;
            weightSliders[i] = addRenderableWidget(new IntSlider(l + mixColumnX(i) + 1, t + MIX_Y + 22, 30, 12, 0, 100, 5,
                    settings.weights().get(i), v -> Component.empty(), v -> setWeight(slot, v)));
            tip(weightSliders[i], "gui.weight");
            EditBox box = new EditBox(font, l + mixColumnX(i) + 33, t + MIX_Y + 22, 30, 12, tr("gui.weight"));
            box.setMaxLength(3);
            box.setFilter(text -> text.chars().allMatch(Character::isDigit));
            box.setValue(String.valueOf(settings.weights().get(i)));
            box.setResponder(text -> {
                if (syncingBoxes || text.isEmpty()) return;
                int v = Math.min(100, Integer.parseInt(text));
                weightSliders[slot].set(v);
                setWeight(slot, v);
            });
            tip(box, "gui.weight");
            weightBoxes[i] = addRenderableWidget(box);
        }

        tip(addRenderableWidget(Button.builder(tr("gui.reroll"), b -> reroll())
                .bounds(l + 251, t + INV_Y, 73, 16).build()), "gui.reroll");
        tip(addRenderableWidget(Button.builder(tr("gui.even"), b -> evenWeights())
                .bounds(l + 176, t + INV_Y, 73, 16).build()), "gui.even");
        generateButton = addRenderableWidget(Button.builder(tr("gui.generate"), b -> generate())
                .bounds(l + 176, t + INV_Y + 18, 148, 16).build());
        generateButton.setTooltipDelay(TOOLTIP_DELAY);
        saveButton = addRenderableWidget(Button.builder(tr("gui.save"), b -> saveLocally())
                .bounds(l + 176, t + INV_Y + 36, 148, 16).build());
        saveButton.setTooltipDelay(TOOLTIP_DELAY);
        // Sits in the top left corner of the preview and only shows up when something is in the way.
        clearButton = addRenderableWidget(Button.builder(Component.empty(), b -> clearObstacles())
                .bounds(l + 8, t + PREVIEW_TOP + 2, 60, 12).build());
        tip(clearButton, "gui.clear_obstacles");
        nameBox.setResponder(text -> updateWidgetStates());

        updateWidgetStates();
        if (result == null)
            recompute();
    }

    private static int row(int r) {
        return SETTINGS_Y + r * ROW;
    }

    private static int mixColumnX(int i) {
        return 6 + i * MIX_COL_W;
    }

    private static MutableComponent tr(String key, Object... args) {
        return Component.translatable("create_copycat_slopes." + key, args);
    }

    /** Sets the tooltip {@code <key>.tooltip} with the common delay and returns the widget. */
    private static <T extends AbstractWidget> T tip(T widget, String key) {
        return tip(widget, key, null);
    }

    /**
     * Like {@link #tip(AbstractWidget, String)}; if {@code inactiveKey} is given, a second line explains why the
     * widget is disabled.
     */
    private static <T extends AbstractWidget> T tip(T widget, String key, String inactiveKey) {
        MutableComponent text = tr(key + ".tooltip");
        if (inactiveKey != null)
            text = text.append("\n").append(tr(inactiveKey).withStyle(ChatFormatting.GOLD));
        widget.setTooltip(Tooltip.create(text));
        widget.setTooltipDelay(TOOLTIP_DELAY);
        return widget;
    }

    private void updateWidgetStates() {
        PlannerSettings.Geometry g = settings.geometry();
        spacingSlider.active = g.parallel();
        countSlider.active = g.parallel();
        sideButton.active = g.parallel();
        fillGapButton.active = g.parallel();
        subgradeDepthSlider.active = g.subgrade();
        String needsParallel = g.parallel() ? null : "gui.needs_parallel";
        tip(spacingSlider, "gui.spacing", needsParallel);
        tip(countSlider, "gui.count", needsParallel);
        tip(sideButton, "gui.side", needsParallel);
        tip(fillGapButton, "gui.fill_gap", needsParallel);
        tip(subgradeDepthSlider, "gui.subgrade_depth", g.subgrade() ? null : "gui.needs_subgrade");
        for (int i = 0; i < PlannerSettings.SLOTS; i++) {
            weightSliders[i].active = settings.hasMaterial(i);
            weightSliders[i].set(settings.weights().get(i));
            syncBox(i);
        }
        if (clearButton != null) {
            int obstacles = result == null ? 0 : result.plan().toClear().size();
            clearButton.visible = obstacles > 0;
            if (obstacles > 0) {
                Component label = tr("gui.clear_obstacles", obstacles);
                clearButton.setMessage(label);
                clearButton.setWidth(font.width(label) + 10);
            }
        }
        if (generateButton != null) {
            int max = CCSConfig.maxBlocks();
            boolean ok = result != null && !result.blocks().isEmpty() && result.blocks().size() <= max;
            generateButton.active = ok;
            Component reason = result == null ? tr("gui.reason.no_track")
                    : result.blocks().isEmpty() ? tr("gui.reason.empty")
                    : result.blocks().size() > max ? tr("gui.reason.too_big", result.blocks().size(), max)
                    : withWarning(tr("gui.generate.tooltip"));
            generateButton.setTooltip(Tooltip.create(reason));
            saveButton.active = ok;
            saveButton.setTooltip(Tooltip.create(ok ? withWarning(saveTooltip()) : reason));
        }
    }

    private String saveFileName() {
        return LocalSchematicSaver.fileName(nameBox.getValue(), menu.target.defaultName());
    }

    private MutableComponent saveTooltip() {
        MutableComponent text = tr("gui.save.tooltip");
        String file = saveFileName();
        if (LocalSchematicSaver.exists(file))
            text = text.append("\n").append(tr("gui.save.overwrite", file).withStyle(ChatFormatting.GOLD));
        return text;
    }

    // ------------------------------------------------------------------ settings changes

    private interface GeoEdit { PlannerSettings.Geometry apply(PlannerSettings.Geometry g); }

    private void geometry(GeoEdit edit) {
        settings = settings.withGeometry(edit.apply(settings.geometry()));
        updateWidgetStates();
        dirty();
    }

    private static PlannerSettings.Geometry with(PlannerSettings.Geometry g, String field, int v) {
        return new PlannerSettings.Geometry(
                field.equals("width") ? v : g.bedWidth(),
                field.equals("offset") ? v : g.bedOffset(),
                field.equals("parallel") ? v != 0 : g.parallel(),
                field.equals("spacing") ? v : g.spacing(),
                field.equals("count") ? v : g.parallelCount(),
                g.side(),
                field.equals("fill_gap") ? v != 0 : g.fillGap(),
                field.equals("depth") ? v : g.bedDepth(),
                field.equals("clearance") ? v : g.clearancePx(),
                field.equals("subgrade") ? v != 0 : g.subgrade(),
                field.equals("subgrade_depth") ? v : g.subgradeDepth(),
                field.equals("half_layers") ? v != 0 : g.halfLayers());
    }

    private static PlannerSettings.Geometry withSide(PlannerSettings.Geometry g, BedSettings.Side side) {
        return new PlannerSettings.Geometry(g.bedWidth(), g.bedOffset(), g.parallel(), g.spacing(), g.parallelCount(),
                side, g.fillGap(), g.bedDepth(), g.clearancePx(), g.subgrade(), g.subgradeDepth(), g.halfLayers());
    }

    private void setWeight(int slot, int v) {
        List<Integer> w = new ArrayList<>(settings.weights());
        w.set(slot, v);
        settings = settings.withMaterials(settings.materials(), w);
        syncBox(slot);
        dirty();
    }

    /** Puts the stored weight into the text field, unless the player is typing in it. */
    private void syncBox(int slot) {
        EditBox box = weightBoxes[slot];
        if (box == null)
            return;
        box.setEditable(settings.hasMaterial(slot));
        String value = String.valueOf(settings.weights().get(slot));
        if (box.isFocused() && !box.getValue().isEmpty() && Integer.parseInt(box.getValue()) == settings.weights().get(slot))
            return;
        if (!box.getValue().equals(value)) {
            syncingBoxes = true;
            box.setValue(value);
            syncingBoxes = false;
        }
    }

    private void setMaterial(int slot, Block block) {
        if (slot == SUBGRADE_SLOT) {
            settings = settings.withSubgradeMaterial(block);
        } else {
            boolean wasSet = settings.hasMaterial(slot);
            List<Block> m = new ArrayList<>(settings.materials());
            m.set(slot, block);
            List<Integer> w = new ArrayList<>(settings.weights());
            if (block == Blocks.AIR) {
                w.set(slot, 0);
            } else if (!wasSet) {
                // never touch the other shares: the new material only gets what is left up to 100 %
                boolean[] present = new boolean[PlannerSettings.SLOTS];
                for (int i = 0; i < present.length; i++) present[i] = m.get(i) != Blocks.AIR;
                w.set(slot, MaterialDistributor.remainderWeight(w.stream().mapToInt(Integer::intValue).toArray(), present, slot));
            }
            settings = settings.withMaterials(m, w);
        }
        updateWidgetStates();
        dirty();
    }

    private void reroll() {
        settings = settings.withSeed(new java.util.Random().nextLong());
        dirty();
    }

    private void evenWeights() {
        boolean[] present = new boolean[PlannerSettings.SLOTS];
        for (int i = 0; i < present.length; i++) present[i] = settings.hasMaterial(i);
        int[] even = MaterialDistributor.evenWeights(present);
        List<Integer> w = new ArrayList<>();
        for (int v : even) w.add(v);
        settings = settings.withMaterials(settings.materials(), w);
        updateWidgetStates();
        dirty();
    }

    /** Accepts a block for a ghost slot (used by clicks and by JEI drag and drop). */
    public boolean acceptGhost(int slot, ItemStack stack) {
        if (!(stack.getItem() instanceof BlockItem bi))
            return false;
        setMaterial(slot, bi.getBlock());
        return true;
    }

    public List<Rect2i> ghostSlotAreas() {
        List<Rect2i> out = new ArrayList<>();
        for (int i = 0; i <= SUBGRADE_SLOT; i++) {
            int[] p = ghostSlotPos(i);
            out.add(new Rect2i(leftPos + p[0], topPos + p[1], 18, 18));
        }
        return out;
    }

    private static int[] ghostSlotPos(int slot) {
        if (slot == SUBGRADE_SLOT)
            return new int[] {COL_B + COL_W - 20, row(3) - 2};
        return new int[] {mixColumnX(slot) + (MIX_COL_W - 18) / 2, MIX_Y + 1};
    }

    private int ghostSlotAt(double mx, double my) {
        List<Rect2i> areas = ghostSlotAreas();
        for (int i = 0; i < areas.size(); i++)
            if (areas.get(i).contains((int) mx, (int) my))
                return i;
        return -1;
    }

    private Block ghostBlock(int slot) {
        return slot == SUBGRADE_SLOT ? settings.subgradeMaterial() : settings.materials().get(slot);
    }

    private void dirty() {
        dirtyTicks = RECOMPUTE_DELAY_TICKS;
    }

    private void recompute() {
        ClientPlannerState.showGhosts = settings.ghostBlocks();
        result = path.isPresent() && minecraft != null && minecraft.level != null
                ? BedBuilder.build(minecraft.level, path.get(), settings) : null;
        ClientPlannerState.selected = menu.target;
        ClientPlannerState.preview = result;
        updateWidgetStates();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (dirtyTicks >= 0 && dirtyTicks-- == 0) {
            recompute();
            PacketDistributor.sendToServer(new CCSNetwork.SaveSettings(settings));
        }
    }

    private void generate() {
        if (dirtyTicks >= 0) {
            dirtyTicks = -1;
            recompute();
        }
        PacketDistributor.sendToServer(new CCSNetwork.SaveSettings(settings));
        PacketDistributor.sendToServer(new CCSNetwork.Generate(menu.target, settings, nameBox.getValue()));
    }

    /** Lets the server remove the blocks in the way of the bed, then looks at the world again. */
    private void clearObstacles() {
        if (dirtyTicks >= 0) {
            dirtyTicks = -1;
            recompute();
        }
        if (result == null || result.plan().toClear().isEmpty())
            return;
        PacketDistributor.sendToServer(new CCSNetwork.ClearObstacles(menu.target, settings));
        // the block updates need a moment to come back from the server
        dirtyTicks = 10;
    }

    /** Writes the previewed bed into the player's own schematics folder; the menu stays open. */
    private void saveLocally() {
        if (dirtyTicks >= 0) {
            dirtyTicks = -1;
            recompute();
            PacketDistributor.sendToServer(new CCSNetwork.SaveSettings(settings));
        }
        if (minecraft == null || minecraft.player == null || result == null || result.blocks().isEmpty())
            return;
        try {
            LocalSchematicSaver.Saved saved = LocalSchematicSaver.save(result.blocks(), saveFileName());
            Component file = Component.literal(saved.file()).withStyle(style -> style.withUnderlined(true)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_FILE, LocalSchematicSaver.folder().toAbsolutePath().toString()))
                    .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, tr("message.saved.open_folder"))));
            BlockPos o = saved.origin();
            minecraft.player.displayClientMessage(Component.translatable("create_copycat_slopes.message.saved", file,
                    saved.blocks(), o.getX(), o.getY(), o.getZ()).withStyle(ChatFormatting.GREEN), false);
        } catch (IOException e) {
            LOGGER.error("Could not save schematic locally", e);
            minecraft.player.displayClientMessage(tr("message.io_error").withStyle(ChatFormatting.RED), false);
        }
        updateWidgetStates();
    }

    @Override
    public void removed() {
        if (dirtyTicks >= 0)
            PacketDistributor.sendToServer(new CCSNetwork.SaveSettings(settings));
        super.removed();
    }

    // ------------------------------------------------------------------ input

    private boolean inPreview(double mx, double my) {
        return mx >= leftPos + 6 && mx < leftPos + WIDTH - 6 && my >= topPos + PREVIEW_TOP && my < topPos + PREVIEW_TOP + PREVIEW_HEIGHT;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int ghost = ghostSlotAt(mx, my);
        if (ghost >= 0) {
            ItemStack carried = menu.getCarried();
            if (button == 1 || (carried.isEmpty() && hasShiftDown()))
                setMaterial(ghost, Blocks.AIR);
            else if (!carried.isEmpty())
                acceptGhost(ghost, carried);
            return true;
        }
        if (hasShiftDown() && hoveredSlot != null && hoveredSlot.hasItem() && menu.getCarried().isEmpty()) {
            for (int i = 0; i < PlannerSettings.SLOTS; i++)
                if (!settings.hasMaterial(i)) {
                    acceptGhost(i, hoveredSlot.getItem());
                    break;
                }
            return true;
        }
        if (clearButton.visible && clearButton.isMouseOver(mx, my))
            return super.mouseClicked(mx, my, button);
        // preview toggles
        if (toggleAt(mx, my, 0)) { preview.showTrack = !preview.showTrack; return true; }
        if (toggleAt(mx, my, 1)) { preview.showContext = !preview.showContext; return true; }
        if (inPreview(mx, my)) {
            long now = System.currentTimeMillis();
            if (button == 0 && now - lastPreviewClick < 300)
                preview.reset();
            lastPreviewClick = now;
            dragButton = button;
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragButton >= 0) {
            if (dragButton == 0) {
                preview.yaw += (float) dx * 0.8f;
                preview.pitch = Math.max(-90, Math.min(90, preview.pitch + (float) dy * 0.8f));
            } else {
                preview.panX += (float) dx;
                preview.panY += (float) dy;
            }
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (dragButton >= 0) {
            dragButton = -1;
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (inPreview(mx, my)) {
            preview.zoom = (float) Math.max(0.2, Math.min(12, preview.zoom * Math.pow(1.15, sy)));
            return true;
        }
        return super.mouseScrolled(mx, my, sx, sy);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (nameBox.isFocused() && key != GLFW.GLFW_KEY_ESCAPE)
            return nameBox.keyPressed(key, scan, mods) || nameBox.canConsumeInput();
        for (EditBox box : weightBoxes)
            if (box != null && box.isFocused() && key != GLFW.GLFW_KEY_ESCAPE)
                return box.keyPressed(key, scan, mods) || box.canConsumeInput();
        return super.keyPressed(key, scan, mods);
    }

    private int[] toggleRect(int i) {
        int w = 54, x = leftPos + WIDTH - 8 - (i + 1) * (w + 2), y = topPos + PREVIEW_TOP + 2;
        return new int[] {x, y, w, 12};
    }

    private boolean toggleAt(double mx, double my, int i) {
        int[] r = toggleRect(i);
        return mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
    }

    // ------------------------------------------------------------------ rendering

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mx, int my) {
        int l = leftPos, t = topPos;
        // panel
        g.fill(l, t, l + imageWidth, t + imageHeight, 0xFF3B3A36);
        g.fill(l + 1, t + 1, l + imageWidth - 1, t + imageHeight - 1, 0xFFC9C2B1);
        g.fill(l + 2, t + 2, l + imageWidth - 2, t + 13, 0xFFA89F8A);
        // preview
        int px0 = l + 6, py0 = t + PREVIEW_TOP, px1 = l + WIDTH - 6, py1 = py0 + PREVIEW_HEIGHT;
        g.fill(px0 - 1, py0 - 1, px1 + 1, py1 + 1, 0xFF222222);
        g.fill(px0, py0, px1, py1, 0xFF2E3B47);
        if (result != null && path.isPresent())
            preview.render(g, px0, py0, px1, py1, result, path.get(), settings.geometry().toBed(false).trackCentres());
        else
            g.drawCenteredString(font, tr("gui.reason.no_track"), (px0 + px1) / 2, (py0 + py1) / 2 - 4, 0xFFFF8080);
        renderToggle(g, 0, tr("gui.show_track"), preview.showTrack);
        renderToggle(g, 1, tr("gui.show_context"), preview.showContext);

        // slots
        for (int i = 0; i <= SUBGRADE_SLOT; i++)
            renderGhostSlot(g, i, mx, my);
        for (net.minecraft.world.inventory.Slot s : menu.slots)
            slotFrame(g, l + s.x - 1, t + s.y - 1);
    }

    private void renderToggle(GuiGraphics g, int i, Component label, boolean on) {
        int[] r = toggleRect(i);
        g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], on ? 0xC0507040 : 0xC0404040);
        g.drawCenteredString(font, label, r[0] + r[2] / 2, r[1] + 2, on ? 0xFFFFFFFF : 0xFFAAAAAA);
    }

    private static void slotFrame(GuiGraphics g, int x, int y) {
        g.fill(x, y, x + 18, y + 18, 0xFF373737);
        g.fill(x + 1, y + 1, x + 18, y + 18, 0xFFFFFFFF);
        g.fill(x + 1, y + 1, x + 17, y + 17, 0xFF8B8B8B);
    }

    private void renderGhostSlot(GuiGraphics g, int slot, int mx, int my) {
        int[] p = ghostSlotPos(slot);
        int x = leftPos + p[0], y = topPos + p[1];
        boolean enabled = slot != SUBGRADE_SLOT || settings.geometry().subgrade();
        slotFrame(g, x, y);
        Block block = ghostBlock(slot);
        if (block != Blocks.AIR) {
            g.renderItem(new ItemStack(block), x + 1, y + 1);
            if (minecraft != null && BedBuilder.materialState(minecraft.level, block) == null)
                g.fill(x + 1, y + 1, x + 17, y + 17, 0x80FF2020);
        }
        if (!enabled)
            g.fill(x + 1, y + 1, x + 17, y + 17, 0xA0404040);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) {
        g.drawString(font, title, 6, 4, 0xFF2B2B2B, false);
        // info line
        g.drawString(font, infoLine(), 6, INFO_Y, 0xFF2B2B2B, false);
        // hints next to subgrade
        Component hint = subgradeHint();
        if (hint != null)
            g.drawString(font, hint, COL_B, row(5) + 3, 0xFF8A4B00, false);
        // right column below the buttons: sum / warning, wrapped so it always stays inside the window
        int x = 176, y = INV_Y + 56, maxY = imageHeight - 2;
        if (!anyMaterial())
            y = drawWrapped(g, tr("gui.no_material"), x, y, maxY, 0xFF5A5A5A);
        else {
            int sum = weightSum();
            Component warning = weightWarning();
            y = drawWrapped(g, warning == null ? tr("gui.sum", sum) : warning, x, y, maxY,
                    warning == null ? 0xFF2B2B2B : sum == 0 ? 0xFFB02020 : 0xFF8A4B00);
        }
    }

    /** Draws text wrapped to the right column, never below maxY. Returns the next free y. */
    private int drawWrapped(GuiGraphics g, Component text, int x, int y, int maxY, int colour) {
        for (FormattedCharSequence line : font.split(text, WIDTH - x - 6)) {
            if (y + 9 > maxY) break;
            g.drawString(font, line, x, y, colour, false);
            y += 9;
        }
        return y;
    }

    private boolean anyMaterial() {
        for (int i = 0; i < PlannerSettings.SLOTS; i++)
            if (settings.hasMaterial(i))
                return true;
        return false;
    }

    private int weightSum() {
        int sum = 0;
        for (int w : settings.activeWeights()) sum += w;
        return sum;
    }

    /** Warning when the shares of the set materials do not add up to 100 %, otherwise null. Never blocks anything. */
    private MutableComponent weightWarning() {
        if (!anyMaterial())
            return null;
        int sum = weightSum();
        if (sum == 0)
            return tr("gui.sum_zero");
        if (sum < 100)
            return tr("gui.sum_under", sum, 100 - sum);
        if (sum > 100)
            return tr("gui.sum_over", sum, sum - 100);
        return null;
    }

    /** Appends the share warning, if any, as a second line. */
    private MutableComponent withWarning(MutableComponent text) {
        MutableComponent warning = weightWarning();
        return warning == null ? text : text.append("\n").append(warning.withStyle(ChatFormatting.GOLD));
    }

    private Component infoLine() {
        if (result == null)
            return tr("gui.reason.no_track");
        var plan = result.plan();
        return tr("gui.info", fmt(plan.length()), (plan.heightDifference() >= 0 ? "+" : "") + fmt(plan.heightDifference()),
                Math.round(plan.slopePercent()), result.blocks().size() - result.copycatLayers(), result.copycatLayers());
    }

    private Component subgradeHint() {
        if (!settings.geometry().subgrade())
            return null;
        if (settings.subgradeMaterial() == Blocks.AIR)
            return tr("gui.subgrade.empty_slot");
        if (result != null && result.plan().ungroundedColumns() > 0)
            return tr("gui.subgrade.ungrounded", result.plan().ungroundedColumns());
        return null;
    }

    private static String fmt(double v) {
        return String.format(Locale.ROOT, "%.1f", v);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        int ghost = ghostSlotAt(mx, my);
        if (ghost >= 0) {
            List<Component> tip = new ArrayList<>();
            Block b = ghostBlock(ghost);
            tip.add(ghost == SUBGRADE_SLOT ? tr("gui.subgrade_slot") : tr("gui.mix_slot", ghost + 1));
            if (b != Blocks.AIR) {
                tip.add(b.getName().copy().withStyle(ChatFormatting.GRAY));
                if (minecraft != null && BedBuilder.materialState(minecraft.level, b) == null)
                    tip.add(tr("gui.invalid_material").withStyle(ChatFormatting.RED));
            }
            tip.add(tr("gui.slot_help").withStyle(ChatFormatting.DARK_GRAY));
            g.renderComponentTooltip(font, tip, mx, my);
        } else if (result != null && mx >= leftPos + 6 && mx < leftPos + WIDTH && my >= topPos + INFO_Y - 1 && my < topPos + INFO_Y + 9) {
            g.renderComponentTooltip(font, demandTooltip(), mx, my);
        } else if (dragButton < 0 && (toggleAt(mx, my, 0) || toggleAt(mx, my, 1))) {
            g.renderTooltip(font, font.split(tr(toggleAt(mx, my, 0) ? "gui.show_track.tooltip" : "gui.show_context.tooltip"), 200), mx, my);
        } else if (inPreview(mx, my) && dragButton < 0) {
            // no tooltip, keeps the view clear
        } else {
            renderTooltip(g, mx, my);
        }
    }

    private List<Component> demandTooltip() {
        List<Component> tip = new ArrayList<>();
        tip.add(tr("gui.demand"));
        for (int i = 0; i < PlannerSettings.SLOTS; i++)
            if (result.materialCounts()[i] > 0)
                tip.add(Component.literal(result.materialCounts()[i] + " × ").append(settings.materials().get(i).getName())
                        .withStyle(ChatFormatting.GRAY));
        if (result.subgradeCount() > 0)
            tip.add(Component.literal(result.subgradeCount() + " × ").append(settings.subgradeMaterial().getName())
                    .append(tr("gui.demand.subgrade")).withStyle(ChatFormatting.GRAY));
        tip.add(tr("gui.demand.layers", result.copycatLayers()).withStyle(ChatFormatting.GRAY));
        tip.add(tr("gui.demand.blocks", result.copycatBlocks()).withStyle(ChatFormatting.GRAY));
        long blocked = result.plan().blockedCount();
        if (blocked > 0)
            tip.add(tr("gui.demand.blocked", blocked).withStyle(ChatFormatting.RED));
        int obstacles = result.plan().obstacles().size();
        if (obstacles > 0)
            tip.add(tr("gui.demand.obstacles", obstacles).withStyle(ChatFormatting.LIGHT_PURPLE));
        return tip;
    }
}
