package io.github.wasabithumb.dryeye.manager.texture;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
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

        // Process texture format
        GpuFormat format = texture.getFormat();
        GpuFormat.ComponentType component = format.componentType();
        int componentCount = format.componentCount();
        boolean alpha = componentCount == 4;
        if ((GpuFormat.ComponentType.SINT_8 != component &&
                GpuFormat.ComponentType.UINT_8 != component) ||
                (!alpha && componentCount != 3)
        ) {
            // don't feel like implementing color models other than
            // RGB8 and RGBA8 if I don't actually have to
            return null;
        }

        // Download texture
        GpuDevice device = RenderSystem.getDevice();
        int bpp = texture.getFormat().blockSize();
        int w = texture.getWidth(0);
        int h = texture.getHeight(0);
        int totalBytes = Math.toIntExact((long) bpp * w * h);
        try (GpuBuffer buffer = device.createBuffer(
                identifier::toString,
                GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST,
                totalBytes
        )) {
            device.createCommandEncoder().copyTextureToBuffer(texture, buffer, 0L, 0);
            try (GpuBufferSlice.MappedView view = buffer.map(true, false)) {
                ByteBuffer src = view.data();
                NativeImage ret = new NativeImage(alpha ? NativeImage.Format.RGBA : NativeImage.Format.RGB, w, h, false);
                ret.getPixelBytes().put(0, src, 0, totalBytes);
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
        try {
            this.mc.getTextureManager().release(identifier);
        } finally {
            this.resources.release(identifier);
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

        public synchronized void release(Identifier identifier) {
            if (this.entries.remove(identifier) == null) return;
            this.poll();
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
