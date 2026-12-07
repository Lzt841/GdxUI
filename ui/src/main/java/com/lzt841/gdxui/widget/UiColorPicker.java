package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.utils.Disposable;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiIcon;
import com.lzt841.gdxui.UiKeyboardCapture;
import com.lzt841.gdxui.UiMotion;
import com.lzt841.gdxui.UiTokens;

import java.util.function.Consumer;
import java.util.LinkedHashMap;
import java.util.Map;

/** Touch/mouse HSV picker with reusable GPU gradients and a compact color swatch row. */
public final class UiColorPicker extends UiButton {
    private static final Color[] DEFAULT_SWATCHES = {
        Color.valueOf("#5B6CFF"), Color.valueOf("#8A63D2"), Color.valueOf("#D35A8A"),
        Color.valueOf("#E66B55"), Color.valueOf("#E6A33A"), Color.valueOf("#55A97A"),
        Color.valueOf("#2D9FB0"), Color.valueOf("#202633"), Color.WHITE, Color.BLACK
    };
    private Color value = new Color(0x7357E8FF);
    private float captionRed = Float.NaN, captionGreen, captionBlue, captionAlpha;
    private String caption;
    private Color[] swatches = copy(DEFAULT_SWATCHES);
    private final Map<String, Color> namedPresets = new LinkedHashMap<>();
    private Consumer<Color> change;
    private Consumer<Map<String, Color>> presetsChange;
    private Popup popup;

