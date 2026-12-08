import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.ScreenUtils;
import com.lzt841.gdxui.UiApplication;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiFontProvider;
import com.lzt841.gdxui.UiFonts;
import com.lzt841.gdxui.UiStage;
import com.lzt841.gdxui.UiTheme;
import com.lzt841.gdxui.freetype.FreeTypeUiFontProvider;
import com.lzt841.gdxui.widget.UiLabel;
import com.lzt841.gdxui.widget.UiScrollPane;
import com.lzt841.ui.demo.ComponentGallery;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Runs the framework's actual final UiApplication.create() lifecycle in a fresh
 * desktop GL process. Wall and current-thread CPU measurements are inclusive;
 * nested measurements are not additive. PNG encoding and report formatting
 * happen outside the measured frames. The CPU clock can be unavailable (-1).
 * The hidden window verifies rendered frames, not compositor presentation or a
 * cold filesystem, and phone-sized windows are not physical mobile measurements.
 */
public final class StartupPerformanceQaLauncher extends UiApplication {
    private static final int MAX_FRAMES = 1200;
    private static final int STABLE_FRAMES = 24;
    private enum Phase { FONT_CONSTRUCTION, CONTEXT_CONSTRUCTION, STAGE_AND_INPUT,
        CONTENT_BUILD, RESIZE, FONT_UPDATE, CLEAR, ACT, DRAW, GPU_FINISH, OUTSIDE_FRAME }
    private enum Operation { CREATE, SUPPORTS, GENERATE, FLUSH }
    private final String scene;
    private final int width, height;
    private final FileHandle output;
    private final String[] lifecycleNames = new String[32], lifecycleNotes = new String[32];
    private final long[] lifecycleNanos = new long[32];
    private final long[] lifecycleCpuNanos = new long[32];
    private final CpuClock cpuClock = new CpuClock();
    private final StringBuilder frames = new StringBuilder("frame\tfont_update_ns\tclear_ns\tact_ns\tdraw_ns\tgl_finish_ns\tframe_ns\tprovider_ns\tprovider_calls\tdelivered\tpending_glyphs\tpending_pages\tgeneration"
        + "\tfont_update_cpu_ns\tclear_cpu_ns\tact_cpu_ns\tdraw_cpu_ns\tgl_finish_cpu_ns\tframe_cpu_ns\tprovider_cpu_ns\tpending_emoji\temoji_textures\n");
    private long launchStart, createStart, contextReturned, buildEnd, createEnd;
    private long launchCpuStart, createCpuStart, contextCpuReturned, launchThreadId;
    private long initialGeneration;
    private int frame, stable, lifecycleCount;
    private TimedProvider provider;
    private ComponentGallery gallery;
    private boolean complete, disposed;
    private boolean emojiContentRecorded;
    private final boolean scrollGalleryForQa = Boolean.parseBoolean(System.getProperty("gdxui.qa.startup.scrollGallery", "false"));
    private boolean galleryScrollComplete;

    private StartupPerformanceQaLauncher(String scene, int width, int height, FileHandle output) {
        this.scene = scene; this.width = width; this.height = height; this.output = output;
    }

    public static void main(String[] args) {
        if (args.length != 4) throw new IllegalArgumentException("Expected scene width height output-directory");
        String scene = args[0];
        if (!"gallery".equals(scene) && !"text".equals(scene) && !"cjk".equals(scene)
            && !"emoji".equals(scene) && !"shadow".equals(scene) && !"empty".equals(scene))
            throw new IllegalArgumentException("Unsupported startup scene: " + scene);
        int width = Integer.parseInt(args[1]), height = Integer.parseInt(args[2]);
        if (width <= 0 || height <= 0) throw new IllegalArgumentException("Positive dimensions are required");
        FileHandle output = new FileHandle(args[3]); output.mkdirs();
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI startup performance QA: " + scene);
        config.setWindowedMode(width, height); config.setInitialVisible(false);
        config.setDecorated(false); config.useVsync(false); config.setForegroundFPS(0);
        config.setBackBufferConfig(8, 8, 8, 8, 24, 8, 4);
        StartupPerformanceQaLauncher application = new StartupPerformanceQaLauncher(scene, width, height, output);
        application.launchThreadId = Thread.currentThread().getId();
        application.launchCpuStart = application.cpuClock.read();
        application.launchStart = System.nanoTime();
        try { new Lwjgl3Application(application, config); }
        catch (Throwable failure) {
            output.child("failure.txt").writeString(failure.toString() + '\n', false, "UTF-8");
            throw failure;
        }
        if (!application.complete) throw new AssertionError("Startup probe exited before the fonts settled");
    }

