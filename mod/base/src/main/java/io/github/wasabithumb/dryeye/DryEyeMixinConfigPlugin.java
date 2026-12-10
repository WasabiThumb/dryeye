package io.github.wasabithumb.dryeye;

import org.jetbrains.annotations.NonNls;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * Ensures that mixins are only loaded
 * for appropriate MC versions. Instead
 * of checking the MC version string, we
 * look for the required API.
 */
@NullMarked
public final class DryEyeMixinConfigPlugin implements IMixinConfigPlugin {

    private static boolean isNamed(@NonNls String qualified, @NonNls String simple) {
        int start = qualified.lastIndexOf('.');
        if (start == -1) return qualified.equals(simple);
        int len = qualified.length() - start;
        if (len != simple.length()) return false;
        for (int i = 0; i < len; i++) {
            if (qualified.charAt(start + i) != simple.charAt(i)) return false;
        }
        return true;
    }

    private static boolean classExists(@NonNls String className) {
        // Doing this in any kind of normal way causes Minecraft classes
        // to be loaded before mixins can be applied,
        // causing a hard crash (MixinTargetAlreadyLoadedException).
        // This includes MethodHandles.Lookup#findClass, Class#forName,
        // and ClassLoader#loadClass.
        ClassLoader cl = Thread.currentThread().getContextClassLoader();
        if (cl == null) cl = ClassLoader.getSystemClassLoader();
        return cl.getResource(className.replace('.', '/') + ".class") != null;
    }

    //

    @NullMarked
    public DryEyeMixinConfigPlugin() { }

    //

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (!classExists(targetClassName)) return false;
        if (isNamed(mixinClassName, "TextureResourcesMixin")) {
            // TextureResourcesMixin is meant for versions with renderpearl (~26.4+)
            return classExists("com.mojang.renderpearl.api.textures.GpuTexture");
        }
        return true;
    }

    @Override
    public void onLoad(String mixinPackage) { }

    @Override
    public @Nullable String getRefMapperConfig() { return null; }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) { }

    @Override
    public @Nullable List<String> getMixins() { return null; }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) { }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) { }

}
