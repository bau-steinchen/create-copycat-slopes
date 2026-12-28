package de.bausteinchen.ccslopes.compat.railways;

import java.util.List;
import java.util.Set;

import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import net.neoforged.fml.loading.LoadingModList;

/** Checks after the optional mixins were applied which of their injections found their place. */
public final class RailwaysMixinPlugin implements IMixinConfigPlugin {
    /** Calls that put items somewhere. If Steam 'n' Rails starts to use one there, it gives tracks back by itself. */
    private static final Set<String> GIVES_ITEMS =
            Set.of("insert", "insertItem", "insertItemStacked", "dropItem", "collectOrDropItem", "addFreshEntity");

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
        TrackReplaceHook.returnsBlocks = callsHandler(targetClass, "ccslopes$returnBlock");
        TrackReplaceHook.returnsCurves = callsHandler(targetClass, "ccslopes$returnCurve");
        boolean runs = callsHandler(targetClass, "ccslopes$beforePave");
        TrackReplaceHook.complete = runs && callsHandler(targetClass, "ccslopes$materialToCompare");
        TrackReplaceHook.smooth = runs && callsHandler(targetClass, "ccslopes$stateToReplace");
    }

    private static boolean callsHandler(ClassNode targetClass, String handler) {
        for (MethodNode method : targetClass.methods) {
            if (!method.name.equals("pave"))
                continue;
            for (AbstractInsnNode insn : method.instructions)
                if (insn instanceof MethodInsnNode call && call.name.endsWith(handler))
                    return true;
        }
        return false;
    }

    @Override
    public void onLoad(String mixinPackage) {}

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

    @Override
    public List<String> getMixins() {
        // listed here and not in the config, so that Mixin does not warn about the missing class without Steam 'n' Rails
        return LoadingModList.get().getModFileById("railways") == null ? List.of() : List.of("TrackReplacePaverMixin", "TrackReturnMixin", "SmoothReplaceMixin");
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
        for (MethodNode method : targetClass.methods)
            for (AbstractInsnNode insn : method.instructions)
                if (insn instanceof MethodInsnNode call && GIVES_ITEMS.contains(call.name))
                    TrackReplaceHook.railwaysReturns = true;
    }
}
