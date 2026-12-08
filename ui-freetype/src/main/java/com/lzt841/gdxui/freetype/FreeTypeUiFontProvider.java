package com.lzt841.gdxui.freetype;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.PixmapPacker;
import com.badlogic.gdx.graphics.g2d.GlyphLayout.GlyphRun;
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.IntIntMap;
import com.badlogic.gdx.utils.IntSet;
import com.lzt841.gdxui.UiFontProvider;

import java.util.IdentityHashMap;
import java.util.EnumMap;
import java.util.Map;

/** FreeType-backed, per-code-point glyph rasterizer for desktop and mobile GL backends. */
public final class FreeTypeUiFontProvider implements UiFontProvider, Disposable {
    private static final String STARTER_SYMBOLS = " ?!.,:;+-*/=()[]{}<>_#%&@'\"\\|~^$€£¥…—–•×÷←↑→↓✓●○□≤≥∞";
    private static final String LATIN_STARTER = uniqueCharacters(FreeTypeFontGenerator.DEFAULT_CHARS + STARTER_SYMBOLS);
    // Code and editor text commonly use printable ASCII. Keep the Mono atlas
    // starter small; UiFonts requests any accented or non-Latin glyph on demand.
    private static final String MONO_STARTER = uniqueCharacters(FreeTypeFontGenerator.DEFAULT_CHARS);
    private static final int MAX_TEXTURE_SIZE = 1024;
    /** Two transparent pixels protect linear filtering without wasting mipmap gutters. */
    private static final int ATLAS_PADDING = 2;
    private final Map<BitmapFont, Entry> entries = new IdentityHashMap<BitmapFont, Entry>();
    private final EnumMap<Face, Entry> primaryEntries = new EnumMap<Face, Entry>(Face.class);
    private final GlyphRun uploadRun = new GlyphRun();
    private boolean disposed;

    public FreeTypeUiFontProvider() {
        // Bound individual atlas pages while allowing additional pages on demand.
        FreeTypeFontGenerator.setMaxTextureSize(MAX_TEXTURE_SIZE);
    }

    @Override public BitmapFont create(Face face, int rasterSize) {
        if (disposed) throw new IllegalStateException("Font provider has been disposed");
        String resource = resourceFor(face);
        FileHandle file = Gdx.files.internal(resource);
        if (!file.exists()) file = Gdx.files.classpath(resource);
        if (!file.exists()) throw new IllegalStateException("Missing font source: " + resource);

        FreeTypeFontGenerator generator = new FreeTypeFontGenerator(file);
        FreeTypeFontGenerator.FreeTypeFontParameter parameter = new FreeTypeFontGenerator.FreeTypeFontParameter();
        PixmapPacker packer = createAtlasPacker();
        parameter.packer = packer;
        parameter.size = rasterSize;
        parameter.incremental = true;
        parameter.characters = starterCharacters(face);
        // Preserve more of the TTF outline at UI sizes; stronger grid fitting
        // made diagonals and rounded strokes look stair-stepped after scaling.
        configureAntialiasing(parameter);
        parameter.renderCount = 1;
        // JetBrains Mono has no kerning pairs; asking FreeType to probe the
        // starter set adds quadratic native work without changing its layout.
        parameter.kerning = face != Face.CJK && face != Face.MONO;
        configureTextureSampling(parameter);
        BitmapFont font;
        UiFreeTypeFontData data = new UiFreeTypeFontData();
        try {
            font = generator.generateFont(parameter, data);
        } catch (RuntimeException exception) {
            disposePacker(packer);
            packer.dispose();
            generator.dispose();
            throw exception;
        }
        font.setUseIntegerPositions(false);
        font.getData().markupEnabled = false;
        data.bindRenderRegions(font.getRegions());
        Entry entry = new Entry(generator, (FreeTypeFontGenerator.FreeTypeBitmapFontData) font.getData(), face, packer);
        entries.put(font, entry);
        if (!primaryEntries.containsKey(face)) primaryEntries.put(face, entry);
        return font;
    }

    static String starterCharacters(Face face) {
        if (face == Face.CJK) return "?";
        return face == Face.MONO ? MONO_STARTER : LATIN_STARTER;
    }

    private static String uniqueCharacters(String characters) {
        // FreeType visits the original character array for its height scan,
        // packing sort and pairwise kerning probes, even when glyphs are cached.
        // Retain the complete starter coverage without repeating those probes.
        IntSet seen = new IntSet(characters.length());
        StringBuilder unique = new StringBuilder(characters.length());
        for (int i = 0; i < characters.length(); i++) {
            char character = characters.charAt(i);
            if (seen.add(character)) unique.append(character);
        }
        return unique.toString();
    }

