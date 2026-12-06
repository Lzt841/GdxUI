import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.ScreenUtils;
import com.badlogic.gdx.utils.viewport.ScreenViewport;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiFileSystemAdapter;
import com.lzt841.gdxui.UiStage;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.widget.UiButton;
import com.lzt841.gdxui.widget.UiFilePicker;
import com.lzt841.gdxui.widget.UiLabel;
import com.lzt841.gdxui.widget.UiTextField;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** Frame-driven GL fixture; only the worker awaits latches and no UI thread sleeps or joins are used. */
public final class FilePickerAsyncQaLauncher extends ApplicationAdapter {
    private enum Phase { WARMUP, WAIT_PARENT, WAIT_DIRECTORY, WAIT_FIRST_READY, FIRST_COMMITTED,
        WAIT_STALE, WAIT_FAST_READY, FAST_COMMITTED, WAIT_STALE_FINISH, DONE }
    private final int width, height;
    private final FileHandle output;
    private final StringBuilder report = new StringBuilder();
    private final List<String> selections = new ArrayList<String>();
    private final AtomicInteger completed = new AtomicInteger();
    private final AtomicReference<Throwable> workerFailure = new AtomicReference<Throwable>();
    private final ThreadPoolExecutor workers = new ThreadPoolExecutor(2, 2, 30, TimeUnit.SECONDS,
        new ArrayBlockingQueue<Runnable>(8), task -> {
            Thread worker = new Thread(task, "gdxui-file-qa"); worker.setDaemon(true); return worker;
        }, new ThreadPoolExecutor.AbortPolicy());
    private UiContext ui;
    private UiStage stage;
    private UiFilePicker picker;
    private ControlledFiles files;
    private Phase phase = Phase.WARMUP;
    private long phaseStarted;
    private int phaseFrames;
    private Actor firstPopup, fastPopup;
    private boolean finished;

