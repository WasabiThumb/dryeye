package io.github.wasabithumb.dryeye.manager.texture;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Contract;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.io.IOException;

@NullMarked
public abstract class TextureOps {

    @Contract("_ -> new")
    public static TextureOps create(Minecraft mc) {
        return TextureOpsFactory.newInstance(mc);
    }

    //

    protected final Minecraft mc;

    protected TextureOps(Minecraft mc) {
        this.mc = mc;
    }

    //

    public abstract @Nullable NativeImage download(Identifier identifier) throws IOException;

    public abstract void upload(Identifier identifier, NativeImage texture);

    public abstract void release(Identifier identifier);

}
