package io.github.wasabithumb.dryeye.manager.texture;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.GpuTexture;
import io.github.wasabithumb.dryeye.util.Pinned;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;

@NullMarked
@ApiStatus.Internal
final class TextureOps_26_4 extends TextureOps {

    private final Resources resources;

    @Pinned
    TextureOps_26_4(Minecraft mc) {
        super(mc);
        this.resources = new Resources();
    }

    //

    @Override
    public @Nullable NativeImage download(Identifier identifier) {
        TextureHandle handle = this.mc.getTextureManager().getTexture(identifier);
        GpuTexture texture = handle.textureView().texture();
        if ((texture.usage() & GpuTexture.USAGE_COPY_SRC) == 0) {
            // texture cannot be copied (TextureResourcesMixin is supposed to forbid this)
            return null;
        }

        // Convert and download texture
        GpuDevice device = RenderSystem.getDevice();
        int w = texture.getWidth(0);
        int h = texture.getHeight(0);
        int rgbaBytes = Math.toIntExact(4L * w * h);
        try (GpuBuffer buffer = device.createBuffer(
                identifier::toString,
                GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST,
                rgbaBytes);
             GpuTexture scratch = device.createTexture(
                     identifier::toString,
                     GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_COPY_DST,
                     GpuFormat.RGBA8_UINT,
                     w, h,
                     1, 1)
        ) {
            CommandEncoder ce = device.createCommandEncoder();
            ce.copyTextureToTexture(texture, scratch, 0, 0, 0, 0, 0, w, h);
            ce.copyTextureToBuffer(scratch, buffer, 0L, 0);
            ce.submit();
            try (GpuBufferSlice.MappedView view = buffer.map(true, false)) {
                ByteBuffer src = view.data();
                NativeImage ret = new NativeImage(NativeImage.Format.RGBA, w, h, false);
                ret.getPixelBytes().put(0, src, 0, rgbaBytes);
                return ret;
            }
        }
    }

    @Override
    public void upload(Identifier identifier, NativeImage texture) {
        TextureResources resources = TextureResources.from2dImage(identifier::toString, texture);
        boolean ok = false;
        try {
            ExternalTextureProvider provider = new ExternalTextureProvider(resources);
            this.mc.getTextureManager().registerProvider(identifier, provider);
            this.resources.register(identifier, resources, provider);
            ok = true;
        } finally {
            if (!ok) resources.close();
        }
    }

    @Override
    public void release(Identifier identifier) {
        boolean owned = false;
        try {
            owned = this.resources.release(identifier);
        } finally {
            if (owned) this.mc.getTextureManager().release(identifier);
        }
    }

    //

    /**
     * Ensures that textures are always released
     * along with their singleton provider.
     * Ideally we would just implement our own
     * TextureProvider with an appropriate releaseTexture
     * implementation, but we would have to stop doing
     * that as soon as API changes in a newer version require
     * reflection.
     */
    private static final class Resources {

        private final ReferenceQueue<Object> queue = new ReferenceQueue<>();
        private final Map<Identifier, Entry> entries = new HashMap<>();

        //

        public synchronized void register(Identifier identifier, TextureResources resources, Object owner) {
            Entry entry = new Entry(owner, this.queue, identifier, resources);
            Entry oldEntry = this.entries.put(identifier, entry);
            if (oldEntry != null) oldEntry.resources.close();
            this.poll();
        }

        public synchronized boolean release(Identifier identifier) {
            if (this.entries.remove(identifier) == null) return false;
            this.poll();
            return true;
        }

        private synchronized void poll() {
            Throwable error = null;
            Reference<?> next;
            while ((next = this.queue.poll()) != null) {
                if (!(next instanceof Entry e)) continue;
                this.entries.remove(e.identifier);
                try {
                    e.resources.close();
                } catch (Throwable t) {
                    if (error == null) {
                        error = t;
                    } else {
                        error.addSuppressed(t);
                    }
                }
            }
            switch (error) {
                case null -> { }
                case RuntimeException re -> throw re;
                case Error re -> throw re;
                default -> throw new IllegalStateException("Checked exception while closing resource(s)", error);
            }
        }

        //

        private static final class Entry extends WeakReference<Object> {

            private final Identifier identifier;
            private final TextureResources resources;

            Entry(
                    Object referent,
                    ReferenceQueue<? super Object> queue,
                    Identifier identifier,
                    TextureResources resources
            ) {
                super(referent, queue);
                this.identifier = identifier;
                this.resources = resources;
            }

        }

    }

}