    @Override protected UiContext createContext() {
        createStart = System.nanoTime();
        createCpuStart = cpuClock.read();
        row("backend_until_create_context", createStart - launchStart, launchCpuSince(createCpuStart),
            "GLFW/window/context setup and backend work before this lifecycle hook; excludes JVM launch");
        long cpuStart = cpuClock.read();
        long start = System.nanoTime();
        provider = new TimedProvider(new FreeTypeUiFontProvider(), cpuClock);
        long end = System.nanoTime();
        row("provider_construct", end - start, cpuElapsed(cpuStart, cpuClock.read()),
            "FreeType provider only; sources are opened by create(face)");
        provider.phase = Phase.FONT_CONSTRUCTION;
        cpuStart = cpuClock.read();
        start = System.nanoTime(); UiFonts fonts = new UiFonts(provider);
        end = System.nanoTime();
        row("fonts_construct", end - start, cpuElapsed(cpuStart, cpuClock.read()),
            "Inclusive of provider create; default font budgets retained");
        provider.phase = Phase.CONTEXT_CONSTRUCTION;
        cpuStart = cpuClock.read();
        start = System.nanoTime(); UiContext context = new UiContext(UiTheme.light(), fonts);
        context.setReducedMotion(true);
        end = System.nanoTime();
        row("context_construct", end - start, cpuElapsed(cpuStart, cpuClock.read()),
            "UiContext including UiRenderer and initial primitive atlas");
        provider.phase = Phase.STAGE_AND_INPUT;
        contextCpuReturned = cpuClock.read();
        contextReturned = System.nanoTime();
        return context;
    }

    @Override protected void build(UiContext context, UiStage stage) {
        long start = System.nanoTime();
        long cpuStart = cpuClock.read();
        row("stage_and_input_install", start - contextReturned, cpuElapsed(contextCpuReturned, cpuStart),
            "Real UiApplication stage construction, SpriteBatch/shader and input installation; includes hook return overhead");
        provider.phase = Phase.CONTENT_BUILD;
        if ("gallery".equals(scene)) {
            String page = System.getProperty("gdxui.page"), query = System.getProperty("gdxui.query");
            System.setProperty("gdxui.page", "Components"); System.setProperty("gdxui.query", "");
            try { gallery = new ComponentGallery(context); }
            finally { restore("gdxui.page", page); restore("gdxui.query", query); }
            context.setLocale("en"); context.setReducedMotion(true);
            context.metrics().setUiScale(1); context.metrics().setFontScale(1);
            context.metrics().setPaddingScale(1); context.metrics().setSpacingScale(1); context.metrics().setMarginScale(1);
            gallery.setFillParent(true); stage.content().addActor(gallery);
        } else if (!"empty".equals(scene)) {
            Table root = new Table(); root.setFillParent(true); root.pad(24).top().left();
            if ("shadow".equals(scene)) {
                Actor shadow = new Actor() {
                    @Override public void draw(Batch batch, float alpha) {
                        ui.renderer().shadow(batch, getX(), getY(), getWidth(), getHeight(), 12, alpha);
                        ui.renderer().roundRect(batch, getX(), getY(), getWidth(), getHeight(), 12, ui.theme().surface, alpha);
                    }
                };
                root.add(shadow).size(280, 140).left();
            } else {
                String text = "cjk".equals(scene) ? "中文字体首次显示和增量加载"
                    : "emoji".equals(scene) ? "Emoji \ud83d\ude00 \ud83d\udc4d\ud83c\udffd \ud83c\udde8\ud83c\uddf3"
                    : "AV clear regular typography 123";
                root.add(new UiLabel(context, text, 16)).left().row();
                if ("text".equals(scene)) {
                    root.add(new UiLabel(context, "Medium typography 123", 16).medium()).left().padTop(16).row();
                    Actor mono = new Actor() {
                        @Override public void draw(Batch batch, float alpha) {
                            ui.fonts().drawMono(batch, "Monospace typography 123", getX(), getY() + getHeight(), 16, ui.theme().text, alpha);
                        }
                    };
                    root.add(mono).size(360, 24).left().padTop(16);
                }
            }
            stage.content().addActor(root);
        }
        buildEnd = System.nanoTime();
        row("content_build", buildEnd - start, cpuElapsed(cpuStart, cpuClock.read()),
            "Content constructors and safe-area attachment; layout may still occur in resize/act/draw");
        provider.phase = Phase.RESIZE;
    }

