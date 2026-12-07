package com.lzt841.gdxui;

/** A visible transient surface that handles one system or keyboard back action. */
public interface UiBackHandler {
    /**
     * Handles one back action, usually by closing this surface or discarding its
     * uncommitted changes.
     *
     * @return true when this surface handled the action
     */
    boolean onBack();
}
