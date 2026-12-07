package com.lzt841.gdxui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Files;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.TextureData;
import com.badlogic.gdx.graphics.glutils.FileTextureData;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.IntSet;
import com.badlogic.gdx.utils.ObjectMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Small, self-contained colour emoji renderer used by every custom text widget.
 *
 * <p>The UI toolkit deliberately does not depend on a platform emoji font. Emoji
 * are parsed as grapheme-like clusters and rasterised into a tiny cache on the
 * render thread from a small, shared texture-atlas set. Atlas pages are loaded
 * only when first used, keeping startup free of emoji texture uploads while
 * avoiding a separate GPU texture for every cluster. Cluster lookups retain at
 * most 512 keys of at most 128 UTF-16 units; longer clusters render transiently.
 * Unknown sequences share 20 byte-identical procedural art variants. External
 * single-image assets retain their priority and retire with the lookup LRU,
 * after flushing the caller's Batch. The instance owned by {@link UiFonts}
 * uses deferred page/asset uploads: the first frame draws a procedural
 * placeholder, a worker reads/decodes one resource at a time, and render-thread
 * updates upload ready textures within their page budget. libGDX's GWT executor
 * emulation remains synchronous. Direct instances keep the historical
 * synchronous behaviour.</p>
 */
public final class UiEmojiRenderer implements Disposable {
    private static final int SIZE = 96;
    private static final String ATLAS_ROOT = "gdxui/emoji/atlas/";
    private static final String ATLAS_INDEX = ATLAS_ROOT + "index.txt";
    private static final int ATLAS_TEXTURE_SIZE = 1024;
    private static final int ATLAS_CELL_SIZE = 76;
    private static final int ATLAS_GUTTER = 2;
    private static final int MAX_CACHED_CLUSTERS = 512;
    private static final int MAX_CACHED_CLUSTER_LENGTH = 128;
    private static final int FALLBACK_KINDS = 20;
    private ObjectMap<String, AtlasEntry> atlasEntries = new ObjectMap<String, AtlasEntry>(4096, .8f);
    private final ObjectMap<Integer, Texture> atlasTextures = new ObjectMap<Integer, Texture>();
    private final LinkedHashMap<String, Entry> entries = new LinkedHashMap<String, Entry>(64, .75f, true);
    /** Deferred atlas pages are rendered as procedural placeholders until update(). */
    private final IntSet pendingAtlasPages = new IntSet();
    private final IntSet missingAtlasPages = new IntSet();
    private final LinkedHashMap<String, String> pendingAtlasClusters = new LinkedHashMap<String, String>();
    private final LinkedHashMap<String, String> pendingStandaloneClusters = new LinkedHashMap<String, String>();
    private final LinkedHashMap<String, Boolean> missingStandaloneClusters = new LinkedHashMap<String, Boolean>(64, .75f, true);
    private final LinkedHashMap<Integer, String> pendingFallbackKinds = new LinkedHashMap<Integer, String>();
    private final UiResourceLoadQueue<DecodedResource> decoder;
    private DecodeRequest decoding;
    private final Entry[] fallbacks = new Entry[FALLBACK_KINDS];
    /** Shared 1-pixel texture region supplied by UiContext for deferred placeholders. */
    private TextureRegion placeholderRegion;
    private final boolean deferUploads;
    private int standaloneTextures, fallbackTextures;
    private int peakCachedClusters, peakAtlasPages, peakStandaloneTextures, peakFallbackTextures, peakTextures;
    private long estimatedTextureBytes, peakEstimatedTextureBytes;
    private boolean atlasIndexLoaded;
    private boolean atlasIndexRequested;
    private boolean disposed;
    private long generation;

    public UiEmojiRenderer() { this(false); }

    /**
     * Internal constructor used by {@link UiFonts}. Deferred mode keeps file
     * reads, PNG decode and GL texture creation out of the first draw call.
     */
    UiEmojiRenderer(boolean deferUploads) { this(deferUploads, null); }

    UiEmojiRenderer(boolean deferUploads, UiResourceLoadQueue.Executor executor) {
        this.deferUploads = deferUploads;
        decoder = executor == null ? new UiResourceLoadQueue<DecodedResource>() : new UiResourceLoadQueue<DecodedResource>(executor);
    }

    void setPlaceholderRegion(TextureRegion region) { placeholderRegion = region; }

    public long generation() { return generation; }

    /** Number of texture/index requests waiting for a render-thread update. */
    public int pendingUploadCount() {
        return pendingAtlasPages.size + pendingAtlasClusters.size() + pendingStandaloneClusters.size()
            + pendingFallbackKinds.size()
            + (atlasIndexRequested && !atlasIndexLoaded && pendingAtlasClusters.isEmpty() ? 1 : 0);
    }

    /** Worker completion wakes a non-continuous renderer; do not busy-poll it. */
    boolean needsUpdate() {
        return pendingUploadCount() > 0 && (!decoder.isLoading() || decoder.isReady() || !pendingFallbackKinds.isEmpty());
    }

    private void requestUpdate() { if (needsUpdate()) requestRendering(); }