    @Override public void resize(int width, int height) {
        long cpuStart = cpuClock.read();
        long start = System.nanoTime();
        if (provider != null) provider.phase = Phase.RESIZE;
        super.resize(width, height);
        long end = System.nanoTime();
        long cpuEnd = cpuClock.read();
        if (createEnd == 0 && buildEnd != 0) {
            createEnd = end;
            row("initial_resize", end - start, cpuElapsed(cpuStart, cpuEnd),
                "Initial UiApplication viewport/insets update; may include first layout");
            row("create_context_through_initial_resize", createEnd - createStart, cpuElapsed(createCpuStart, cpuEnd),
                "Inclusive startup lifecycle span; nested phase/provider rows must not be added to this");
            initialGeneration = ui.fonts().generation();
        }
    }

    @Override public void render() {
        if (complete) return;
        try {
            if (frame >= MAX_FRAMES) throw new AssertionError("Fonts failed to settle after " + MAX_FRAMES + " frames");
            long providerBefore = provider.totalNanos, callsBefore = provider.totalCalls;
            long providerCpuBefore = provider.totalCpuNanos;
            int emojiTexturesBefore = ui.fonts().emoji().getResourceStats().textures;
            long cpuStart = cpuClock.read();
            long start = System.nanoTime(); provider.phase = Phase.FONT_UPDATE;
            int delivered = ui.updateFonts();
            if (ui.fonts().emoji().getResourceStats().textures - emojiTexturesBefore > ui.fonts().maxPagesPerUpdate)
                throw new AssertionError("Emoji uploads exceeded the configured frame budget");
            long updated = System.nanoTime(), cpuUpdated = cpuClock.read(); provider.phase = Phase.CLEAR;
            ScreenUtils.clear(ui.theme().background);
            long cleared = System.nanoTime(), cpuCleared = cpuClock.read(); provider.phase = Phase.ACT;
            stage.act(1f / 60f);
            long acted = System.nanoTime(), cpuActed = cpuClock.read(); provider.phase = Phase.DRAW;
            if (scrollGalleryForQa && "gallery".equals(scene)) advanceGalleryScrollForQa();
            stage.draw();
            long drawn = System.nanoTime(), cpuDrawn = cpuClock.read(); provider.phase = Phase.GPU_FINISH;
            Gdx.gl.glFinish();
            long finished = System.nanoTime(), cpuFinished = cpuClock.read(); provider.phase = Phase.OUTSIDE_FRAME;
            long generation = ui.fonts().generation();
            frames.append(frame).append('\t').append(updated - start).append('\t').append(cleared - updated)
                .append('\t').append(acted - cleared).append('\t').append(drawn - acted).append('\t').append(finished - drawn)
                .append('\t').append(finished - start).append('\t').append(provider.totalNanos - providerBefore)
                .append('\t').append(provider.totalCalls - callsBefore).append('\t').append(delivered)
                .append('\t').append(ui.fonts().pendingGlyphCount()).append('\t').append(ui.fonts().pendingPageCount())
                .append('\t').append(generation)
                .append('\t').append(cpuElapsed(cpuStart, cpuUpdated)).append('\t').append(cpuElapsed(cpuUpdated, cpuCleared))
                .append('\t').append(cpuElapsed(cpuCleared, cpuActed)).append('\t').append(cpuElapsed(cpuActed, cpuDrawn))
                .append('\t').append(cpuElapsed(cpuDrawn, cpuFinished)).append('\t').append(cpuElapsed(cpuStart, cpuFinished))
                .append('\t').append(cpuElapsed(providerCpuBefore, provider.totalCpuNanos))
                .append('\t').append(ui.fonts().emoji().pendingUploadCount())
                .append('\t').append(ui.fonts().emoji().getResourceStats().textures).append('\n');
            if (frame == 0) {
                if ("emoji".equals(scene) && ui.fonts().emoji().getResourceStats().textures != 0)
                    throw new AssertionError("First Emoji frame created a texture instead of drawing the shared placeholder");
                row("first_render_fonts_update", updated - start, cpuElapsed(cpuStart, cpuUpdated),
                    "Actual first render; may have no pending requests yet");
                row("first_render_clear", cleared - updated, cpuElapsed(cpuUpdated, cpuCleared), "Clear only");
                row("first_render_act", acted - cleared, cpuElapsed(cpuCleared, cpuActed),
                    "First Stage act, including any lazy content work");
                row("first_render_draw", drawn - acted, cpuElapsed(cpuActed, cpuDrawn),
                    "First Stage draw submission, including lazy textures and layout");
                row("first_render_gl_finish", finished - drawn, cpuElapsed(cpuDrawn, cpuFinished),
                    "Waits for submitted GPU work; not compositor presentation");
                row("first_render_total", finished - start, cpuElapsed(cpuStart, cpuFinished),
                    "Inclusive of font update, clear, act, draw and glFinish");
                row("create_context_to_first_render_finished", finished - createStart, cpuElapsed(createCpuStart, cpuFinished),
                    "Includes backend callbacks between create and render; excludes screenshot/report encoding");
                row("launch_call_to_first_render_finished", finished - launchStart, launchCpuSince(cpuFinished),
                    "Includes window/backend setup; JVM process launch and compositor presentation excluded");
                capture("first-frame.png");
            }
            if ("emoji".equals(scene) && !emojiContentRecorded && ui.fonts().emoji().pendingUploadCount() == 0
                && ui.fonts().emoji().getResourceStats().atlasPages > 0) {
                emojiContentRecorded = true;
                row("create_context_to_complete_emoji_render", finished - createStart, cpuElapsed(createCpuStart, cpuFinished),
                    "First real Emoji content, including waits between frames and first-frame screenshot encoding; not compositor presentation");
            }
            stable = ui.fonts().pendingGlyphCount() == 0 && ui.fonts().pendingPageCount() == 0
                && ui.fonts().emoji().pendingUploadCount() == 0
                && generation == initialGeneration ? stable + 1 : 0;
            initialGeneration = generation;
            frame++;
            if (stable >= STABLE_FRAMES && (!scrollGalleryForQa || !"gallery".equals(scene) || galleryScrollComplete)) {
                if ("emoji".equals(scene) && ui.fonts().emoji().getResourceStats().atlasPages == 0)
                    throw new AssertionError("Emoji workload settled without loading its real atlas pages");
                if (Gdx.gl.glGetError() != GL20.GL_NO_ERROR) throw new AssertionError("GL error during startup workload");
                capture("settled-frame.png");
                writeReports(); complete = true; Gdx.app.exit();
            }
        } catch (Throwable failure) {
            output.child("lifecycle.tsv").writeString(lifecycleReport(), false, "UTF-8");
            output.child("frames.tsv").writeString(frames.toString(), false, "UTF-8");
            throw failure;
        }
    }

