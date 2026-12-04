package com.lzt841.gdxui;

import com.badlogic.gdx.graphics.Color;

/** Semantic palette shared by every GdxUI component. Colors are treated as read-only. */
public final class UiTheme {
    public final boolean dark;
    public final Color background, surface, surfaceAlt, control, hover, border;
    public final Color text, muted, subtle, accent, accentHover, accentSoft;
    public final Color success, warning, danger, overlay;

    public UiTheme(boolean dark, Color background, Color surface, Color surfaceAlt,
                   Color control, Color hover, Color border, Color text, Color muted,
                   Color subtle, Color accent, Color accentHover, Color accentSoft,
                   Color success, Color warning, Color danger, Color overlay) {
        this.dark = dark;
        this.background = new Color(background);
        this.surface = new Color(surface);
        this.surfaceAlt = new Color(surfaceAlt);
        this.control = new Color(control);
        this.hover = new Color(hover);
        this.border = new Color(border);
        this.text = new Color(text);
        this.muted = new Color(muted);
        this.subtle = new Color(subtle);
        this.accent = new Color(accent);
        this.accentHover = new Color(accentHover);
        this.accentSoft = new Color(accentSoft);
        this.success = new Color(success);
        this.warning = new Color(warning);
        this.danger = new Color(danger);
        this.overlay = new Color(overlay);
    }

    public static UiTheme light() {
        return new UiTheme(false, hex("F7F8FA"), hex("FFFFFF"), hex("F7F8FA"),
            hex("FFFFFF"), hex("F0F1F5"), hex("E6E8EE"), hex("1C2333"),
            hex("687184"), hex("929AAC"), hex("7357E8"), hex("6246D5"),
            hex("F0EDFF"), hex("23A477"), hex("D89627"), hex("E05664"),
            new Color(.09f, .12f, .20f, .34f));
    }

    public static UiTheme dark() {
        return new UiTheme(true, hex("111318"), hex("1A1D25"), hex("151820"),
            hex("20242E"), hex("2A2F3B"), hex("303541"), hex("EEF0F6"),
            hex("A0A8BB"), hex("6F798F"), hex("A18AFF"), hex("B49FFF"),
            hex("2C2547"), hex("51CEA1"), hex("E7B85C"), hex("F17A89"),
            new Color(.02f, .03f, .05f, .64f));
    }

    /** Returns a new palette with an application-specific accent. */
    public UiTheme withAccent(Color value) {
        Color active = new Color(value).lerp(dark ? Color.WHITE : Color.BLACK, .13f);
        Color soft = new Color(surface).lerp(value, dark ? .20f : .09f);
        return new UiTheme(dark, background, surface, surfaceAlt, control, hover,
            border, text, muted, subtle, value, active, soft, success, warning, danger, overlay);
    }

    private static Color hex(String value) { return Color.valueOf(value); }
}