    /**
     * Uploads ready deferred emoji resources within the given budget, without
     * waiting for the worker's file IO or PNG decoding. At most one CPU image
     * per renderer can be decoding/ready at a time. Call before Stage drawing
     * on the render thread. Direct/synchronous renderers do no work here.
     */
    public int update(int maxUploads) {
        if (!deferUploads || disposed || maxUploads <= 0 || pendingUploadCount() == 0) return 0;
        if (Gdx.gl == null) throw new IllegalStateException("UiEmojiRenderer.update() must run on the GL/render thread");
        int uploaded = 0;
        UiResourceLoadQueue.Result<DecodedResource> result = decoder.poll();
        if (result != null) {
            DecodeRequest request = decoding;
            decoding = null;
            if (result.failure != null) {
                requestRendering();
                if (result.failure instanceof Error) throw (Error)result.failure;
                throw (RuntimeException)result.failure;
            }
            DecodedResource resource = result.value;
            try {
                if (request.index) {
                    atlasEntries = resource.index;
                    atlasIndexLoaded = true; atlasIndexRequested = false;
                } else if (request.page >= 0) {
                    if (resource == null) missingAtlasPages.add(request.page);
                    else {
                        Texture texture = new Texture(resource.texture);
                        texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
                        atlasTextures.put(request.page, texture);
                        peakAtlasPages = Math.max(peakAtlasPages, atlasTextures.size);
                        retainTexture(texture, false); uploaded++;
                    }
                    pendingAtlasPages.remove(request.page);
                } else {
                    String cluster = request.cluster;
                    Entry waiting = entries.get(cluster);
                    if (resource == null) {
                        missingStandaloneClusters.put(cluster, Boolean.TRUE);
                        if (missingStandaloneClusters.size() > MAX_CACHED_CLUSTERS)
                            missingStandaloneClusters.remove(missingStandaloneClusters.keySet().iterator().next());
                        queueFallback(cluster);
                    } else if (waiting != null && waiting.deferred) {
                        Texture texture = new Texture(resource.texture);
                        texture.setFilter(Texture.TextureFilter.MipMapLinearLinear, Texture.TextureFilter.Linear);
                        Entry entry = new Entry(); entry.texture = texture; entry.region = new TextureRegion(texture);
                        standaloneTextures++;
                        peakStandaloneTextures = Math.max(peakStandaloneTextures, standaloneTextures);
                        retainTexture(texture, true); entries.put(cluster, entry);
                        generation++; uploaded++;
                    }
                    pendingStandaloneClusters.remove(cluster);
                }
            } finally { if (resource != null) resource.dispose(); }
        }
        if (atlasIndexLoaded && !pendingAtlasClusters.isEmpty()) {
            // Resolve clusters observed before the index became available.
            Iterator<Map.Entry<String, String>> requests = pendingAtlasClusters.entrySet().iterator();
            while (requests.hasNext()) {
                Map.Entry<String, String> request = requests.next();
                AtlasEntry atlas = atlasEntries.get(request.getKey());
                if (atlas == null && request.getKey().indexOf("-fe0f") >= 0)
                    atlas = atlasEntries.get(request.getKey().replace("-fe0f", ""));
                if (atlas != null) {
                    queueAtlasPage(atlas.page);
                    if (missingAtlasPages.contains(atlas.page)) {
                        queueStandalone(request.getValue());
                        requests.remove();
                    } else requests.remove(); // The page queue now owns retry/decoding.
                } else {
                    queueStandalone(request.getValue());
                    requests.remove();
                }
            }
        }
        startNextDecode();
        while (uploaded < maxUploads && pendingFallbackKinds.size() > 0) {
            Map.Entry<Integer, String> request = pendingFallbackKinds.entrySet().iterator().next();
            int kind = request.getKey();
            if (fallbacks[kind] != null) {
                pendingFallbackKinds.remove(request.getKey());
                continue;
            }
            Pixmap pixmap = fallbackPixmap(request.getValue());
            try {
                Texture texture = new Texture(pixmap, true);
                texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
                Entry entry = new Entry(); entry.region = new TextureRegion(texture);
                fallbacks[kind] = entry; fallbackTextures++;
                peakFallbackTextures = Math.max(peakFallbackTextures, fallbackTextures);
                retainTexture(texture, true); generation++;
                pendingFallbackKinds.remove(request.getKey()); uploaded++;
            } finally { pixmap.dispose(); }
        }
        requestUpdate();
        return uploaded;
    }

    private void startNextDecode() {
        if (decoder.isLoading()) return;
        DecodeRequest request = null;
        if (atlasIndexRequested && !atlasIndexLoaded) request = new DecodeRequest(true, -1, null);
        else if (pendingAtlasPages.size > 0) request = new DecodeRequest(false, pendingAtlasPages.first(), null);
        else {
            Iterator<String> requests = pendingStandaloneClusters.keySet().iterator();
            while (requests.hasNext()) {
                String cluster = requests.next();
                Entry waiting = entries.get(cluster);
                if (waiting != null && waiting.deferred) { request = new DecodeRequest(false, -1, cluster); break; }
                requests.remove();
            }
        }
        if (request == null) return;
        final DecodeRequest next = request;
        final Files files = Gdx.files;
        final Graphics graphics = Gdx.graphics;
        decoding = request;
        decoder.submit(() -> decode(files, next), () -> { if (graphics != null) graphics.requestRendering(); });
    }

    private static DecodedResource decode(Files files, DecodeRequest request) {
        if (request.index) {
            FileHandle file = findFile(files, ATLAS_INDEX);
            ObjectMap<String, AtlasEntry> index;
            try { index = file.exists() ? parseAtlasIndex(file.readString("UTF-8")) : parseAtlasIndex(null); }
            catch (RuntimeException staleIndex) { index = parseAtlasIndex(null); }
            return new DecodedResource(index);
        }
        FileHandle file = request.page >= 0 ? findFile(files, ATLAS_ROOT + atlasPageName(request.page))
            : twemojiFile(files, request.cluster);
        if (file == null || !file.exists()) return null;
        // FileTextureData is managed, just like Texture(FileHandle): Android
        // context restoration can re-read the file after the prepared pixels
        // have been consumed and disposed by the original upload.
        TextureData texture = new FileTextureData(file, null, null, request.page < 0);
        texture.prepare();
        return new DecodedResource(texture);
    }