    /** Mip selection softened the small UI glyphs; sample the full-resolution atlas directly. */
    static void configureTextureSampling(FreeTypeFontGenerator.FreeTypeFontParameter parameter) {
        parameter.genMipMaps = false;
        parameter.minFilter = Texture.TextureFilter.Linear;
        parameter.magFilter = Texture.TextureFilter.Linear;
    }

    /** Favor outline fidelity and slightly strengthen grayscale edge coverage at UI sizes. */
    static void configureAntialiasing(FreeTypeFontGenerator.FreeTypeFontParameter parameter) {
        parameter.hinting = FreeTypeFontGenerator.Hinting.AutoSlight;
        parameter.gamma = 0.8f;
    }

    private String resourceFor(Face face) {
        switch (face) {
            case MEDIUM: return "gdxui/fonts/inter-medium.ttf";
            case MONO: return "gdxui/fonts/jetbrains-mono.ttf";
            case CJK: return "gdxui/fonts/noto-sans-sc.ttf";
            default: return "gdxui/fonts/inter-regular.ttf";
        }
    }

    static PixmapPacker createAtlasPacker() {
        return new PixmapPacker(MAX_TEXTURE_SIZE, MAX_TEXTURE_SIZE,
            Pixmap.Format.RGBA8888, ATLAS_PADDING, false);
    }

    @Override public boolean supports(Face face, int codePoint) {
        if (disposed || codePoint < 0 || codePoint > Character.MAX_VALUE) return false;
        // Probe only through the CJK source for glyphs outside the Latin ranges.
        Entry entry = primaryEntries.get(face);
        return entry != null && supports(entry, codePoint);
    }

    private static boolean supports(Entry entry, int codePoint) {
        int cached = entry.coverage.get(codePoint, 0);
        if (cached != 0) return cached > 0;
        boolean supported = entry.generator.hasGlyph(codePoint);
        entry.coverage.put(codePoint, supported ? 1 : -1); return supported;
    }

    @Override public boolean generateGlyph(BitmapFont font, int codePoint) {
        Entry entry = entries.get(font);
        if (entry == null || codePoint < 0 || codePoint > Character.MAX_VALUE
            || !supports(entry, codePoint))
            return false;
        BitmapFont.Glyph generated = entry.data.getGlyph((char) codePoint);
        return generated != null && generated != entry.data.missingGlyph;
    }

    @Override public void flush(BitmapFont font) {
        Entry entry = entries.get(font);
        if (entry == null) return;
        // FreeType packs each requested glyph into a CPU-side page. Calling getGlyphs
        // once after the frame batch uploads the changed page only once per face/frame.
        uploadRun.glyphs.clear(); uploadRun.xAdvances.clear();
        entry.data.getGlyphs(uploadRun, "?", 0, 1, null);
    }

    @Override public void dispose(BitmapFont font) {
        Entry entry = entries.remove(font);
        if (entry == null) return;
        if (primaryEntries.get(entry.face) == entry) {
            primaryEntries.remove(entry.face);
            for (Entry remaining : entries.values()) if (remaining.face == entry.face) {
                primaryEntries.put(entry.face, remaining);
                break;
            }
        }
        font.setOwnsTexture(false);
        font.dispose();
        disposePacker(entry.packer);
        entry.data.dispose();
        entry.generator.dispose();
    }

    private static void disposePacker(PixmapPacker packer) {
        for (PixmapPacker.Page page : packer.getPages()) {
            Texture texture = page.getTexture();
            if (texture != null) texture.dispose();
        }
    }

    @Override public void dispose() {
        if (disposed) return;
        disposed = true;
        for (BitmapFont font : entries.keySet().toArray(new BitmapFont[0])) dispose(font);
        entries.clear();
        primaryEntries.clear();
    }

    private static final class Entry {
        final FreeTypeFontGenerator generator;
        final FreeTypeFontGenerator.FreeTypeBitmapFontData data;
        final Face face;
        final PixmapPacker packer;
        final IntIntMap coverage = new IntIntMap();
        Entry(FreeTypeFontGenerator generator, FreeTypeFontGenerator.FreeTypeBitmapFontData data,
              Face face, PixmapPacker packer) {
            this.generator = generator;
            this.data = data;
            this.face = face;
            this.packer = packer;
        }
    }
}