    public UiColorPicker(UiContext ui) {
        super(ui, "", UiButton.Variant.SECONDARY);
        setSize(176, UiTokens.HEIGHT_CONTROL);
        leftAligned(true).trailingIcon(UiIcon.CHEVRON_DOWN);
        accessibleName(ui.tr("color.choose"));
    }
    public UiColorPicker(UiContext ui, Color initial) { this(ui); if (initial != null) value = new Color(initial); }
    @Override public UiColorPicker onClick(Runnable callback) { super.onClick(callback); return this; }
    public Color getValue() { return new Color(value); }
    public Color[] getSwatches() { return activeSwatches(); }
    private Color[] activeSwatches() {
        if (namedPresets.isEmpty()) return copy(swatches);
        Color[] result = new Color[Math.min(10, namedPresets.size())];
        int index = 0;
        for (Color color : namedPresets.values()) { if (index == result.length) break; result[index++] = new Color(color); }
        return result;
    }
    /** Replaces the preset palette. Up to ten colors fit the two-row picker layout. */
    public UiColorPicker swatches(Color... colors) {
        if (colors == null) { swatches = new Color[0]; }
        else {
            if (colors.length > 10) throw new IllegalArgumentException("At most ten preset colors are supported");
            swatches = copy(colors);
        }
        ui.requestRendering();
        return this;
    }
    /** Adds or replaces a named preset color. Names are stable identifiers for app preferences. */
    public UiColorPicker savePreset(String name, Color color) {
        if (name == null || name.trim().isEmpty() || color == null)
            throw new IllegalArgumentException("Preset name and color are required");
        String key = name.trim();
        if (!namedPresets.containsKey(key) && namedPresets.size() >= 10)
            throw new IllegalStateException("At most ten saved color presets are supported");
        namedPresets.put(key, new Color(color));
        notifyPresetsChanged();
        ui.requestRendering(); return this;
    }
    /** Loads colors previously returned by {@link #getNamedPresets()} from application preferences. */
    public UiColorPicker presets(Map<String, Color> saved) {
        namedPresets.clear();
        if (saved != null) for (Map.Entry<String, Color> entry : saved.entrySet()) {
            if (entry.getKey() != null && !entry.getKey().trim().isEmpty() && entry.getValue() != null) {
                if (namedPresets.size() == 10) break;
                namedPresets.put(entry.getKey().trim(), new Color(entry.getValue()));
            }
        }
        notifyPresetsChanged();
        ui.requestRendering(); return this;
    }
    public Map<String, Color> getNamedPresets() {
        Map<String, Color> result = new LinkedHashMap<>();
        for (Map.Entry<String, Color> entry : namedPresets.entrySet()) result.put(entry.getKey(), new Color(entry.getValue()));
        return result;
    }
    public UiColorPicker removePreset(String name) { if (name != null && namedPresets.remove(name.trim()) != null) { notifyPresetsChanged(); ui.requestRendering(); } return this; }
    /** Receives deep-copied preset data after edits so applications can persist it in Preferences. */
    public UiColorPicker onPresetsChange(Consumer<Map<String, Color>> listener) { presetsChange = listener; return this; }
    private void notifyPresetsChanged() {
        if (presetsChange == null) return;
        if (!namedPresets.isEmpty()) { presetsChange.accept(getNamedPresets()); return; }
        Map<String, Color> snapshot = new LinkedHashMap<>();
        for (int i = 0; i < swatches.length; i++) snapshot.put("Preset " + (i + 1), new Color(swatches[i]));
        presetsChange.accept(snapshot);
    }
    /** Replaces a palette slot, useful for a user-editable preset row. */
    public UiColorPicker editPreset(int index, Color color) {
        Color[] active = activeSwatches();
        if (index < 0 || index >= active.length || color == null) throw new IllegalArgumentException("Invalid preset");
        if (namedPresets.isEmpty()) swatches[index].set(color);
        else { String key = new java.util.ArrayList<>(namedPresets.keySet()).get(index); namedPresets.get(key).set(color); notifyPresetsChanged(); }
        if (namedPresets.isEmpty()) notifyPresetsChanged();
        ui.requestRendering(); return this;
    }
    public UiColorPicker removePreset(int index) {
        if (!namedPresets.isEmpty()) {
            if (index < 0 || index >= namedPresets.size()) return this;
            String key = new java.util.ArrayList<>(namedPresets.keySet()).get(index);
            namedPresets.remove(key); notifyPresetsChanged(); ui.requestRendering(); return this;
        }
        if (index < 0 || index >= swatches.length) return this;
        Color[] next = new Color[swatches.length - 1];
        System.arraycopy(swatches, 0, next, 0, index); System.arraycopy(swatches, index + 1, next, index, next.length - index);
        swatches = next; notifyPresetsChanged(); ui.requestRendering(); return this;
    }
    public UiColorPicker setValue(Color color) {
        if (color == null) throw new IllegalArgumentException("Color is required");
        value.set(color);
        if (popup != null) popup.syncValue();
        ui.requestRendering(); return this;
    }
    public UiColorPicker onChange(Consumer<Color> listener) { change = listener; return this; }
    public boolean isOpen() { return popup != null && popup.getStage() != null; }
    public void open() {
        if (isDisabled() || isOpen() || getStage() == null) return;
        popup = new Popup(getStage()); getStage().addActor(popup); getStage().setKeyboardFocus(popup);
        getStage().setScrollFocus(popup); ui.requestRendering();
    }
    public void close() {
        if (popup == null) return;
        Stage stage = popup.getStage();
        com.badlogic.gdx.scenes.scene2d.Actor focus = stage == null ? null : stage.getKeyboardFocus();
        boolean restore = focus == popup || focus != null && focus.isDescendantOf(popup);
        Popup closing = popup;
        closing.remove(); closing.dispose(); popup = null;
        if (stage != null) {
            if (restore) stage.setKeyboardFocus(getStage() == stage ? this : null);
            stage.setScrollFocus(closing.previousScroll != null && closing.previousScroll.getStage() == stage ? closing.previousScroll : null);
        }
        ui.requestRendering();
    }
    @Override protected void activated() { if (isOpen()) close(); else open(); super.activated(); }
    @Override public void setDisabled(boolean disabled) { super.setDisabled(disabled); if (disabled) close(); }
    @Override protected void interactionCancelled() { super.interactionCancelled(); close(); }
    @Override public boolean remove() { close(); return super.remove(); }

    private void update(float hue, float saturation, float brightness) {
        Color target = popup == null ? value : popup.draft;
        Color next = fromHsv(hue, saturation, brightness, target.a);
        if (target.r == next.r && target.g == next.g && target.b == next.b && target.a == next.a) return;
        target.set(next);
        if (popup != null && popup.hexField != null) popup.hexField.setText(toHex(target));
        ui.requestRendering();
    }