    /**
     * Captures render-thread resource diagnostics. Byte counts estimate RGBA8888
     * texture levels, including mipmaps where created, rather than measured VRAM.
     * They exclude CPU images, driver overhead and the atlas index. Current
     * counts become zero after disposal; peaks retain the lifetime high water mark.
     */
    public ResourceStats getResourceStats() {
        return new ResourceStats(entries.size(), peakCachedClusters, atlasTextures.size, peakAtlasPages,
            standaloneTextures, peakStandaloneTextures, fallbackTextures, peakFallbackTextures,
            peakTextures, estimatedTextureBytes, peakEstimatedTextureBytes);
    }

    /** Immutable snapshot returned by {@link #getResourceStats()}. */
    public static final class ResourceStats {
        public final int cachedClusters, peakCachedClusters, atlasPages, peakAtlasPages;
        public final int standaloneTextures, peakStandaloneTextures, fallbackTextures, peakFallbackTextures;
        public final int textures, peakTextures;
        public final long estimatedTextureBytes, peakEstimatedTextureBytes;
        private ResourceStats(int cachedClusters, int peakCachedClusters, int atlasPages, int peakAtlasPages,
                              int standaloneTextures, int peakStandaloneTextures, int fallbackTextures,
                              int peakFallbackTextures, int peakTextures, long estimatedTextureBytes,
                              long peakEstimatedTextureBytes) {
            this.cachedClusters = cachedClusters; this.peakCachedClusters = peakCachedClusters;
            this.atlasPages = atlasPages; this.peakAtlasPages = peakAtlasPages;
            this.standaloneTextures = standaloneTextures; this.peakStandaloneTextures = peakStandaloneTextures;
            this.fallbackTextures = fallbackTextures; this.peakFallbackTextures = peakFallbackTextures;
            textures = atlasPages + standaloneTextures + fallbackTextures; this.peakTextures = peakTextures;
            this.estimatedTextureBytes = estimatedTextureBytes; this.peakEstimatedTextureBytes = peakEstimatedTextureBytes;
        }
    }

    /**
     * Returns the UTF-16 end index of the next emoji grapheme-like cluster, or
     * {@code start} for ordinary text. VS15 selects text; VS16 permits colour.
     * Digits, # and * become emoji only when followed by a keycap mark.
     */
    public static int nextClusterEnd(String text, int start) {
        if (text == null || start < 0 || start >= text.length()) return start;
        int cp = text.codePointAt(start);
        if (isKeycapBase(cp)) return keycapEnd(text, start);
        if (!isEmojiAt(text, start)) return start;
        int end = start + Character.charCount(cp);
        // Regional indicator flags are a pair of code points.
        if (isRegionalIndicator(cp) && end < text.length()) {
            int second = text.codePointAt(end);
            if (isRegionalIndicator(second)) end += Character.charCount(second);
        }
        while (end < text.length()) {
            int mark = text.codePointAt(end);
            if (mark == 0xfe0f || isEmojiModifier(mark) || mark == 0x20e3
                || isTag(mark)) {
                end += Character.charCount(mark);
                continue;
            }
            if (mark == 0x200d) {
                int next = end + 1;
                if (next < text.length()) {
                    int joined = text.codePointAt(next);
                    if (isEmojiBase(joined) && isEmojiAt(text, next)) {
                        end = next + Character.charCount(joined);
                        continue;
                    }
                }
            }
            break;
        }
        return end;
    }

    public static boolean isEmojiAt(String text, int start) {
        if (text == null || start < 0 || start >= text.length()) return false;
        int cp = text.codePointAt(start);
        if (isKeycapBase(cp)) return keycapEnd(text, start) > start;
        int next = start + Character.charCount(cp);
        return isEmojiBase(cp) && (next == text.length() || text.codePointAt(next) != 0xfe0e);
    }

    /**
     * True for the emoji ranges and standalone symbols supported by the bundled
     * asset set. Keycaps require a sequence check through {@link #isEmojiAt(String, int)}.
     */
    public static boolean isEmojiBase(int cp) {
        return (cp >= 0x1f000 && cp <= 0x1faff)
            || (cp >= 0x2600 && cp <= 0x27bf)
            || cp == 0x00a9 || cp == 0x00ae || cp == 0x203c || cp == 0x2049
            || cp == 0x2122 || cp == 0x2139 || (cp >= 0x2194 && cp <= 0x2199)
            || cp == 0x21a9 || cp == 0x21aa || cp == 0x231a || cp == 0x231b
            || cp == 0x2328 || cp == 0x23cf || (cp >= 0x23e9 && cp <= 0x23f3)
            || (cp >= 0x23f8 && cp <= 0x23fa) || cp == 0x24c2
            || cp == 0x25aa || cp == 0x25ab || cp == 0x25b6 || cp == 0x25c0
            || (cp >= 0x25fb && cp <= 0x25fe) || cp == 0x2934 || cp == 0x2935
            || (cp >= 0x2b05 && cp <= 0x2b07) || cp == 0x2b1b || cp == 0x2b1c
            || cp == 0x2b50 || cp == 0x2b55 || cp == 0x3030 || cp == 0x303d
            || cp == 0x3297 || cp == 0x3299
            // The pinned asset pack also includes this legacy private-use emoji.
            || cp == 0xe50a;
    }

