package com.lzt841.gdxui;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.ObjectMap;
import com.badlogic.gdx.utils.ScreenUtils;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Checks finite residency with actual GL; timing/VRAM claims are deliberately outside its scope. */
public final class EmojiResidencyQaLauncher extends ApplicationAdapter {
    private static final int WIDTH = 800, HEIGHT = 640;
    private static final int[] REPRESENTATIVES = {0x1faff, 0x2764, 0x1f525, 0x26a0, 0x2705, 0x2b50,
        0x1f680, 0x1f4c1, 0x1f389, 0x1f44d, 0x1f44e,
        0x1f1e6, 0x1f1e7, 0x1f1e8, 0x1f600, 0x1f602, 0x1f620, 0x1f60d, 0x1f62d, 0x1f622};
    private final FileHandle output;
    private final StringBuilder report = new StringBuilder();
    private TrackingBatch batch;
    private UiEmojiRenderer renderer;
    private boolean expectFlush, flushed;
    private int observedDeletes;

    private EmojiResidencyQaLauncher(String path) { output = new FileHandle(path); }
    public static void main(String[] arguments) {
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI Emoji residency QA"); config.setWindowedMode(WIDTH, HEIGHT);
        config.setInitialVisible(false); config.setDecorated(false); config.useVsync(false); config.setForegroundFPS(0);
        config.setBackBufferConfig(8, 8, 8, 8, 24, 8, 0);
        new Lwjgl3Application(new EmojiResidencyQaLauncher(arguments[0]), config);
    }
    @Override public void create() {
        try {
            output.mkdirs(); batch = new TrackingBatch();
            batch.setProjectionMatrix(new Matrix4().setToOrtho2D(0, 0, WIDTH, HEIGHT));
            verifyArtGroups(); unknowns(); atlas(); standalone(); deferred();
            report.append("EMOJI_RESIDENCY_QA_OK\n");
            output.child("report.txt").writeString(report.toString(), false, "UTF-8");
            System.out.print(report);
        } catch (Throwable failure) {
            report.append("FAIL ").append(failure).append('\n'); output.mkdirs();
            output.child("report.txt").writeString(report.toString(), false, "UTF-8");
            throw new IllegalStateException("Emoji residency QA failed", failure);
        } finally {
            if (renderer != null) renderer.dispose();
            if (batch != null) batch.dispose(); Gdx.app.exit();
        }
    }
    private void verifyArtGroups() {
        byte[][] originals = new byte[20][];
        for (int cp : REPRESENTATIVES) originals[UiEmojiRenderer.fallbackKind(cp)] = raster(cp);
        int checked = 0;
        for (int cp = 0x1f000; cp <= 0x1faff; cp++) {
            check(Arrays.equals(originals[UiEmojiRenderer.fallbackKind(cp)], raster(cp)), "Fallback art changed for " + Integer.toHexString(cp));
            checked++;
        }
        for (int cp = 0x2600; cp <= 0x27bf; cp++) {
            check(Arrays.equals(originals[UiEmojiRenderer.fallbackKind(cp)], raster(cp)), "Symbol art changed for " + Integer.toHexString(cp));
            checked++;
        }
        for (int cp : new int[]{0x2b50, 0x00a9, 0x23e9, 0xe50a, '#', '0'}) {
            check(Arrays.equals(originals[UiEmojiRenderer.fallbackKind(cp)], raster(cp)), "Other art changed for " + Integer.toHexString(cp));
            checked++;
        }
        report.append("PASS ").append(checked).append(" original rasterizations exactly match their 20 shared art groups\n");
    }
    private static byte[] raster(int cp) {
        Pixmap pixmap = UiEmojiRenderer.fallbackPixmap(new String(Character.toChars(cp)));
        try { ByteBuffer pixels = pixmap.getPixels().duplicate(); pixels.clear(); byte[] result = new byte[pixels.remaining()]; pixels.get(result); return result; }
        finally { pixmap.dispose(); }
    }
    private void unknowns() {
        renderer = new UiEmojiRenderer();
        grid(false); byte[] expected = capture("fallback-shared-before.png");
        grid(true); check(Arrays.equals(expected, capture("fallback-original-reference.png")), "Shared fallback draw pixels differ from original native textures");
        long generation = renderer.generation();
        UiEmojiRenderer.ResourceStats initial = renderer.getResourceStats();
        check(initial.fallbackTextures == 20 && initial.atlasPages == 0 && initial.standaloneTextures == 0, "Unexpected initial fallback resources");
        ScreenUtils.clear(.1f, .15f, .2f, 1); batch.begin();
        try {
            for (int i = 0; i < 12000; i++) {
                String cluster = unknown(i);
                renderer.draw(batch, cluster, (i % 64) * 12, HEIGHT - (i % 48) * 12, 11, .7f);
            }
            int entries = renderer.getResourceStats().cachedClusters;
            StringBuilder longCluster = new StringBuilder(new String(Character.toChars(0x1faff)));
            for (int i = 0; i < 200; i++) longCluster.appendCodePoint(0xe0061);
            for (int i = 0; i < 100; i++) renderer.draw(batch, longCluster.toString(), 3, 30, 15, 1);
            check(renderer.getResourceStats().cachedClusters == entries, "Oversized clusters were retained");
        } finally { batch.end(); }
        UiEmojiRenderer.ResourceStats stats = renderer.getResourceStats();
        check(stats.cachedClusters == 512 && stats.peakCachedClusters == 512, "Unknown cluster lookup exceeded its bound");
        check(stats.fallbackTextures == 20 && stats.peakFallbackTextures == 20 && stats.standaloneTextures == 0, "Unknown sequences created more procedural textures");
        check(stats.estimatedTextureBytes == initial.estimatedTextureBytes && renderer.generation() == generation,
            "Unknown lookup churn changed resource generation or residency");
        grid(false); check(Arrays.equals(expected, capture("fallback-shared-after-12000.png")), "Eviction retired a shared fallback texture");
        report.append("PASS 12,000 unknown sequences + oversized clusters: cached=").append(stats.cachedClusters)
            .append(" fallback_textures=").append(stats.fallbackTextures).append(" estimated_RGBA_mip_bytes=").append(stats.estimatedTextureBytes)
            .append(" generation_unchanged=true pixels_exact=true\n");
        closeAndCheck();
    }
    private void grid(boolean reference) {
        ScreenUtils.clear(.1f, .15f, .2f, 1); batch.begin();
        try {
            for (int i = 0; i < REPRESENTATIVES.length; i++) {
                String cluster = new String(Character.toChars(REPRESENTATIVES[i])) + "\u200d" + new String(Character.toChars(0x1faff));
                float x = 70 + (i % 5) * 138, baseline = HEIGHT - 60 - (i / 5) * 140, size = 74.25f;
                batch.setColor(.15f, .25f, .35f, .45f);
                if (reference) {
                    Pixmap pixmap = UiEmojiRenderer.fallbackPixmap(cluster);
                    Texture texture;
                    try { texture = new Texture(pixmap, true); } finally { pixmap.dispose(); }
                    texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
                    try {
                        batch.setColor(1, 1, 1, .83f); float side = size * .98f;
                        batch.draw(new TextureRegion(texture), x + (size - side) * .02f, baseline - size * .88f, side, side);
                        batch.flush();
                    } finally { texture.dispose(); }
                } else {
                    float advance = renderer.draw(batch, cluster, x, baseline, size, .83f);
                    check(advance == size && batch.getColor().equals(new Color(.15f, .25f, .35f, .45f)), "Fallback altered layout advance or caller Batch color");
                }
            }
        } finally { batch.end(); }
    }
    private void atlas() {
        renderer = new UiEmojiRenderer();
        ObjectMap<String, UiEmojiRenderer.AtlasEntry> index = UiEmojiRenderer.parseAtlasIndex(
            Gdx.files.classpath("gdxui/emoji/atlas/index.txt").readString("UTF-8"));
        check(index.size == 4025, "Unexpected bundled atlas coverage");
        ScreenUtils.clear(.1f, .15f, .2f, 1); batch.begin();
        int i = 0;
        try {
            for (String key : index.keys()) {
                renderer.draw(batch, fromKey(key), (i % 100) * 8, HEIGHT - (i / 100) * 14, 8, 1); i++;
            }
        } finally { batch.end(); }
        UiEmojiRenderer.ResourceStats stats = renderer.getResourceStats();
        check(stats.atlasPages == 24 && stats.peakAtlasPages == 24 && stats.fallbackTextures == 0 && stats.standaloneTextures == 0,
            "Bundled atlas no longer shares exactly its 24 pages");
        check(stats.cachedClusters == 512 && stats.estimatedTextureBytes == 24L * 1024 * 1024 * 4, "Atlas residency accounting changed");
        capture("atlas-first-pass-grid.png");
        long generation = renderer.generation();
        batch.begin();
        try { for (String key : index.keys()) renderer.draw(batch, fromKey(key), 0, 20, 8, 1); }
        finally { batch.end(); }
        check(generation == renderer.generation(), "Atlas cluster lookup eviction rebuilt existing regions");
        report.append("PASS all 4,025 atlas keys, two passes: pages=24 cluster_cache=512 estimated_RGBA_bytes=")
            .append(stats.estimatedTextureBytes).append(" generation_unchanged_on_second_pass=true\n");
        capture("atlas-second-pass.png"); closeAndCheck();
    }
    private void standalone() {
        FileHandle fixture = output.child("custom-fixture.png"), missing = output.child("missing.png");
        Pixmap pixmap = new Pixmap(16, 16, Pixmap.Format.RGBA8888);
        try { pixmap.setColor(.2f, .7f, .9f, 1); pixmap.fill(); PixmapIO.writePNG(fixture, pixmap); }
        finally { pixmap.dispose(); }
        Files originalFiles = Gdx.files; GL20 originalGl = Gdx.gl, originalGl20 = Gdx.gl20;
        Set<Integer> liveTextures = new HashSet<Integer>();
        try {
            Gdx.files = (Files)Proxy.newProxyInstance(Files.class.getClassLoader(), new Class<?>[]{Files.class}, (proxy, method, args) -> {
                if (("internal".equals(method.getName()) || "classpath".equals(method.getName())) && args != null && args.length == 1) {
                    String path = (String)args[0];
                    if (path.startsWith("gdxui/emoji/72x72/1faff-")) return path.contains("-fe0f") ? missing : fixture;
                }
                try { return method.invoke(originalFiles, args); } catch (InvocationTargetException failure) { throw failure.getCause(); }
            });
            GL20 trackingGl = (GL20)Proxy.newProxyInstance(GL20.class.getClassLoader(), new Class<?>[]{GL20.class}, (proxy, method, args) -> {
                if ("glDeleteTexture".equals(method.getName())) {
                    check(liveTextures.remove((Integer)args[0]), "A standalone texture was deleted twice or by the wrong owner");
                    if (expectFlush) {
                        check(flushed, "Standalone texture was deleted before pending Batch vertices were flushed"); observedDeletes++;
                    }
                }
                try {
                    Object result = method.invoke(originalGl, args);
                    if ("glGenTexture".equals(method.getName()))
                        check(liveTextures.add((Integer)result), "A live standalone GL handle was reused");
                    return result;
                } catch (InvocationTargetException failure) { throw failure.getCause(); }
            });
            Gdx.gl = Gdx.gl20 = trackingGl;
            renderer = new UiEmojiRenderer(); ScreenUtils.clear(.1f, .15f, .2f, 1); batch.begin();
            try {
                for (int i = 0; i < 1200; i++) {
                    expectFlush = i >= 512; flushed = false;
                    renderer.draw(batch, unknown(i), (i % 40) * 20, HEIGHT - (i / 40) * 20, 18, 1);
                    expectFlush = false;
                }
                // Both a literal VS16 filename miss and its plain filename fallback
                // are still supported; each independently owned entry retires once.
                renderer.draw(batch, unknown(1199) + "\ufe0f", 20, 40, 24, 1);
                StringBuilder large = new StringBuilder(unknown(777));
                for (int i = 0; i < 150; i++) large.appendCodePoint(0xe0061);
                int cached = renderer.getResourceStats().cachedClusters;
                expectFlush = true; flushed = false;
                renderer.draw(batch, large.toString(), 60, 40, 24, 1); expectFlush = false;
                check(renderer.getResourceStats().cachedClusters == cached, "Oversized external cluster became retained");
            } finally { expectFlush = false; batch.end(); }
            UiEmojiRenderer.ResourceStats stats = renderer.getResourceStats();
            check(stats.cachedClusters == 512 && stats.standaloneTextures == 512 && stats.fallbackTextures == 0,
                "External assets stopped taking precedence or escaped lookup budget");
            check(observedDeletes == 1200 - 512 + 1, "Did not observe every eviction/transient texture delete with a prior flush");
            report.append("PASS 1,200 custom external clusters, VS16 alias, oversized external cluster: retained_standalone=")
                .append(stats.standaloneTextures).append(" flush_before_delete_checks=").append(observedDeletes)
                .append(" estimated_RGBA_mip_bytes=").append(stats.estimatedTextureBytes).append('\n');
            capture("custom-asset-evictions.png"); closeAndCheck();
            check(liveTextures.isEmpty(), "Standalone texture ownership leaked after disposal");
        } finally { expectFlush = false; Gdx.gl = originalGl; Gdx.gl20 = originalGl20; Gdx.files = originalFiles; }
    }
    private void closeAndCheck() {
        UiEmojiRenderer.ResourceStats before = renderer.getResourceStats(); renderer.dispose(); renderer.dispose();
        check(renderer.draw(batch, unknown(50000), 0, 0, 10, 1) == 10, "Disposed renderer changed advance");
        UiEmojiRenderer.ResourceStats after = renderer.getResourceStats();
        check(after.textures == 0 && after.cachedClusters == 0 && after.estimatedTextureBytes == 0
            && after.peakTextures == before.peakTextures && after.peakEstimatedTextureBytes == before.peakEstimatedTextureBytes,
            "Dispose did not clear current residency while retaining lifetime peaks");
        check(Gdx.gl.glGetError() == GL20.GL_NO_ERROR, "GL error after resource lifetime checks"); renderer = null;
    }