    private void writeReports() {
        String lifecycle = lifecycleReport();
        output.child("lifecycle.tsv").writeString(lifecycle, false, "UTF-8");
        output.child("frames.tsv").writeString(frames.toString(), false, "UTF-8");
        output.child("provider.tsv").writeString(provider.report(), false, "UTF-8");
        String metadata = "scene=" + scene + "\nwindow=" + width + "x" + height
            + "\nbackbuffer=" + Gdx.graphics.getBackBufferWidth() + "x" + Gdx.graphics.getBackBufferHeight()
            + "\njava=" + System.getProperty("java.version") + "\nos=" + System.getProperty("os.name")
            + "\nos_version=" + System.getProperty("os.version") + "\nos_arch=" + System.getProperty("os.arch")
            + "\njava_vendor=" + System.getProperty("java.vendor") + "\nvm=" + System.getProperty("java.vm.name")
            + "\njvm_args=" + ManagementFactory.getRuntimeMXBean().getInputArguments()
            + "\nprocess=" + ManagementFactory.getRuntimeMXBean().getName()
            + "\nlogical_processors=" + Runtime.getRuntime().availableProcessors()
            + "\nmax_heap_bytes=" + Runtime.getRuntime().maxMemory()
            + "\nrender_thread_id=" + Thread.currentThread().getId() + "\nlaunch_thread_id=" + launchThreadId
            + "\nthread_cpu_clock=" + cpuClock.status
            + "\nrepeat_index=" + System.getProperty("gdxui.qa.startup.repeat", "single")
            + "\nrepeat_count=" + System.getProperty("gdxui.qa.startup.repeats", "1")
            + "\ngc=" + gcDescription()
            + "\ngl_vendor=" + Gdx.gl.glGetString(GL20.GL_VENDOR) + "\ngl_renderer=" + Gdx.gl.glGetString(GL20.GL_RENDERER)
            + "\ngl_version=" + Gdx.gl.glGetString(GL20.GL_VERSION) + "\nframes_until_24_stable=" + frame
            + "\nmax_glyphs_per_update=" + ui.fonts().maxGlyphsPerUpdate + "\nmax_pages_per_update=" + ui.fonts().maxPagesPerUpdate
            + "\ngallery_scroll_qa=" + scrollGalleryForQa + "\ngallery_scroll_complete=" + galleryScrollComplete
            + "\nWall and current-thread CPU times are inclusive; do not add nested provider times to lifecycle/frame times."
            + "\nCPU -1 means unavailable, a failed sample, or a launch/render thread mismatch for a launch span."
            + "\nWall and CPU clocks have separate reads and finite resolution; short spans may report CPU above wall."
            + "\nWall minus thread CPU includes scheduling and blocking; it does not identify a native function or prove autohint initialization."
            + "\ncreate(face) includes starter glyph rasterization and initial texture uploads; these are not generate calls."
            + "\nEach provider interface call is timed with wall/CPU clock reads; short calls include timer/dispatch overhead."
            + "\nCPU clock setup occurs before the launch interval; provider counters use fixed arrays without per-call sample objects."
            + "\nEach invocation is a fresh application process; filesystem, driver and OS caches can remain warm."
            + "\nPNG encoding/report formatting are outside measured frames but can perturb later-frame cache state."
            + "\nThe window is hidden. First frame means GL completion, not visible presentation or black-screen duration."
            + "\nDefault glyph/page budgets and font rasterization/sampling settings are unchanged."
            + "\nReduced motion is enabled. Gallery uses Components/en/scale 1 for reproducibility."
            + "\nPhone-sized desktop windows do not measure Android/iOS devices.\n";
        output.child("environment.txt").writeString(metadata, false, "UTF-8");
        System.out.print(lifecycle);
        System.out.println("STARTUP_PERFORMANCE_QA_OK scene=" + scene + " frames=" + frame + " output=" + output.path());
    }