    private static boolean isKeycapBase(int cp) { return cp == '#' || cp == '*' || (cp >= '0' && cp <= '9'); }
    private static int keycapEnd(String text, int start) {
        int end = start + 1;
        if (end < text.length() && text.charAt(end) == '\ufe0f') end++;
        return end < text.length() && text.charAt(end) == '\u20e3' ? end + 1 : start;
    }
    private static boolean isEmojiModifier(int cp) { return cp >= 0x1f3fb && cp <= 0x1f3ff; }
    private static boolean isRegionalIndicator(int cp) { return cp >= 0x1f1e6 && cp <= 0x1f1ff; }
    private static boolean isTag(int cp) { return cp >= 0xe0020 && cp <= 0xe007f; }

    public boolean hasEmoji(String text) {
        if (text == null) return false;
        for (int i = 0; i < text.length();) {
            if (isEmojiAt(text, i)) return true;
            i += Character.charCount(text.codePointAt(i));
        }
        return false;
    }

    /** Emoji occupies one em by default; joined/flag clusters remain one visual cell. */
    public float advance(String cluster, float size) { return Math.max(0, size); }

    /** Draws a cluster and returns its layout advance. Must be called on the GL thread. */
    public float draw(Batch batch, String cluster, float x, float baseline, float size, float alpha) {
        if (cluster == null || cluster.length() == 0 || size <= 0 || alpha <= 0) return 0;
        if (disposed) return advance(cluster, size);
        boolean cacheable = cluster.length() <= MAX_CACHED_CLUSTER_LENGTH;
        Entry entry = cacheable ? entries.get(cluster) : null;
        if (entry != null && entry.deferred) {
            Entry resolved = createTexture(cluster);
            if (!resolved.deferred) {
                entry = resolved;
                entries.put(cluster, entry);
            }
        }
        if (entry == null) {
            // Flush before retiring a standalone texture: a previous cluster can
            // still be referenced by vertices waiting in the caller's Batch.
            if (cacheable && entries.size() >= MAX_CACHED_CLUSTERS) {
                Iterator<Map.Entry<String, Entry>> iterator = entries.entrySet().iterator();
                Entry expired = iterator.next().getValue();
                releaseStandalone(batch, expired); iterator.remove();
            }
            entry = createTexture(cluster);
            // A deferred placeholder must not become the durable lookup value:
            // once its atlas page arrives, the next draw should publish the
            // real region instead of retaining the procedural stand-in.
            if (cacheable) {
                entries.put(cluster, entry);
                peakCachedClusters = Math.max(peakCachedClusters, entries.size());
            }
        }
        try {
            if (entry.region != null) {
                Color old = batch.getColor();
                float oldR = old.r, oldG = old.g, oldB = old.b, oldA = old.a;
                batch.setColor(1, 1, 1, alpha);
                try {
                    float side = size * .98f;
                    batch.draw(entry.region, x + (size - side) * .02f, baseline - size * .88f,
                        side, side);
                } finally { batch.setColor(oldR, oldG, oldB, oldA); }
            } else if (entry.deferred && placeholderRegion != null) drawPlaceholder(batch, x, baseline, size, alpha);
        } finally {
            // Unusually long joined/tag sequences still render, but cannot retain
            // arbitrarily large caller strings in the bounded cluster lookup.
            if (!cacheable) releaseStandalone(batch, entry);
        }
        return advance(cluster, size);
    }

    private void drawPlaceholder(Batch batch, float x, float baseline, float size, float alpha) {
        Color old = batch.getColor();
        float oldR = old.r, oldG = old.g, oldB = old.b, oldA = old.a;
        try {
            batch.setColor(.55f, .6f, .68f, alpha * .58f);
            float side = size * .62f, thickness = Math.max(.75f, size * .045f);
            float left = x + (size - side) * .5f, bottom = baseline - size * .88f + size * .12f;
            batch.draw(placeholderRegion, left, bottom, side, thickness);
            batch.draw(placeholderRegion, left, bottom + side - thickness, side, thickness);
            batch.draw(placeholderRegion, left, bottom + thickness, thickness, side - thickness * 2);
            batch.draw(placeholderRegion, left + side - thickness, bottom + thickness, thickness, side - thickness * 2);
        } finally { batch.setColor(oldR, oldG, oldB, oldA); }
    }

    private Entry createTexture(String cluster) {
        if (deferUploads && !atlasIndexLoaded) {
            String key = assetKey(cluster);
            atlasIndexRequested = true;
            if (cluster.length() <= MAX_CACHED_CLUSTER_LENGTH
                && (pendingAtlasClusters.containsKey(key) || pendingAtlasClusters.size() < MAX_CACHED_CLUSTERS))
                pendingAtlasClusters.put(key, cluster);
            else queueFallback(cluster);
            requestUpdate();
            return fallbackEntry(cluster, true);
        }
        AtlasEntry atlasEntry = atlasEntry(cluster);
        if (atlasEntry != null) {
            if (atlasEntry.entry != null) return atlasEntry.entry;
            Texture texture = atlasTextures.get(atlasEntry.page);
            if (texture == null) {
                if (deferUploads) {
                    if (!missingAtlasPages.contains(atlasEntry.page)) {
                        queueAtlasPage(atlasEntry.page);
                        if (!missingAtlasPages.contains(atlasEntry.page)) return fallbackEntry(cluster, true);
                    }
                    // A stale index can outlive its PNG. Continue to the
                    // standalone/procedural fallback instead of retaining a
                    // placeholder that can never resolve.
                } else {
                    texture = loadAtlasPageTexture(atlasEntry.page);
                }
            }
            if (texture != null) {
                Entry entry = new Entry();
                entry.region = new TextureRegion(texture, atlasEntry.x, atlasEntry.y, 72, 72);
                atlasEntry.entry = entry;
                generation++;
                return entry;
            }
        }
        if (deferUploads) {
            queueStandalone(cluster);
            if (pendingStandaloneClusters.containsKey(cluster)) return fallbackEntry(cluster, true);
            return fallbackAfterLookup(cluster);
        }
        Texture asset = loadTwemoji(cluster);
        if (asset != null) {
            Entry entry = new Entry();
            entry.texture = asset;
            entry.region = new TextureRegion(asset);
            standaloneTextures++;
            peakStandaloneTextures = Math.max(peakStandaloneTextures, standaloneTextures);
            retainTexture(asset, true);
            generation++;
            return entry;
        }
        // A few newly assigned Unicode sequences may not exist in the pinned
        // Twemoji asset set. Keep a deterministic, colour fallback until the
        // application installs a newer asset pack.
        return fallbackEntry(cluster, false);
    }

