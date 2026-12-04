package com.lzt841.gdxui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.ObjectMap;
import com.badlogic.gdx.utils.IntSet;
import com.badlogic.gdx.utils.IntIntMap;
import com.badlogic.gdx.utils.ObjectSet;
import com.badlogic.gdx.utils.Queue;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/** Shared UI typography with per-glyph incremental loading on supported platforms. */
public final class UiFonts implements Disposable {
    /** Largest single-frame GPU upload. A user can tune for a particular device. */
    public int maxPagesPerUpdate = 1;
    /** Largest number of missing glyphs rasterized per frame when using a dynamic provider. */
    public int maxGlyphsPerUpdate = 8;

    private static volatile UiFontProvider defaultProvider;

    private final BitmapFont regular, medium, mono;
    // The Noto source is much larger than the Latin faces. Load it only when
    // text actually needs a glyph outside the selected Latin face.
    private BitmapFont cjk;
    private final UiFontProvider provider;
    private final Array<BitmapFont> allFonts = new Array<BitmapFont>();
    private final Array<BitmapFont> createdFonts = new Array<BitmapFont>();
    private final Array<BitmapFont> monoFonts = new Array<BitmapFont>();
    private final Array<Texture> ownedTextures = new Array<Texture>();
    private final Array<TextureRegion> cjkRegions = new Array<TextureRegion>();
    private final ObjectMap<Integer, Integer> pageForCodePoint = new ObjectMap<Integer, Integer>();
    private final IntSet loadedPages = new IntSet();
    private final IntSet requestedPages = new IntSet();
    private final Queue<Integer> pendingPages = new Queue<Integer>();
    private final ObjectMap<BitmapFont, UiFontProvider.Face> faceForFont = new ObjectMap<BitmapFont, UiFontProvider.Face>();
    private final ObjectMap<BitmapFont, IntSet> requestedGlyphs = new ObjectMap<BitmapFont, IntSet>();
    private final Queue<GlyphRequest> pendingGlyphs = new Queue<GlyphRequest>();
    private final Array<BitmapFont> touchedFonts = new Array<BitmapFont>();
    private final Array<Integer> generatedCjkCodePoints = new Array<Integer>();
    private final ObjectMap<UiFontProvider.Face, IntIntMap> faceCoverage = new ObjectMap<UiFontProvider.Face, IntIntMap>();
    private final ObjectMap<BitmapFont, FontTextCache> textCaches = new ObjectMap<BitmapFont, FontTextCache>();
    private final UiEmojiRenderer emojiRenderer = new UiEmojiRenderer();
    private final GlyphLayout layout = new GlyphLayout();
    private final float referenceSize;
    private final boolean ownsFonts;
    private float scaleMultiplier = 1f;
    private float fallbackWidth;
    private float fallbackHeight;
    private boolean draining, disposed;
    private int fallbackXAdvance;
    private long generation;

    /**
     * Installs a provider for subsequently constructed default font collections. Call before
     * creating a {@link UiContext}; native launchers typically install their FreeType adapter
     * here. Pass {@code null} to restore the portable pre-baked fallback.
     */
    public static void setDefaultProvider(UiFontProvider provider) { defaultProvider = provider; }

    public UiFonts() { this(defaultProvider); }

    /** Uses an application-supplied incremental glyph rasterizer. */
    public UiFonts(UiFontProvider provider) {
        this.provider = provider;
        if (provider != null) {
            // Keep dynamic glyphs close to the bundled 32px atlas resolution.
            // A 64px source was being minified too aggressively at common UI
            // sizes, where linear-only sampling exposed stair-stepped edges.
            referenceSize = 32f;
            regular = createProvided(provider, UiFontProvider.Face.REGULAR);
            medium = createProvided(provider, UiFontProvider.Face.MEDIUM);
            mono = createProvided(provider, UiFontProvider.Face.MONO);
            cjk = null;
            allFonts.add(regular, medium, mono);
            createdFonts.addAll(allFonts);
            ownsFonts = true;
            setFallbackMetrics(regular);
            return;
        }
        // The bundled bitmap atlases are authored at 32px; keep their own
        // fallback drawing scale independent from the FreeType provider.
        referenceSize = 32f;
        cjk = null;
        FileHandle latinFile = fontFile("gdxui/fonts/inter-regular.fnt");
        regular = loadEager(latinFile);
        medium = loadLatin("inter-medium");
        mono = loadLatin("jetbrains-mono");
        allFonts.add(regular, medium, mono);
        createdFonts.addAll(allFonts);
        ownsFonts = true;
        setFallbackMetrics(regular);
        loadPageIndex("gdxui/fonts/noto-sc-index.txt");
    }

    /** Supply application-specific fonts; incremental CJK loading is available on the default constructor. */
    public UiFonts(BitmapFont regular, BitmapFont medium, BitmapFont mono,
                   float referenceSize, boolean ownsFonts) {
        if (regular == null || medium == null || mono == null || referenceSize <= 0)
            throw new IllegalArgumentException("Three fonts and a positive reference size are required");
        this.regular = regular;
        this.medium = medium;
        this.mono = mono;
        this.cjk = null;
        this.provider = null;
        this.referenceSize = referenceSize;
        this.ownsFonts = ownsFonts;
        allFonts.add(regular, medium, mono);
        setFallbackMetrics(regular);
    }

    private BitmapFont createProvided(UiFontProvider provider, UiFontProvider.Face face) {
        BitmapFont font = provider.create(face, (int) referenceSize);
        if (font == null) throw new IllegalStateException("Font provider returned null for " + face);
        prepare(font);
        faceForFont.put(font, face);
        return font;
    }