    private void capture(String name) {
        Pixmap pixmap = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        try { PixmapIO.writePNG(output.child(name), pixmap, -1, true); }
        finally { pixmap.dispose(); }
    }

    /** Visits every deferred slot through the real scroll path, including after height changes. */
    private void advanceGalleryScrollForQa() {
        if (gallery == null) return;
        try {
            java.lang.reflect.Field slotsField = ComponentGallery.class.getDeclaredField("componentSlots");
            java.lang.reflect.Field scrollField = ComponentGallery.class.getDeclaredField("currentScroll");
            slotsField.setAccessible(true); scrollField.setAccessible(true);
            java.util.List<?> slots = (java.util.List<?>)slotsField.get(gallery);
            UiScrollPane scroll = (UiScrollPane)scrollField.get(gallery);
            if (slots.isEmpty() || scroll == null) return;
            scroll.setSmoothScrolling(false);
            scroll.validate();
            for (Object value : slots) {
                Actor slot = (Actor)value;
                java.lang.reflect.Field demoField = value.getClass().getDeclaredField("demo");
                demoField.setAccessible(true); Object demo = demoField.get(value);
                java.lang.reflect.Field previewField = demo.getClass().getDeclaredField("preview");
                previewField.setAccessible(true); Object preview = previewField.get(demo);
                if (preview != null) {
                    java.lang.reflect.Field contentField = preview.getClass().getDeclaredField("content");
                    contentField.setAccessible(true);
                    if (contentField.get(preview) != null) continue;
                }
                com.badlogic.gdx.math.Vector2 position = slot.localToAscendantCoordinates(scroll,
                    new com.badlogic.gdx.math.Vector2(0, slot.getHeight()));
                scroll.setScrollY(scroll.getVisualScrollY() + scroll.getHeight() - position.y - 48);
                scroll.updateVisualScroll();
                return;
            }
            galleryScrollComplete = true;
            scroll.setScrollY(scroll.getMaxY());
            scroll.updateVisualScroll();
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("Unable to drive the deferred component catalog", failure);
        }
    }

