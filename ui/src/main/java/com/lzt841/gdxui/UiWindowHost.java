package com.lzt841.gdxui;

/** Optional backend capability for creating independent operating-system windows. */
public interface UiWindowHost {
    boolean isAvailable();

    /** Returns null when this backend cannot create a native window. */
    UiWindowHandle openWindow(String title, int width, int height, UiWindowContentFactory contentFactory);
}
