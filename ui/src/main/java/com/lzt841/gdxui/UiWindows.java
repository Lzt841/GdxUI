package com.lzt841.gdxui;

import com.badlogic.gdx.scenes.scene2d.Actor;

/** Chooses native top-level windows when available and modal dialogs otherwise. */
public final class UiWindows {
    private UiWindows() { }

    public static UiWindowHandle open(UiContext ui, UiWindowHost host, String title, int width, int height,
                                     UiWindowContentFactory contentFactory) {
        if (ui == null || contentFactory == null) throw new IllegalArgumentException("UI context and content factory are required");
        if (host != null && host.isAvailable()) {
            UiWindowHandle nativeWindow = host.openWindow(title, width, height, contentFactory);
            if (nativeWindow != null) return nativeWindow;
        }
        Actor content = contentFactory.create(ui);
        final UiOverlays.Dialog dialog = ui.overlays().dialog(title, "", content, "Close", null);
        return new UiWindowHandle() {
            @Override public boolean isOpen() { return dialog.getStage() != null; }
            @Override public boolean isNative() { return false; }
            @Override public void close() { dialog.close(); }
        };
    }
}