    private Entry fallbackEntry(String cluster, boolean deferred) {
        int kind = fallbackKind(cluster.codePointAt(0));
        Entry shared = fallbacks[kind];
        if (deferred) {
            Entry placeholder = new Entry();
            if (shared != null) placeholder.region = shared.region;
            placeholder.deferred = true;
            return placeholder;
        }
        if (shared == null) {
            Pixmap pixmap = fallbackPixmap(cluster);
            try {
                Texture texture = new Texture(pixmap, true);
                texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
                shared = new Entry();
                // Shared procedural textures are owned by the fixed fallback pool,
                // never by an evictable cluster lookup entry.
                shared.region = new TextureRegion(texture);
                fallbacks[kind] = shared;
                fallbackTextures++;
                peakFallbackTextures = Math.max(peakFallbackTextures, fallbackTextures);
                retainTexture(texture, true);
                generation++;
            } finally { pixmap.dispose(); }
        }
        return shared;
    }

    /** Returns a final pooled fallback after asset lookup, or a blank pending entry until upload. */
    private Entry fallbackAfterLookup(String cluster) {
        Entry shared = fallbacks[fallbackKind(cluster.codePointAt(0))];
        return shared == null ? fallbackEntry(cluster, true) : shared;
    }

    private void queueAtlasPage(int page) {
        if (!deferUploads || page < 0 || atlasTextures.containsKey(page) || missingAtlasPages.contains(page)) return;
        pendingAtlasPages.add(page);
        requestUpdate();
    }

    private void queueStandalone(String cluster) {
        if (!deferUploads || cluster == null) return;
        if (cluster.length() > MAX_CACHED_CLUSTER_LENGTH) {
            queueFallback(cluster);
            requestUpdate();
            return;
        }
        if (missingStandaloneClusters.get(cluster) != null) { queueFallback(cluster); return; }
        Entry existing = entries.get(cluster);
        if (!pendingStandaloneClusters.containsKey(cluster) && (existing == null || existing.deferred)) {
            if (pendingStandaloneClusters.size() < MAX_CACHED_CLUSTERS)
                pendingStandaloneClusters.put(cluster, cluster);
            else queueFallback(cluster);
        }
        requestUpdate();
    }

    private void queueFallback(String cluster) {
        if (cluster == null || cluster.isEmpty()) return;
        int kind = fallbackKind(cluster.codePointAt(0));
        if (fallbacks[kind] == null && !pendingFallbackKinds.containsKey(kind))
            pendingFallbackKinds.put(kind, new String(Character.toChars(cluster.codePointAt(0))));
    }

    // Group only byte-identical existing procedural artwork. In particular,
    // arbitrary joined/tag suffixes never affect the old first-code-point art.
    static int fallbackKind(int first) {
        if (first == 0x2764 || first == 0x1f493 || (first >= 0x1f496 && first <= 0x1f49f)) return 1;
        if (first == 0x1f525) return 2;
        if (first == 0x26a0) return 3;
        if (first == 0x2705 || first == 0x2714) return 4;
        if (first == 0x2b50) return 5;
        if (first == 0x1f680) return 6;
        if (first == 0x1f4c1 || first == 0x1f4c2) return 7;
        if (first == 0x1f389) return 8;
        if (first == 0x1f44d) return 9;
        if (first == 0x1f44e) return 10;
        if (isRegionalIndicator(first)) return 11 + (first - 0x1f1e6) % 3;
        if (first >= 0x1f600 && first <= 0x1f64f) {
            if (first == 0x1f602) return 15;
            if (first == 0x1f620 || first == 0x1f621) return 16;
            if (first == 0x1f60d || first == 0x1f618) return 17;
            if (first == 0x1f62d) return 18;
            if (first == 0x1f622) return 19;
            return 14;
        }
        return 0;
    }

    /** The original fallback rasterization, also used by the native-pixel QA comparator. */
    static Pixmap fallbackPixmap(String cluster) {
        Pixmap pixmap = new Pixmap(SIZE, SIZE, Pixmap.Format.RGBA8888);
        pixmap.setBlending(Pixmap.Blending.SourceOver);
        pixmap.setColor(0, 0, 0, 0); pixmap.fill();
        int first = cluster.codePointAt(0);
        if (first == 0x2764 || first == 0x1f493 || first == 0x1f496 || first == 0x1f497
            || first == 0x1f498 || first == 0x1f499 || first == 0x1f49a || first == 0x1f49b
            || first == 0x1f49c || first == 0x1f49d || first == 0x1f49e || first == 0x1f49f) {
            heart(pixmap);
        } else if (first == 0x1f525) {
            fire(pixmap);
        } else if (first == 0x26a0) {
            warning(pixmap);
        } else if (first == 0x2705 || first == 0x2714) {
            check(pixmap);
        } else if (first == 0x2b50) {
            star(pixmap);
        } else if (first == 0x1f680) {
            rocket(pixmap);
        } else if (first == 0x1f4c1 || first == 0x1f4c2) {
            folder(pixmap);
        } else if (first == 0x1f389) {
            party(pixmap);
        } else if (first == 0x1f44d || first == 0x1f44e) {
            hand(pixmap, first == 0x1f44d);
        } else if (isRegionalIndicator(first)) {
            flag(pixmap, cluster);
        } else if (first >= 0x1f600 && first <= 0x1f64f) {
            face(pixmap, first);
        } else {
            generic(pixmap, first);
        }
        return pixmap;
    }

