package com.lzt841.gdxui;

import com.badlogic.gdx.utils.ObjectMap;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Files;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UiEmojiRendererTest {
    @Test void pendingDecoderDoesNotBusyWakeNonContinuousRenderingOrReadFiles() {
        Files oldFiles = Gdx.files;
        Graphics oldGraphics = Gdx.graphics;
        GL20 oldGl = Gdx.gl;
        java.util.ArrayDeque<Runnable> work = new java.util.ArrayDeque<Runnable>();
        java.util.concurrent.atomic.AtomicInteger wakes = new java.util.concurrent.atomic.AtomicInteger();
        Gdx.files = null;
        Gdx.gl = (GL20)java.lang.reflect.Proxy.newProxyInstance(GL20.class.getClassLoader(),
            new Class<?>[]{GL20.class}, (proxy, method, args) -> { throw new AssertionError("Unexpected GL call"); });
        Gdx.graphics = (Graphics)java.lang.reflect.Proxy.newProxyInstance(Graphics.class.getClassLoader(),
            new Class<?>[]{Graphics.class}, (proxy, method, args) -> {
                if ("requestRendering".equals(method.getName())) wakes.incrementAndGet();
                return null;
            });
        UiEmojiRenderer renderer = new UiEmojiRenderer(true, work::add);
        try {
            renderer.draw(null, "😀", 0, 0, 13, 1);
            assertTrue(renderer.needsUpdate());
            assertEquals(0, renderer.update(1));
            assertEquals(1, work.size()); assertFalse(renderer.needsUpdate());
            int before = wakes.get();
            for (int i = 0; i < 100; i++) {
                renderer.draw(null, "😀", 0, 0, 13, 1);
                assertEquals(0, renderer.update(1));
            }
            assertEquals(before, wakes.get(), "Only worker completion should wake pending IO");
            assertEquals(1, work.size());
        } finally { renderer.dispose(); Gdx.files = oldFiles; Gdx.graphics = oldGraphics; Gdx.gl = oldGl; }
    }

    @Test void deferredKnownAtlasAndStandaloneRequestsDoNotProbeFilesFromDraw() throws Exception {
        Files oldFiles = Gdx.files; Graphics oldGraphics = Gdx.graphics; GL20 oldGl = Gdx.gl;
        Gdx.files = null; Gdx.graphics = null; Gdx.gl = null;
        UiEmojiRenderer renderer = new UiEmojiRenderer(true);
        try {
            setField(renderer, "atlasIndexLoaded", true);
            @SuppressWarnings("unchecked") ObjectMap<String, UiEmojiRenderer.AtlasEntry> index =
                (ObjectMap<String, UiEmojiRenderer.AtlasEntry>)field(renderer, "atlasEntries");
            index.put("1f600", new UiEmojiRenderer.AtlasEntry(0, 2, 2));
            renderer.draw(null, "😀", 0, 0, 13, 1);
            renderer.draw(null, "⚠\u200d🫿", 0, 0, 13, 1);
            assertEquals(2, renderer.pendingUploadCount()); assertEquals(0, renderer.getResourceStats().textures);
        } finally { renderer.dispose(); Gdx.files = oldFiles; Gdx.graphics = oldGraphics; Gdx.gl = oldGl; }
    }

    @Test void deferredFirstDrawQueuesAtlasIndexWithoutTouchingFilesOrGl() {
        com.badlogic.gdx.Files files = Gdx.files;
        GL20 gl = Gdx.gl, gl20 = Gdx.gl20;
        Gdx.files = null; Gdx.gl = Gdx.gl20 = null;
        UiEmojiRenderer renderer = new UiEmojiRenderer(true);
        try {
            assertEquals(13, renderer.draw(null, "😀", 0, 0, 13, 1));
            assertEquals(1, renderer.pendingUploadCount());
            assertEquals(0, renderer.getResourceStats().textures,
                "The initial draw must not decode or upload even the procedural fallback texture");
        } finally {
            renderer.dispose(); Gdx.files = files; Gdx.gl = gl; Gdx.gl20 = gl20;
        }
    }

    @Test void resolvedSharedFallbackReplacesADeferredPlaceholder() throws Exception {
        UiEmojiRenderer renderer = new UiEmojiRenderer(true);
        String cluster = "😀";
        int kind = UiEmojiRenderer.fallbackKind(cluster.codePointAt(0));
        Object[] fallbacks = (Object[])field(renderer, "fallbacks");
        Class<?> entryType = Class.forName(UiEmojiRenderer.class.getName() + "$Entry");
        Constructor<?> constructor = entryType.getDeclaredConstructor(); constructor.setAccessible(true);
        Object shared = constructor.newInstance();
        TextureRegion region = new TextureRegion();
        setField(shared, "region", region);
        fallbacks[kind] = shared;

        Object placeholder = fallbackEntry(renderer, cluster, true);
        assertTrue((Boolean)field(placeholder, "deferred"));
        assertSame(region, field(placeholder, "region"));
        assertSame(shared, fallbackAfterLookup(renderer, cluster),
            "Once uploaded, the pooled fallback must become a final lookup result");

        // This fixture's TextureRegion has no GL texture; release the synthetic
        // entry before normal disposal, which owns only real uploaded textures.
        fallbacks[kind] = null;
        renderer.dispose();
    }

    @Test void staleAtlasPageFallsBackToBoundedProceduralRequest() throws Exception {
        Files oldFiles = Gdx.files;
        Graphics oldGraphics = Gdx.graphics;
        GL20 oldGl = Gdx.gl, oldGl20 = Gdx.gl20;
        Gdx.files = (Files)java.lang.reflect.Proxy.newProxyInstance(Files.class.getClassLoader(),
            new Class<?>[]{Files.class}, (proxy, method, args) -> {
                if ("internal".equals(method.getName()) || "classpath".equals(method.getName()))
                    return new com.badlogic.gdx.files.FileHandle("missing-emoji-test-resource") {
                        @Override public boolean exists() { return false; }
                    };
                return null;
            });
        Gdx.graphics = null; Gdx.gl = Gdx.gl20 = null;
        UiEmojiRenderer renderer = new UiEmojiRenderer(true);
        try {
            setField(renderer, "atlasIndexLoaded", true);
            @SuppressWarnings("unchecked") ObjectMap<String, UiEmojiRenderer.AtlasEntry> entries =
                (ObjectMap<String, UiEmojiRenderer.AtlasEntry>)field(renderer, "atlasEntries");
            entries.put("1f600", new UiEmojiRenderer.AtlasEntry(0, 2, 2));
            assertEquals(13, renderer.draw(null, "😀", 0, 0, 13, 1));
            assertTrue(renderer.pendingUploadCount() > 0,
                "A missing indexed atlas page must queue a procedural fallback instead of stalling");
            assertEquals(0, renderer.getResourceStats().textures,
                "The procedural fallback GPU texture remains deferred");
        } finally {
            renderer.dispose(); Gdx.files = oldFiles; Gdx.graphics = oldGraphics;
            Gdx.gl = oldGl; Gdx.gl20 = oldGl20;
        }
    }

    @Test void oversizedClustersAfterTheIndexLoadsStillQueueABoundedFallback() throws Exception {
        Files oldFiles = Gdx.files;
        Graphics oldGraphics = Gdx.graphics;
        GL20 oldGl = Gdx.gl;
        Gdx.files = null; Gdx.graphics = null; Gdx.gl = null;
        UiEmojiRenderer renderer = new UiEmojiRenderer(true);
        try {
            setField(renderer, "atlasIndexLoaded", true);
            StringBuilder cluster = new StringBuilder("😀");
            for (int i = 0; i < 130; i++) cluster.append('\u200d').append("😀");
            for (int i = 0; i < 100; i++) renderer.draw(null, cluster.toString(), 0, 0, 13, 1);
            assertEquals(1, renderer.pendingUploadCount(), "Oversized requests share their fixed fallback kind");
            assertEquals(0, renderer.getResourceStats().cachedClusters);
            renderer.dispose();
            assertEquals(0, renderer.pendingUploadCount());
        } finally {
            renderer.dispose(); Gdx.files = oldFiles; Gdx.graphics = oldGraphics; Gdx.gl = oldGl;
        }
    }

    @Test void diagnosticsStartEmptyAndDisposePreventsNewRetainedEntries() {
        UiEmojiRenderer renderer = new UiEmojiRenderer();
        UiEmojiRenderer.ResourceStats empty = renderer.getResourceStats();
        assertEquals(0, empty.cachedClusters);
        assertEquals(0, empty.textures);
        assertEquals(0, empty.estimatedTextureBytes);
        renderer.dispose(); renderer.dispose();
        // No Batch or Gdx/GL instance is needed after disposal, even for unseen
        // clusters: the resource owner must not grow again after being closed.
        for (int i = 0; i < 1000; i++) assertEquals(13, renderer.draw(null, "\ud83e\udfff" + i, 0, 0, 13, 1));
        UiEmojiRenderer.ResourceStats closed = renderer.getResourceStats();
        assertEquals(0, closed.cachedClusters);
        assertEquals(0, closed.peakCachedClusters);
        assertEquals(0, closed.textures);
        assertEquals(0, closed.peakTextures);
        assertEquals(0, closed.estimatedTextureBytes);
    }

    @Test void rgbaDiagnosticsIncludeTheActualCreatedMipLevels() {
        assertEquals(1024L * 1024 * 4, UiEmojiRenderer.estimatedRgbaBytes(1024, 1024, false));
        assertEquals((96L * 96 + 48 * 48 + 24 * 24 + 12 * 12 + 6 * 6 + 3 * 3 + 1) * 4,
            UiEmojiRenderer.estimatedRgbaBytes(96, 96, true));
        assertEquals((8L * 2 + 4 + 2 + 1) * 4, UiEmojiRenderer.estimatedRgbaBytes(8, 2, true));
        assertEquals(4, UiEmojiRenderer.estimatedRgbaBytes(1, 1, true));
        assertEquals(0, UiEmojiRenderer.estimatedRgbaBytes(0, 0, true));
    }

    @Test void fallbackPoolKeepsVisuallyDistinctLegacyArtSeparate() {
        int[] representatives = {0x1faff, 0x2764, 0x1f525, 0x26a0, 0x2705, 0x2b50,
            0x1f680, 0x1f4c1, 0x1f389, 0x1f44d, 0x1f44e,
            0x1f1e6, 0x1f1e7, 0x1f1e8, 0x1f600, 0x1f602, 0x1f620, 0x1f60d, 0x1f62d, 0x1f622};
        Set<Integer> kinds = new HashSet<Integer>();
        for (int cp : representatives) assertTrue(kinds.add(UiEmojiRenderer.fallbackKind(cp)));
        assertEquals(20, kinds.size());
        assertEquals(UiEmojiRenderer.fallbackKind(0x1faff), UiEmojiRenderer.fallbackKind(0x1f494));
        assertEquals(UiEmojiRenderer.fallbackKind(0x1faff), UiEmojiRenderer.fallbackKind(0x1f495));
        for (int cp : new int[]{0x1f493, 0x1f496, 0x1f49f})
            assertEquals(UiEmojiRenderer.fallbackKind(0x2764), UiEmojiRenderer.fallbackKind(cp));
        assertEquals(UiEmojiRenderer.fallbackKind(0x1f620), UiEmojiRenderer.fallbackKind(0x1f621));
        assertEquals(UiEmojiRenderer.fallbackKind(0x1f60d), UiEmojiRenderer.fallbackKind(0x1f618));
        assertEquals(UiEmojiRenderer.fallbackKind(0x1f1e6), UiEmojiRenderer.fallbackKind(0x1f1e9));
    }

    @Test void atlasIndexRetainsWhitespaceCommentsAndIndependentParseResults() {
        String index = "  # atlas comment\r\n\n  1f600\t0  2\u000b2  \n1f601\f1\t78 2\n";
        ObjectMap<String, UiEmojiRenderer.AtlasEntry> entries = UiEmojiRenderer.parseAtlasIndex(index);
        assertEquals(2, entries.size);
        assertEquals(0, entries.get("1f600").page);
        assertEquals(2, entries.get("1f600").x);
        assertEquals(2, entries.get("1f600").y);
        assertEquals(1, entries.get("1f601").page);
        assertEquals(78, entries.get("1f601").x);
        entries.clear();
        assertEquals(2, UiEmojiRenderer.parseAtlasIndex(index).size);
        assertEquals(0, UiEmojiRenderer.parseAtlasIndex(null).size);
        assertEquals(0, UiEmojiRenderer.parseAtlasIndex(" \n # empty\n").size);
    }

    @Test void atlasIndexStillRejectsMalformedRowsAndDuplicateKeys() {
        for (String index : new String[]{"1f600 0 2", "1f600 0 2 2 extra", "1f600 page 2 2",
            "1f600 -1 2 2", "1f600 0 -1 2", "1f600 0 2 -1", "1f600 0 953 2", "1f600 0 2 953",
            "1f600 0 2147483647 2", "1f600 0 2 2147483647", "1f600 0 -2147483649 2",
            "1f600 0 2 2\n1f600 1 78 2"}) {
            assertThrows(IllegalArgumentException.class, () -> UiEmojiRenderer.parseAtlasIndex(index), index);
        }
        ObjectMap<String, UiEmojiRenderer.AtlasEntry> edge = UiEmojiRenderer.parseAtlasIndex("1f600 0 952 952");
        assertEquals(952, edge.get("1f600").x);
        assertEquals(952, edge.get("1f600").y);
    }

    @Test void bundledEmojiIndexPointsIntoSharedAtlasPages() throws IOException {
        ObjectMap<String, UiEmojiRenderer.AtlasEntry> entries = bundledIndex();
        assertEquals(4025, entries.size, "the bundled Twemoji set should be represented by the atlas index");
        Set<String> cells = new HashSet<String>();
        Set<Integer> pages = new HashSet<Integer>();
        for (ObjectMap.Entry<String, UiEmojiRenderer.AtlasEntry> item : entries.entries()) {
            UiEmojiRenderer.AtlasEntry entry = item.value;
            assertTrue(entry.page >= 0 && entry.page < 24);
            assertTrue(entry.x >= 2 && entry.x + 74 <= 1024);
            assertTrue(entry.y >= 2 && entry.y + 74 <= 1024);
            assertEquals(2, entry.x % 76);
            assertEquals(2, entry.y % 76);
            assertTrue(cells.add(entry.page + ":" + entry.x + ":" + entry.y), "atlas cells must not overlap");
            pages.add(entry.page);
        }
        assertEquals(24, pages.size(), "the emoji set should share a bounded page set rather than one texture per file");
        for (Integer page : pages) {
            String name = page < 10 ? "emoji-0" + page + ".png" : "emoji-" + page + ".png";
            assertNotNull(UiEmojiRenderer.class.getResource("/gdxui/emoji/atlas/" + name), "missing atlas page " + name);
        }
    }

    @Test void everyBundledAtlasKeyIsRecognizedAsOneCompleteEmojiCluster() throws IOException {
        ObjectMap<String, UiEmojiRenderer.AtlasEntry> entries = bundledIndex();
        UiEmojiRenderer renderer = new UiEmojiRenderer();
        for (String key : entries.keys()) {
            String cluster = fromKey(key), caption = "A " + cluster + " B";
            assertTrue(UiEmojiRenderer.isEmojiAt(caption, 2), "unrecognized atlas sequence " + key);
            assertEquals(2 + cluster.length(), UiEmojiRenderer.nextClusterEnd(caption, 2), "incomplete atlas sequence " + key);
            assertEquals(key, UiEmojiRenderer.assetKey(cluster));
            assertTrue(renderer.hasEmoji(caption), "caption did not reach emoji rendering for " + key);
        }
    }

    @Test void keycapsNeedACompleteSequenceAndDoNotConsumeAdjacentNumbers() {
        UiEmojiRenderer renderer = new UiEmojiRenderer();
        for (char base : "#*0123456789".toCharArray()) {
            String plain = String.valueOf(base);
            assertFalse(UiEmojiRenderer.isEmojiBase(base));
            assertFalse(UiEmojiRenderer.isEmojiAt(plain, 0));
            assertFalse(UiEmojiRenderer.isEmojiAt(plain + "\ufe0f", 0));
            assertFalse(UiEmojiRenderer.isEmojiAt(plain + "\ufe0e\u20e3", 0));
            assertFalse(renderer.hasEmoji(plain));
            assertEquals(0, UiEmojiRenderer.nextClusterEnd(plain, 0));
            for (String keycap : new String[]{plain + "\u20e3", plain + "\ufe0f\u20e3"}) {
                String caption = "12" + keycap + "34";
                assertFalse(UiEmojiRenderer.isEmojiAt(caption, 0));
                assertFalse(UiEmojiRenderer.isEmojiAt(caption, 1));
                assertTrue(UiEmojiRenderer.isEmojiAt(caption, 2));
                assertEquals(2 + keycap.length(), UiEmojiRenderer.nextClusterEnd(caption, 2));
                assertFalse(UiEmojiRenderer.isEmojiAt(caption, 2 + keycap.length()));
                assertEquals(keycap.length(), UiEmojiRenderer.nextClusterEnd(keycap + "\u200d\ud83d\ude00", 0),
                    "a keycap has no joined or modified continuation");
            }
        }
    }

    @Test void variationSelectorsChooseTextOrColorWithoutBecomingSeparateEmoji() {
        UiEmojiRenderer renderer = new UiEmojiRenderer();
        for (String symbol : new String[]{"\u2b50", "\u23e9", "\u2764", "\u2600", "\ud83d\ude00"}) {
            assertTrue(UiEmojiRenderer.isEmojiAt(symbol, 0));
            assertTrue(UiEmojiRenderer.isEmojiAt(symbol + "\ufe0f", 0));
            assertEquals(symbol.length() + 1, UiEmojiRenderer.nextClusterEnd(symbol + "\ufe0fX", 0));
            assertFalse(UiEmojiRenderer.isEmojiAt(symbol + "\ufe0e", 0));
            assertFalse(renderer.hasEmoji("text " + symbol + "\ufe0e"));
            assertEquals(0, UiEmojiRenderer.nextClusterEnd(symbol + "\ufe0e", 0));
        }
        assertFalse(renderer.hasEmoji("123 # * A\ufe0f\ufe0e"));
    }

    @Test void joinedModifiedFlagAndTagSequencesStaySingleVisualCells() {
        for (String key : new String[]{"1f44d-1f3fd", "1f469-1f3fd-200d-1f4bb", "1f468-200d-1f469-200d-1f467-200d-1f466",
            "1f1e8-1f1f3", "1f3f3-fe0f-200d-1f308", "1f3f4-e0067-e0062-e0065-e006e-e0067-e007f"}) {
            String cluster = fromKey(key);
            assertEquals(cluster.length(), UiEmojiRenderer.nextClusterEnd(cluster + "X", 0), key);
        }
        String first = fromKey("1f1e8-1f1f3"), second = fromKey("1f1fa-1f1f8");
        assertEquals(first.length(), UiEmojiRenderer.nextClusterEnd(first + second, 0));
        assertEquals(first.length() + second.length(), UiEmojiRenderer.nextClusterEnd(first + second, first.length()));
    }

    @Test void incompleteJoinsAndInvalidOffsetsDoNotConsumeOrdinaryText() {
        String face = fromKey("1f600");
        assertEquals(face.length(), UiEmojiRenderer.nextClusterEnd(face + "\u200dX", 0));
        assertEquals(face.length(), UiEmojiRenderer.nextClusterEnd(face + "\u200d", 0));
        assertEquals(face.length(), UiEmojiRenderer.nextClusterEnd(face + "\u200d\u2764\ufe0e", 0));
        assertFalse(UiEmojiRenderer.isEmojiAt(face, 1), "a low surrogate is not a cluster start");
        assertFalse(UiEmojiRenderer.isEmojiAt(null, 0));
        assertFalse(UiEmojiRenderer.isEmojiAt(face, -1));
        assertFalse(UiEmojiRenderer.isEmojiAt(face, face.length()));
        assertEquals(-1, UiEmojiRenderer.nextClusterEnd(face, -1));
        assertEquals(face.length(), UiEmojiRenderer.nextClusterEnd(face, face.length()));
        assertEquals(0, UiEmojiRenderer.nextClusterEnd(null, 0));
    }

    private static ObjectMap<String, UiEmojiRenderer.AtlasEntry> bundledIndex() throws IOException {
        InputStream stream = UiEmojiRenderer.class.getResourceAsStream("/gdxui/emoji/atlas/index.txt");
        assertNotNull(stream, "emoji atlas index must be packaged with the UI module");
        StringBuilder text = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) text.append(line).append('\n');
        }
        return UiEmojiRenderer.parseAtlasIndex(text.toString());
    }

    private static Object fallbackEntry(UiEmojiRenderer renderer, String cluster, boolean deferred) throws Exception {
        Method method = UiEmojiRenderer.class.getDeclaredMethod("fallbackEntry", String.class, boolean.class);
        method.setAccessible(true); return method.invoke(renderer, cluster, deferred);
    }
    private static Object fallbackAfterLookup(UiEmojiRenderer renderer, String cluster) throws Exception {
        Method method = UiEmojiRenderer.class.getDeclaredMethod("fallbackAfterLookup", String.class);
        method.setAccessible(true); return method.invoke(renderer, cluster);
    }
    private static Object field(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name); field.setAccessible(true); return field.get(target);
    }
    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name); field.setAccessible(true); field.set(target, value);
    }

    private static String fromKey(String key) {
        StringBuilder result = new StringBuilder();
        for (String part : key.split("-")) result.appendCodePoint(Integer.parseInt(part, 16));
        return result.toString();
    }
}
