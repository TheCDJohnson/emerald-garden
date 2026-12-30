package desktop;

import static org.lwjgl.opengl.GL33C.*;

import android.graphics.Bitmap;
import io.github.humbleui.skija.*;
import java.util.function.Consumer;

/** The picture of the views, which Skia draws into a texture of its own only when something in it changes. It lies over the game's. */
final class Ui2 {
    private final DirectContext skia = DirectContext.makeGL();
    private int texture, frame, stencil, program, array, w, h, small, smallFrame;
    private BackendRenderTarget target;
    private Surface surface;

    Ui2() {
        program = glCreateProgram();
        String[] text = {"#version 330 core\nout vec2 uv; void main() { uv = vec2(gl_VertexID & 1, gl_VertexID >> 1) * 2.0; gl_Position = vec4(uv * 2.0 - 1.0, 0.0, 1.0); }",
            "#version 330 core\nin vec2 uv; out vec4 color; uniform sampler2D from; void main() { color = texture(from, uv); }"};
        for (int i = 0; i < 2; i++) { int s = glCreateShader(i == 0 ? GL_VERTEX_SHADER : GL_FRAGMENT_SHADER); glShaderSource(s, text[i]); glCompileShader(s); glAttachShader(program, s); glDeleteShader(s); }
        glLinkProgram(program);
        if (glGetProgrami(program, GL_LINK_STATUS) == 0) throw new IllegalStateException(glGetProgramInfoLog(program));
        array = glGenVertexArrays();
        texture = glGenTextures(); frame = glGenFramebuffers(); stencil = glGenRenderbuffers();
        small = glGenTextures(); smallFrame = glGenFramebuffers();
    }
    void size(int w, int h) {
        if (w == this.w && h == this.h) return;
        this.w = w; this.h = h;
        if (surface != null) { surface.close(); target.close(); }
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, texture);
        glPixelStorei(GL_UNPACK_ALIGNMENT, 4);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, 0L);
        smooth();
        glBindRenderbuffer(GL_RENDERBUFFER, stencil);
        glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH24_STENCIL8, w, h);
        glBindFramebuffer(GL_FRAMEBUFFER, frame);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0);
        glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_STENCIL_ATTACHMENT, GL_RENDERBUFFER, stencil);
        if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) throw new IllegalStateException("no framebuffer");
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        skia.resetGLAll();
        target = BackendRenderTarget.makeGL(w, h, 0, 8, frame, GL_RGBA8);
        surface = Surface.makeFromBackendRenderTarget(skia, target, SurfaceOrigin.BOTTOM_LEFT, ColorType.RGBA_8888, ColorSpace.getSRGB());
        if (surface == null) throw new IllegalStateException("Skia cannot draw");
    }
    private static void smooth() {
        for (int k : new int[] {GL_TEXTURE_MIN_FILTER, GL_TEXTURE_MAG_FILTER}) glTexParameteri(GL_TEXTURE_2D, k, GL_LINEAR);
        for (int k : new int[] {GL_TEXTURE_WRAP_S, GL_TEXTURE_WRAP_T}) glTexParameteri(GL_TEXTURE_2D, k, GL_CLAMP_TO_EDGE);
    }
    void draw(Consumer<Canvas> how) {
        skia.resetGLAll();
        Canvas c = surface.getCanvas();
        int n = c.save();
        c.clear(0);
        how.accept(c);
        c.restoreToCount(n);
        skia.flushAndSubmit(surface);
        glBindSampler(0, 0);
    }
    private void quad(int t) {
        glUseProgram(program);
        glBindVertexArray(array);
        glActiveTexture(GL_TEXTURE0);
        glBindSampler(0, 0);
        glBindTexture(GL_TEXTURE_2D, t);
        glDisable(GL_DEPTH_TEST); glDisable(GL_STENCIL_TEST); glDisable(GL_SCISSOR_TEST); glDisable(GL_CULL_FACE); glDisable(GL_FRAMEBUFFER_SRGB);
        glColorMask(true, true, true, true);
        glDrawArrays(GL_TRIANGLES, 0, 3);
    }
    /** Over what is in the window. */
    void show(int w, int h) {
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        glViewport(0, 0, w, h);
        glEnable(GL_BLEND);
        glBlendEquation(GL_FUNC_ADD);
        glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
        quad(texture);
        glDisable(GL_BLEND);
    }
    void picture(int t, int x, int y, int w, int h) {
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        glViewport(x, y, w, h);
        glDisable(GL_BLEND);
        quad(t);
    }
    /** Copies a part of the window. */
    void copy(int x, int y, int w, int h, Bitmap to) {
        int tw = to.getWidth(), th = to.getHeight();
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, small);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, tw, th, 0, GL_RGBA, GL_UNSIGNED_BYTE, 0L);
        smooth();
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, smallFrame);
        glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, small, 0);
        glBindFramebuffer(GL_READ_FRAMEBUFFER, 0);
        glColorMask(true, true, true, true);
        // The first line of a bitmap is at the top.
        glBlitFramebuffer(x, y, x + w, y + h, 0, th, tw, 0, GL_COLOR_BUFFER_BIT, GL_LINEAR);
        glBindFramebuffer(GL_READ_FRAMEBUFFER, smallFrame);
        glPixelStorei(GL_PACK_ALIGNMENT, 4);
        glReadPixels(0, 0, tw, th, GL_RGBA, GL_UNSIGNED_BYTE, to.pixels);
        for (int i = 3; i < tw * th * 4; i += 4) to.pixels.put(i, (byte) 255);
        to.changed = true;
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
    }
}