    private void row(String name, long nanos, long cpuNanos, String notes) {
        lifecycleNames[lifecycleCount] = name; lifecycleNanos[lifecycleCount] = nanos;
        lifecycleCpuNanos[lifecycleCount] = cpuNanos;
        lifecycleNotes[lifecycleCount++] = notes;
    }

    private String lifecycleReport() {
        StringBuilder lifecycle = new StringBuilder("phase\twall_ns\twall_ms\tnotes\tcpu_ns\tcpu_ms\n");
        for (int i = 0; i < lifecycleCount; i++)
            lifecycle.append(lifecycleNames[i]).append('\t').append(lifecycleNanos[i]).append('\t')
                .append(String.format(Locale.ROOT, "%.4f", lifecycleNanos[i] / 1_000_000.0))
                .append('\t').append(lifecycleNotes[i]).append('\t').append(lifecycleCpuNanos[i])
                .append('\t').append(lifecycleCpuNanos[i] < 0 ? "-1" : String.format(Locale.ROOT, "%.4f", lifecycleCpuNanos[i] / 1_000_000.0))
                .append('\n');
        return lifecycle.toString();
    }

    private long launchCpuSince(long cpuEnd) {
        return Thread.currentThread().getId() == launchThreadId ? cpuElapsed(launchCpuStart, cpuEnd) : -1;
    }

    private static long cpuElapsed(long start, long end) {
        return start < 0 || end < start ? -1 : end - start;
    }

    private static String gcDescription() {
        StringBuilder description = new StringBuilder();
        for (GarbageCollectorMXBean collector : ManagementFactory.getGarbageCollectorMXBeans()) {
            if (description.length() > 0) description.append(';');
            description.append(collector.getName()).append(" count=").append(collector.getCollectionCount())
                .append(" time_ms=").append(collector.getCollectionTime());
        }
        return description.toString();
    }

    /** Current-thread CPU includes user/native execution, but not other threads. */
    private static final class CpuClock {
        private ThreadMXBean bean;
        String status;
        CpuClock() {
            if (!Boolean.parseBoolean(System.getProperty("gdxui.qa.startup.cpu", "true"))) {
                status = "disabled by probe property";
                return;
            }
            try {
                bean = ManagementFactory.getThreadMXBean();
                if (!bean.isCurrentThreadCpuTimeSupported()) {
                    status = "unavailable: current-thread CPU time unsupported"; bean = null;
                } else {
                    boolean wasEnabled = bean.isThreadCpuTimeEnabled();
                    if (!wasEnabled) bean.setThreadCpuTimeEnabled(true);
                    status = wasEnabled ? "enabled before probe" : "enabled by probe before launch";
                    read();
                }
            } catch (RuntimeException failure) {
                status = "unavailable: " + failure.getClass().getSimpleName(); bean = null;
            }
        }
        long read() {
            if (bean == null) return -1;
            try {
                long nanos = bean.getCurrentThreadCpuTime();
                if (nanos >= 0) return nanos;
                status = "unavailable: current-thread CPU clock returned -1";
            } catch (RuntimeException failure) {
                status = "unavailable: " + failure.getClass().getSimpleName();
            }
            bean = null;
            return -1;
        }
    }

    private static void restore(String name, String value) {
        if (value == null) System.clearProperty(name); else System.setProperty(name, value);
    }

    @Override public void dispose() {
        if (disposed) return;
        disposed = true;
        try { if (gallery != null) gallery.dispose(); }
        finally {
            try { super.dispose(); }
            finally { if (provider != null) provider.delegate.dispose(); }
        }
    }