    private void retainTexture(Texture texture, boolean mipmapped) {
        estimatedTextureBytes += estimatedRgbaBytes(texture.getWidth(), texture.getHeight(), mipmapped);
        peakEstimatedTextureBytes = Math.max(peakEstimatedTextureBytes, estimatedTextureBytes);
        peakTextures = Math.max(peakTextures, atlasTextures.size + standaloneTextures + fallbackTextures);
    }

    private void releaseStandalone(Batch batch, Entry entry) {
        if (entry.texture == null) return;
        batch.flush();
        estimatedTextureBytes -= estimatedRgbaBytes(entry.texture.getWidth(), entry.texture.getHeight(), true);
        entry.texture.dispose();
        standaloneTextures--;
    }

    static long estimatedRgbaBytes(int width, int height, boolean mipmapped) {
        if (width <= 0 || height <= 0) return 0;
        long bytes = 0;
        do {
            bytes += (long)width * height * 4;
            if (!mipmapped || (width <= 1 && height <= 1)) return bytes;
            width = Math.max(1, width / 2); height = Math.max(1, height / 2);
        } while (true);
    }

    private static Texture loadTwemoji(String cluster) {
        FileHandle file = twemojiFile(cluster);
        if (file == null) return null;
        Texture texture = new Texture(file, true);
        texture.setFilter(Texture.TextureFilter.MipMapLinearLinear, Texture.TextureFilter.Linear);
        return texture;
    }

    private static FileHandle twemojiFile(String cluster) {
        return twemojiFile(Gdx.files, cluster);
    }

    private static FileHandle twemojiFile(Files files, String cluster) {
        String key = assetKey(cluster);
        FileHandle file = findFile(files, "gdxui/emoji/72x72/" + key + ".png");
        if (!file.exists() && key.indexOf("-fe0f") >= 0) {
            String plain = key.replace("-fe0f", "");
            file = findFile(files, "gdxui/emoji/72x72/" + plain + ".png");
        }
        return file.exists() ? file : null;
    }

    private Texture loadAtlasPageTexture(int page) {
        Texture texture = atlasTextures.get(page);
        if (texture != null) return texture;
        FileHandle file = findFile(ATLAS_ROOT + atlasPageName(page));
        if (!file.exists()) { missingAtlasPages.add(page); return null; }
        texture = new Texture(file, false);
        texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        atlasTextures.put(page, texture);
        peakAtlasPages = Math.max(peakAtlasPages, atlasTextures.size);
        retainTexture(texture, false);
        return texture;
    }

    private AtlasEntry atlasEntry(String cluster) {
        if (!atlasIndexLoaded) {
            // Synchronous instances preserve the historical first-use load;
            // deferred instances request the index in createTexture() instead.
            if (!deferUploads) loadAtlasIndex();
            else return null;
        }
        String key = assetKey(cluster);
        AtlasEntry result = atlasEntries.get(key);
        if (result == null && key.indexOf("-fe0f") >= 0) result = atlasEntries.get(key.replace("-fe0f", ""));
        return result;
    }

    private void loadAtlasIndex() {
        if (atlasIndexLoaded) return;
        atlasIndexLoaded = true;
        FileHandle index = findFile(ATLAS_INDEX);
        if (!index.exists()) return;
        try {
            parseAtlasIndex(index.readString("UTF-8"), atlasEntries);
        } catch (RuntimeException ignored) {
            // A missing or stale atlas should not prevent fallback emoji rendering.
            atlasEntries.clear();
        }
    }

    static ObjectMap<String, AtlasEntry> parseAtlasIndex(String contents) {
        ObjectMap<String, AtlasEntry> parsed = new ObjectMap<String, AtlasEntry>(4096, .8f);
        parseAtlasIndex(contents, parsed);
        return parsed;
    }

    private static void parseAtlasIndex(String contents, ObjectMap<String, AtlasEntry> parsed) {
        if (contents == null) return;
        int length = contents.length();
        for (int lineStart = 0; lineStart < length;) {
            int lineEnd = lineStart;
            while (lineEnd < length && contents.charAt(lineEnd) != '\r' && contents.charAt(lineEnd) != '\n') lineEnd++;
            parseAtlasLine(contents, lineStart, lineEnd, parsed);
            if (lineEnd < length && contents.charAt(lineEnd) == '\r'
                && lineEnd + 1 < length && contents.charAt(lineEnd + 1) == '\n') lineEnd++;
            lineStart = lineEnd + 1;
        }
    }

