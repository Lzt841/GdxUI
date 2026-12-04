package com.lzt841.gdxui;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.input.NativeInputConfiguration;
import com.badlogic.gdx.input.TextInputWrapper;

/**
 * Default libGDX text-input bridge.
 *
 * <p>On Android and iOS, libGDX 1.14 backends can expose an embedded native
 * input field through {@link NativeInputConfiguration}. Other backends use the
 * long-standing text input dialog API. Applications that need an inline IME on
 * a backend without that support can replace this adapter with a platform
 * implementation of {@link UiTextInputAdapter}.</p>
 */
public class GdxTextInputAdapter implements UiTextInputAdapter {
    private Session active;
    private Object owner;
    private boolean nativeField;

    @Override public void open(final Session session) {
        if (session == null || Gdx.input == null) return;
        close(false);
        active = session;
        owner = session.getOwner();
        Application.ApplicationType type = Gdx.app == null ? null : Gdx.app.getType();
        boolean embedded = type == Application.ApplicationType.Android || type == Application.ApplicationType.iOS;
        if (embedded) {
            try {
                NativeInputConfiguration configuration = new NativeInputConfiguration()
                    .setType(session.isPassword() ? Input.OnscreenKeyboardType.Password : session.getKeyboardType())
                    .setPreventCorrection(session.isPassword() || !session.isAutocorrectEnabled())
                    .setShowPasswordButton(session.isPassword())
                    .setMultiLine(session.isMultiline())
                    .setPlaceholder(session.getPlaceholder() == null ? "" : session.getPlaceholder())
                    .setTextInputWrapper(new Wrapper(this, session));
                if (session.getMaxLength() != Integer.MAX_VALUE) configuration.setMaxLength(session.getMaxLength());
                Gdx.input.openTextInputField(configuration);
                nativeField = true;
                return;
            } catch (UnsupportedOperationException ignored) {
                // Older/custom mobile backends may not implement the 1.14 API.
            } catch (AbstractMethodError ignored) {
                // Binary-compatible fallback for a backend compiled before 1.14.
            } catch (IllegalArgumentException ignored) {
                // A backend can reject a configuration it cannot represent.
            }
        }
        nativeField = false;
        final Session captured = session;
        Gdx.input.getTextInput(new Input.TextInputListener() {
            @Override public void input(final String text) {
                if (active != captured) return;
                Runnable update = new Runnable() {
                    @Override public void run() {
                        if (active != captured) return;
                        captured.update(text == null ? "" : text, text == null ? 0 : text.length(), text == null ? 0 : text.length());
                        captured.submit();
                        active = null;
                    }
                };
                if (Gdx.app != null) Gdx.app.postRunnable(update); else update.run();
            }
            @Override public void canceled() {
                if (active == captured) { active = null; captured.cancel(); }
            }
        }, session.getPlaceholder() == null || session.getPlaceholder().isEmpty() ? "Enter text" : session.getPlaceholder(),
            session.getText(), session.getPlaceholder() == null ? "" : session.getPlaceholder(),
            session.isPassword() ? Input.OnscreenKeyboardType.Password : session.getKeyboardType());
    }

    @Override public boolean isOpenFor(Object candidate) { return active != null && owner == candidate; }
    @Override public boolean supportsCancellation() { return false; }

    @Override public void close(boolean sendReturn) {
        if (active == null) return;
        if (nativeField && Gdx.input != null) {
            try { Gdx.input.closeTextInputField(sendReturn); }
            catch (UnsupportedOperationException ignored) { }
            catch (AbstractMethodError ignored) { }
        }
        active = null;
        owner = null;
        nativeField = false;
    }

    private void closed(Session session) {
        if (active == session) {
            active = null;
            owner = null;
            nativeField = false;
        }
        session.closed();
    }

    private static final class Wrapper implements TextInputWrapper {
        private final GdxTextInputAdapter adapter;
        private final Session session;
        Wrapper(GdxTextInputAdapter adapter, Session session) { this.adapter = adapter; this.session = session; }
        @Override public String getText() { return session.getText(); }
        @Override public int getSelectionStart() { return session.getSelectionStart(); }
        @Override public int getSelectionEnd() { return session.getSelectionEnd(); }
        @Override public void setText(String text) {
            String value = text == null ? "" : text;
            int end = value.length();
            session.update(value, end, end);
        }
        @Override public void setPosition(int position) {
            int value = Math.max(0, Math.min(session.getText().length(), position));
            session.update(session.getText(), value, value);
            adapter.closed(session);
        }
        @Override public boolean shouldClose() { return !session.isMultiline(); }
    }
}
