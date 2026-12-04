package com.lzt841.gdxui.freetype;

import com.lzt841.gdxui.UiFonts;

/** Platform launcher helper for enabling dynamic, anti-aliased font glyph loading. */
public final class UiFreeType {
    private UiFreeType() { }

    /** Installs the FreeType provider before constructing a {@code UiContext}. */
    public static void installDefault() { UiFonts.setDefaultProvider(new FreeTypeUiFontProvider()); }
}
