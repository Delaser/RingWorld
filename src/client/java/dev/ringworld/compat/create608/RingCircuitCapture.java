package dev.ringworld.compat.create608;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.ringworld.RingWorldMod;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import org.lwjgl.opengl.GL11;

/** Isolated Windows film fixture. Stream native RGBA frames to a pre-opened, per-process encoder. */
final class RingCircuitCapture {
    private FileChannel pipe;
    private ByteBuffer pixels;
    private double start;
    private int frames;
    private int repeated;
    private int longest;

    void render(RenderTarget target, double gameTick) throws IOException {
        if (pipe == null) {
            if (target.width != 1280 || target.height != 720)
                throw new IOException("Unexpected video size " + target.width + "x" + target.height);
            String name = "\\\\.\\pipe\\RingWorldCircuit-" + ProcessHandle.current().pid();
            pipe = FileChannel.open(Path.of(name), StandardOpenOption.WRITE);
            pixels = ByteBuffer.allocateDirect(4 * target.width * target.height);
            start = gameTick;
        }
        int due = 1 + (int)Math.round((gameTick - start) * 1.5) - frames;
        if (due <= 0) return;
        if (due > 90) throw new IOException("Discontinuous capture clock");
        var old = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, target.getColorTextureId());
            pixels.clear();
            GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
        } finally {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, old);
        }
        repeated += due - 1;
        longest = Math.max(longest, due);
        for (int i=0; i<due; i++) {
            pixels.rewind();
            while (pixels.hasRemaining()) pipe.write(pixels);
            frames++;
        }
    }

    int frames() { return frames; }

    void close() throws IOException {
        if (pipe == null) return;
        pipe.close();
        RingWorldMod.LOGGER.info("[orbit] frames={} repeated={} longest={}",frames,repeated,longest);
        pipe = null;
        pixels = null;
    }
}