    private BitmapFont loadEager(FileHandle file) {
        BitmapFont.BitmapFontData data = new BitmapFont.BitmapFontData(file, false);
        Texture texture = new Texture(imageFile(file, data.getImagePath(0)), false);
        ownTexture(texture);
        Array<TextureRegion> regions = new Array<TextureRegion>();
        regions.add(new TextureRegion(texture));
        BitmapFont font = new BitmapFont(data, regions, false);
        registerFont(font);
        return font;
    }

    private BitmapFont loadLatin(String name) {
        FileHandle file = fontFile("gdxui/fonts/" + name + ".fnt");
        BitmapFont.BitmapFontData data = new BitmapFont.BitmapFontData(file, false);
        Texture texture = new Texture(imageFile(file, data.getImagePath(0)), false);
        ownTexture(texture);
        Array<TextureRegion> regions = new Array<TextureRegion>();
        regions.add(new TextureRegion(texture));
        BitmapFont font = new BitmapFont(data, regions, false);
        prepare(font);
        return font;
    }

    private static FileHandle fontFile(String path) {
        FileHandle file = Gdx.files.internal(path);
        if (!file.exists()) file = Gdx.files.classpath(path);
        return file;
    }

    private static FileHandle imageFile(FileHandle descriptor, String path) {
        FileHandle resolved = fontFile(path);
        if (resolved.exists()) return resolved;
        // BMFont implementations may return either the page name or a path that
        // already includes the descriptor directory. Resolve the classpath path
        // first, then use only the leaf name beside the descriptor to avoid
        // producing paths such as gdxui/fonts/gdxui/fonts/inter-regular.png.
        String normalized = path.replace('\\', '/');
        int slash = normalized.lastIndexOf('/');
        String pageName = slash < 0 ? normalized : normalized.substring(slash + 1);
        FileHandle sibling = descriptor.sibling(pageName);
        if (sibling.exists()) return sibling;
        return descriptor.sibling(path);
    }

    private void ownTexture(Texture texture) {
        texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        ownedTextures.add(texture);
    }

    private void registerFont(BitmapFont font) {
        prepare(font);
        allFonts.add(font);
    }

    private static void prepare(BitmapFont font) {
        font.setUseIntegerPositions(false);
        font.getData().markupEnabled = false;
        if (font.getData().missingGlyph == null)
            font.getData().missingGlyph = font.getData().getGlyph('?');
        // Preserve the provider's minification filter: a FreeType provider may attach
        // mipmaps to supersampled glyph pages. Baked atlases are configured by ownTexture.
    }

    private void setFallbackMetrics(BitmapFont font) {
        BitmapFont.Glyph glyph = font.getData().getGlyph('?');
        fallbackXAdvance = glyph == null ? (int) referenceSize : glyph.xadvance;
        fallbackWidth = fallbackXAdvance;
        fallbackHeight = font.getLineHeight();
    }