    private static void parseAtlasLine(String contents, int lineStart, int lineEnd,
                                       ObjectMap<String, AtlasEntry> parsed) {
        while (lineStart < lineEnd && contents.charAt(lineStart) <= ' ') lineStart++;
        while (lineEnd > lineStart && contents.charAt(lineEnd - 1) <= ' ') lineEnd--;
        if (lineStart == lineEnd || contents.charAt(lineStart) == '#') return;

        int cursor = lineStart;
        while (cursor < lineEnd && atlasWhitespace(contents.charAt(cursor))) cursor++;
        if (cursor == lineEnd) throw new IllegalArgumentException("Invalid emoji atlas row");
        int keyStart = cursor;
        while (cursor < lineEnd && !atlasWhitespace(contents.charAt(cursor))) cursor++;
        int keyEnd = cursor;
        while (cursor < lineEnd && atlasWhitespace(contents.charAt(cursor))) cursor++;
        if (cursor == lineEnd) throw new IllegalArgumentException("Invalid emoji atlas row");
        int pageStart = cursor;
        while (cursor < lineEnd && !atlasWhitespace(contents.charAt(cursor))) cursor++;
        int pageEnd = cursor;
        while (cursor < lineEnd && atlasWhitespace(contents.charAt(cursor))) cursor++;
        if (cursor == lineEnd) throw new IllegalArgumentException("Invalid emoji atlas row");
        int xStart = cursor;
        while (cursor < lineEnd && !atlasWhitespace(contents.charAt(cursor))) cursor++;
        int xEnd = cursor;
        while (cursor < lineEnd && atlasWhitespace(contents.charAt(cursor))) cursor++;
        if (cursor == lineEnd) throw new IllegalArgumentException("Invalid emoji atlas row");
        int yStart = cursor;
        while (cursor < lineEnd && !atlasWhitespace(contents.charAt(cursor))) cursor++;
        int yEnd = cursor;
        while (cursor < lineEnd && atlasWhitespace(contents.charAt(cursor))) cursor++;
        if (cursor != lineEnd) throw new IllegalArgumentException("Invalid emoji atlas row");

        String key = contents.substring(keyStart, keyEnd);
        int page = parseAtlasInt(contents, pageStart, pageEnd);
        int x = parseAtlasInt(contents, xStart, xEnd);
        int y = parseAtlasInt(contents, yStart, yEnd);
        if (page < 0 || x < 0 || y < 0 || x > ATLAS_TEXTURE_SIZE - 72 || y > ATLAS_TEXTURE_SIZE - 72
            || parsed.containsKey(key)) throw new IllegalArgumentException("Invalid emoji atlas coordinate");
        parsed.put(key, new AtlasEntry(page, x, y));
    }

    private static boolean atlasWhitespace(char value) {
        return value == ' ' || value == '\t' || value == '\n' || value == '\u000b' || value == '\f' || value == '\r';
    }

    private static int parseAtlasInt(String value, int start, int end) {
        if (start >= end) throw new NumberFormatException("Empty integer in emoji atlas index");
        boolean negative = value.charAt(start) == '-';
        int cursor = value.charAt(start) == '-' || value.charAt(start) == '+' ? start + 1 : start;
        if (cursor == end) throw new NumberFormatException("Invalid integer in emoji atlas index");
        int limit = negative ? Integer.MIN_VALUE : -Integer.MAX_VALUE;
        int multiplyLimit = limit / 10;
        int result = 0;
        while (cursor < end) {
            char digit = value.charAt(cursor++);
            if (digit < '0' || digit > '9') throw new NumberFormatException("Invalid integer in emoji atlas index");
            int number = digit - '0';
            if (result < multiplyLimit) throw new NumberFormatException("Integer overflow in emoji atlas index");
            result *= 10;
            if (result < limit + number) throw new NumberFormatException("Integer overflow in emoji atlas index");
            result -= number;
        }
        return negative ? result : -result;
    }

    private static FileHandle findFile(String path) {
        return findFile(Gdx.files, path);
    }

    private static FileHandle findFile(Files files, String path) {
        FileHandle file = files.internal(path);
        if (!file.exists()) file = files.classpath(path);
        return file;
    }

    private static void requestRendering() {
        if (Gdx.graphics != null) Gdx.graphics.requestRendering();
    }

    private static String atlasPageName(int page) {
        return page < 10 ? "emoji-0" + page + ".png" : "emoji-" + page + ".png";
    }

    /** Twemoji's filename is the lower-case hexadecimal code-point sequence. */
    public static String assetKey(String cluster) {
        StringBuilder key = new StringBuilder();
        for (int offset = 0; offset < cluster.length();) {
            int cp = cluster.codePointAt(offset);
            if (key.length() > 0) key.append('-');
            key.append(Integer.toHexString(cp));
            offset += Character.charCount(cp);
        }
        return key.toString();
    }

    private static void face(Pixmap p, int cp) {
        p.setColor(1f, .82f, .18f, 1); p.fillCircle(48, 48, 39);
        p.setColor(.18f, .14f, .10f, 1); p.fillCircle(34, 38, 5); p.fillCircle(62, 38, 5);
        p.setColor(.18f, .14f, .10f, 1);
        if (cp == 0x1f602 || cp == 0x1f62d) { p.fillCircle(27, 39, 4); p.fillCircle(69, 39, 4); }
        if (cp == 0x1f620 || cp == 0x1f621) { line(p, 27, 27, 40, 32, 4); line(p, 69, 27, 56, 32, 4); }
        if (cp == 0x1f60d || cp == 0x1f618) { p.setColor(.9f, .15f, .22f, 1); p.fillCircle(34, 38, 6); p.fillCircle(62, 38, 6); }
        p.setColor(.25f, .12f, .10f, 1);
        if (cp == 0x1f62d || cp == 0x1f622) line(p, 30, 67, 66, 67, 4);
        else line(p, 31, 62, 65, 62, 4);
    }