    /** Fixed-size counters avoid allocating or printing for every glyph. */
    private static final class TimedProvider implements UiFontProvider {
        final FreeTypeUiFontProvider delegate;
        final CpuClock cpuClock;
        final Map<BitmapFont, Face> faces = new IdentityHashMap<BitmapFont, Face>();
        final long[] calls = new long[Phase.values().length * Face.values().length * Operation.values().length];
        final long[] nanos = new long[calls.length], firstNanos = new long[calls.length], maxNanos = new long[calls.length];
        final long[] cpuNanos = new long[calls.length], firstCpuNanos = new long[calls.length], maxWallCpuNanos = new long[calls.length];
        final int[] firstCodePoints = new int[calls.length], maxWallCodePoints = new int[calls.length];
        Phase phase = Phase.FONT_CONSTRUCTION;
        long totalNanos, totalCpuNanos, totalCalls;
        TimedProvider(FreeTypeUiFontProvider delegate, CpuClock cpuClock) { this.delegate = delegate; this.cpuClock = cpuClock; }
        private void record(Face face, Operation operation, int codePoint, long elapsed, long cpuElapsed) {
            int index = (phase.ordinal() * 4 + face.ordinal()) * 4 + operation.ordinal();
            if (calls[index]++ == 0) {
                firstNanos[index] = elapsed; firstCpuNanos[index] = cpuElapsed; firstCodePoints[index] = codePoint;
            }
            if (calls[index] == 1 || elapsed > maxNanos[index]) {
                maxNanos[index] = elapsed; maxWallCpuNanos[index] = cpuElapsed; maxWallCodePoints[index] = codePoint;
            }
            nanos[index] += elapsed;
            cpuNanos[index] = cpuElapsed < 0 || cpuNanos[index] < 0 ? -1 : cpuNanos[index] + cpuElapsed;
            totalNanos += elapsed; totalCalls++;
            totalCpuNanos = cpuElapsed < 0 || totalCpuNanos < 0 ? -1 : totalCpuNanos + cpuElapsed;
        }
        @Override public BitmapFont create(Face face, int rasterSize) {
            long cpuStart = cpuClock.read();
            long start = System.nanoTime();
            try { BitmapFont font = delegate.create(face, rasterSize); faces.put(font, face); return font; }
            finally { long elapsed = System.nanoTime() - start; record(face, Operation.CREATE, -1, elapsed, cpuElapsed(cpuStart, cpuClock.read())); }
        }
        @Override public boolean supports(Face face, int codePoint) {
            long cpuStart = cpuClock.read();
            long start = System.nanoTime();
            try { return delegate.supports(face, codePoint); }
            finally { long elapsed = System.nanoTime() - start; record(face, Operation.SUPPORTS, codePoint, elapsed, cpuElapsed(cpuStart, cpuClock.read())); }
        }
        @Override public boolean generateGlyph(BitmapFont font, int codePoint) {
            Face face = face(font);
            long cpuStart = cpuClock.read();
            long start = System.nanoTime();
            try { return delegate.generateGlyph(font, codePoint); }
            finally { long elapsed = System.nanoTime() - start; record(face, Operation.GENERATE, codePoint, elapsed, cpuElapsed(cpuStart, cpuClock.read())); }
        }
        @Override public void flush(BitmapFont font) {
            Face face = face(font);
            long cpuStart = cpuClock.read();
            long start = System.nanoTime();
            try { delegate.flush(font); }
            finally { long elapsed = System.nanoTime() - start; record(face, Operation.FLUSH, -1, elapsed, cpuElapsed(cpuStart, cpuClock.read())); }
        }
        @Override public void dispose(BitmapFont font) { try { delegate.dispose(font); } finally { faces.remove(font); } }
        private Face face(BitmapFont font) {
            Face face = faces.get(font);
            if (face == null) throw new IllegalStateException("Provider called with an unregistered font");
            return face;
        }
        String report() {
            StringBuilder result = new StringBuilder("phase\tface\toperation\tcalls\ttotal_ns\tfirst_call_ns\tmax_call_ns"
                + "\ttotal_cpu_ns\tfirst_call_cpu_ns\tmax_wall_call_cpu_ns\tfirst_code_point\tmax_wall_code_point\n");
            for (Phase phase : Phase.values()) for (Face face : Face.values()) for (Operation operation : Operation.values()) {
                int index = (phase.ordinal() * 4 + face.ordinal()) * 4 + operation.ordinal();
                if (calls[index] == 0) continue;
                result.append(phase).append('\t').append(face).append('\t').append(operation).append('\t')
                    .append(calls[index]).append('\t').append(nanos[index]).append('\t')
                    .append(firstNanos[index]).append('\t').append(maxNanos[index]).append('\t')
                    .append(cpuNanos[index]).append('\t').append(firstCpuNanos[index]).append('\t').append(maxWallCpuNanos[index])
                    .append('\t').append(firstCodePoints[index]).append('\t').append(maxWallCodePoints[index]).append('\n');
            }
            return result.toString();
        }
    }
}
