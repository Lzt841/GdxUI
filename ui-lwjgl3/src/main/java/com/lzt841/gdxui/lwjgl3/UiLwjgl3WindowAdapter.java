package com.lzt841.gdxui.lwjgl3;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Graphics;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Window;
import com.lzt841.gdxui.UiNativeWindowAdapter;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.system.MemoryStack;

import java.nio.DoubleBuffer;
import java.nio.IntBuffer;

/** Native window actions for an LWJGL3 application configured without OS decorations. */
public final class UiLwjgl3WindowAdapter implements UiNativeWindowAdapter {
    private final Lwjgl3Window window;
    private boolean dragging;
    private int dragOffsetX, dragOffsetY;
    private int restoreWidth;
    private int minimumWidth = 480, minimumHeight = 320;
    private boolean resizing, applyingResize;
    private int resizeEdges, resizeX, resizeY, resizeWidth, resizeHeight;
    private double resizePointerX, resizePointerY;

    /** Binds to the LWJGL3 window whose graphics context is current at construction time. */
    public UiLwjgl3WindowAdapter() {
        this(Gdx.graphics instanceof Lwjgl3Graphics ? ((Lwjgl3Graphics)Gdx.graphics).getWindow() : null);
    }

    /** Binds to a specific window, including a secondary window created by LWJGL3. */
    public UiLwjgl3WindowAdapter(Lwjgl3Window window) { this.window = window; }

    /** Match the minimum logical size configured on the native window. */
    public UiLwjgl3WindowAdapter minimumSize(int width, int height) {
        if (width < 1 || height < 1) throw new IllegalArgumentException("Minimum window dimensions must be positive");
        minimumWidth = width;
        minimumHeight = height;
        return this;
    }

    @Override public boolean isAvailable() { return window != null; }

    @Override public void beginDrag() {
        if (window == null) return;
        endResize();
        int[] cursor = cursorOnScreen();
        int[] bounds = bounds();
        if (isMaximized()) {
            // Keep the pointer over the same relative spot on the restored title bar.
            // GLFW cursor coordinates and window positions share the same screen-unit space.
            if (restoreWidth == 0) restoreWidth = bounds[2];
            dragOffsetX = Math.max(24, Math.min(cursor[0] - bounds[0], Math.max(24, restoreWidth - 24)));
            dragOffsetY = 18;
            window.restoreWindow();
            window.setPosition(cursor[0] - dragOffsetX, cursor[1] - dragOffsetY);
        } else {
            dragOffsetX = cursor[0] - bounds[0];
            dragOffsetY = cursor[1] - bounds[1];
        }
        dragging = true;
    }

    @Override public void drag() {
        if (!dragging || window == null) return;
        int[] cursor = cursorOnScreen();
        window.setPosition(cursor[0] - dragOffsetX, cursor[1] - dragOffsetY);
    }

    @Override public void endDrag() { dragging = false; }

    @Override public void minimize() {
        endDrag();
        endResize();
        if (window != null) window.iconifyWindow();
    }

    @Override public void toggleMaximize() {
        if (window == null) return;
        dragging = false;
        endResize();
        if (isMaximized()) window.restoreWindow();
        else {
            restoreWidth = size()[0];
            window.maximizeWindow();
        }
    }

    /**
     * Tracks the last usable windowed size so dragging a window restored by the OS
     * (for example with Win+Down) can preserve the cursor's horizontal titlebar offset.
     */
    public void rememberWindowedSize(int width, int height) {
        if (window != null && !isMaximized()) {
            restoreWidth = Math.max(minimumWidth, width);
        }
    }

    @Override public boolean isMaximized() {
        return window != null && GLFW.glfwGetWindowAttrib(window.getWindowHandle(), GLFW.GLFW_MAXIMIZED) == GLFW.GLFW_TRUE;
    }

    @Override public void resizeBy(float deltaWidth, float deltaHeight) {
        if (window == null || isMaximized()) return;
        int[] size = size();
        int width = Math.max(minimumWidth, Math.round(size[0] + deltaWidth));
        int height = Math.max(minimumHeight, Math.round(size[1] + deltaHeight));
        GLFW.glfwSetWindowSize(window.getWindowHandle(), width, height);
    }

    @Override public boolean supportsEdgeResize() {
        return window != null && GLFW.glfwGetWindowAttrib(window.getWindowHandle(), GLFW.GLFW_RESIZABLE) == GLFW.GLFW_TRUE;
    }

