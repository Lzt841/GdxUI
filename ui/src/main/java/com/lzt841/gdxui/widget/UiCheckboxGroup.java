package com.lzt841.gdxui.widget;

import com.badlogic.gdx.scenes.scene2d.Event;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.lzt841.gdxui.UiContext;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/** Keyed checkbox choices with one cancellable, atomic group change event. */
public final class UiCheckboxGroup extends UiChoiceGroupSupport {
    private Set<String> selected = new LinkedHashSet<String>();
    private Consumer<List<String>> listener;

    public UiCheckboxGroup(UiContext ui) { super(ui); }
    public UiCheckboxGroup addOption(String key, String label) { return addOption(key, label, false); }
    /** Initial option data does not emit a user selection event. */
    public UiCheckboxGroup addOption(String key, String label, boolean checked) {
        checkKey(key);
        if (controls.containsKey(key)) throw new IllegalArgumentException("Duplicate option key: " + key);
        addControl(key, new Choice(key, label, checked));
        if (checked) selected.add(key);
        return this;
    }
    public UiCheckboxGroup removeOption(String key) { removeControl(key); selected.remove(key); return this; }
    public UiCheckboxGroup clearOptions() { clearControls(); selected.clear(); return this; }
    public UiCheckbox getOption(String key) { return getCheckbox(key); }
    public UiCheckbox getCheckbox(String key) { return (UiCheckbox)control(key); }
    public UiCheckboxGroup optionLabel(String key, String label) {
        requireKey(key);
        if (controls.get(key).getAccessibleName().equals(label == null ? "" : label)) return this;
        Choice old = (Choice)controls.get(key), replacement = new Choice(key, label, selected.contains(key));
        replacement.callback = old.callback; replaceControl(key, replacement); return this;
    }
    public UiCheckboxGroup optionDisabled(String key, boolean value) { optionDisabledValue(key, value); return this; }
    public UiCheckboxGroup vertical(boolean value) { orientation(value); return this; }
    public UiCheckboxGroup gap(float value) { return gap(value, value); }
    public UiCheckboxGroup gap(float horizontal, float vertical) { gaps(horizontal, vertical); return this; }
    public UiCheckboxGroup onChange(Consumer<List<String>> callback) { listener = callback; return this; }
    /** Returns immutable keys in option order, independent of the order clicked. */
    public List<String> getSelectedKeys() {
        List<String> keys = new ArrayList<String>();
        for (String key : controls.keySet()) if (selected.contains(key)) keys.add(key);
        return Collections.unmodifiableList(keys);
    }
    /** Programmatic selection is allowed while disabled or read-only. */
    public UiCheckboxGroup setSelectedKeys(String... keys) {
        if (keys == null) throw new IllegalArgumentException("Selected keys are required");
        LinkedHashSet<String> next = new LinkedHashSet<String>(Arrays.asList(keys));
        for (String key : next) requireKey(key);
        apply(next); return this;
    }
    public UiCheckboxGroup setChecked(String key, boolean value) {
        requireKey(key); LinkedHashSet<String> next = new LinkedHashSet<String>(selected);
        if (value) next.add(key); else next.remove(key);
        apply(next); return this;
    }
    private void apply(Set<String> next) {
        if (selected.equals(next)) return;
        if (updating) throw new IllegalStateException("Do not mutate choices during their ChangeEvent");
        Set<String> previous = selected; selected = next; updating = true;
        try {
            syncControls();
            if (!WidgetSupport.changed(this)) { selected = previous; syncControls(); return; }
        } catch (RuntimeException | Error error) { selected = previous; syncControls(); throw error; }
        finally { updating = false; }
        ui.requestRendering();
        List<String> accepted = getSelectedKeys();
        List<Choice> changedChoices = new ArrayList<Choice>();
        for (String key : controls.keySet()) if (previous.contains(key) != selected.contains(key)) changedChoices.add((Choice)controls.get(key));
        for (Choice choice : changedChoices) choice.accepted(accepted.contains(choice.key));
        if (listener != null) listener.accept(accepted);
    }
    private void syncControls() {
        syncing = true;
        try { for (String key : controls.keySet()) ((Choice)controls.get(key)).quietChecked(selected.contains(key)); }
        finally { syncing = false; }
    }
    private final class Choice extends UiCheckbox {
        private final String key;
        private Consumer<Boolean> callback;
        Choice(String key, String label, boolean checked) { super(UiCheckboxGroup.this.ui, label, checked); this.key = key; }
        @Override public UiCheckbox onChange(Consumer<Boolean> value) { callback = value; return this; }
        @Override public boolean fire(Event event) {
            if (syncing && event instanceof ChangeListener.ChangeEvent) return false;
            return super.fire(event);
        }
        void accepted(boolean checked) { if (callback != null) callback.accept(checked); }
        void quietChecked(boolean value) { super.setChecked(value); }
        @Override public void setChecked(boolean value) {
            if (syncing) super.setChecked(value); else UiCheckboxGroup.this.setChecked(key, value);
        }
        @Override protected void activated() { if (userCanChange(key)) super.activated(); }
    }
}
