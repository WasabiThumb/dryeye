package io.github.wasabithumb.dryeye.manager.texture;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.wasabithumb.dryeye.util.Pinned;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.invoke.MethodHandle;

/**
 * Implementation for 26.1 - 26.3
 */
@NullMarked
@ApiStatus.Internal
final class TextureOps_26_1 extends InvokeTextureOps<TextureOps_26_1.Handles> {

    @Pinned
    TextureOps_26_1(Minecraft mc) {
        super(mc);
    }

    //

    @Override
    protected Class<Handles> handlesClass() {
        return Handles.class;
    }

    @Override
    public @Nullable NativeImage download(Identifier identifier) throws IOException {
        Object texture = call(this.handles.mTextureManagerGetTexture, this.mc.getTextureManager(), identifier);
        if (this.handles.cSimpleTexture.isInstance(texture)) {
            Object contents;
            try {
                contents = call(this.handles.mSimpleTextureLoadContents, texture, this.mc.getResourceManager());
            } catch (UncheckedIOException ex) {
                throw ex.getCause();
            }
            return (NativeImage) call(this.handles.mTextureContentsImage, contents);
        } else if (this.handles.cDynamicTexture.isInstance(texture)) {
            NativeImage src = (NativeImage) call(this.handles.mDynamicTextureGetPixels, texture);
            NativeImage dest = new NativeImage(src.format(), src.getWidth(), src.getHeight(), false);
            dest.copyFrom(src);
            return dest;
        } else {
            return null;
        }
    }

    @Override
    public void upload(Identifier identifier, NativeImage texture) {
        Object rt = call(this.handles.mDynamicTextureNew, identifier.toString(), texture.getWidth(), texture.getHeight(), false);
        call(this.handles.mDynamicTextureSetPixels, rt, texture);
        call(this.handles.mDynamicTextureUpload, rt);
        call(this.handles.mTextureManagerRegister, this.mc.getTextureManager(), identifier, rt);
    }

    @Override
    public void release(Identifier identifier) {
        call(this.handles.mTextureManagerRelease, this.mc.getTextureManager(), identifier);
    }

    //

    record Handles(
            @Lookup.Method(
                    in = @Lookup.Type(TextureManager.class),
                    name = "getTexture",
                    returnType = @Lookup.Type(name = "net.minecraft.client.renderer.texture.AbstractTexture"),
                    parameterTypes = { @Lookup.Type(Identifier.class) }
            )
            MethodHandle mTextureManagerGetTexture,

            @Lookup.Method(
                    in = @Lookup.Type(TextureManager.class),
                    name = "register",
                    returnType = @Lookup.Type(value = Void.class, isPrimitive = true),
                    parameterTypes = {
                            @Lookup.Type(Identifier.class),
                            @Lookup.Type(name = "net.minecraft.client.renderer.texture.AbstractTexture")
                    }
            )
            MethodHandle mTextureManagerRegister,

            @Lookup.Method(
                    in = @Lookup.Type(TextureManager.class),
                    name = "release",
                    returnType = @Lookup.Type(value = Void.class, isPrimitive = true),
                    parameterTypes = { @Lookup.Type(Identifier.class) }
            )
            MethodHandle mTextureManagerRelease,

            @Lookup.Type(name = "net.minecraft.client.renderer.texture.SimpleTexture")
            Class<?> cSimpleTexture,

            @Lookup.Method(
                    in = @Lookup.Type(name = "net.minecraft.client.renderer.texture.SimpleTexture"),
                    name = "loadContents",
                    returnType = @Lookup.Type(name = "net.minecraft.client.renderer.texture.TextureContents"),
                    parameterTypes = { @Lookup.Type(ResourceManager.class) }
            )
            MethodHandle mSimpleTextureLoadContents,

            @Lookup.Type(name = "net.minecraft.client.renderer.texture.DynamicTexture")
            Class<?> cDynamicTexture,

            @Lookup.Constructor(
                    in = @Lookup.Type(name = "net.minecraft.client.renderer.texture.DynamicTexture"),
                    parameterTypes = {
                            @Lookup.Type(String.class),
                            @Lookup.Type(value = Integer.class, isPrimitive = true),
                            @Lookup.Type(value = Integer.class, isPrimitive = true),
                            @Lookup.Type(value = Boolean.class, isPrimitive = true)
                    }
            )
            MethodHandle mDynamicTextureNew,

            @Lookup.Method(
                    in = @Lookup.Type(name = "net.minecraft.client.renderer.texture.DynamicTexture"),
                    name = "getPixels",
                    returnType = @Lookup.Type(NativeImage.class)
            )
            MethodHandle mDynamicTextureGetPixels,

            @Lookup.Method(
                    in = @Lookup.Type(name = "net.minecraft.client.renderer.texture.DynamicTexture"),
                    name = "setPixels",
                    returnType = @Lookup.Type(value = Void.class, isPrimitive = true),
                    parameterTypes = { @Lookup.Type(NativeImage.class) }
            )
            MethodHandle mDynamicTextureSetPixels,

            @Lookup.Method(
                    in = @Lookup.Type(name = "net.minecraft.client.renderer.texture.DynamicTexture"),
                    name = "upload",
                    returnType = @Lookup.Type(value = Void.class, isPrimitive = true)
            )
            MethodHandle mDynamicTextureUpload,

            @Lookup.Method(
                    in = @Lookup.Type(name = "net.minecraft.client.renderer.texture.TextureContents"),
                    name = "image",
                    returnType = @Lookup.Type(NativeImage.class)
            )
            MethodHandle mTextureContentsImage
    ) { }

}