    @Override public void beginResize(int edges) {
        endResize();
        if (!supportsEdgeResize() || isMaximized() || !validResizeEdges(edges)) return;
        dragging = false;
        // Capture GLFW's actual window rectangle, not the graphics size cached until
        // the resize callback is processed. All values are logical screen units.
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer x = stack.mallocInt(1), y = stack.mallocInt(1);
            IntBuffer width = stack.mallocInt(1), height = stack.mallocInt(1);
            DoubleBuffer pointerX = stack.mallocDouble(1), pointerY = stack.mallocDouble(1);
            long handle = window.getWindowHandle();
            GLFW.glfwGetWindowPos(handle, x, y);
            GLFW.glfwGetWindowSize(handle, width, height);
            GLFW.glfwGetCursorPos(handle, pointerX, pointerY);
            resizeX = x.get(0);
            resizeY = y.get(0);
            resizeWidth = width.get(0);
            resizeHeight = height.get(0);
            resizePointerX = resizeX + pointerX.get(0);
            resizePointerY = resizeY + pointerY.get(0);
            resizeEdges = edges;
            resizing = true;
        }
    }

    @Override public void resizeToPointer() {
        if (!resizing || applyingResize) return;
        if (!supportsEdgeResize() || isMaximized()) { endResize(); return; }
        double[] pointer = preciseCursorOnScreen();
        int[] next = resizeBounds(resizeX, resizeY, resizeWidth, resizeHeight, resizeEdges,
            pointer[0] - resizePointerX, pointer[1] - resizePointerY, minimumWidth, minimumHeight);
        int[] current = bounds();
        // GLFW may invoke resize/render callbacks synchronously. Guard before either
        // native write so a callback cannot start a second update halfway through it.
        applyingResize = true;
        try {
            if (current[0] != next[0] || current[1] != next[1])
                GLFW.glfwSetWindowPos(window.getWindowHandle(), next[0], next[1]);
            if (current[2] != next[2] || current[3] != next[3])
                GLFW.glfwSetWindowSize(window.getWindowHandle(), next[2], next[3]);
        } finally {
            applyingResize = false;
        }
    }

    @Override public void endResize() { resizing = false; resizeEdges = 0; }

    @Override public void close() {
        endDrag();
        endResize();
        if (window != null) window.closeWindow();
    }

    /** Computes a screen-space rectangle while keeping the opposite edges fixed. */
    static int[] resizeBounds(int x, int y, int width, int height, int edges,
        double deltaX, double deltaY, int minimumWidth, int minimumHeight) {
        int nextWidth = width, nextHeight = height, nextX = x, nextY = y;
        if ((edges & RESIZE_LEFT) != 0) {
            nextWidth = Math.max(minimumWidth, (int)Math.round(width - deltaX));
            nextX = x + width - nextWidth;
        } else if ((edges & RESIZE_RIGHT) != 0) {
            nextWidth = Math.max(minimumWidth, (int)Math.round(width + deltaX));
        }
        if ((edges & RESIZE_TOP) != 0) {
            nextHeight = Math.max(minimumHeight, (int)Math.round(height - deltaY));
            nextY = y + height - nextHeight;
        } else if ((edges & RESIZE_BOTTOM) != 0) {
            nextHeight = Math.max(minimumHeight, (int)Math.round(height + deltaY));
        }
        return new int[] {nextX, nextY, nextWidth, nextHeight};
    }

    private static boolean validResizeEdges(int edges) {
        int horizontal = edges & (RESIZE_LEFT | RESIZE_RIGHT);
        int vertical = edges & (RESIZE_TOP | RESIZE_BOTTOM);
        return edges != 0 && (edges & ~(RESIZE_LEFT | RESIZE_RIGHT | RESIZE_TOP | RESIZE_BOTTOM)) == 0
            && horizontal != (RESIZE_LEFT | RESIZE_RIGHT) && vertical != (RESIZE_TOP | RESIZE_BOTTOM);
    }

    private int[] bounds() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer x = stack.mallocInt(1), y = stack.mallocInt(1);
            IntBuffer width = stack.mallocInt(1), height = stack.mallocInt(1);
            GLFW.glfwGetWindowPos(window.getWindowHandle(), x, y);
            GLFW.glfwGetWindowSize(window.getWindowHandle(), width, height);
            return new int[] {x.get(0), y.get(0), width.get(0), height.get(0)};
        }
    }

    private int[] size() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer width = stack.mallocInt(1), height = stack.mallocInt(1);
            GLFW.glfwGetWindowSize(window.getWindowHandle(), width, height);
            return new int[] {width.get(0), height.get(0)};
        }
    }

    private int[] cursorOnScreen() {
        double[] cursor = preciseCursorOnScreen();
        return new int[] {(int)Math.round(cursor[0]), (int)Math.round(cursor[1])};
    }

    private double[] preciseCursorOnScreen() {
        if (window == null) return new double[] {0, 0};
        try (MemoryStack stack = MemoryStack.stackPush()) {
            DoubleBuffer x = stack.mallocDouble(1);
            DoubleBuffer y = stack.mallocDouble(1);
            IntBuffer windowX = stack.mallocInt(1), windowY = stack.mallocInt(1);
            GLFW.glfwGetCursorPos(window.getWindowHandle(), x, y);
            GLFW.glfwGetWindowPos(window.getWindowHandle(), windowX, windowY);
            return new double[] {windowX.get(0) + x.get(0), windowY.get(0) + y.get(0)};
        }
    }
}