    private void deferred() throws Exception {
        Files originalFiles = Gdx.files; GL20 originalGl = Gdx.gl, originalGl20 = Gdx.gl20;
        Thread owner = Thread.currentThread();
        java.util.concurrent.atomic.AtomicInteger workerLookups = new java.util.concurrent.atomic.AtomicInteger();
        FileHandle fixture = output.child("custom-fixture.png");
        final boolean[] requireWorker = {false};
        String[] clusters = {"\ud83d\ude00", "\ud83d\udc4d\ud83c\udffd", "\ud83c\udde8\ud83c\uddf3",
            unknown(3), "\u26a0\u200d\ud83e\udeff"};
        try {
            Gdx.files = (Files)Proxy.newProxyInstance(Files.class.getClassLoader(), new Class<?>[]{Files.class}, (proxy, method, args) -> {
                if (("internal".equals(method.getName()) || "classpath".equals(method.getName())) && args != null && args.length == 1) {
                    String path = (String)args[0];
                    if (path.startsWith("gdxui/emoji/")) {
                        if (requireWorker[0]) {
                            check(Thread.currentThread() != owner, "Deferred Emoji file lookup reached the render thread: " + path);
                            workerLookups.incrementAndGet();
                        }
                        if (path.startsWith("gdxui/emoji/72x72/1faff-")) return fixture;
                    }
                }
                try { return method.invoke(originalFiles, args); }
                catch (InvocationTargetException failure) { throw failure.getCause(); }
            });
            renderer = new UiEmojiRenderer(); drawDeferredCorpus(clusters);
            byte[] expected = capture("deferred-reference.png"); closeAndCheck();
            Gdx.gl = Gdx.gl20 = (GL20)Proxy.newProxyInstance(GL20.class.getClassLoader(), new Class<?>[]{GL20.class}, (proxy, method, args) -> {
                check(Thread.currentThread() == owner, "A background Emoji worker called GL: " + method.getName());
                try { return method.invoke(originalGl, args); }
                catch (InvocationTargetException failure) { throw failure.getCause(); }
            });
            requireWorker[0] = true;
            renderer = new UiEmojiRenderer(true); drawDeferredCorpus(clusters);
            check(renderer.getResourceStats().textures == 0 && workerLookups.get() == 0,
                "Deferred first draw must neither create textures nor look up files");
            long deadline = System.nanoTime() + 10_000_000_000L;
            int updates = 0;
            while (renderer.pendingUploadCount() > 0) {
                check(System.nanoTime() < deadline, "Deferred Emoji resources did not settle");
                int before = renderer.getResourceStats().textures;
                check(renderer.update(1) <= 1, "Deferred upload returned more than its budget");
                check(renderer.getResourceStats().textures - before <= 1, "Deferred upload exceeded its texture budget");
                drawDeferredCorpus(clusters); updates++;
                if (renderer.pendingUploadCount() > 0) Thread.sleep(1);
            }
            check(workerLookups.get() > 0, "Deferred resources never reached the worker");
            UiEmojiRenderer.ResourceStats stats = renderer.getResourceStats();
            check(stats.atlasPages == 3 && stats.standaloneTextures == 1 && stats.fallbackTextures == 1,
                "Deferred atlas, external asset or missing-asset fallback failed to resolve");
            check(Arrays.equals(expected, capture("deferred-settled.png")), "Deferred pixels differ from synchronous Emoji pixels");
            java.lang.reflect.Field field = UiEmojiRenderer.class.getDeclaredField("atlasTextures"); field.setAccessible(true);
            @SuppressWarnings("unchecked") ObjectMap<Integer, Texture> textures = (ObjectMap<Integer, Texture>)field.get(renderer);
            for (Texture texture : textures.values()) {
                check(texture.isManaged(), "Deferred atlas lost Android context-restoration ownership");
                check(!texture.getTextureData().isPrepared(), "Upload retained its decoded CPU Pixmap");
            }
            report.append("PASS deferred atlas/external/fallback pixels_exact=true render_thread_file_lookups=0 worker_lookups=")
                .append(workerLookups.get()).append(" updates=").append(updates)
                .append(" upload_budget=1 managed_atlas=true decoded_pixels_consumed=true\n");
            closeAndCheck();
        } finally { requireWorker[0] = false; Gdx.files = originalFiles; Gdx.gl = originalGl; Gdx.gl20 = originalGl20; }
    }

