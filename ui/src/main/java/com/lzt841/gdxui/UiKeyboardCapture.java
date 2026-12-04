package com.lzt841.gdxui;

/** A composite editor may consume Tab for indentation. Ctrl/Cmd+Tab always leaves the editor. */
public interface UiKeyboardCapture {
    boolean capturesTab(boolean shiftDown);
}
