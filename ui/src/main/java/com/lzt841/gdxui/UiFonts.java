package com.lzt841.gdxui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.BitmapFontCache;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.utils.Layout;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.ObjectMap;
import com.badlogic.gdx.utils.IntSet;
import com.badlogic.gdx.utils.IntIntMap;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntMap;
import com.badlogic.gdx.utils.ObjectSet;
import com.badlogic.gdx.utils.Queue;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/** Shared UI typography with per-glyph incremental loading on supported platforms. */
public final class UiFonts implements Disposable {
    /** Maximum baked CJK pages and deferred Emoji textures uploaded per update, shared between both queues. */
    public int maxPagesPerUpdate = 1;
    /** Largest number of missing glyphs rasterized per frame when using a dynamic provider. */
    public int maxGlyphsPerUpdate = 8;

    private static volatile UiFontProvider defaultProvider;

    private final BitmapFont regular;
    // Medium and monospace faces are demand loaded for the default/provider
    // constructors. Most applications render ordinary labels only; decoding
    // and uploading two additional pages during context construction made the
    // first frame wait even when those faces were never used.
    private BitmapFont medium, mono;
    private boolean monoFaceRequested;
    // The Noto source is much larger than the Latin faces. Load it only when
    // text actually needs a glyph outside the selected Latin face.
    private BitmapFont cjk;
    private final UiFontProvider provider;
    private final Array<BitmapFont> allFonts = new Array<BitmapFont>();
    private final Array<BitmapFont> createdFonts = new Array<BitmapFont>();
    private final Array<BitmapFont> monoFonts = new Array<BitmapFont>();
    private final Array<Texture> ownedTextures = new Array<Texture>();
    private final Array<TextureRegion> cjkRegions = new Array<TextureRegion>();
    private final IntIntMap pageForCodePoint = new IntIntMap();
    private final IntSet loadedPages = new IntSet();
    private final IntSet requestedPages = new IntSet();
    private final Queue<Integer> pendingPages = new Queue<Integer>();
    private final ObjectMap<BitmapFont, UiFontProvider.Face> faceForFont = new ObjectMap<BitmapFont, UiFontProvider.Face>();
    private final ObjectMap<BitmapFont, IntSet> requestedGlyphs = new ObjectMap<BitmapFont, IntSet>();
    private final Queue<GlyphRequest> pendingGlyphs = new Queue<GlyphRequest>();
    private final Array<BitmapFont> touchedFonts = new Array<BitmapFont>();
    private final Array<GlyphRequest> attemptedGlyphs = new Array<GlyphRequest>();
    private final IntArray generatedCjkCodePoints = new IntArray();
    private final ObjectMap<UiFontProvider.Face, IntIntMap> faceCoverage = new ObjectMap<UiFontProvider.Face, IntIntMap>();
    private final ObjectMap<BitmapFont, FontTextCache> textCaches = new ObjectMap<BitmapFont, FontTextCache>();
    private final IntSet deliveredCodePoints = new IntSet();
    private final IntMap<Long> glyphGenerations = new IntMap<Long>();
    private final TextLruCache<Long> textGenerations = new TextLruCache<Long>();
    private final IntMap<MetricDependents> pendingMeasurements = new IntMap<MetricDependents>();
    private final ObjectSet<Layout> changedLayouts = new ObjectSet<Layout>();
    private final ObjectSet<Layout> invalidatedLayouts = new ObjectSet<Layout>();
    private boolean unscopedMetricsChanged;
    // UI-owned emoji resources are uploaded after the first draw request so
    // atlas index parsing and PNG/GL work do not block the initial frame.
    private final UiEmojiRenderer emojiRenderer = new UiEmojiRenderer(true);
    private final GlyphLayout layout = new GlyphLayout();
    private final float referenceSize;
    private final boolean ownsFonts;
    private final boolean lazyLatinFaces;
    private float scaleMultiplier = 1f;
    private float fallbackWidth;
    private float fallbackHeight;
    private boolean draining, disposed;
    private int fallbackXAdvance;
    private long generation;
    private long typographyGeneration;
    private long textGeometryBuildCount;
    private long mixedTextBuildCount;
    private long dynamicTextBuildCount;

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
            // Keep dynamic glyphs close to the bundled 32px atlas resolution on
            // ordinary displays, but retain more source detail on high-density
            // surfaces. Stage pixel density is applied by the platform host
            // after the context is created, so density must be sampled here.
            // Cap the value so dense devices do not turn every starter page
            // into a disproportionately large texture upload.
            referenceSize = providerReferenceSize();
            regular = createProvided(provider, UiFontProvider.Face.REGULAR);
            medium = null;
            mono = null;
            cjk = null;
            allFonts.add(regular);
            createdFonts.add(regular);
            ownsFonts = true;
            lazyLatinFaces = true;
            setFallbackMetrics(regular);
            return;
        }
        // The bundled bitmap atlases are authored at 32px; keep their own
        // fallback drawing scale independent from the FreeType provider.
        referenceSize = 32f;
        cjk = null;
        FileHandle latinFile = fontFile("gdxui/fonts/inter-regular.fnt");
        regular = loadEager(latinFile);
        medium = null;
        mono = null;
        allFonts.add(regular);
        createdFonts.add(regular);
        ownsFonts = true;
        lazyLatinFaces = true;
        setFallbackMetrics(regular);
        loadPageIndex("gdxui/fonts/noto-sc-index.txt");
    }

    /** Dynamic-font raster size for the current graphics density. */
    static float providerReferenceSize() {
        float density = 1f;
        if (Gdx.graphics != null) {
            try { density = Gdx.graphics.getDensity(); }
            catch (RuntimeException ignored) { density = 1f; }
        }
        return providerReferenceSize(density);
    }

    static float providerReferenceSize(float density) {
        if (Float.isNaN(density) || Float.isInfinite(density) || density < 1f) density = 1f;
        return Math.min(64f, Math.max(32f, Math.round(32f * density)));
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
        this.lazyLatinFaces = false;
        allFonts.add(regular, medium, mono);
        setFallbackMetrics(regular);
    }

    private BitmapFont createProvided(UiFontProvider provider, UiFontProvider.Face face) {
        BitmapFont font = face == UiFontProvider.Face.CJK
            ? provider.createFallback(regular, (int) referenceSize) : provider.create(face, (int) referenceSize);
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
        prepare(font);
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
    public BitmapFont medium() { return ensureMediumFont(); }
    public BitmapFont mono() { return ensureMonoFont(); }
    /** Returns whether the monospace face is already available without creating it. */
    public boolean isMonoFontReady() { return mono != null; }
    /** Queues lazy monospace-face creation for the next render-thread font update. */
    public synchronized void requestMonoFont() {
        if (disposed || mono != null || !lazyLatinFaces || monoFaceRequested) return;
        monoFaceRequested = true;
        requestRendering();
    }

    private BitmapFont ensureMediumFont() {
        if (medium != null) return medium;
        if (disposed) throw new IllegalStateException("Font collection is disposed");
        if (!lazyLatinFaces) throw new IllegalStateException("Medium font is unavailable");
        medium = provider == null ? loadLatin("inter-medium")
            : createProvided(provider, UiFontProvider.Face.MEDIUM);
        allFonts.add(medium);
        createdFonts.add(medium);
        mirrorLoadedCjkGlyphs(medium);
        return medium;
    }

    private BitmapFont ensureMonoFont() {
        if (mono != null) return mono;
        if (disposed) throw new IllegalStateException("Font collection is disposed");
        if (!lazyLatinFaces) throw new IllegalStateException("Monospace font is unavailable");
        mono = provider == null ? loadLatin("jetbrains-mono")
            : createProvided(provider, UiFontProvider.Face.MONO);
        monoFaceRequested = false;
        allFonts.add(mono);
        createdFonts.add(mono);
        mirrorLoadedCjkGlyphs(mono);
        return mono;
    }
    /** Shared colour emoji pipeline used by labels, fields, markdown and charts. */
    public UiEmojiRenderer emoji() { return emojiRenderer; }
    void setEmojiPlaceholder(TextureRegion region) { emojiRenderer.setPlaceholderRegion(region); }

    /** Additional global scale used by UiMetrics; defaults to one. */
    public float getScaleMultiplier() { return scaleMultiplier; }
    public void setScaleMultiplier(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value) || value <= 0)
            throw new IllegalArgumentException("Font scale must be finite and positive");
        if (Math.abs(scaleMultiplier - value) < .0001f) return;
        scaleMultiplier = value;
        typographyGeneration = ++generation;
        textGenerations.clear();
    }

    /** Returns true once a glyph is present in the font's atlas, without triggering lazy generation. */
    public boolean hasGlyph(int codePoint) {
        return cachedGlyph(regular, codePoint) != null || cachedGlyph(cjk, codePoint) != null;
    }

    /** Number of glyphs waiting for incremental generation. */
    public synchronized int pendingGlyphCount() { return pendingGlyphs.size; }

    /** Changes after newly requested glyphs or fallback atlas pages become available. */
    public synchronized long generation() { return generation; }

    /** Changes only when the shared font scale changes, rather than on glyph delivery. */
    public long typographyGeneration() { return typographyGeneration; }

    /**
     * Revision for a caption's metrics. Unrelated glyph delivery leaves it unchanged.
     * Like other text caches, this retains at most 512 captions / 32768 UTF-16 units;
     * document-sized strings conservatively use the collection revision.
     */
    public long textGeneration(String text) {
        if (text == null || text.isEmpty()) return typographyGeneration;
        if (text.length() > FontTextCache.MAX_TEXT_LENGTH) return generation;
        Long cached = textGenerations.get(text);
        if (cached != null) return cached.longValue();
        long current = typographyGeneration;
        for (int i = 0; i < text.length(); i++) {
            Long delivered = glyphGenerations.get(text.charAt(i));
            if (delivered != null) current = Math.max(current, delivered.longValue());
        }
        textGenerations.put(text, current);
        return current;
    }

    /** Number of glyph-quad builds, including transient, oversized text drawing. */
    public long getTextGeometryBuildCount() { return textGeometryBuildCount; }

    /** Number of mixed emoji/text segment builds, including oversized transient text. */
    public long getMixedTextBuildCount() { return mixedTextBuildCount; }

    /** Number of fallback-font text run builds, including oversized transient text. */
    public long getDynamicTextBuildCount() { return dynamicTextBuildCount; }

    /** UTF-16 characters retained as draw geometry; bounded to 32768 per BitmapFont. */
    public int getCachedTextCharacterCount() {
        int characters = 0;
        for (FontTextCache cache : textCaches.values()) characters += cache.renderedCharacters;
        return characters;
    }

    /** Number of retained text/size geometries; bounded to 512 per BitmapFont. */
    public int getCachedTextEntryCount() {
        int entries = 0;
        for (FontTextCache cache : textCaches.values()) entries += cache.renderedCount;
        return entries;
    }

    /**
     * Independent metrics/cache for editor scaling. Shares dynamically loaded CJK
     * regions and receives new pages as the owning UiFonts loads them.
     * Dispose with this font collection or call {@link #releaseFont(BitmapFont)}.
     */
    public BitmapFont createMono(float size) {
        if (disposed) throw new IllegalStateException("Font collection is disposed");
        if (size <= 0) throw new IllegalArgumentException("Font size must be positive");
        if (provider != null) {
            BitmapFont dynamic = createProvided(provider, UiFontProvider.Face.MONO);
            dynamic.getData().setScale(size / referenceSize);
            createdFonts.add(dynamic);
            allFonts.add(dynamic);
            monoFonts.add(dynamic);
            // Existing editor fonts already received each delivered glyph.
            // Initializing another editor only needs to fill its new font.
            mirrorLoadedCjkGlyphs(dynamic);
            return dynamic;
        }
        BitmapFont font;
        BitmapFont baseMono = ensureMonoFont();
        Array<TextureRegion> regions = new Array<TextureRegion>(baseMono.getRegions().size);
        regions.addAll(baseMono.getRegions());
        if (baseMono.getData().fontFile != null) {
            font = new BitmapFont(new BitmapFont.BitmapFontData(baseMono.getData().fontFile, false), regions, false);
        } else {
            font = new BitmapFont(new BitmapFont.BitmapFontData(), regions, false);
            font.getData().setScale(baseMono.getScaleX(), baseMono.getScaleY());
        }
        font.getData().setScale(size / referenceSize);
        font.setUseIntegerPositions(false);
        for (BitmapFont.Glyph[] row : baseMono.getData().glyphs) {
            if (row == null) continue;
            for (BitmapFont.Glyph source : row) {
                if (source == null || source.page < 0 || source.page >= regions.size) continue;
                // baseMono already contains the portable monospace baseline
                // adjustment. An independent size/cache must preserve it once.
                BitmapFont.Glyph clone = cloneGlyph(source, source.page, false);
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
        int page = pageForCodePoint.get(codePoint, -1);
        if (page < 0 || requestedPages.contains(page)) return;
        String pagePath = "gdxui/fonts/noto-sc-" + page + ".fnt";
        if (!fontFile(pagePath).exists()) return;
        requestedPages.add(page);
        pendingPages.addLast(page);
        requestRendering();
    }

    public synchronized int pendingPageCount() { return pendingPages.size; }
    public synchronized int loadedPageCount() { return loadedPages.size; }

    /** Loads incremental glyphs and bounded CJK/Emoji textures. Must be called on the GL/render thread. */
    public synchronized int update() {
        if (disposed || draining) return 0;
        boolean monoWork = mono == null && monoFaceRequested;
        boolean fontWork = (provider == null && maxPagesPerUpdate > 0 && pendingPages.size > 0)
            || (provider != null && maxGlyphsPerUpdate > 0 && pendingGlyphs.size > 0);
        boolean emojiWork = maxPagesPerUpdate > 0 && emojiRenderer.needsUpdate();
        if (!monoWork && !fontWork && !emojiWork) return 0;
        assertRenderThread();
        int loaded = 0;
        int pagesLoaded = 0;
        touchedFonts.clear();
        generatedCjkCodePoints.clear();
        deliveredCodePoints.clear();
        attemptedGlyphs.clear();
        draining = true;
        try {
            if (monoWork) ensureMonoFont();
            if (provider != null && maxGlyphsPerUpdate > 0) {
                int attempted = 0;
                while (attempted < maxGlyphsPerUpdate && pendingGlyphs.size > 0) {
                    GlyphRequest request = pendingGlyphs.removeFirst();
                    attemptedGlyphs.add(request);
                    attempted++;
                    if (cachedGlyph(request.font, request.codePoint) != null
                        || provider.generateGlyph(request.font, request.codePoint)) {
                        if (!touchedFonts.contains(request.font, true)) touchedFonts.add(request.font);
                        if (request.font == cjk) generatedCjkCodePoints.add(request.codePoint);
                        deliveredCodePoints.add(request.codePoint);
                        loaded++;
                    }
                }
                for (BitmapFont touched : touchedFonts) provider.flush(touched);
                for (int i = 0; i < generatedCjkCodePoints.size; i++)
                    mirrorCjkGlyphToMonoFonts(generatedCjkCodePoints.get(i));
                for (GlyphRequest request : attemptedGlyphs) {
                    IntSet queued = requestedGlyphs.get(request.font);
                    if (queued != null) queued.remove(request.codePoint);
                }
            } else if (maxPagesPerUpdate > 0) {
                while (loaded < maxPagesPerUpdate && pendingPages.size > 0) {
                    // Keep the request and its requestedPages dedupe marker
                    // together until load succeeds. A transient read/upload
                    // failure must not strand an unloaded, unrequestable page.
                    loadPage(pendingPages.first().intValue());
                    pendingPages.removeFirst();
                    loaded++; pagesLoaded++;
                }
            }
            // Requests created while drawing are observed on the next frame.
            // Share the existing page budget so baked CJK and colour emoji
            // uploads remain bounded together.
            emojiRenderer.update(Math.max(0, maxPagesPerUpdate - pagesLoaded));
        } catch (RuntimeException | Error failure) {
            // A failed flush can leave CPU glyphs present but their page not uploaded.
            // Retry the entire batch before publishing metrics or retiring dependencies.
            for (int i = attemptedGlyphs.size - 1; i >= 0; i--) pendingGlyphs.addFirst(attemptedGlyphs.get(i));
            requestRendering();
            throw failure;
        } finally { draining = false; attemptedGlyphs.clear(); }
        if (loaded > 0) {
            generation++;
            IntSet.IntSetIterator delivered = deliveredCodePoints.iterator();
            while (delivered.hasNext) {
                int point = delivered.next();
                glyphGenerations.put(point, generation);
                MetricDependents dependents = pendingMeasurements.get(point);
                if (dependents != null) {
                    unscopedMetricsChanged |= dependents.unscoped;
                    changedLayouts.addAll(dependents.layouts);
                    // Faces can request the same code point in different frame budgets.
                    // Keep those owners until the last face has delivered its metrics.
                    if (!hasPendingCodePoint(point)) pendingMeasurements.remove(point);
                }
            }
            textGenerations.removeContaining(deliveredCodePoints);
            for (FontTextCache cache : textCaches.values()) cache.glyphsDelivered(deliveredCodePoints);
        }
        if (pendingPages.size == 0 && pendingGlyphs.size == 0) pendingMeasurements.clear();
        if (pendingPages.size > 0 || pendingGlyphs.size > 0 || emojiRenderer.needsUpdate()) requestRendering();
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
                    // BitmapFontData synthesizes a space for a CJK-only page.
                    // It is not part of that atlas and must not replace Latin
                    // spacing (or invalidate every caption containing spaces).
                    if (source == null || pageForCodePoint.get(source.id, -1) != page) continue;
                    deliveredCodePoints.add(source.id);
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
        FontTextCache cache = textCaches.remove(font);
        if (cache != null) cache.clearRendered();
        if (provider != null) {
            faceForFont.remove(font);
            provider.dispose(font);
        } else font.dispose();
    }

    public void draw(Batch batch, String text, float x, float top, float size, Color color, float alpha) {
        drawFont(regular, batch, text, x, top, size, color, alpha);
    }
    public void drawMedium(Batch batch, String text, float x, float top, float size, Color color, float alpha) {
        if (emptyMeasurement(text, size) || alpha <= 0) return;
        drawFont(ensureMediumFont(), batch, text, x, top, size, color, alpha);
    }
    public void drawMono(Batch batch, String text, float x, float top, float size, Color color, float alpha) {
        if (emptyMeasurement(text, size) || alpha <= 0) return;
        drawFont(ensureMonoFont(), batch, text, x, top, size, color, alpha);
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
        drawCached(font, batch, value, x, top, size, color, alpha);
    }

    /** Draws ordinary font runs and colour emoji clusters through one baseline. */
    private void drawMixed(BitmapFont font, Batch batch, String value, float x, float baseline,
                           float size, Color color, float alpha) {
        MixedText text = mixedText(font, value);
        float penX = x;
        float penY = baseline;
        float lineHeight = font.getLineHeight() / Math.max(.0001f, font.getData().scaleY)
            * size / referenceSize;
        for (int i = 0; i < text.runs.size; i++) {
            MixedRun run = text.runs.get(i);
            if (run.newline) {
                penX = x;
                penY -= lineHeight;
            } else {
                if (run.emoji) emojiRenderer.draw(batch, run.text, penX, penY, size, alpha);
                else drawPlainSegment(font, batch, run.text, penX, penY, size, color, alpha);
                penX += run.advance * size / referenceSize;
            }
        }
    }

    private void drawPlainSegment(BitmapFont font, Batch batch, String value, float x, float baseline,
                                  float size, Color color, float alpha) {
        if (value.length() == 0) return;
        if (provider != null) {
            drawDynamic(font, batch, value, x, baseline, size, color, alpha);
            return;
        }
        drawCached(font, batch, value, x, baseline, size, color, alpha);
    }

    /** Retains exactly BitmapFont's original quads, without changing rasterization or sampling. */
    private void drawCached(BitmapFont font, Batch batch, String value, float x, float baseline,
                            float size, Color color, float alpha) {
        if (value.length() > FontTextCache.MAX_RENDER_TEXT_LENGTH) {
            float oldX = font.getScaleX(), oldY = font.getScaleY();
            Color current = font.getColor();
            float r = current.r, g = current.g, b = current.b, a = current.a;
            try {
                font.getData().setScale(size / referenceSize);
                font.setColor(color.r, color.g, color.b, color.a * alpha);
                font.draw(batch, value, x, baseline);
                textGeometryBuildCount++;
            } finally {
                font.getData().setScale(oldX, oldY);
                font.setColor(r, g, b, a);
            }
            return;
        }
        FontTextCache owner = textCache(font);
        owner.ensureGeneration(typographyGeneration);
        Array<CachedDraw> sizes = owner.rendered.get(value);
        CachedDraw drawing = null;
        if (sizes != null) for (CachedDraw candidate : sizes) {
            if (candidate.size == size) { drawing = candidate; break; }
        }
        if (drawing == null) {
            if (sizes != null && sizes.size >= FontTextCache.MAX_RENDER_SIZES) {
                CachedDraw oldest = sizes.first();
                for (int i = 1; i < sizes.size; i++)
                    if (sizes.get(i).lastUse < oldest.lastUse) oldest = sizes.get(i);
                owner.removeRendered(oldest);
            }
            while (owner.renderedCount >= FontTextCache.MAX_RENDER_ENTRIES
                || owner.renderedCharacters + value.length() > FontTextCache.MAX_RENDER_CHARACTERS)
                owner.removeRendered(owner.oldestRendered);
            sizes = owner.rendered.get(value);
            if (sizes == null) {
                sizes = new Array<CachedDraw>(false, 2);
                owner.rendered.put(value, sizes);
            }
            drawing = new CachedDraw(new BitmapFontCache(font, font.usesIntegerPositions()), value, size);
            float oldX = font.getScaleX(), oldY = font.getScaleY();
            try {
                font.getData().setScale(size / referenceSize);
                drawing.cache.setColor(color.r, color.g, color.b, color.a * alpha);
                drawing.cache.setText(value, 0, 0);
                drawing.capturePositions();
                drawing.packedColor = Color.toFloatBits(color.r, color.g, color.b, color.a * alpha);
                sizes.add(drawing);
                owner.renderedCount++;
                owner.renderedCharacters += value.length();
                textGeometryBuildCount++;
            } finally { font.getData().setScale(oldX, oldY); }
        } else {
            float packedColor = Color.toFloatBits(color.r, color.g, color.b, color.a * alpha);
            if (drawing.packedColor != packedColor) {
                drawing.cache.setColors(packedColor);
                drawing.packedColor = packedColor;
            }
        }
        owner.touchRendered(drawing);
        drawing.setPosition(x, baseline);
        drawing.cache.draw(batch);
    }

    private void requestText(BitmapFont font, String value) {
        FontTextCache cache = textCache(font);
        if (cache.requested.get(value) != null) return;
        for (int offset = 0; offset < value.length();) {
            if (UiEmojiRenderer.isEmojiAt(value, offset)) {
                offset = UiEmojiRenderer.nextClusterEnd(value, offset);
                continue;
            }
            int codePoint = Character.codePointAt(value, offset);
            if (codePoint <= Character.MAX_VALUE && !isFontControl(codePoint)) {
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
        cache.requested.put(value, Boolean.TRUE);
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
        Boolean cached = cache.emoji.get(value);
        if (cached != null) return cached;
        boolean result = emojiRenderer.hasEmoji(value);
        cache.emoji.put(value, result);
        return result;
    }

    /** Requests missing glyphs from text held by a raw BitmapFont consumer such as an editor. */
    public void requestMonoText(String value) { if (value != null && !value.isEmpty()) requestText(ensureMonoFont(), value); }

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
        if (provider == null || codePoint < 0 || codePoint > Character.MAX_VALUE || disposed
            || isFontControl(codePoint)) return false;
        if (cjk == null) {
            cjk = createProvided(provider, UiFontProvider.Face.CJK);
            allFonts.add(cjk);
            createdFonts.add(cjk);
        }
        return supports(UiFontProvider.Face.CJK, codePoint);
    }

    private static boolean isFontControl(int codePoint) {
        return Character.isISOControl(codePoint) || Character.getType(codePoint) == Character.FORMAT
            || codePoint >= 0xFE00 && codePoint <= 0xFE0F;
    }

    private boolean hasPendingCodePoint(int point) {
        for (IntSet queued : requestedGlyphs.values()) if (queued.contains(point)) return true;
        return false;
    }

    private void mirrorCjkGlyphToMonoFonts(int codePoint) {
        if (cjk == null) return;
        mirrorCjkGlyphToFont(mono, codePoint);
        for (BitmapFont target : monoFonts) mirrorCjkGlyphToFont(target, codePoint);
    }

    private void mirrorLoadedCjkGlyphs(BitmapFont target) {
        if (provider == null) {
            // Portable pages are merged into regular rather than a separate
            // CJK font. A face created later must reuse those loaded pages:
            // requestGlyph deliberately does not enqueue an already loaded page.
            for (BitmapFont.Glyph[] row : regular.getData().glyphs) {
                if (row == null) continue;
                for (BitmapFont.Glyph glyph : row) {
                    if (glyph != null && loadedPages.contains(pageForCodePoint.get(glyph.id, -1)))
                        mirrorGlyphToFont(regular, target, glyph.id, target == mono);
                }
            }
            return;
        }
        if (cjk == null || target == null) return;
        for (BitmapFont.Glyph[] row : cjk.getData().glyphs) {
            if (row == null) continue;
            for (BitmapFont.Glyph glyph : row) {
                if (glyph != null && glyph.id >= 0x2E80) mirrorCjkGlyphToFont(target, glyph.id);
            }
        }
    }

    private void mirrorCjkGlyphToFont(BitmapFont target, int codePoint) {
        mirrorGlyphToFont(cjk, target, codePoint, false);
    }

    private void mirrorGlyphToFont(BitmapFont sourceFont, BitmapFont target, int codePoint, boolean monoStyle) {
        if (sourceFont == null || target == null || target == sourceFont) return;
        BitmapFont.Glyph source = cachedGlyph(sourceFont, codePoint);
        if (source == null) return;
        Array<TextureRegion> sourceRegions = sourceFont.getRegions();
        if (cachedGlyph(target, codePoint) != null || source.page < 0 || source.page >= sourceRegions.size) return;
        Array<TextureRegion> targetRegions = target.getRegions();
        TextureRegion sourceRegion = sourceRegions.get(source.page);
        int targetPage = targetRegions.indexOf(sourceRegion, true);
        if (targetPage < 0) {
            targetPage = targetRegions.size;
            targetRegions.add(sourceRegion);
        }
        BitmapFont.Glyph clone = cloneGlyph(source, targetPage, monoStyle);
        // Dynamic sources use the same raster size, so retain their metrics.
        // The portable 32px atlas adjustment in cloneGlyph does not apply here.
        target.getData().setGlyphRegion(clone, sourceRegion);
        target.getData().setGlyph(codePoint, clone);
    }

    private void drawDynamic(BitmapFont base, Batch batch, String value, float x, float baseline,
                             float size, Color color, float alpha) {
        DynamicText text = dynamicText(base, value);
        float penX = x, penY = baseline;
        float lineHeight = base.getLineHeight() / base.getData().scaleY * size / referenceSize;
        for (DynamicRun run : text.runs) {
            if (run.newline) { penX = x; penY -= lineHeight; }
            else {
                if (!run.text.isEmpty()) drawCached(run.font, batch, run.text, penX, penY, size, color, alpha);
                penX += run.advance * size / referenceSize;
            }
        }
    }

    public float width(String value, float size) { if (size > 0) trackMeasurement(null, regular, value); return width(regular, value, size); }
    public float mediumWidth(String value, float size) { if (emptyMeasurement(value, size)) return 0; BitmapFont font = ensureMediumFont(); trackMeasurement(null, font, value); return width(font, value, size); }
    public float monoWidth(String value, float size) { if (emptyMeasurement(value, size)) return 0; BitmapFont font = ensureMonoFont(); trackMeasurement(null, font, value); return width(font, value, size); }

    /**
     * Measures text and registers the layout that needs reflow when missing glyphs arrive.
     * Pass {@code null} for drawing-only measurements that do not affect a preferred size.
     * The overload without an owner conservatively refreshes all layouts for compatibility.
     */
    public float width(Layout owner, String value, float size) { if (owner != null && size > 0) trackMeasurement(owner, regular, value); return width(regular, value, size); }
    /** Medium-face equivalent of {@link #width(Layout, String, float)}. */
    public float mediumWidth(Layout owner, String value, float size) { if (emptyMeasurement(value, size)) return 0; BitmapFont font = ensureMediumFont(); if (owner != null) trackMeasurement(owner, font, value); return width(font, value, size); }
    /** Monospace equivalent of {@link #width(Layout, String, float)}. */
    public float monoWidth(Layout owner, String value, float size) { if (emptyMeasurement(value, size)) return 0; BitmapFont font = ensureMonoFont(); if (owner != null) trackMeasurement(owner, font, value); return width(font, value, size); }

    /** Pen movement including spaces and final side bearings, for adjacent text runs. */
    public float advance(String value, float size) { if (size > 0) trackMeasurement(null, regular, value); return advance(regular, value, size); }
    public float mediumAdvance(String value, float size) { if (emptyMeasurement(value, size)) return 0; BitmapFont font = ensureMediumFont(); trackMeasurement(null, font, value); return advance(font, value, size); }
    public float monoAdvance(String value, float size) { if (emptyMeasurement(value, size)) return 0; BitmapFont font = ensureMonoFont(); trackMeasurement(null, font, value); return advance(font, value, size); }
    /** Pen advance with the same layout dependency contract as {@link #width(Layout, String, float)}. */
    public float advance(Layout owner, String value, float size) { if (owner != null && size > 0) trackMeasurement(owner, regular, value); return advance(regular, value, size); }
    /** Medium-face equivalent of {@link #advance(Layout, String, float)}. */
    public float mediumAdvance(Layout owner, String value, float size) { if (emptyMeasurement(value, size)) return 0; BitmapFont font = ensureMediumFont(); if (owner != null) trackMeasurement(owner, font, value); return advance(font, value, size); }
    /** Monospace equivalent of {@link #advance(Layout, String, float)}. */
    public float monoAdvance(Layout owner, String value, float size) { if (emptyMeasurement(value, size)) return 0; BitmapFont font = ensureMonoFont(); if (owner != null) trackMeasurement(owner, font, value); return advance(font, value, size); }

    private static boolean emptyMeasurement(String value, float size) {
        return value == null || value.isEmpty() || size <= 0;
    }

    private void trackMeasurement(Layout owner, BitmapFont font, String value) {
        if (value == null || value.isEmpty() || disposed) return;
        requestText(font, value);
        if (pendingGlyphs.size == 0 && pendingPages.size == 0) return;
        for (int offset = 0; offset < value.length();) {
            if (UiEmojiRenderer.isEmojiAt(value, offset)) {
                offset = UiEmojiRenderer.nextClusterEnd(value, offset);
                continue;
            }
            int point = value.codePointAt(offset);
            offset += Character.charCount(point);
            if (point > Character.MAX_VALUE || isFontControl(point) || cachedGlyph(font, point) != null) continue;
            boolean pending;
            if (provider == null) pending = !loadedPages.contains(pageForCodePoint.get(point, -1))
                && requestedPages.contains(pageForCodePoint.get(point, -1));
            else {
                BitmapFont selected = supports(faceForFont.get(font, UiFontProvider.Face.REGULAR), point) ? font : cjk;
                IntSet queued = requestedGlyphs.get(selected);
                pending = queued != null && queued.contains(point);
            }
            if (!pending) continue;
            MetricDependents dependents = pendingMeasurements.get(point);
            if (dependents == null) { dependents = new MetricDependents(); pendingMeasurements.put(point, dependents); }
            if (owner == null || dependents.layouts.size >= 128) {
                // Paused loading must not retain an unbounded history of replaced pages.
                dependents.unscoped = true;
                dependents.layouts.clear();
            } else if (!dependents.unscoped) dependents.layouts.add(owner);
        }
    }

    /** Applies only the affected measurement branches. Returns true for an unscoped legacy measurement. */
    boolean invalidateMeasuredLayouts(Group root) {
        boolean all = unscopedMetricsChanged;
        if (!all && root != null) {
            for (Layout layout : changedLayouts) {
                if (layout instanceof Actor) {
                    Actor actor = (Actor) layout;
                    if (actor != root && !actor.isDescendantOf(root)) continue;
                    for (Actor ancestor = actor; ancestor != null; ancestor = ancestor.getParent()) {
                        if (ancestor instanceof Layout) invalidatedLayouts.add((Layout) ancestor);
                        if (ancestor == root) break;
                    }
                } else invalidatedLayouts.add(layout);
            }
            for (Layout layout : invalidatedLayouts) layout.invalidate();
        }
        invalidatedLayouts.clear(); changedLayouts.clear(); unscopedMetricsChanged = false;
        return all;
    }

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
        if (boundaries == null || boundaries.length == 0) return new float[] {0};
        if (emptyMeasurement(value, size)) return new float[boundaries.length];
        return caretAdvances(ensureMediumFont(), value, boundaries, size);
    }

    /** Grapheme caret positions using the same monospace face as code. */
    public float[] monoCaretAdvances(String value, int[] boundaries, float size) {
        if (boundaries == null || boundaries.length == 0) return new float[] {0};
        if (emptyMeasurement(value, size)) return new float[boundaries.length];
        return caretAdvances(ensureMonoFont(), value, boundaries, size);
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
                    float factor = scaled / referenceSize;
                    if (glyph == null && provider != null) {
                        // DynamicRun reserves a full em for pending CJK and
                        // the regular face's fallback advance for other missing
                        // characters. A placeholder is its own run, so neither
                        // adjacent glyph may kern across it.
                        pen += (cjkCharacter ? referenceSize : fallbackWidth) * factor;
                        previousFont = null;
                        previousGlyph = null;
                        continue;
                    }
                    if (glyph == null) glyph = selected.getData().missingGlyph;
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

    /**
     * Creates a temporary sequential measurement for an already resident,
     * single-face paragraph. Returns {@code null} when the regular advance
     * path is required for emoji, controls, missing glyphs or fallback faces.
     * Use only during the current layout pass, before changing font metrics.
     */
    public LineMeasurement lineMeasurement(Layout owner, String paragraph, float size, boolean useMedium) {
        if (disposed || emptyMeasurement(paragraph, size) || !Float.isFinite(size)) return null;
        BitmapFont base = useMedium ? ensureMediumFont() : regular;
        return lineMeasurement(owner, paragraph, size, base);
    }

    /**
     * Creates the same allocation-free candidate cursor for monospace editor
     * wrapping that {@link #lineMeasurement(Layout, String, float, boolean)}
     * provides for regular and medium text.
     */
    public LineMeasurement monoLineMeasurement(Layout owner, String paragraph, float size) {
        if (disposed || emptyMeasurement(paragraph, size) || !Float.isFinite(size)) return null;
        return lineMeasurement(owner, paragraph, size, ensureMonoFont());
    }

    private LineMeasurement lineMeasurement(Layout owner, String paragraph, float size, BitmapFont base) {
        if (hasEmoji(base, paragraph)) return null;
        UiFontProvider.Face face = faceForFont.get(base, UiFontProvider.Face.REGULAR);
        for (int i = 0; i < paragraph.length(); i++) {
            char character = paragraph.charAt(i);
            if (Character.isSurrogate(character) || isFontControl(character)) return null;
            BitmapFont.Glyph glyph = cachedGlyph(base, character);
            if (glyph == null || provider != null && !supports(face, character)) return null;
        }
        // Do not allocate a paragraph-sized array for fallback text, whose
        // exact measurement path still handles every candidate below.
        BitmapFont.Glyph[] glyphs = new BitmapFont.Glyph[paragraph.length()];
        for (int i = 0; i < glyphs.length; i++) glyphs[i] = cachedGlyph(base, paragraph.charAt(i));
        trackMeasurement(owner, base, paragraph);
        return new LineMeasurement(paragraph, glyphs, size * scaleMultiplier, referenceSize, provider != null);
    }

    /** Per-wrap cursor that preserves line-start kerning and the original float operation order. */
    public static final class LineMeasurement {
        private final String paragraph;
        private final BitmapFont.Glyph[] glyphs;
        private final float factor;
        private final float scaledSize, referenceSize;
        private final boolean scaleAtEnd;
        private int lineStart = -1, position;
        private float pen;
        private BitmapFont.Glyph previous;

        private LineMeasurement(String paragraph, BitmapFont.Glyph[] glyphs, float scaledSize, float referenceSize,
                                boolean scaleAtEnd) {
            this.paragraph = paragraph; this.glyphs = glyphs;
            this.scaledSize = scaledSize; this.referenceSize = referenceSize;
            this.factor = scaledSize / referenceSize; this.scaleAtEnd = scaleAtEnd;
        }

        /** Equivalent to measuring the substring; increasing ends reuse the preceding candidate. */
        public float advance(int start, int end) {
            if (start < 0 || end < start || end > glyphs.length) throw new IndexOutOfBoundsException();
            if (lineStart != start || end < position) {
                lineStart = position = start;
                pen = 0;
                previous = null;
            }
            while (position < end) {
                BitmapFont.Glyph glyph = glyphs[position];
                if (previous != null) {
                    int kerning = previous.getKerning(paragraph.charAt(position));
                    pen += scaleAtEnd ? kerning : kerning * factor;
                }
                pen += scaleAtEnd ? glyph.xadvance : glyph.xadvance * factor;
                previous = glyph;
                position++;
            }
            return Math.max(0, scaleAtEnd ? pen * scaledSize / referenceSize : pen);
        }
    }

    private float advance(BitmapFont base, String value, float size) {
        if (hasEmoji(base, value)) return mixedAdvance(base, value, size);
        return advancePlain(base, value, size);
    }

    private float mixedAdvance(BitmapFont base, String value, float size) {
        if (value == null || value.length() == 0 || size <= 0) return 0;
        return mixedText(base, value).advance * size * scaleMultiplier / referenceSize;
    }

    /** Segments and measures at reference size once; stable mixed captions allocate no substrings. */
    private MixedText mixedText(BitmapFont base, String value) {
        FontTextCache cache = textCache(base);
        cache.ensureGeneration(typographyGeneration);
        MixedText cached = cache.mixed.get(value);
        if (cached != null) return cached;
        mixedTextBuildCount++;
        MixedText text = new MixedText();
        int offset = 0, runStart = 0;
        while (offset < value.length()) {
            if (UiEmojiRenderer.isEmojiAt(value, offset)) {
                if (runStart < offset) addMixedPlain(text, base, value.substring(runStart, offset));
                int next = UiEmojiRenderer.nextClusterEnd(value, offset);
                String cluster = value.substring(offset, next);
                text.add(new MixedRun(cluster, true, false, emojiRenderer.advance(cluster, referenceSize)));
                offset = next; runStart = offset;
                continue;
            }
            int cp = value.codePointAt(offset);
            int next = offset + Character.charCount(cp);
            if (cp == '\n') {
                if (runStart < offset) addMixedPlain(text, base, value.substring(runStart, offset));
                text.add(new MixedRun("", false, true, 0));
                offset = next; runStart = offset;
                continue;
            }
            offset = next;
        }
        if (runStart < value.length()) addMixedPlain(text, base, value.substring(runStart));
        text.advance = Math.max(text.advance, text.lineAdvance);
        cache.mixed.put(value, text);
        return text;
    }

    private void addMixedPlain(MixedText text, BitmapFont base, String value) {
        text.add(new MixedRun(value, false, false, advancePlain(base, value, referenceSize / scaleMultiplier)));
    }

    private float advancePlain(BitmapFont base, String value, float size) {
        if (value == null || value.isEmpty() || size <= 0) return 0;
        size *= scaleMultiplier;
        requestText(base, value);
        if (provider == null) return cachedAdvance(base, value, size / referenceSize);
        return dynamicText(base, value).advance * size / referenceSize;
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
        cache.ensureGeneration(typographyGeneration);
        DynamicText cached = cache.dynamic.get(value);
        if (cached != null) return cached;
        dynamicTextBuildCount++;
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
        cache.dynamic.put(value, text);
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
        if (size == 0) return y + height * .5f;
        return centeredBaseline(ensureMediumFont(), y, height, size);
    }

    /** Computes a visually centered BitmapFont.draw y origin for monospace text. */
    public float centeredMonoBaseline(float y, float height, float size) {
        if (size == 0) return y + height * .5f;
        return centeredBaseline(ensureMonoFont(), y, height, size);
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

    private static final class MetricDependents {
        final ObjectSet<Layout> layouts = new ObjectSet<Layout>();
        boolean unscoped;
    }

    /** Bounds both key and run retention; document-sized strings stay transient. */
    private static final class FontTextCache {
        static final int MAX_ENTRIES = 512, MAX_CHARACTERS = 32768, MAX_TEXT_LENGTH = 1024;
        static final int MAX_RENDER_ENTRIES = 512, MAX_RENDER_CHARACTERS = 32768,
            MAX_RENDER_TEXT_LENGTH = 512, MAX_RENDER_SIZES = 4;
        final TextLruCache<Boolean> requested = new TextLruCache<Boolean>();
        final TextLruCache<Boolean> emoji = new TextLruCache<Boolean>();
        final TextLruCache<DynamicText> dynamic = new TextLruCache<DynamicText>();
        final TextLruCache<MixedText> mixed = new TextLruCache<MixedText>();
        final ObjectMap<String, Array<CachedDraw>> rendered = new ObjectMap<String, Array<CachedDraw>>();
        int renderedCharacters, renderedCount;
        CachedDraw oldestRendered, newestRendered;
        long renderClock;
        long generation = Long.MIN_VALUE;
        void ensureGeneration(long current) {
            if (generation == current) return;
            dynamic.clear(); mixed.clear();
            clearRendered();
            generation = current;
        }
        void glyphsDelivered(IntSet delivered) {
            dynamic.removeContaining(delivered);
            mixed.removeContaining(delivered);
            for (CachedDraw drawing = oldestRendered; drawing != null;) {
                CachedDraw next = drawing.next;
                if (containsGlyph(drawing.text, delivered)) removeRendered(drawing);
                drawing = next;
            }
        }
        void clearRendered() {
            while (oldestRendered != null) removeRendered(oldestRendered);
        }
        void touchRendered(CachedDraw drawing) {
            drawing.lastUse = ++renderClock;
            if (newestRendered == drawing) return;
            if (drawing.previous != null) drawing.previous.next = drawing.next;
            if (drawing.next != null) drawing.next.previous = drawing.previous;
            if (oldestRendered == drawing) oldestRendered = drawing.next;
            drawing.previous = newestRendered; drawing.next = null;
            if (newestRendered != null) newestRendered.next = drawing;
            newestRendered = drawing;
            if (oldestRendered == null) oldestRendered = drawing;
        }
        void removeRendered(CachedDraw drawing) {
            if (drawing.previous != null) drawing.previous.next = drawing.next;
            if (drawing.next != null) drawing.next.previous = drawing.previous;
            if (oldestRendered == drawing) oldestRendered = drawing.next;
            if (newestRendered == drawing) newestRendered = drawing.previous;
            Array<CachedDraw> sizes = rendered.get(drawing.text);
            sizes.removeValue(drawing, true);
            if (sizes.size == 0) rendered.remove(drawing.text);
            renderedCount--; renderedCharacters -= drawing.text.length();
            drawing.previous = drawing.next = null;
            drawing.cache.clear();
        }
    }

    /** Intrusive access-order LRU: hits allocate nothing and eviction never clears the working set. */
    private static final class TextLruCache<T> {
        final ObjectMap<String, TextLruEntry<T>> entries = new ObjectMap<String, TextLruEntry<T>>();
        TextLruEntry<T> oldest, newest;
        int characters;
        T get(String key) {
            TextLruEntry<T> entry = entries.get(key);
            if (entry == null) return null;
            touch(entry);
            return entry.value;
        }
        void put(String key, T value) {
            if (key.length() > FontTextCache.MAX_TEXT_LENGTH) return;
            TextLruEntry<T> existing = entries.get(key);
            if (existing != null) { existing.value = value; touch(existing); return; }
            while (entries.size >= FontTextCache.MAX_ENTRIES
                || characters + key.length() > FontTextCache.MAX_CHARACTERS) {
                TextLruEntry<T> expired = oldest;
                entries.remove(expired.key); characters -= expired.key.length();
                oldest = expired.next;
                if (oldest != null) oldest.previous = null;
                else newest = null;
            }
            TextLruEntry<T> entry = new TextLruEntry<T>(key, value);
            entries.put(key, entry); characters += key.length(); touch(entry);
        }
        void touch(TextLruEntry<T> entry) {
            if (newest == entry) return;
            if (entry.previous != null) entry.previous.next = entry.next;
            if (entry.next != null) entry.next.previous = entry.previous;
            if (oldest == entry) oldest = entry.next;
            entry.previous = newest; entry.next = null;
            if (newest != null) newest.next = entry;
            newest = entry;
            if (oldest == null) oldest = entry;
        }
        void clear() { entries.clear(); oldest = newest = null; characters = 0; }
        void removeContaining(IntSet delivered) {
            for (TextLruEntry<T> entry = oldest; entry != null;) {
                TextLruEntry<T> next = entry.next;
                if (containsGlyph(entry.key, delivered)) {
                    entries.remove(entry.key); characters -= entry.key.length();
                    if (entry.previous != null) entry.previous.next = entry.next;
                    else oldest = entry.next;
                    if (entry.next != null) entry.next.previous = entry.previous;
                    else newest = entry.previous;
                }
                entry = next;
            }
        }
    }

    private static boolean containsGlyph(String text, IntSet codePoints) {
        for (int i = 0; i < text.length(); i++) if (codePoints.contains(text.charAt(i))) return true;
        return false;
    }

    private static final class TextLruEntry<T> {
        final String key;
        T value;
        TextLruEntry<T> previous, next;
        TextLruEntry(String key, T value) { this.key = key; this.value = value; }
    }

    private static final class CachedDraw {
        final BitmapFontCache cache;
        final String text;
        final float size;
        float packedColor;
        CachedDraw previous, next;
        long lastUse;
        float[][] localPositions;
        float x = Float.NaN, y = Float.NaN;
        CachedDraw(BitmapFontCache cache, String text, float size) {
            this.cache = cache; this.text = text; this.size = size;
        }
        void capturePositions() {
            localPositions = new float[cache.getFont().getRegions().size][];
            for (int page = 0; page < localPositions.length; page++) {
                int count = cache.getVertexCount(page);
                if (count == 0) continue;
                float[] vertices = cache.getVertices(page);
                float[] positions = localPositions[page] = new float[count / 5 * 2];
                for (int vertex = 0, position = 0; vertex < count; vertex += 5) {
                    positions[position++] = vertices[vertex];
                    positions[position++] = vertices[vertex + 1];
                }
            }
        }
        void setPosition(float targetX, float targetY) {
            if (cache.getFont().usesIntegerPositions()) {
                targetX = Math.round(targetX); targetY = Math.round(targetY);
            }
            if (x == targetX && y == targetY) return;
            // Repeated captions can travel across a 1000-row document in one frame.
            // Relative BitmapFontCache translations lose fractions at those offsets;
            // always derive screen coordinates from immutable local glyph positions.
            for (int page = 0; page < localPositions.length; page++) {
                float[] positions = localPositions[page];
                if (positions == null) continue;
                float[] vertices = cache.getVertices(page);
                for (int position = 0, vertex = 0; position < positions.length; vertex += 5) {
                    vertices[vertex] = positions[position++] + targetX;
                    vertices[vertex + 1] = positions[position++] + targetY;
                }
            }
            x = targetX; y = targetY;
        }
    }

    private static final class MixedRun {
        final String text;
        final boolean emoji, newline;
        final float advance;
        MixedRun(String text, boolean emoji, boolean newline, float advance) {
            this.text = text; this.emoji = emoji; this.newline = newline; this.advance = advance;
        }
    }

    private static final class MixedText {
        final Array<MixedRun> runs = new Array<MixedRun>();
        float advance, lineAdvance;
        void add(MixedRun run) {
            runs.add(run);
            if (run.newline) { advance = Math.max(advance, lineAdvance); lineAdvance = 0; }
            else lineAdvance += run.advance;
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
        float width, lineWidth, advance, lineAdvance;
        void add(DynamicRun run) {
            runs.add(run);
            if (run.newline) {
                width = Math.max(width, lineWidth); lineWidth = 0;
                advance = Math.max(advance, lineAdvance); lineAdvance = 0;
            } else { lineWidth += run.width; lineAdvance += run.advance; }
        }
        void finish() { width = Math.max(width, lineWidth); advance = Math.max(advance, lineAdvance); }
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
        attemptedGlyphs.clear();
        generatedCjkCodePoints.clear();
        faceCoverage.clear();
        deliveredCodePoints.clear(); glyphGenerations.clear(); textGenerations.clear();
        pendingMeasurements.clear(); changedLayouts.clear(); invalidatedLayouts.clear();
        for (FontTextCache cache : textCaches.values()) cache.clearRendered();
        textCaches.clear();
        emojiRenderer.dispose();
    }
}