    private void loadPageIndex(String path) {
        FileHandle file = fontFile(path);
        if (!file.exists()) return;
        BufferedReader reader = null;
        try {
            reader = new BufferedReader(new InputStreamReader(file.read(), StandardCharsets.US_ASCII));
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.length() == 0 || line.charAt(0) == '#') continue;
                int split = line.indexOf(' ');
                if (split <= 0) continue;
                int codePoint = Integer.parseInt(line.substring(0, split), 16);
                int page = Integer.parseInt(line.substring(split + 1).trim());
                pageForCodePoint.put(codePoint, page);
            }
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to read incremental CJK index " + file, exception);
        } finally {
            if (reader != null) try { reader.close(); } catch (IOException ignored) { }
        }
    }

    public BitmapFont regular() { return regular; }
    public BitmapFont medium() { return medium; }
    public BitmapFont mono() { return mono; }
    /** Shared colour emoji pipeline used by labels, fields, markdown and charts. */
    public UiEmojiRenderer emoji() { return emojiRenderer; }

    /** Additional global scale used by UiMetrics; defaults to one. */
    public float getScaleMultiplier() { return scaleMultiplier; }
    public void setScaleMultiplier(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value) || value <= 0)
            throw new IllegalArgumentException("Font scale must be finite and positive");
        if (Math.abs(scaleMultiplier - value) < .0001f) return;
        scaleMultiplier = value;
        generation++;
    }

    /** Returns true once a glyph is present in the font's atlas, without triggering lazy generation. */
    public boolean hasGlyph(int codePoint) {
        return cachedGlyph(regular, codePoint) != null || cachedGlyph(cjk, codePoint) != null;
    }

    /** Number of glyphs waiting for incremental generation. */
    public synchronized int pendingGlyphCount() { return pendingGlyphs.size; }

    /** Changes after newly requested glyphs or fallback atlas pages become available. */
    public synchronized long generation() { return generation; }

    /**
     * Independent metrics/cache for editor scaling. Shares dynamically loaded CJK
     * regions and receives new pages as the owning UiFonts loads them.
     * Dispose with this font collection or call {@link #releaseFont(BitmapFont)}.
     */
    public BitmapFont createMono(float size) {
        if (size <= 0) throw new IllegalArgumentException("Font size must be positive");
        if (provider != null) {
            BitmapFont dynamic = createProvided(provider, UiFontProvider.Face.MONO);
            dynamic.getData().setScale(size / referenceSize);
            createdFonts.add(dynamic);
            allFonts.add(dynamic);
            monoFonts.add(dynamic);
            if (cjk != null) {
                for (BitmapFont.Glyph[] row : cjk.getData().glyphs) {
                    if (row == null) continue;
                    for (BitmapFont.Glyph glyph : row) {
                        if (glyph != null && glyph.id >= 0x2E80) mirrorCjkGlyphToMonoFonts(glyph.id);
                    }
                }
            }
            return dynamic;
        }
        BitmapFont font;
        Array<TextureRegion> regions = new Array<TextureRegion>(mono.getRegions().size);
        regions.addAll(mono.getRegions());
        if (mono.getData().fontFile != null) {
            font = new BitmapFont(new BitmapFont.BitmapFontData(mono.getData().fontFile, false), regions, false);
        } else {
            font = new BitmapFont(new BitmapFont.BitmapFontData(), regions, false);
            font.getData().setScale(mono.getScaleX(), mono.getScaleY());
        }
        font.getData().setScale(size / referenceSize);
        font.setUseIntegerPositions(false);
        for (BitmapFont.Glyph[] row : mono.getData().glyphs) {
            if (row == null) continue;
            for (BitmapFont.Glyph source : row) {
                if (source == null || source.page < 0 || source.page >= regions.size) continue;
                BitmapFont.Glyph clone = cloneGlyph(source, source.page,
                    source.id >= 0x2E80);
                font.getData().setGlyphRegion(clone, regions.get(clone.page));
                font.getData().setGlyph(clone.id, clone);
            }
        }
        createdFonts.add(font);
        allFonts.add(font);
        monoFonts.add(font);
        return font;
    }

    /**
     * Queues one Unicode BMP code point's page without requiring text drawing.
     * Repeated requests are deduplicated; delivery normally occurs next update.
     */
    public synchronized void requestGlyph(int codePoint) {
        if (disposed || codePoint < 0 || codePoint > Character.MAX_VALUE) return;
        if (provider != null) {
            if (supportsCjk(codePoint)) queueGlyph(cjk, codePoint);
            return;
        }
        if (loadedPages.size > 0 && regular.getData().hasGlyph((char) codePoint)) return;
        Integer page = pageForCodePoint.get(codePoint);
        if (page == null || requestedPages.contains(page.intValue())) return;
        String pagePath = "gdxui/fonts/noto-sc-" + page + ".fnt";
        if (!fontFile(pagePath).exists()) return;
        requestedPages.add(page.intValue());
        pendingPages.addLast(page);
        requestRendering();
    }

    public synchronized int pendingPageCount() { return pendingPages.size; }
    public synchronized int loadedPageCount() { return loadedPages.size; }

    /** Load a bounded number of pre-baked CJK pages. Must be called on the GL/render thread. */
    public synchronized int update() {
        if (disposed || draining || (provider == null && maxPagesPerUpdate <= 0)
            || (provider != null && maxGlyphsPerUpdate <= 0)
            || pendingGlyphs.size == 0 && pendingPages.size == 0) return 0;
        assertRenderThread();
        int loaded = 0;
        touchedFonts.clear();
        generatedCjkCodePoints.clear();
        draining = true;
        try {
            if (provider != null) {
                while (loaded < maxGlyphsPerUpdate && pendingGlyphs.size > 0) {
                    GlyphRequest request = pendingGlyphs.removeFirst();
                    IntSet queued = requestedGlyphs.get(request.font);
                    if (queued != null) queued.remove(request.codePoint);
                    if (provider.generateGlyph(request.font, request.codePoint)) {
                        if (!touchedFonts.contains(request.font, true)) touchedFonts.add(request.font);
                        if (request.font == cjk) generatedCjkCodePoints.add(request.codePoint);
                        loaded++;
                    }
                }
                for (BitmapFont touched : touchedFonts) provider.flush(touched);
                for (Integer codePoint : generatedCjkCodePoints) mirrorCjkGlyphToMonoFonts(codePoint.intValue());
            } else {
                while (loaded < maxPagesPerUpdate && pendingPages.size > 0) {
                    loadPage(pendingPages.removeFirst().intValue());
                    loaded++;
                }
            }
        } finally { draining = false; }
        if (loaded > 0) generation++;
        if (pendingPages.size > 0 || pendingGlyphs.size > 0) requestRendering();
        return loaded;
    }

    private void loadPage(int page) {
        if (loadedPages.contains(page)) return;
        String name = String.format(java.util.Locale.ROOT, "noto-sc-%d", page);
        FileHandle file = fontFile("gdxui/fonts/" + name + ".fnt");
        BitmapFont.BitmapFontData data = new BitmapFont.BitmapFontData(file, false);
        Texture texture = new Texture(imageFile(file, data.getImagePath(0)), false);
        texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        Array<TextureRegion> pageRegions = new Array<TextureRegion>();
        pageRegions.add(new TextureRegion(texture));
        BitmapFont pageFont = new BitmapFont(data, pageRegions, false);
        TextureRegion region = pageFont.getRegion();
        for (BitmapFont target : allFonts) {
            Array<TextureRegion> regions = target.getRegions();
            int fontPage = regions.size;
            regions.add(region);
            for (BitmapFont.Glyph[] glyphRow : pageFont.getData().glyphs) {
                if (glyphRow == null) continue;
                for (BitmapFont.Glyph source : glyphRow) {
                    if (source == null) continue;
                    BitmapFont.Glyph clone = cloneGlyph(source, fontPage,
                        target == mono || monoFonts.contains(target, true));
                    target.getData().setGlyphRegion(clone, region);
                    target.getData().setGlyph(clone.id, clone);
                }
            }
        }
        ownTexture(region.getTexture());
        pageFont.dispose();
        cjkRegions.add(region);
        loadedPages.add(page);
        requestRendering();
    }

    private static BitmapFont.Glyph cloneGlyph(BitmapFont.Glyph source, int page, boolean monoStyle) {
        BitmapFont.Glyph clone = new BitmapFont.Glyph();
        clone.id = source.id;
        clone.srcX = source.srcX; clone.srcY = source.srcY;
        clone.width = source.width; clone.height = source.height;
        clone.u = source.u; clone.v = source.v; clone.u2 = source.u2; clone.v2 = source.v2;
        clone.xoffset = source.xoffset; clone.yoffset = source.yoffset + (monoStyle ? 2 : 0);
        clone.xadvance = monoStyle && source.id >= 0x2E80 ? 32 : source.xadvance;
        clone.page = page;
        clone.kerning = source.kerning;
        return clone;
    }

    /** Release a font created by {@link #createMono(float)} before this collection is disposed. */
    public void releaseFont(BitmapFont font) {
        if (font == regular || font == medium || font == mono) return;
        if (font == null || !createdFonts.removeValue(font, true)) return;
        allFonts.removeValue(font, true);
        monoFonts.removeValue(font, true);
        requestedGlyphs.remove(font);
        textCaches.remove(font);
        if (provider != null) {
            faceForFont.remove(font);
            provider.dispose(font);
        } else font.dispose();
    }

    public void draw(Batch batch, String text, float x, float top, float size, Color color, float alpha) {
        drawFont(regular, batch, text, x, top, size, color, alpha);
    }
    public void drawMedium(Batch batch, String text, float x, float top, float size, Color color, float alpha) {
        drawFont(medium, batch, text, x, top, size, color, alpha);
    }
    public void drawMono(Batch batch, String text, float x, float top, float size, Color color, float alpha) {
        drawFont(mono, batch, text, x, top, size, color, alpha);
    }

    private void drawFont(BitmapFont font, Batch batch, String value, float x, float top,
                          float size, Color color, float alpha) {
        if (value == null || value.length() == 0 || size <= 0 || alpha <= 0) return;
        size *= scaleMultiplier;
        requestText(font, value);
        if (hasEmoji(font, value)) {
            drawMixed(font, batch, value, x, top, size, color, alpha);
            return;
        }
        if (provider != null) {
            drawDynamic(font, batch, value, x, top, size, color, alpha);
            return;
        }
        float oldX = font.getData().scaleX, oldY = font.getData().scaleY;
        Color current = font.getColor();
        float r = current.r, g = current.g, b = current.b, a = current.a;
        try {
            font.getData().setScale(size / referenceSize);
            font.setColor(color.r, color.g, color.b, color.a * alpha);
            font.draw(batch, value, x, top);
        } finally {
            font.getData().setScale(oldX, oldY);
            font.setColor(r, g, b, a);
        }
    }

    /** Draws ordinary font runs and colour emoji clusters through one baseline. */
    private void drawMixed(BitmapFont font, Batch batch, String value, float x, float baseline,
                           float size, Color color, float alpha) {
        int offset = 0;
        int runStart = 0;
        float penX = x;
        float penY = baseline;
        float lineHeight = font.getLineHeight() / Math.max(.0001f, font.getData().scaleY)
            * size / referenceSize;
        while (offset < value.length()) {
            int next;
            if (UiEmojiRenderer.isEmojiAt(value, offset)) {
                next = UiEmojiRenderer.nextClusterEnd(value, offset);
                if (runStart < offset) {
                    String run = value.substring(runStart, offset);
                    drawPlainSegment(font, batch, run, penX, penY, size, color, alpha);
                    penX += advancePlain(font, run, size / scaleMultiplier);
                }
                penX += emojiRenderer.draw(batch, value.substring(offset, next), penX, penY,
                    size, alpha);
                offset = next;
                runStart = offset;
                continue;
            }
            int cp = value.codePointAt(offset);
            next = offset + Character.charCount(cp);
            if (cp == '\n') {
                if (runStart < offset) {
                    String run = value.substring(runStart, offset);
                    drawPlainSegment(font, batch, run, penX, penY, size, color, alpha);
                    penX += advancePlain(font, run, size / scaleMultiplier);
                }
                penX = x;
                penY -= lineHeight;
                offset = next;
                runStart = offset;
                continue;
            }
            offset = next;
        }
        if (runStart < value.length()) {
            String run = value.substring(runStart);
            drawPlainSegment(font, batch, run, penX, penY, size, color, alpha);
        }
    }

    private void drawPlainSegment(BitmapFont font, Batch batch, String value, float x, float baseline,
                                  float size, Color color, float alpha) {
        if (value.length() == 0) return;
        if (provider != null) {
            drawDynamic(font, batch, value, x, baseline, size, color, alpha);
            return;
        }
        float oldX = font.getData().scaleX, oldY = font.getData().scaleY;
        Color current = font.getColor();
        float r = current.r, g = current.g, b = current.b, a = current.a;
        try {
            font.getData().setScale(size / referenceSize);
            font.setColor(color.r, color.g, color.b, color.a * alpha);
            font.draw(batch, value, x, baseline);
        } finally {
            font.getData().setScale(oldX, oldY);
            font.setColor(r, g, b, a);
        }
    }

    private void requestText(BitmapFont font, String value) {
        FontTextCache cache = textCache(font);
        if (cache.requested.contains(value)) return;
        for (int offset = 0; offset < value.length();) {
            int codePoint = Character.codePointAt(value, offset);
            if (codePoint <= Character.MAX_VALUE) {
                if (provider == null) {
                    if (cachedGlyph(font, codePoint) == null) requestGlyph(codePoint);
                } else {
                    UiFontProvider.Face face = faceForFont.get(font, UiFontProvider.Face.REGULAR);
                    if (supports(face, codePoint)) {
                        if (cachedGlyph(font, codePoint) == null) queueGlyph(font, codePoint);
                    } else if (supportsCjk(codePoint)
                        && cachedGlyph(cjk, codePoint) == null) queueGlyph(cjk, codePoint);
                }
            }
            offset += Character.charCount(codePoint);
        }
        cache.rememberRequest(value);
    }

    /** Source-face coverage is immutable; do not cross JNI for every displayed character. */
    private boolean supports(UiFontProvider.Face face, int codePoint) {
        IntIntMap coverage = faceCoverage.get(face);
        if (coverage == null) { coverage = new IntIntMap(); faceCoverage.put(face, coverage); }
        int cached = coverage.get(codePoint, 0);
        if (cached != 0) return cached > 0;
        boolean supported = provider.supports(face, codePoint);
        coverage.put(codePoint, supported ? 1 : -1);
        return supported;
    }

    private FontTextCache textCache(BitmapFont font) {
        FontTextCache cache = textCaches.get(font);
        if (cache == null) { cache = new FontTextCache(); textCaches.put(font, cache); }
        return cache;
    }

    private boolean hasEmoji(BitmapFont font, String value) {
        if (value == null || value.isEmpty()) return false;
        FontTextCache cache = textCache(font);
        if (value.length() > FontTextCache.MAX_TEXT_LENGTH) return emojiRenderer.hasEmoji(value);
        if (cache.emoji.containsKey(value)) return cache.emoji.get(value, Boolean.FALSE);
        boolean result = emojiRenderer.hasEmoji(value);
        if (cache.emoji.size >= FontTextCache.MAX_ENTRIES || cache.emojiCharacters + value.length() > FontTextCache.MAX_CHARACTERS) { cache.emoji.clear(); cache.emojiCharacters = 0; }
        cache.emoji.put(value, result); cache.emojiCharacters += value.length(); return result;
    }

    /** Requests missing glyphs from text held by a raw BitmapFont consumer such as an editor. */
    public void requestMonoText(String value) { if (value != null) requestText(mono, value); }

    private synchronized void queueGlyph(BitmapFont font, int codePoint) {
        if (disposed || font == null || codePoint < 0 || codePoint > Character.MAX_VALUE
            || cachedGlyph(font, codePoint) != null) return;
        UiFontProvider.Face face = faceForFont.get(font, UiFontProvider.Face.CJK);
        if (provider == null || !supports(face, codePoint)) return;
        IntSet queued = requestedGlyphs.get(font);
        if (queued == null) { queued = new IntSet(); requestedGlyphs.put(font, queued); }
        if (queued.add(codePoint)) {
            pendingGlyphs.addLast(new GlyphRequest(font, codePoint));
            requestRendering();
        }
    }

    /** Creates the large fallback face only when a string needs one of its glyphs. */
    private synchronized boolean supportsCjk(int codePoint) {
        if (provider == null || codePoint < 0 || codePoint > Character.MAX_VALUE || disposed) return false;
        if (cjk == null) {
            cjk = createProvided(provider, UiFontProvider.Face.CJK);
            allFonts.add(cjk);
            createdFonts.add(cjk);
        }
        return supports(UiFontProvider.Face.CJK, codePoint);
    }

    private void mirrorCjkGlyphToMonoFonts(int codePoint) {
        if (cjk == null) return;
        BitmapFont.Glyph source = cachedGlyph(cjk, codePoint);
        if (source == null) return;
        Array<TextureRegion> sourceRegions = cjk.getRegions();
        for (BitmapFont target : monoFonts) {
            if (target == cjk || cachedGlyph(target, codePoint) != null || source.page < 0 || source.page >= sourceRegions.size) continue;
            Array<TextureRegion> targetRegions = target.getRegions();
            TextureRegion sourceRegion = sourceRegions.get(source.page);
            int targetPage = targetRegions.indexOf(sourceRegion, true);
            if (targetPage < 0) {
                targetPage = targetRegions.size;
                targetRegions.add(sourceRegion);
            }
            BitmapFont.Glyph clone = cloneGlyph(source, targetPage, false);
            // Dynamic sources use the same raster size, so retain their metrics.
            // The portable 32px atlas adjustment in cloneGlyph does not apply here.
            target.getData().setGlyphRegion(clone, sourceRegion);
            target.getData().setGlyph(codePoint, clone);
        }
    }

    private void drawDynamic(BitmapFont base, Batch batch, String value, float x, float baseline,
                             float size, Color color, float alpha) {
        DynamicText text = dynamicText(base, value);
        float penX = x, penY = baseline;
        float lineHeight = base.getLineHeight() / base.getData().scaleY * size / referenceSize;
        for (DynamicRun run : text.runs) {
            if (run.newline) { penX = x; penY -= lineHeight; }
            else {
                if (!run.text.isEmpty()) drawRun(run.font, batch, run.text, penX, penY, size, color, alpha);
                penX += run.advance * size / referenceSize;
            }
        }
    }
    private float drawRun(BitmapFont font, Batch batch, String value, float x, float baseline,
                          float size, Color color, float alpha) {
        float oldX = font.getData().scaleX, oldY = font.getData().scaleY;
        Color current = font.getColor();
        float r = current.r, g = current.g, b = current.b, a = current.a;
        try {
            font.getData().setScale(size / referenceSize);
            font.setColor(color.r, color.g, color.b, color.a * alpha);
            font.draw(batch, value, x, baseline);
            return cachedAdvance(font, value, size / referenceSize);
        } finally {
            font.getData().setScale(oldX, oldY);
            font.setColor(r, g, b, a);
        }
    }

    public float width(String value, float size) { return width(regular, value, size); }
    public float mediumWidth(String value, float size) { return width(medium, value, size); }
    public float monoWidth(String value, float size) { return width(mono, value, size); }

    /** Pen movement including spaces and final side bearings, for adjacent text runs. */
    public float advance(String value, float size) { return advance(regular, value, size); }
    public float mediumAdvance(String value, float size) { return advance(medium, value, size); }
    public float monoAdvance(String value, float size) { return advance(mono, value, size); }

    /**
     * Returns the pen position at each supplied UTF-16 boundary in one pass.
     * The boundaries are normally grapheme boundaries from {@code UiTextBoundary}.
     * Unlike summing one-glyph measurements, this preserves pair kerning and the
     * same font/fallback runs used by the renderer, which keeps editor hit testing
     * aligned with the visible insertion point even in long Latin text.
     */
    public float[] caretAdvances(String value, int[] boundaries, float size) {
        return caretAdvances(regular, value, boundaries, size);
    }

    /** Grapheme caret positions using the same medium face as bold rendered text. */
    public float[] mediumCaretAdvances(String value, int[] boundaries, float size) {
        return caretAdvances(medium, value, boundaries, size);
    }

    /** Grapheme caret positions using the same monospace face as code. */
    public float[] monoCaretAdvances(String value, int[] boundaries, float size) {
        return caretAdvances(mono, value, boundaries, size);
    }

    private float[] caretAdvances(BitmapFont base, String value, int[] boundaries, float size) {
        if (boundaries == null || boundaries.length == 0) return new float[] {0};
        float[] result = new float[boundaries.length];
        if (value == null || value.isEmpty() || size <= 0) return result;
        requestText(base, value);
        float scaled = size * scaleMultiplier;
        float pen = 0;
        BitmapFont previousFont = null;
        BitmapFont.Glyph previousGlyph = null;
        for (int boundaryIndex = 1; boundaryIndex < boundaries.length; boundaryIndex++) {
            int start = Math.max(0, Math.min(value.length(), boundaries[boundaryIndex - 1]));
            int end = Math.max(start, Math.min(value.length(), boundaries[boundaryIndex]));
            if (UiEmojiRenderer.isEmojiAt(value, start)) {
                pen += emojiRenderer.advance(value.substring(start, end), scaled);
                previousFont = null;
                previousGlyph = null;
            } else {
                for (int offset = start; offset < end;) {
                    int codePoint = Character.codePointAt(value, offset);
                    offset += Character.charCount(codePoint);
                    if (codePoint == '\n' || codePoint == '\r') {
                        previousFont = null;
                        previousGlyph = null;
                        continue;
                    }
                    BitmapFont selected = base;
                    UiFontProvider.Face face = faceForFont.get(base, UiFontProvider.Face.REGULAR);
                    boolean cjkCharacter = codePoint <= Character.MAX_VALUE && provider != null
                        && !supports(face, codePoint) && supportsCjk(codePoint);
                    if (cjkCharacter) selected = cjk;
                    BitmapFont.Glyph glyph = cachedGlyph(selected, codePoint);
                    if (glyph == null) glyph = selected.getData().missingGlyph;
                    float factor = scaled / referenceSize;
                    if (glyph == null) {
                        pen += cjkCharacter ? scaled : fallbackXAdvance * factor;
                        previousFont = null;
                        previousGlyph = null;
                        continue;
                    }
                    if (previousGlyph != null && previousFont == selected && codePoint <= Character.MAX_VALUE)
                        pen += previousGlyph.getKerning((char)codePoint) * factor;
                    pen += glyph.xadvance * factor;
                    if (provider == null && codePoint <= Character.MAX_VALUE
                        && cachedGlyph(selected, codePoint) == null && codePoint >= 0x2E80
                        && pageForCodePoint.containsKey(codePoint))
                        pen += (referenceSize - fallbackXAdvance) * factor;
                    previousFont = selected;
                    previousGlyph = glyph;
                }
            }
            result[boundaryIndex] = pen;
        }
        return result;
    }

    private float advance(BitmapFont base, String value, float size) {
        if (hasEmoji(base, value)) return mixedAdvance(base, value, size);
        return advancePlain(base, value, size);
    }

    private float mixedAdvance(BitmapFont base, String value, float size) {
        if (value == null || value.length() == 0 || size <= 0) return 0;
        float scaledSize = size * scaleMultiplier;
        float current = 0, widest = 0;
        int offset = 0, runStart = 0;
        while (offset < value.length()) {
            if (UiEmojiRenderer.isEmojiAt(value, offset)) {
                if (runStart < offset) current += advancePlain(base, value.substring(runStart, offset), size);
                int next = UiEmojiRenderer.nextClusterEnd(value, offset);
                current += emojiRenderer.advance(value.substring(offset, next), scaledSize);
                offset = next; runStart = offset;
                continue;
            }
            int cp = value.codePointAt(offset);
            int next = offset + Character.charCount(cp);
            if (cp == '\n') {
                if (runStart < offset) current += advancePlain(base, value.substring(runStart, offset), size);
                widest = Math.max(widest, current); current = 0;
                offset = next; runStart = offset;
                continue;
            }
            offset = next;
        }
        if (runStart < value.length()) current += advancePlain(base, value.substring(runStart), size);
        return Math.max(widest, current);
    }

    private float advancePlain(BitmapFont base, String value, float size) {
        if (value == null || value.isEmpty() || size <= 0) return 0;
        size *= scaleMultiplier;
        requestText(base, value);
        if (provider == null) return cachedAdvance(base, value, size / referenceSize);
        UiFontProvider.Face face = faceForFont.get(base, UiFontProvider.Face.REGULAR);
        float current = 0, widest = 0;
        BitmapFont previousFont = null;
        BitmapFont.Glyph previous = null;
        for (int offset = 0; offset < value.length();) {
            int codePoint = Character.codePointAt(value, offset);
            offset += Character.charCount(codePoint);
            if (codePoint == '\r') continue;
            if (codePoint == '\n') {
                widest = Math.max(widest, current); current = 0;
                previousFont = null; previous = null;
                continue;
            }
            BitmapFont selected = codePoint <= Character.MAX_VALUE && !supports(face, codePoint)
                && supportsCjk(codePoint) ? cjk : base;
            BitmapFont.Glyph glyph = cachedGlyph(selected, codePoint);
            if (glyph == null) {
                current += selected == cjk ? size : fallbackXAdvance * size / referenceSize;
                previous = null; previousFont = null;
                continue;
            }
            if (previous != null && previousFont == selected) current += previous.getKerning((char) codePoint) * size / referenceSize;
            current += glyph.xadvance * size / referenceSize;
            previous = glyph; previousFont = selected;
        }
        return Math.max(widest, current);
    }

    private float cachedAdvance(BitmapFont font, String value, float factor) {
        float current = 0, widest = 0;
        BitmapFont.Glyph previous = null;
        for (int offset = 0; offset < value.length();) {
            int codePoint = Character.codePointAt(value, offset);
            offset += Character.charCount(codePoint);
            if (codePoint == '\r') continue;
            if (codePoint == '\n') {
                widest = Math.max(widest, current); current = 0; previous = null;
                continue;
            }
            BitmapFont.Glyph glyph = cachedGlyph(font, codePoint);
            if (glyph == null) glyph = font.getData().missingGlyph;
            if (glyph == null) { previous = null; continue; }
            if (previous != null && codePoint <= Character.MAX_VALUE) current += previous.getKerning((char) codePoint) * factor;
            current += glyph.xadvance * factor;
            previous = glyph;
        }
        return Math.max(widest, current);
    }

    private float width(BitmapFont font, String value, float size) {
        if (hasEmoji(font, value)) return mixedAdvance(font, value, size);
        return widthPlain(font, value, size);
    }

    private float widthPlain(BitmapFont font, String value, float size) {
        if (value == null || value.length() == 0 || size <= 0) return 0;
        size *= scaleMultiplier;
        requestText(font, value);
        if (provider != null) return dynamicWidth(font, value, size);
        float oldX = font.getData().scaleX, oldY = font.getData().scaleY;
        try {
            font.getData().setScale(size / referenceSize);
            layout.setText(font, value);
            float result = layout.width;
            float factor = size / referenceSize;
            for (int offset = 0; offset < value.length();) {
                int codePoint = Character.codePointAt(value, offset);
                if (codePoint <= Character.MAX_VALUE && !font.getData().hasGlyph((char) codePoint)
                    && pageForCodePoint.containsKey(codePoint) && codePoint >= 0x2E80)
                    result += (referenceSize - fallbackXAdvance) * factor;
                offset += Character.charCount(codePoint);
            }
            return result;
        } finally { font.getData().setScale(oldX, oldY); }
    }

    private float dynamicWidth(BitmapFont base, String value, float size) {
        return dynamicText(base, value).width * size / referenceSize;
    }

    private DynamicText dynamicText(BitmapFont base, String value) {
        FontTextCache cache = textCache(base);
        if (cache.generation != generation) { cache.dynamic.clear(); cache.dynamicCharacters = 0; cache.generation = generation; }
        DynamicText cached = cache.dynamic.get(value);
        if (cached != null) return cached;
        DynamicText text = new DynamicText(); BitmapFont runFont = null; int runStart = 0;
        UiFontProvider.Face face = faceForFont.get(base, UiFontProvider.Face.REGULAR);
        for (int offset = 0; offset < value.length();) {
            int cp = value.codePointAt(offset), next = offset + Character.charCount(cp);
            boolean newline = cp == '\n' || cp == '\r';
            BitmapFont selected = base;
            if (!newline && cp <= Character.MAX_VALUE && !supports(face, cp) && supportsCjk(cp)) selected = cjk;
            boolean missing = cp > Character.MAX_VALUE || cachedGlyph(selected, cp) == null;
            if (newline || missing || runFont != selected) {
                if (runFont != null) text.add(new DynamicRun(runFont, value.substring(runStart, offset)));
                runFont = null;
            }
            if (newline) { if (cp == '\n') text.add(new DynamicRun()); }
            else if (missing) text.add(new DynamicRun(selected,
                selected == cjk && cp <= Character.MAX_VALUE ? referenceSize : fallbackWidth,
                cachedGlyph(selected, '?') == null ? "" : "?"));
            else if (runFont == null) { runFont = selected; runStart = offset; }
            offset = next;
        }
        if (runFont != null) text.add(new DynamicRun(runFont, value.substring(runStart)));
        text.finish();
        if (value.length() <= FontTextCache.MAX_TEXT_LENGTH) {
            if (cache.dynamic.size >= FontTextCache.MAX_ENTRIES || cache.dynamicCharacters + value.length() > FontTextCache.MAX_CHARACTERS) { cache.dynamic.clear(); cache.dynamicCharacters = 0; }
            cache.dynamic.put(value, text); cache.dynamicCharacters += value.length();
        }
        return text;
    }
    private float measureCached(BitmapFont font, String value, float factor) {
        float oldX = font.getData().scaleX, oldY = font.getData().scaleY;
        try {
            font.getData().setScale(factor);
            layout.setText(font, value);
            return layout.width;
        } finally { font.getData().setScale(oldX, oldY); }
    }

    /** Computes the BitmapFont.draw y origin that visually centers capital text in a box. */
    public float centeredBaseline(float y, float height, float size) {
        return centeredBaseline(regular, y, height, size);
    }

    /** Computes a visually centered BitmapFont.draw y origin for medium text. */
    public float centeredMediumBaseline(float y, float height, float size) {
        return centeredBaseline(medium, y, height, size);
    }

    /** Computes a visually centered BitmapFont.draw y origin for monospace text. */
    public float centeredMonoBaseline(float y, float height, float size) {
        return centeredBaseline(mono, y, height, size);
    }

    private float centeredBaseline(BitmapFont font, float y, float height, float size) {
        size *= scaleMultiplier;
        float scale = size / referenceSize;
        BitmapFont.BitmapFontData data = font.getData();
        BitmapFont.Glyph cap = cachedGlyph(font, 'H');
        if (cap == null) cap = cachedGlyph(font, 'M');
        if (cap == null) cap = cachedGlyph(font, '?');
        // BitmapFontCache adds data.ascent to the draw origin, then applies the
        // glyph's yoffset. Glyph metrics remain unscaled; data.ascent does not.
        float ascent = data.ascent / data.scaleY;
        float center = cap == null ? ascent + data.capHeight / data.scaleY * .5f
            : ascent + cap.yoffset + cap.height * .5f;
        return y + height * .5f - center * scale;
    }

    private static BitmapFont.Glyph cachedGlyph(BitmapFont font, int codePoint) {
        return font == null ? null : cachedGlyph(font.getData(), codePoint);
    }

    static BitmapFont.Glyph cachedGlyph(BitmapFont.BitmapFontData data, int codePoint) {
        if (data == null || codePoint < 0 || codePoint > Character.MAX_VALUE) return null;
        // BitmapFontData stores 512 glyphs per page. Calling getGlyph would invoke
        // the FreeType override and rasterize immediately, outside the frame budget.
        BitmapFont.Glyph[][] rows = data.glyphs;
        int page = codePoint >>> 9;
        return rows == null || page >= rows.length || rows[page] == null ? null : rows[page][codePoint & 0x1FF];
    }

    private static final class GlyphRequest {
        final BitmapFont font;
        final int codePoint;
        GlyphRequest(BitmapFont font, int codePoint) {
            this.font = font;
            this.codePoint = codePoint;
        }
    }

    /** Bounds both key and run retention; document-sized strings stay transient. */
    private static final class FontTextCache {
        static final int MAX_ENTRIES = 256, MAX_CHARACTERS = 32768, MAX_TEXT_LENGTH = 1024;
        final ObjectSet<String> requested = new ObjectSet<String>();
        final ObjectMap<String, Boolean> emoji = new ObjectMap<String, Boolean>();
        final ObjectMap<String, DynamicText> dynamic = new ObjectMap<String, DynamicText>();
        int requestedCharacters, emojiCharacters, dynamicCharacters;
        long generation = Long.MIN_VALUE;
        void rememberRequest(String value) {
            if (value.length() > MAX_TEXT_LENGTH) return;
            if (requested.size >= MAX_ENTRIES || requestedCharacters + value.length() > MAX_CHARACTERS) { requested.clear(); requestedCharacters = 0; }
            requested.add(value); requestedCharacters += value.length();
        }
    }

    private final class DynamicRun {
        final BitmapFont font;
        final String text;
        final float width, advance;
        final boolean newline;
        DynamicRun() { font = null; text = ""; width = advance = 0; newline = true; }
        DynamicRun(BitmapFont font, String text) {
            this.font = font; this.text = text; newline = false;
            width = measureCached(font, text, 1); advance = cachedAdvance(font, text, 1);
        }
        DynamicRun(BitmapFont font, float expectedWidth, String text) {
            this.font = font; this.text = text; newline = false; width = advance = expectedWidth;
        }
    }

    private final class DynamicText {
        final Array<DynamicRun> runs = new Array<DynamicRun>();
        float width, lineWidth;
        void add(DynamicRun run) {
            runs.add(run);
            if (run.newline) { width = Math.max(width, lineWidth); lineWidth = 0; }
            else lineWidth += run.width;
        }
        void finish() { width = Math.max(width, lineWidth); }
    }

    private void assertRenderThread() {
        // With LWJGL/Android/iOS, Gdx.gl is null outside render and GL20 is active inside it.
        // GWT has no threaded renderer; its browser animation callback is the render thread.
        if (Gdx.gl == null) throw new IllegalStateException("UiFonts.update() must run on the GL/render thread");
    }

    private void requestRendering() {
        if (Gdx.graphics != null) Gdx.graphics.requestRendering();
    }

    @Override public void dispose() {
        if (disposed) return;
        disposed = true;
        if (provider != null) {
            for (BitmapFont font : allFonts) provider.dispose(font);
        } else if (ownsFonts) for (BitmapFont font : allFonts) font.dispose();
        else for (BitmapFont font : createdFonts) font.dispose();
        for (Texture texture : ownedTextures) texture.dispose();
        createdFonts.clear();
        allFonts.clear();
        ownedTextures.clear();
        cjkRegions.clear();
        monoFonts.clear();
        pendingPages.clear();
        requestedPages.clear();
        loadedPages.clear();
        pageForCodePoint.clear();
        faceForFont.clear();
        requestedGlyphs.clear();
        pendingGlyphs.clear();
        touchedFonts.clear();
        generatedCjkCodePoints.clear();
        faceCoverage.clear();
        textCaches.clear();
        emojiRenderer.dispose();
    }
}
