package com.lzt841.gdxui;

/**
 * Optional platform bridge for a self-rendered top bar attached to a native window.
 * Implementations should marshal operations to their window/render thread when required.
 */
public interface UiNativeWindowAdapter {
    int RESIZE_LEFT = 1, RESIZE_RIGHT = 2, RESIZE_TOP = 4, RESIZE_BOTTOM = 8;
    /** True if the current backend window can be controlled through this adapter. */
    boolean isAvailable();

    /** Starts, updates and ends a native window drag initiated in the rendered title bar. */
    void beginDrag();
    void drag();
    void endDrag();

    void minimize();
    void toggleMaximize();
    boolean isMaximized();
    void close();

    /** Resizes an undecorated top-level window by logical screen units when supported. */
    default void resizeBy(float deltaWidth, float deltaHeight) { }

    /** Whether pointer-driven resizing is implemented for this particular native window. */
    default boolean supportsEdgeResize() { return false; }

    /** Snapshots the pointer and native window rectangle for a resize interaction. */
    default void beginResize(int edges) { }

    /** Resizes against the original rectangle using the current screen-space pointer. */
    default void resizeToPointer() { }

    /** Ends a resize interaction, including one cancelled by focus loss. */
    default void endResize() { }
}