    private void drawDeferredCorpus(String[] clusters) {
        ScreenUtils.clear(.1f, .15f, .2f, 1); batch.begin();
        try {
            for (int i = 0; i < clusters.length; i++) renderer.draw(batch, clusters[i], 40 + i * 140, 180, 74.25f, .83f);
        } finally { batch.end(); }
    }
    private static String unknown(int index) {
        StringBuilder cluster = new StringBuilder().appendCodePoint(0x1faff);
        for (char digit : Integer.toString(index).toCharArray()) cluster.appendCodePoint(0xe0000 + digit);
        return cluster.appendCodePoint(0xe007f).toString();
    }
    private static String fromKey(String key) {
        StringBuilder text = new StringBuilder();
        for (String point : key.split("-")) text.appendCodePoint(Integer.parseInt(point, 16));
        return text.toString();
    }
    private byte[] capture(String name) {
        Gdx.gl.glFinish(); Pixmap pixmap = ScreenUtils.getFrameBufferPixmap(0, 0, WIDTH, HEIGHT);
        try {
            ByteBuffer pixels = pixmap.getPixels().duplicate(); pixels.clear(); byte[] result = new byte[pixels.remaining()]; pixels.get(result);
            PixmapIO.writePNG(output.child(name), pixmap, -1, true); return result;
        } finally { pixmap.dispose(); }
    }
    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
    private final class TrackingBatch extends SpriteBatch {
        @Override public void flush() { flushed = true; super.flush(); }
    }
}
