package com.lzt841.gdxui;

/** A native or modal window returned by {@link UiWindows#open}. */
public interface UiWindowHandle {
    boolean isOpen();
    boolean isNative();
    void close();
}