    private static void heart(Pixmap p) {
        p.setColor(.95f, .12f, .23f, 1); p.fillCircle(34, 37, 19); p.fillCircle(62, 37, 19);
        p.fillTriangle(16, 41, 80, 41, 48, 83);
        p.setColor(1, .55f, .62f, .7f); p.fillCircle(31, 30, 5);
    }
    private static void fire(Pixmap p) {
        p.setColor(.95f, .18f, .05f, 1); p.fillTriangle(48, 6, 84, 78, 12, 78);
        p.setColor(1f, .68f, .08f, 1); p.fillTriangle(49, 26, 69, 76, 29, 76);
        p.setColor(1f, .92f, .35f, 1); p.fillTriangle(49, 43, 59, 76, 39, 76);
    }
    private static void warning(Pixmap p) {
        p.setColor(1f, .72f, .06f, 1); p.fillTriangle(48, 7, 90, 84, 6, 84);
        p.setColor(.18f, .13f, .06f, 1); p.fillRectangle(44, 30, 8, 30); p.fillCircle(48, 72, 5);
    }
    private static void check(Pixmap p) { p.setColor(.18f, .78f, .35f, 1); p.fillCircle(48, 48, 40); p.setColor(Color.WHITE); line(p, 26, 49, 42, 65, 8); line(p, 42, 65, 72, 30, 8); }
    private static void star(Pixmap p) { p.setColor(1f, .72f, .08f, 1); p.fillTriangle(48, 5, 60, 38, 92, 39); p.fillTriangle(92, 39, 67, 58, 76, 91); p.fillTriangle(76, 91, 48, 71, 20, 91); p.fillTriangle(20, 91, 29, 58, 4, 39); p.fillTriangle(4, 39, 36, 38, 48, 5); }
    private static void rocket(Pixmap p) { p.setColor(.82f, .86f, .94f, 1); p.fillCircle(58, 34, 27); p.setColor(.24f, .42f, .82f, 1); p.fillCircle(65, 30, 8); p.setColor(.9f, .15f, .25f, 1); p.fillTriangle(34, 58, 5, 87, 42, 76); p.setColor(1f, .65f, .08f, 1); p.fillTriangle(27, 67, 8, 91, 39, 80); }
    private static void folder(Pixmap p) { p.setColor(.98f, .69f, .12f, 1); p.fillRectangle(9, 25, 78, 53); p.setColor(1f, .78f, .24f, 1); p.fillRectangle(14, 17, 35, 13); }
    private static void party(Pixmap p) { p.setColor(.28f, .58f, .95f, 1); p.fillTriangle(10, 75, 54, 21, 80, 83); p.setColor(1f, .7f, .1f, 1); p.fillCircle(60, 26, 15); p.setColor(.95f, .2f, .3f, 1); p.fillCircle(20, 20, 6); p.fillCircle(82, 43, 6); }
    private static void hand(Pixmap p, boolean up) { p.setColor(1f, .76f, .35f, 1); p.fillCircle(47, 54, 28); p.fillRectangle(30, 30, 35, 32); p.fillRectangle(35, 12, 10, 30); p.fillRectangle(48, 20, 10, 29); if (!up) { p.setColor(.8f, .5f, .22f, 1); line(p, 29, 63, 67, 63, 4); } }
    private static void flag(Pixmap p, String cluster) { int cp = cluster.codePointAt(0); float r = ((cp - 0x1f1e6) % 3) / 3f; p.setColor(.9f, .15f + r * .3f, .2f, 1); p.fillCircle(48, 48, 39); p.setColor(1, 1, 1, .85f); p.fillRectangle(19, 39, 58, 8); }
    private static void generic(Pixmap p, int cp) { p.setColor(.35f, .62f, .92f, 1); p.fillCircle(48, 48, 39); p.setColor(1f, .8f, .18f, 1); p.fillCircle(34, 35, 7); p.fillCircle(62, 35, 7); p.setColor(.12f, .2f, .35f, 1); line(p, 29, 65, 67, 65, 5); }
    private static void line(Pixmap p, int x1, int y1, int x2, int y2, int width) {
        p.drawLine(x1, y1, x2, y2);
        int radius = Math.max(1, width / 2);
        p.fillCircle(x1, y1, radius); p.fillCircle(x2, y2, radius);
    }

    @Override public void dispose() {
        if (disposed) return;
        disposed = true;
        decoder.dispose(); decoding = null;
        for (Texture texture : atlasTextures.values()) texture.dispose();
        atlasTextures.clear();
        for (Entry entry : entries.values()) if (entry.texture != null) entry.texture.dispose();
        for (int kind = 0; kind < fallbacks.length; kind++) {
            if (fallbacks[kind] != null) fallbacks[kind].region.getTexture().dispose();
            fallbacks[kind] = null;
        }
        entries.clear();
        atlasEntries.clear();
        pendingAtlasPages.clear();
        missingAtlasPages.clear();
        pendingAtlasClusters.clear();
        pendingStandaloneClusters.clear();
        missingStandaloneClusters.clear();
        pendingFallbackKinds.clear();
        atlasIndexRequested = false;
        standaloneTextures = fallbackTextures = 0;
        estimatedTextureBytes = 0;
    }

    static final class AtlasEntry {
        final int page, x, y;
        Entry entry;
        AtlasEntry(int page, int x, int y) { this.page = page; this.x = x; this.y = y; }
    }

    private static final class DecodeRequest {
        final boolean index;
        final int page;
        final String cluster;
        DecodeRequest(boolean index, int page, String cluster) {
            this.index = index; this.page = page; this.cluster = cluster;
        }
    }

    private static final class DecodedResource implements Disposable {
        final ObjectMap<String, AtlasEntry> index;
        final TextureData texture;
        DecodedResource(ObjectMap<String, AtlasEntry> index) { this.index = index; texture = null; }
        DecodedResource(TextureData texture) { this.texture = texture; index = null; }
        @Override public void dispose() {
            if (texture != null && texture.isPrepared()) texture.consumePixmap().dispose();
        }
    }

    private static final class Entry {
        // Non-null only when this lookup entry owns an external single-image asset.
        Texture texture;
        TextureRegion region;
        boolean deferred;
    }
}