    private FilePickerAsyncQaLauncher(int width, int height, String output) {
        this.width = width; this.height = height; this.output = new FileHandle(output);
        workers.allowCoreThreadTimeOut(true);
    }
    public static void main(String[] args) {
        UiFreeType.installDefault();
        int width = Integer.parseInt(args[0]), height = Integer.parseInt(args[1]);
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI asynchronous file picker QA"); config.setWindowedMode(width, height);
        config.setInitialVisible(false); config.setDecorated(false); config.useVsync(false); config.setForegroundFPS(0);
        config.setBackBufferConfig(8, 8, 8, 8, 24, 8, 4);
        new Lwjgl3Application(new FilePickerAsyncQaLauncher(width, height, args[2]), config);
    }
    @Override public void create() {
        try {
            output.mkdirs(); ui = new UiContext(); ui.setLocale("en"); ui.setReducedMotion(true); ui.setTextInputAdapter(null);
            ui.fonts().maxGlyphsPerUpdate = 256;
            stage = new UiStage(ui, new ScreenViewport()); stage.getViewport().update(width, height, true);
            Gdx.input.setInputProcessor(stage);
            files = new ControlledFiles(Thread.currentThread());
            picker = new UiFilePicker(ui, files).mode(UiFilePicker.Mode.SAVE_FILE).extensions("txt")
                .setValue("/slow/selected.txt").onSelect(selections::add).readExecutor(read -> workers.execute(() -> {
                    try { read.run(); } catch (Throwable failure) { workerFailure.compareAndSet(null, failure); }
                    finally { completed.incrementAndGet(); }
                }));
            picker.setName("async-qa-picker");
            Table content = new Table(); content.setFillParent(true); content.pad(20);
            content.add(new UiLabel(ui, "Async directory reads", 22).medium()).growX().minWidth(0).left(); content.row();
            content.add(new UiLabel(ui, "The render thread stays responsive while parent paths and directory reads wait on a worker.", 12).wrap(true))
                .growX().minWidth(0).left().padTop(12); content.row();
            content.add(picker).growX().minWidth(0).height(44).padTop(20); content.row();
            content.add().grow(); stage.content().addActor(content);
            advance(Phase.WARMUP);
        } catch (Throwable failure) { fail(failure); }
    }
    @Override public void render() {
        if (finished) return;
        try {
            if (workerFailure.get() != null) throw new AssertionError("Worker failed", workerFailure.get());
            if (System.nanoTime() - phaseStarted > TimeUnit.SECONDS.toNanos(15))
                throw new AssertionError("Timed out in " + phase + ", completed=" + completed.get());
            beforeFrame();
            stage.getViewport().apply(); ui.updateFonts(); ScreenUtils.clear(ui.theme().background);
            stage.act(1f / 60); stage.draw(); Gdx.gl.glFinish();
            phaseFrames++;
            afterFrame();
            if (Gdx.gl.glGetError() != GL20.GL_NO_ERROR) throw new AssertionError("GL error in " + phase);
        } catch (Throwable failure) { fail(failure); }
    }
    private void beforeFrame() throws Exception {
        if (phase == Phase.WAIT_FIRST_READY && completed.get() >= 1 && picker.isLoading()) {
            check(picker.isLoading() && entries(firstPopup).isEmpty(), "Worker completion keeps old actor state until act");
            advance(Phase.FIRST_COMMITTED);
        } else if (phase == Phase.WAIT_FAST_READY && completed.get() >= 2 && picker.isLoading()) {
            check(picker.isLoading() && entries(fastPopup).isEmpty(), "New session also commits on its act, not on worker completion");
            advance(Phase.FAST_COMMITTED);
        }
    }
    private void afterFrame() throws Exception {
        switch (phase) {
            case WARMUP:
                if (phaseFrames < 12) return;
                long openedAt = System.nanoTime(); picker.open();
                double openMs = (System.nanoTime() - openedAt) / 1_000_000d;
                firstPopup = popup();
                check(picker.isOpen() && picker.isLoading(), "Open returns immediately with a loading popup");
                check(confirm().isDisabled() && selections.isEmpty(), "Loading disables file confirmation");
                check(files.uiCalls.get() == 0, "Opening performs no filesystem calls on the UI thread");
                UiTextField name = field("file-picker-filename"); name.setText("new-draft");
                UiTextField search = field("file-picker-search"); search.setText("selected");
                picker.showHiddenFiles(true);
                invokeConfirm(); check(selections.isEmpty(), "Loading rejects direct confirmation as well as its disabled button");
                report.append("open_call_ms\t").append(openMs).append('\n');
                advance(Phase.WAIT_PARENT); return;
            case WAIT_PARENT:
                if (files.parentEntered.getCount() != 0 || phaseFrames < 12) return;
                check(picker.isLoading() && files.allowParent.getCount() == 1,
                    "Twelve GL act/draw frames continue while the initial parent call is blocked");
                check("new-draft".equals(field("file-picker-filename").getText()), "Save-name editing works while parent lookup is blocked");
                capture("loading-parent.png"); files.allowParent.countDown(); advance(Phase.WAIT_DIRECTORY); return;
            case WAIT_DIRECTORY:
                if (files.directoryEntered.getCount() != 0 || phaseFrames < 12) return;
                check(picker.isLoading() && files.allowDirectory.getCount() == 1,
                    "Twelve more GL act/draw frames continue while directory enumeration is blocked");
                capture("loading-directory.png"); files.allowDirectory.countDown(); advance(Phase.WAIT_FIRST_READY); return;
            case WAIT_FIRST_READY:
                // The worker publishes ready just before incrementing completed.
                // Stage.act may legitimately consume between beforeFrame's poll
                // and this check, so observe that valid UI commit here as well.
                if (!picker.isLoading()) advance(Phase.FIRST_COMMITTED);
                return;
            case FIRST_COMMITTED:
                check(!picker.isLoading() && !confirm().isDisabled(), "The UI thread commits the prepared directory");
                check(entries(firstPopup).equals(Arrays.asList(".selected.txt", "selected.txt")), "Latest search, extension and hidden-file settings apply to the snapshot");
                check("new-draft".equals(field("file-picker-filename").getText()), "Restoring the old selected file preserves the newly typed save-name draft");
                if (phaseFrames < 8) return;
                capture("loaded.png");
                invokeConfirm();
                check(selections.equals(Arrays.asList("/slow/new-draft.txt")), "Save confirmation uses the loaded directory and current draft");
                check(!picker.isOpen(), "Confirmed save closes the picker");
                picker.setValue("/stale/selected.txt").search("").open(); advance(Phase.WAIT_STALE); return;
            case WAIT_STALE:
                if (files.staleEntered.getCount() != 0 || phaseFrames < 8) return;
                check(picker.isLoading(), "Second session can wait on an obsolete slow directory");
                picker.close(); picker.setValue("/fast/ready.txt").open(); fastPopup = popup();
                check(picker.isLoading() && confirm().isDisabled(), "Reopening starts an isolated loading session");
                advance(Phase.WAIT_FAST_READY); return;
            case WAIT_FAST_READY:
                if (!picker.isLoading()) advance(Phase.FAST_COMMITTED);
                return;
            case FAST_COMMITTED:
                if (completed.get() < 2) return;
                check(!picker.isLoading() && entries(fastPopup).equals(Arrays.asList("ready.txt")),
                    "A second worker completes the new directory while the old worker remains blocked");
                check(files.allowStale.getCount() == 1 && completed.get() == 2, "Newest request does not queue behind the blocked obsolete read");
                if (phaseFrames < 8) return;
                capture("new-session-loaded.png"); files.allowStale.countDown(); advance(Phase.WAIT_STALE_FINISH); return;
            case WAIT_STALE_FINISH:
                if (completed.get() < 3 || phaseFrames < 8) return;
                check(picker.isOpen() && popup() == fastPopup && entries(fastPopup).equals(Arrays.asList("ready.txt")),
                    "Obsolete closed-session completion cannot overwrite or close the current popup");
                check("ready.txt".equals(field("file-picker-filename").getText()), "Stale completion leaves the new session filename intact");
                check(files.uiCalls.get() == 0 && files.parentCalls.get() >= 4, "All directory, roots and breadcrumb parent calls ran off the render thread");
                check(Gdx.gl.glGetError() == GL20.GL_NO_ERROR, "All loading/loaded GL frames completed without errors");
                report.append("FILE_PICKER_ASYNC_QA_OK\n"); finish(); return;
            default: return;
        }
    }
    private void advance(Phase next) { phase = next; phaseStarted = System.nanoTime(); phaseFrames = 0; }
    private Actor popup() throws Exception { return (Actor)value(picker, "popup"); }
    @SuppressWarnings("unchecked") private static List<String> entries(Actor popup) throws Exception {
        List<UiFileSystemAdapter.Entry> entries = (List<UiFileSystemAdapter.Entry>)value(popup, "entries");
        List<String> result = new ArrayList<String>(); for (UiFileSystemAdapter.Entry entry : entries) result.add(entry.name); return result;
    }
    private static Object value(Object owner, String name) throws Exception {
        Field field = owner.getClass().getDeclaredField(name); field.setAccessible(true); return field.get(owner);
    }
    private UiTextField field(String name) { return stage.getRoot().findActor(name); }
    private UiButton confirm() { return stage.getRoot().findActor("file-picker-confirm"); }
    private void invokeConfirm() throws Exception { Method method = popup().getClass().getDeclaredMethod("confirm"); method.setAccessible(true); method.invoke(popup()); }
    private void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        report.append("PASS ").append(message).append('\n');
    }
    private void capture(String name) {
        Pixmap image = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        try { PixmapIO.writePNG(output.child(name), image, -1, true); } finally { image.dispose(); }
    }
    private void finish() {
        phase = Phase.DONE; finished = true;
        output.child("report.txt").writeString(report.toString(), false, "UTF-8"); System.out.print(report); Gdx.app.exit();
    }
    private void fail(Throwable failure) {
        report.append("FAIL ").append(failure).append('\n'); output.mkdirs();
        output.child("report.txt").writeString(report.toString(), false, "UTF-8");
        releaseWorkers(); finished = true; Gdx.app.exit();
        throw new IllegalStateException("File picker async GL QA failed", failure);
    }
    private void releaseWorkers() {
        if (files != null) { files.allowParent.countDown(); files.allowDirectory.countDown(); files.allowStale.countDown(); }
    }
    @Override public void dispose() {
        if (picker != null) picker.close(); releaseWorkers(); workers.shutdownNow();
        if (stage != null) stage.dispose(); if (ui != null) ui.dispose();
    }
    private static final class ControlledFiles implements UiFileSystemAdapter {
        final Thread renderThread;
        final AtomicInteger uiCalls = new AtomicInteger(), parentCalls = new AtomicInteger();
        final CountDownLatch parentEntered = new CountDownLatch(1), allowParent = new CountDownLatch(1);
        final CountDownLatch directoryEntered = new CountDownLatch(1), allowDirectory = new CountDownLatch(1);
        final CountDownLatch staleEntered = new CountDownLatch(1), allowStale = new CountDownLatch(1);
        ControlledFiles(Thread renderThread) { this.renderThread = renderThread; }
        private void called() {
            if (Thread.currentThread() == renderThread) { uiCalls.incrementAndGet(); throw new IllegalStateException("Filesystem invoked on render thread"); }
        }
        @Override public List<Entry> roots() { called(); return Collections.singletonList(new Entry("Locations", "/", Kind.DIRECTORY)); }
        @Override public String parent(String path) {
            called(); parentCalls.incrementAndGet();
            if ("/slow/selected.txt".equals(path)) { await(parentEntered, allowParent); return "/slow"; }
            if ("/stale/selected.txt".equals(path)) return "/stale";
            if ("/fast/ready.txt".equals(path)) return "/fast";
            return "/".equals(path) ? null : "/";
        }
        @Override public List<Entry> list(String path) {
            called();
            if ("/slow".equals(path)) {
                await(directoryEntered, allowDirectory);
                return Arrays.asList(new Entry("selected.txt", "/slow/selected.txt", Kind.FILE),
                    new Entry(".selected.txt", "/slow/.selected.txt", Kind.FILE),
                    new Entry("selected.png", "/slow/selected.png", Kind.FILE),
                    new Entry("other.txt", "/slow/other.txt", Kind.FILE));
            }
            if ("/stale".equals(path)) {
                await(staleEntered, allowStale); return Collections.singletonList(new Entry("stale.txt", "/stale/stale.txt", Kind.FILE));
            }
            if ("/fast".equals(path)) return Collections.singletonList(new Entry("ready.txt", "/fast/ready.txt", Kind.FILE));
            throw new IllegalArgumentException("Unexpected fixture directory: " + path);
        }
        private static void await(CountDownLatch entered, CountDownLatch release) {
            entered.countDown();
            try { if (!release.await(20, TimeUnit.SECONDS)) throw new IllegalStateException("Fixture latch was never released"); }
            catch (InterruptedException failure) { Thread.currentThread().interrupt(); throw new IllegalStateException("Fixture worker interrupted", failure); }
        }
    }
}
