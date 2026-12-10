package io.github.wasabithumb.dryeye.mixin;

import com.mojang.renderpearl.api.textures.GpuTexture;
import net.minecraft.client.renderer.texture.TextureResources;
import org.jspecify.annotations.NullMarked;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@NullMarked
@Mixin(TextureResources.class)
public class TextureResourcesMixin {

    @ModifyArg(
            method = "from2dImage(Ljava/util/function/Supplier;Lcom/mojang/blaze3d/platform/NativeImage;Lcom/mojang/renderpearl/api/textures/GpuSampler;)Lnet/minecraft/client/renderer/texture/TextureResources;",
            at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/device/GpuDevice;createTexture(Ljava/util/function/Supplier;ILcom/mojang/renderpearl/api/GpuFormat;IIII)Lcom/mojang/renderpearl/api/textures/GpuTexture;"),
            index = 1
    )
    private static int modifyUsage(int usage) {
        // Required for ~26.4+ to make textures dumpable.
        // Unfortunately this affects every texture made this way.
        return usage | GpuTexture.USAGE_COPY_SRC;
    }

}
