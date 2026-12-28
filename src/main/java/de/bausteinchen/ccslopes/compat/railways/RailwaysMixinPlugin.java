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

/** Checks after the optional mixin was applied whether both of its injections found their place. */
public final class RailwaysMixinPlugin implements IMixinConfigPlugin {

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
        TrackReplaceHook.complete = callsHandler(targetClass, "ccslopes$materialToCompare")
                && callsHandler(targetClass, "ccslopes$beforePave");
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
        return LoadingModList.get().getModFileById("railways") == null ? List.of() : List.of("TrackReplacePaverMixin");
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
