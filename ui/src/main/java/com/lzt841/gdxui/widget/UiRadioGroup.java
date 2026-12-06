package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Event;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiControl;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/** Keyed mutually exclusive radio choices; arrows move focus and selection together. */
public final class UiRadioGroup extends UiChoiceGroupSupport {
    private String selectedKey;
    private Consumer<String> listener;

    public UiRadioGroup(UiContext ui) { super(ui); }
    public UiRadioGroup addOption(String key, String label) { return addOption(key, label, false); }
    /** Initial option data does not emit a user selection event. */
    public UiRadioGroup addOption(String key, String label, boolean checked) {
        checkKey(key);
        if (controls.containsKey(key)) throw new IllegalArgumentException("Duplicate option key: " + key);
        addControl(key, new Choice(key, label, checked));
        if (checked) { selectedKey = key; syncControls(); }
        return this;
    }
    public UiRadioGroup removeOption(String key) {
        removeControl(key); if (Objects.equals(selectedKey, key)) selectedKey = null; return this;
    }
    public UiRadioGroup clearOptions() { clearControls(); selectedKey = null; return this; }
    public UiRadioButton getOption(String key) { return getRadioButton(key); }
    public UiRadioButton getRadioButton(String key) { return (UiRadioButton)control(key); }
    public UiRadioGroup optionLabel(String key, String label) {
        requireKey(key);
        if (controls.get(key).getAccessibleName().equals(label == null ? "" : label)) return this;
        Choice old = (Choice)controls.get(key), replacement = new Choice(key, label, Objects.equals(key, selectedKey));
        replacement.callback = old.callback; replaceControl(key, replacement); return this;
    }
    public UiRadioGroup optionDisabled(String key, boolean value) { optionDisabledValue(key, value); return this; }
    public UiRadioGroup vertical(boolean value) { orientation(value); return this; }
    public UiRadioGroup gap(float value) { return gap(value, value); }
    public UiRadioGroup gap(float horizontal, float vertical) { gaps(horizontal, vertical); return this; }
    public UiRadioGroup onChange(Consumer<String> callback) { listener = callback; return this; }
    public String getSelectedKey() { return selectedKey; }
    /** Null clears selection. Programmatic changes work while disabled or read-only. */
    public UiRadioGroup setSelectedKey(String key) {
        if (key != null) requireKey(key);
        if (Objects.equals(selectedKey, key)) return this;
        if (updating) throw new IllegalStateException("Do not mutate choices during their ChangeEvent");
        String previous = selectedKey; selectedKey = key; updating = true;
        try {
            syncControls();
            if (!WidgetSupport.changed(this)) { selectedKey = previous; syncControls(); return this; }
        } catch (RuntimeException | Error error) { selectedKey = previous; syncControls(); throw error; }
        finally { updating = false; }
        ui.requestRendering();
        String accepted = selectedKey;
        Choice previousControl = (Choice)controls.get(previous), nextControl = (Choice)controls.get(accepted);
        if (previousControl != null) previousControl.accepted(false);
        if (nextControl != null) nextControl.accepted(true);
        if (listener != null) listener.accept(accepted); return this;
    }
    private void syncControls() {
        syncing = true;
        try { for (String key : controls.keySet()) ((Choice)controls.get(key)).quietChecked(Objects.equals(key, selectedKey)); }
        finally { syncing = false; }
    }
    private void navigate(String key, int direction) {
        if (!userCanChange(key)) return;
        List<String> keys = new ArrayList<String>(controls.keySet());
        int start = keys.indexOf(key);
        for (int offset = 1; offset <= keys.size(); offset++) {
            String nextKey = keys.get((start + direction * offset + keys.size()) % keys.size());
            UiControl next = controls.get(nextKey);
            if (next.isVisible() && next.isFocusable() && userCanChange(nextKey)) {
                setSelectedKey(nextKey);
                if (Objects.equals(selectedKey, nextKey) && getStage() != null) getStage().setKeyboardFocus(next);
                return;
            }
        }
    }
    private final class Choice extends UiRadioButton {
        private final String key;
        private Consumer<Boolean> callback;
        Choice(String key, String label, boolean checked) {
            super(UiRadioGroup.this.ui, label, checked); this.key = key;
            addListener(new InputListener() {
                @Override public boolean keyDown(InputEvent event, int keycode) {
                    if (!userCanChange(Choice.this.key)) return false;
                    int direction = keycode == Input.Keys.RIGHT || keycode == Input.Keys.DOWN ? 1
                        : keycode == Input.Keys.LEFT || keycode == Input.Keys.UP ? -1 : 0;
                    if (direction == 0) return false;
                    navigate(Choice.this.key, direction); return true;
                }
            });
        }
        @Override public UiRadioButton onChange(Consumer<Boolean> value) { callback = value; return this; }
        @Override public boolean fire(Event event) {
            if (syncing && event instanceof ChangeListener.ChangeEvent) return false;
            return super.fire(event);
        }
        void accepted(boolean checked) { if (callback != null) callback.accept(checked); }
        void quietChecked(boolean value) { super.setChecked(value); }
        @Override public void setChecked(boolean value) {
            if (syncing) super.setChecked(value);
            else if (value) setSelectedKey(key);
            else if (Objects.equals(key, selectedKey)) setSelectedKey(null);
        }
        @Override protected void activated() { if (userCanChange(key)) super.activated(); }
    }
}
