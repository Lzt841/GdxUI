package com.lzt841.gdxui;

import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.Input;

/**
 * Platform text-input bridge used by the custom drawn editors.
 *
 * <p>The core widgets own the text and selection model. An adapter only mirrors
 * that model to a platform editor, allowing Android/iOS integrations to provide
 * an inline field with native IME composition and candidate windows. The
 * built-in {@link GdxTextInputAdapter} uses libGDX's public input API and is a
 * useful fallback, but cannot draw an operating-system candidate window inside
 * a custom Scene2D control.</p>
 */
public interface UiTextInputAdapter {
    /** Opens or focuses the platform editor for a session. */
    void open(Session session);

    /**
     * Called after the caret moves so native IME implementations can track it.
     * Coordinates are in the associated UiStage's coordinate system.
     */
    default void updateCaret(Object owner, Rectangle caretBounds) { }

    /** Refreshes keyboard/privacy options without replacing the active editing session. */
    default void updateConfiguration(Object owner) { }

    /** Re-shows an IME hidden by a system gesture while retaining the live composition/session. */
    default void showKeyboard(Object owner) { }

    /** True while the given widget's session remains attached to the native editor. */
    boolean isOpenFor(Object owner);

    /** Whether {@link #close(boolean)} can cancel and discard current native edits. */
    boolean supportsCancellation();

    /** Closes the platform editor. The current model value remains committed. */
    void close(boolean sendReturn);

    /** Releases any native listeners or views owned by an installed bridge. */
    default void dispose() { close(false); }

    /** Live connection between a platform editor and a custom text widget. */
    interface Session {
        Object getOwner();
        /** Caret rectangle in stage coordinates, or {@code null} if unavailable. */
        default Rectangle getCaretBounds() { return null; }
        String getText();
        int getSelectionStart();
        int getSelectionEnd();
        default int getCaretPosition() { return getSelectionEnd(); }
        default int getSelectionAnchor() { return getSelectionStart(); }
        /** Selection uses directed offsets: active caret first, fixed anchor second. */
        void update(String text, int caret, int anchor);
        /** Mirrors IME pre-edit text; a negative range means composition has finished. */
        default void updateComposition(String text, int caret, int anchor,
                                       int composingStart, int composingEnd) {
            update(text, caret, anchor);
        }
        void submit();
        void cancel();
        /** Called when an embedded editor closes through the platform API. */
        default void closed() { }
        boolean isMultiline();
        boolean isPassword();
        /** Password visibility affects presentation, never the session's privacy guarantees. */
        default boolean isPasswordVisible() { return false; }
        default Input.OnscreenKeyboardType getKeyboardType() {
            return isPassword() ? Input.OnscreenKeyboardType.Password : Input.OnscreenKeyboardType.Default;
        }
        default boolean isAutocorrectEnabled() { return !isPassword(); }
        int getMaxLength();
        String getPlaceholder();
    }
}