    @Override public void draw(Batch batch, float parentAlpha) {
        setText(caption());
        accessibleName(ui.tr("color.choose"));
        indicator(value).selected(isOpen());
        super.draw(batch, parentAlpha);
    }
    String caption() {
        if (caption == null || captionRed != value.r || captionGreen != value.g || captionBlue != value.b || captionAlpha != value.a) {
            caption = toHex(value);
            captionRed = value.r; captionGreen = value.g; captionBlue = value.b; captionAlpha = value.a;
        }
        return caption;
    }
    @Override public float getPrefWidth() { return 176; }
    @Override public float getPrefHeight() { return UiTokens.HEIGHT_CONTROL; }

    private final class Popup extends com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup implements Disposable, UiKeyboardCapture, com.lzt841.gdxui.UiBackHandler {
        @Override public boolean onBack() {
            if (popup != this || getStage() == null) return false;
            close();
            return true;
        }

        private static final int GRADIENT = 128;
        private static final float PANEL_WIDTH = 320, PANEL_HEIGHT = 520;
        private static final float SV_LEFT = 16, SV_BOTTOM = 264, SV_WIDTH = 236, SV_HEIGHT = 188;
        private static final float HUE_LEFT = 278, HUE_WIDTH = 18;
        private static final float ALPHA_LEFT = 44, ALPHA_BOTTOM = 224, ALPHA_WIDTH = 252;
        private final Texture saturationTexture, hueTexture, alphaTexture;
        private final UiTextField hexField;
        private final Color draft;
        private final Color[] draftSwatches;
        private final PickerPopupLayout viewport = new PickerPopupLayout();
        private final com.badlogic.gdx.scenes.scene2d.Actor previousScroll;
        private float x, y, hue, saturation, brightness;
        private boolean draggingSat, draggingHue, draggingAlpha, hexFocused;
        private int renderedHue = -1, renderedRgb = -1, activePointer = -1;
        private int pressedSwatch = -1;
        private boolean editingPresets, tabBackwards;
        private boolean presetsEdited;
        private final UiButton editPresetsButton, cancelButton, confirmButton;
        private float openProgress, footerExtraHeight;
        Popup(Stage stage) {
            previousScroll = stage.getScrollFocus();
            setTransform(false);
            draft = new Color(value);
            draftSwatches = activeSwatches();
            float[] hsv = toHsv(draft); hue = hsv[0]; saturation = hsv[1]; brightness = hsv[2];
            saturationTexture = makeSaturation(hue);
            hueTexture = makeHue();
            alphaTexture = makeAlpha();
            hexField = new UiTextField(ui, "#RRGGBBAA");
            hexField.setName("color-picker-hex");
            hexField.setText(toHex(draft));
            hexField.onChange(text -> hexField.error(false));
            hexField.onSubmit(() -> applyHex(hexField.getText()));
            addActor(hexField);
            editPresetsButton = new UiButton(ui, "").icon(UiIcon.EDIT);
            editPresetsButton.setName("color-picker-edit-presets");
            editPresetsButton.accessibleName(ui.tr("color.editPresets"));
            editPresetsButton.onClick(() -> {
                editingPresets = !editingPresets;
                editPresetsButton.selected(editingPresets);
                editPresetsButton.accessibleName(ui.tr(editingPresets ? "color.editingPresets" : "color.editPresets"));
                ui.requestRendering();
            });
            addActor(editPresetsButton);
            cancelButton = new UiButton(ui, "").localize("action.cancel").onClick(UiColorPicker.this::close);
            cancelButton.setName("color-picker-cancel");
            confirmButton = new UiButton(ui, "", UiButton.Variant.PRIMARY).localize("action.confirm").onClick(this::confirm);
            confirmButton.setName("color-picker-confirm");
            addActor(cancelButton);
            addActor(confirmButton);
            layoutPopup(stage);
            getColor().a = ui.isReducedMotion() ? 1 : 0;
            addListener(new InputListener() {
                @Override public boolean touchDown(InputEvent event, float px, float py, int pointer, int button) {
                    if (button != Input.Buttons.LEFT || activePointer != -1) return false;
                    if (event.getTarget() == hexField || event.getTarget().isDescendantOf(hexField)
                        || PickerPopupSupport.isButtonTarget(event.getTarget())) return false;
                    if (viewport.navigate(px, py)) { positionContent(); ui.requestRendering(); return true; }
                    if (!viewport.containsPanel(px, py)) { close(); return true; }
                    if (!viewport.containsView(px, py)) return true;
                    getStage().setKeyboardFocus(Popup.this);
                    if (inside(px, py, 16, 64, PANEL_WIDTH - 32, 88)) {
                        int swatch = swatchAt(px, py);
                        if (swatch >= 0) { activePointer = pointer; pressedSwatch = swatch; }
                        return true;
                    }
                    if (inside(px, py, ALPHA_LEFT - 8, 208, ALPHA_WIDTH + 16, 44)) {
                        activePointer = pointer; draggingAlpha = true; selectAlpha(px); return true;
                    }
                    if (inside(px, py, SV_LEFT, SV_BOTTOM, SV_WIDTH, SV_HEIGHT)) {
                        activePointer = pointer; draggingSat = true; selectSat(px, py); return true;
                    }
                    if (inside(px, py, HUE_LEFT - 13, SV_BOTTOM, 44, SV_HEIGHT)) {
                        activePointer = pointer; draggingHue = true; selectHue(py); return true;
                    }
                    return true;
                }
                @Override public void touchDragged(InputEvent event, float px, float py, int pointer) {
                    if (pointer != activePointer) return;
                    if (draggingSat) selectSat(px, py);
                    else if (draggingHue) selectHue(py);
                    else if (draggingAlpha) selectAlpha(px);
                }
                @Override public void touchUp(InputEvent event, float px, float py, int pointer, int button) {
                    if (pointer != activePointer) return;
                    if (pressedSwatch >= 0) {
                        int index = pressedSwatch; pressedSwatch = -1; activePointer = -1;
                        if (!event.isTouchFocusCancel() && swatchAt(px, py) == index) {
                            if (editingPresets) {
                                if (index >= 0 && index < draftSwatches.length) {
                                    draftSwatches[index].set(draft);
                                    presetsEdited = true;
                                    ui.requestRendering();
                                }
                            }
                            else applySwatch(index);
                        }
                        return;
                    }
                    activePointer = -1;
                    draggingSat = draggingHue = draggingAlpha = false;
                }
                @Override public boolean scrolled(InputEvent event, float px, float py, float amountX, float amountY) {
                    viewport.scroll(amountX * 44, amountY * 44); positionContent(); ui.requestRendering(); return true;
                }
                @Override public boolean keyDown(InputEvent event, int keycode) {
                    if (keycode == Input.Keys.ESCAPE) { close(); return true; }
                    if (keycode == Input.Keys.TAB) {
                        PickerPopupSupport.focusNext(Popup.this, viewport, tabBackwards);
                        positionContent(); ui.requestRendering();
                        return true;
                    }
                    if (PickerPopupSupport.isButtonTarget(event.getTarget())) return false;
                    // A child's Enter submission bubbles to this listener even
                    // when it was handled. Keep editing open after applying hex.
                    if (event.getTarget() == hexField || event.getTarget().isDescendantOf(hexField)) return false;
                    if (keycode == Input.Keys.ENTER) { confirm(); return true; }
                    if (keycode == Input.Keys.LEFT) { saturation = Math.max(0, saturation - .01f); update(hue, saturation, brightness); return true; }
                    if (keycode == Input.Keys.RIGHT) { saturation = Math.min(1, saturation + .01f); update(hue, saturation, brightness); return true; }
                    if (keycode == Input.Keys.UP) { brightness = Math.min(1, brightness + .01f); update(hue, saturation, brightness); return true; }
                    if (keycode == Input.Keys.DOWN) { brightness = Math.max(0, brightness - .01f); update(hue, saturation, brightness); return true; }
                    if (keycode == Input.Keys.PAGE_UP) { hue = Math.min(1, hue + .01f); refreshSaturationTexture(); update(hue, saturation, brightness); return true; }
                    if (keycode == Input.Keys.PAGE_DOWN) { hue = Math.max(0, hue - .01f); refreshSaturationTexture(); update(hue, saturation, brightness); return true; }
                    if (keycode == Input.Keys.HOME) { draft.a = 0; hexField.setText(toHex(draft)); refreshAlphaTexture(); ui.requestRendering(); return true; }
                    if (keycode == Input.Keys.END) { draft.a = 1; hexField.setText(toHex(draft)); refreshAlphaTexture(); ui.requestRendering(); return true; }
                    return false;
                }
            });
        }
        @Override public boolean capturesTab(boolean shiftDown) { tabBackwards = shiftDown; return true; }
        @Override public com.badlogic.gdx.scenes.scene2d.Actor hit(float px, float py, boolean touchable) {
            return viewport.containsView(px, py) ? super.hit(px, py, touchable) : this;
        }
        private boolean inside(float px, float py, float left, float bottom, float width, float height) {
            return px >= x + left && px < x + left + width && py >= y + bottom && py < y + bottom + height;
        }
        private int swatchAt(float px, float py) {
            Color[] palette = draftSwatches;
            for (int i = 0; i < palette.length; i++) {
                float sx = 16 + (i % 5) * ((PANEL_WIDTH - 32) / 5) + ((PANEL_WIDTH - 32) / 5 - 28) * .5f;
                float sy = i < 5 ? 112 : 68;
                // Keep the visual chip compact while exposing a 40px touch target.
                float hit = 40, hx = sx - (hit - 28) * .5f, hy = sy - (hit - 28) * .5f;
                if (inside(px, py, hx, hy, hit, hit)) return i;
            }
            return -1;
        }
        private void applySwatch(int index) {
            Color[] palette = draftSwatches;
            if (index < 0 || index >= palette.length) return;
            draft.set(palette[index]);
            float[] hsv = toHsv(draft); hue = hsv[0]; saturation = hsv[1]; brightness = hsv[2];
            hexField.setText(toHex(draft));
            refreshSaturationTexture(); refreshAlphaTexture(); ui.requestRendering();
        }
        private void layoutPopup(Stage stage) {
            setBounds(0, 0, stage.getWidth(), stage.getHeight());
            float nextExtraHeight = PickerPopupSupport.footerExtraHeight(PANEL_WIDTH, cancelButton, confirmButton, editPresetsButton);
            boolean footerChanged = footerExtraHeight != nextExtraHeight;
            footerExtraHeight = nextExtraHeight;
            com.badlogic.gdx.math.Vector2 origin = UiColorPicker.this.localToStageCoordinates(new com.badlogic.gdx.math.Vector2(0, 0));
            viewport.layout(stage.getWidth(), stage.getHeight(), PANEL_WIDTH, PANEL_HEIGHT + footerExtraHeight,
                origin.x, origin.y, UiColorPicker.this.getHeight(), false);
            positionContent();
            if (footerChanged && PickerPopupSupport.revealFocusedControl(this, viewport)) positionContent();
        }
        private void positionContent() {
            float nextExtra = PickerPopupSupport.footerExtraHeight(PANEL_WIDTH, cancelButton, confirmButton, editPresetsButton);
            if (getStage() != null && nextExtra != footerExtraHeight) { layoutPopup(getStage()); return; }
            x = viewport.contentX(); y = viewport.contentY() + footerExtraHeight;
            float hexLeft = hexLeft();
            hexField.setBounds(x + hexLeft, y + 156, PANEL_WIDTH - hexLeft - 16, 44);
            PickerPopupSupport.layoutFooter(x, y - footerExtraHeight, PANEL_WIDTH, cancelButton, confirmButton, editPresetsButton);
            editPresetsButton.accessibleName(ui.tr(editingPresets ? "color.editingPresets" : "color.editPresets"));
        }
        private float hexLeft() { return Math.max(66, 28 + ui.fonts().width(ui.tr("color.hex"), 12)); }
        private void selectSat(float px, float py) {
            saturation = MathUtils.clamp((px - x - SV_LEFT) / SV_WIDTH, 0, 1);
            brightness = MathUtils.clamp((py - y - SV_BOTTOM) / SV_HEIGHT, 0, 1);
            update(hue, saturation, brightness);
            ui.requestRendering();
        }
        private void selectHue(float py) {
            hue = MathUtils.clamp(1 - (py - y - SV_BOTTOM) / SV_HEIGHT, 0, 1);
            refreshSaturationTexture();
            update(hue, saturation, brightness);
            ui.requestRendering();
        }
        private void selectAlpha(float px) {
            float alpha = MathUtils.clamp((px - x - ALPHA_LEFT) / ALPHA_WIDTH, 0, 1);
            if (Math.abs(draft.a - alpha) < .002f) return;
            draft.a = alpha;
            hexField.setText(toHex(draft));
            ui.requestRendering();
        }
        private void syncValue() {
            draft.set(UiColorPicker.this.value);
            float[] hsv = toHsv(draft); hue = hsv[0]; saturation = hsv[1]; brightness = hsv[2];
            hexField.setText(toHex(draft));
            refreshSaturationTexture();
            refreshAlphaTexture();
        }
        private void applyHex(String input) {
            Color next = parseHex(input);
            if (next == null) { hexField.error(true); ui.requestRendering(); return; }
            draft.set(next);
            float[] hsv = toHsv(draft); hue = hsv[0]; saturation = hsv[1]; brightness = hsv[2];
            hexField.error(false); hexField.setText(toHex(draft));
            refreshSaturationTexture(); refreshAlphaTexture();
            ui.requestRendering();
        }
        private void confirm() {
            Color next = parseHex(hexField.getText());
            if (next == null) { hexField.error(true); if (getStage() != null) getStage().setKeyboardFocus(hexField); return; }
            draft.set(next);
            boolean changed = !value.equals(draft);
            value.set(draft);
            if (changed && change != null) change.accept(new Color(value));
            if (presetsEdited) {
                if (namedPresets.isEmpty()) {
                    for (int i = 0; i < Math.min(swatches.length, draftSwatches.length); i++) swatches[i].set(draftSwatches[i]);
                } else {
                    int index = 0;
                    for (Color color : namedPresets.values()) {
                        if (index >= draftSwatches.length) break;
                        color.set(draftSwatches[index++]);
                    }
                }
                notifyPresetsChanged();
            }
            close();
        }
        private void refreshSaturationTexture() {
            int hueStep = Math.round(MathUtils.clamp(hue, 0, 1) * (GRADIENT - 1));
            if (hueStep == renderedHue) return;
            renderedHue = hueStep;
            Pixmap pixmap = gradient(hueStep / (float)(GRADIENT - 1), GRADIENT, GRADIENT);
            saturationTexture.draw(pixmap, 0, 0);
            pixmap.dispose();
        }
        private Texture makeSaturation(float hue) {
            renderedHue = Math.round(MathUtils.clamp(hue, 0, 1) * (GRADIENT - 1));
            Pixmap pixmap = gradient(renderedHue / (float)(GRADIENT - 1), GRADIENT, GRADIENT);
            Texture texture = new Texture(pixmap); pixmap.dispose();
            texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear); return texture;
        }
        private Pixmap gradient(float hue, int width, int height) {
            Pixmap pixmap = new Pixmap(width, height, Pixmap.Format.RGBA8888);
            for (int py = 0; py < height; py++) for (int px = 0; px < width; px++) {
                // Pixmap rows map top-to-bottom on the drawn texture. Keep the
                // editor's value coordinate consistent with the visual top-up
                // marker coordinates used by selectSat() and draw().
                float s = px / (float)(width - 1), v = 1f - py / (float)(height - 1);
                pixmap.drawPixel(px, py, Color.rgba8888(fromHsv(hue, s, v, 1)));
            }
            return pixmap;
        }
        private Texture makeHue() {
            Pixmap pixmap = new Pixmap(8, GRADIENT, Pixmap.Format.RGBA8888);
            for (int py = 0; py < GRADIENT; py++) {
                int color = Color.rgba8888(fromHsv(py / (float)(GRADIENT - 1), 1, 1, 1));
                for (int px = 0; px < 8; px++) pixmap.drawPixel(px, py, color);
            }
            Texture texture = new Texture(pixmap); pixmap.dispose();
            texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear); return texture;
        }
        private Pixmap alphaGradient() {
            Pixmap pixmap = new Pixmap(GRADIENT, 1, Pixmap.Format.RGBA8888);
            pixmap.setBlending(Pixmap.Blending.None);
            for (int px = 0; px < GRADIENT; px++)
                pixmap.drawPixel(px, 0, Color.rgba8888(draft.r, draft.g, draft.b, px / (float)(GRADIENT - 1)));
            return pixmap;
        }
        private Texture makeAlpha() {
            renderedRgb = Color.rgb888(draft);
            Pixmap pixmap = alphaGradient();
            Texture texture = new Texture(pixmap); pixmap.dispose();
            texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear); return texture;
        }
        private void refreshAlphaTexture() {
            int rgb = Color.rgb888(draft);
            if (rgb == renderedRgb) return;
            renderedRgb = rgb;
            Pixmap pixmap = alphaGradient(); alphaTexture.draw(pixmap, 0, 0); pixmap.dispose();
        }
        @Override public void act(float delta) {
            super.act(delta);
            if (getStage() != null && (getWidth() != getStage().getWidth() || getHeight() != getStage().getHeight())) layoutPopup(getStage());
            else positionContent();
            if (openProgress < 1) {
                openProgress = UiMotion.approach(openProgress, 1, delta, UiMotion.QUICK, ui.isReducedMotion());
                getColor().a = openProgress * (2 - openProgress);
                ui.requestRendering();
            }
            com.badlogic.gdx.scenes.scene2d.Actor focus = getStage() == null ? null : getStage().getKeyboardFocus();
            if (focus == hexField && !hexFocused) {
                float hexLeft = hexLeft();
                viewport.reveal(hexLeft, 156 + footerExtraHeight, PANEL_WIDTH - hexLeft - 16, 44);
                positionContent(); ui.requestRendering();
            }
            hexFocused = focus == hexField;
            if (getStage() == null || UiColorPicker.this.getStage() != getStage()
                || focus == null || (focus != this && !focus.isDescendantOf(this)
                    && !ui.overlays().hasContextMenuFrom(this))) close();
        }
        @Override public void draw(Batch batch, float parentAlpha) {
            positionContent();
            float alpha = parentAlpha * getColor().a;
            refreshAlphaTexture();
            ui.renderer().rect(batch, 0, 0, getWidth(), getHeight(), ui.theme().overlay, alpha * .5f);
            PickerPopupSupport.frame(ui, batch, viewport, alpha);
            batch.flush();
            if (!clipBegin(viewport.viewX, viewport.viewY, viewport.viewWidth, viewport.viewHeight)) return;
            try {
            ui.fonts().drawMedium(batch, ui.tr("color.title"), x + 16,
                ui.fonts().centeredMediumBaseline(y + PANEL_HEIGHT - 56, 44, 16), 16, ui.theme().text, alpha);
            ui.renderer().line(batch, x + 16, y + 64, x + PANEL_WIDTH - 16, y + 64, 1, ui.theme().border, alpha);
            ui.fonts().draw(batch, ui.tr("color.hex"), x + 16, ui.fonts().centeredBaseline(y + 156, 44, 12), 12, ui.theme().muted, alpha);
            for (int i = 0; i < 2; i++) for (int col = 0; col < 28; col++) {
                float width = Math.min(9, ALPHA_WIDTH - col * 9);
                if (width > 0) ui.renderer().rect(batch, x + ALPHA_LEFT + col * 9, y + ALPHA_BOTTOM + i * 7, width, 7,
                    (col + i) % 2 == 0 ? ui.theme().border : ui.theme().surfaceAlt, alpha);
            }
            ui.fonts().draw(batch, "A", x + 17, ui.fonts().centeredBaseline(y + 208, 44, 12), 12, ui.theme().muted, alpha);
            float gx = x + SV_LEFT, gy = y + SV_BOTTOM, gw = SV_WIDTH, gh = SV_HEIGHT;
            float oldColor = batch.getPackedColor();
            batch.setColor(1, 1, 1, alpha);
            batch.draw(saturationTexture, gx, gy, gw, gh);
            batch.draw(hueTexture, x + HUE_LEFT, gy, HUE_WIDTH, gh);
            batch.draw(alphaTexture, x + ALPHA_LEFT, y + ALPHA_BOTTOM, ALPHA_WIDTH, 14);
            batch.setPackedColor(oldColor);
            float alphaX = x + ALPHA_LEFT + draft.a * ALPHA_WIDTH;
            ui.renderer().roundRect(batch, alphaX - 5, y + ALPHA_BOTTOM - 4, 10, 22, 5, ui.theme().surface, alpha);
            ui.renderer().border(batch, alphaX - 5, y + ALPHA_BOTTOM - 4, 10, 22, 5, 1.4f, ui.theme().accent, alpha);
            float dotX = MathUtils.clamp(gx + saturation * gw, gx + 6, gx + gw - 6);
            float dotY = MathUtils.clamp(gy + brightness * gh, gy + 6, gy + gh - 6);
            ui.renderer().border(batch, dotX - 7, dotY - 7, 14, 14, 7, 3, Color.BLACK, alpha * .45f);
            ui.renderer().border(batch, dotX - 6, dotY - 6, 12, 12, 6, 2, Color.WHITE, alpha);
            ui.renderer().border(batch, x + HUE_LEFT - 4, gy + (1 - hue) * (gh - 6), HUE_WIDTH + 8, 6, 3, 1.5f, Color.WHITE, alpha);
            Color[] palette = draftSwatches;
            for (int i = 0; i < palette.length; i++) {
                float sx = x + 16 + (i % 5) * ((PANEL_WIDTH - 32) / 5) + ((PANEL_WIDTH - 32) / 5 - 28) * .5f;
                float sy = y + (i < 5 ? 112 : 68);
                ui.renderer().roundRect(batch, sx, sy, 28, 28, 6, palette[i], alpha);
                ui.renderer().border(batch, sx, sy, 28, 28, 6, 1, ui.theme().border, alpha);
                if (near(palette[i], draft)) ui.renderer().border(batch, sx - 3, sy - 3, 34, 34, 8, 1.5f, ui.theme().accent, alpha);
            }
            editPresetsButton.selected(editingPresets);
            super.draw(batch, parentAlpha);
            } finally { batch.flush(); clipEnd(); }
        }
        @Override public void dispose() { saturationTexture.dispose(); hueTexture.dispose(); alphaTexture.dispose(); }
    }

    private static boolean near(Color a, Color b) {
        return Math.abs(a.r - b.r) < .01f && Math.abs(a.g - b.g) < .01f
            && Math.abs(a.b - b.b) < .01f && Math.abs(a.a - b.a) < .01f;
    }
    private static Color[] copy(Color[] colors) {
        Color[] result = new Color[colors == null ? 0 : colors.length];
        for (int i = 0; i < result.length; i++) result[i] = colors[i] == null ? Color.CLEAR.cpy() : new Color(colors[i]);
        return result;
    }
    static String toHex(Color color) {
        return String.format(java.util.Locale.ROOT, "#%02X%02X%02X%02X", Math.round(color.r * 255),
            Math.round(color.g * 255), Math.round(color.b * 255), Math.round(color.a * 255));
    }
    static Color parseHex(String input) {
        if (input == null) return null;
        String hex = input.trim();
        if (hex.startsWith("#")) hex = hex.substring(1);
        if (hex.length() != 3 && hex.length() != 4 && hex.length() != 6 && hex.length() != 8) return null;
        long rgba = 0;
        for (int i = 0; i < hex.length(); i++) {
            char c = hex.charAt(i);
            int digit = c >= '0' && c <= '9' ? c - '0' : c >= 'a' && c <= 'f' ? c - 'a' + 10 : c >= 'A' && c <= 'F' ? c - 'A' + 10 : -1;
            if (digit < 0) return null;
            rgba = (rgba << (hex.length() <= 4 ? 8 : 4)) | (hex.length() <= 4 ? digit * 17 : digit);
        }
        if (hex.length() == 3 || hex.length() == 6) rgba = (rgba << 8) | 255;
        return new Color((int)rgba);
    }
    static float[] toHsv(Color color) {
        float max = Math.max(color.r, Math.max(color.g, color.b));
        float min = Math.min(color.r, Math.min(color.g, color.b));
        float delta = max - min, hue;
        if (delta == 0) hue = 0;
        else if (max == color.r) hue = ((color.g - color.b) / delta) % 6;
        else if (max == color.g) hue = (color.b - color.r) / delta + 2;
        else hue = (color.r - color.g) / delta + 4;
        hue /= 6; if (hue < 0) hue++;
        return new float[] {hue, max == 0 ? 0 : delta / max, max};
    }
    static Color fromHsv(float hue, float saturation, float value, float alpha) {
        float h = (hue - (float)Math.floor(hue)) * 6;
        int sector = (int)Math.floor(h);
        float f = h - sector, p = value * (1 - saturation), q = value * (1 - f * saturation), t = value * (1 - (1 - f) * saturation);
        switch (sector % 6) {
            case 0: return new Color(value, t, p, alpha);
            case 1: return new Color(q, value, p, alpha);
            case 2: return new Color(p, value, t, alpha);
            case 3: return new Color(p, q, value, alpha);
            case 4: return new Color(t, p, value, alpha);
            default: return new Color(value, p, q, alpha);
        }
    }
}
