package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiFileSystemAdapter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/** Deterministic worker completion, render-thread handoff and stale-session regression coverage. */
class UiFilePickerAsyncTest {
    private Files previousFiles;
    @BeforeEach void prepareFilesIdentity() {
        previousFiles = Gdx.files;
        if (Gdx.files == null) Gdx.files = (Files)Proxy.newProxyInstance(Files.class.getClassLoader(),
            new Class<?>[] { Files.class }, (proxy, method, args) -> null);
    }
    @AfterEach void restoreFiles() { Gdx.files = previousFiles; }

    @Test void openingDefersAllFilesystemCallsAndOnlyActCommitsWorkerResults() throws Exception {
        Fixture f = new Fixture(); f.open(); Actor popup = popup(f.picker);
        assertTrue(f.picker.isOpen()); assertTrue(f.picker.isLoading());
        assertEquals(0, f.files.calls); assertTrue(names(popup).isEmpty());
        assertEquals(f.ui.tr("state.loading"), field(popup, "error"));
        assertTrue(confirm(f).isDisabled());
        Thread uiThread = Thread.currentThread();
        AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
        Thread worker = new Thread(() -> { try { f.executor.run(0); } catch (Throwable error) { failure.set(error); } }, "file-picker-test");
        worker.start(); worker.join(3000);
        assertFalse(worker.isAlive()); assertNull(failure.get());
        assertNotSame(uiThread, f.files.lastThread);
        assertTrue(f.picker.isLoading(), "Publishing a snapshot must not mutate the actor from the worker");
        assertTrue(names(popup).isEmpty()); assertTrue(confirm(f).isDisabled());
        popup.act(0);
        assertFalse(f.picker.isLoading()); assertFalse(confirm(f).isDisabled());
        assertEquals(Arrays.asList("folder", "Alpha.txt", "image.png", "Zulu.txt"), names(popup));
        assertEquals("/root", field(popup, "directory"));
        assertEquals(Arrays.asList("/root"), field(popup, "breadcrumbPaths"));
        assertTrue(f.files.rootCalls > 0); assertTrue(f.files.parentCalls > 0);
    }

    @Test void filteringDuringLoadingUsesLatestInputsWithoutResubmission() throws Exception {
        Fixture f = new Fixture(); f.open();
        UiTextField search = (UiTextField)f.stage.getRoot().findActor("file-picker-search");
        search.setText("alpha"); f.picker.showHiddenFiles(true).extensions("TXT");
        assertEquals(1, f.executor.jobs.size()); assertEquals(0, f.files.calls);
        f.executor.run(0); popup(f.picker).act(0);
        assertEquals(Arrays.asList(".alpha.txt", "Alpha.txt"), names(popup(f.picker)));
        int completedCalls = f.files.calls;
        f.picker.search("").showHiddenFiles(false).extensions();
        assertEquals(Arrays.asList("folder", "Alpha.txt", "image.png", "Zulu.txt"), names(popup(f.picker)));
        assertEquals(completedCalls, f.files.calls);
    }

    @Test void completionBeforeExecuteReturnsStillWaitsForActToCommit() throws Exception {
        Fixture f = new Fixture(); f.picker.readExecutor(Runnable::run); f.open();
        assertTrue(f.files.calls > 0);
        assertTrue(f.picker.isLoading()); assertTrue(names(popup(f.picker)).isEmpty());
        assertTrue(confirm(f).isDisabled());
        popup(f.picker).act(0);
        assertFalse(f.picker.isLoading()); assertFalse(names(popup(f.picker)).isEmpty());
    }

    @Test void refreshSkipsQueuedObsoleteReadsAndCanFinishOutOfOrder() throws Exception {
        Fixture f = new Fixture(); f.open();
        f.picker.setValue("/later/target.txt").refresh();
        assertEquals(2, f.executor.jobs.size());
        f.executor.run(1); popup(f.picker).act(0);
        assertEquals("/later", field(popup(f.picker), "directory"));
        assertEquals(Arrays.asList("target.txt"), names(popup(f.picker)));
        int calls = f.files.calls;
        f.executor.run(0); popup(f.picker).act(0);
        assertEquals(calls, f.files.calls, "A queued superseded task should not even enter the adapter");
        assertEquals(Arrays.asList("target.txt"), names(popup(f.picker)));
    }

    @Test void inFlightReadCannotOverwriteANewerDirectory() throws Exception {
        Fixture f = new Fixture(); f.open(); f.files.blockRoot = true;
        CountDownLatch started = f.files.started, release = f.files.release;
        AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
        Thread slow = new Thread(() -> { try { f.executor.run(0); } catch (Throwable error) { failure.set(error); } }, "blocked-file-read");
        slow.start();
        try {
            assertTrue(started.await(3, TimeUnit.SECONDS));
            f.picker.setValue("/later/target.txt").refresh();
            f.executor.run(1); popup(f.picker).act(0);
            assertEquals(Arrays.asList("target.txt"), names(popup(f.picker)));
        } finally { release.countDown(); slow.join(3000); }
        assertFalse(slow.isAlive()); assertNull(failure.get());
        popup(f.picker).act(0);
        assertEquals("/later", field(popup(f.picker), "directory"));
        assertEquals(Arrays.asList("target.txt"), names(popup(f.picker)));
    }

    @Test void closeAndReopenCannotConsumePreviousPopupCompletion() throws Exception {
        Fixture f = new Fixture(); f.open(); Actor old = popup(f.picker);
        f.executor.run(0); assertTrue(f.picker.isLoading());
        f.picker.close(); assertFalse(f.picker.isLoading());
        f.picker.setValue("/later/target.txt").open();
        f.executor.run(0); old.act(0);
        // An old popup never receives act from Stage after removal. Do not let it close its successor.
        assertTrue(f.picker.isOpen());
        f.executor.run(1); popup(f.picker).act(0);
        assertEquals(Arrays.asList("target.txt"), names(popup(f.picker)));
    }

    @Test void disablingDetachingAndChangingExecutorCancelPendingReads() throws Exception {
        Fixture f = new Fixture(); f.open();
        f.picker.setDisabled(true); assertFalse(f.picker.isOpen());
        f.executor.run(0); assertEquals(0, f.files.calls);
        f.picker.setDisabled(false); f.open(); f.stage.getRoot().removeActor(f.picker);
        f.executor.run(1); assertEquals(0, f.files.calls); assertFalse(f.picker.isOpen());
        f.stage.addActor(f.picker); f.open();
        f.picker.readExecutor(null); f.executor.run(2);
        assertEquals(0, f.files.calls); assertFalse(f.picker.isOpen());
        f.picker.open(); assertFalse(f.picker.isLoading()); assertTrue(f.files.calls > 0);
    }

    @Test void hiddenAncestorsDiscardReadyResultsBeforeTheyCommit() throws Exception {
        Fixture f = new Fixture();
        Group parent = new Group(); f.stage.addActor(parent); parent.addActor(f.picker); f.open();
        f.executor.run(0); parent.setVisible(false); popup(f.picker).act(0);
        assertFalse(f.picker.isOpen()); assertFalse(f.picker.isLoading());
    }

    @Test void readFailureAndExecutorRejectionKeepConfirmationDisabledUntilRefreshSucceeds() throws Exception {
        Fixture f = new Fixture(); f.picker.mode(UiFilePicker.Mode.DIRECTORY); f.files.fail = true; f.open();
        List<String> selected = new ArrayList<String>(); f.picker.onSelect(selected::add);
        key(popup(f.picker), Input.Keys.ENTER); assertTrue(selected.isEmpty());
        f.executor.run(0); popup(f.picker).act(0);
        assertFalse(f.picker.isLoading()); assertTrue(confirm(f).isDisabled());
        assertEquals(f.ui.tr("file.unavailable"), field(popup(f.picker), "error"));
        key(popup(f.picker), Input.Keys.ENTER); assertTrue(selected.isEmpty());
        f.files.fail = false; f.picker.refresh(); f.executor.run(1); popup(f.picker).act(0);
        assertFalse(confirm(f).isDisabled());
        key(popup(f.picker), Input.Keys.ENTER); assertEquals(Arrays.asList("/root"), selected);
        f.picker.readExecutor(read -> { throw new IllegalStateException("worker shut down"); }).open();
        assertFalse(f.picker.isLoading()); assertTrue(confirm(f).isDisabled());
        assertEquals(f.ui.tr("file.unavailable"), field(popup(f.picker), "error"));
    }

    @Test void saveNameDraftSurvivesLoadingAndCannotConfirmBeforeItsDirectoryArrives() throws Exception {
        Fixture f = new Fixture();
        f.picker.mode(UiFilePicker.Mode.SAVE_FILE).extensions("txt").setValue("/later/target.txt"); f.open();
        List<String> selected = new ArrayList<String>(); f.picker.onSelect(selected::add);
        UiTextField name = (UiTextField)f.stage.getRoot().findActor("file-picker-filename"); name.setText("draft");
        invoke(popup(f.picker), "confirm"); assertTrue(selected.isEmpty());
        f.executor.run(0); popup(f.picker).act(0);
        assertEquals("draft", name.getText());
        invoke(popup(f.picker), "confirm"); assertEquals(Arrays.asList("/later/draft.txt"), selected);
    }

    @Test void navigatingParentsAndLocationsDoesNoUiThreadIoAndSearchUsesRootSnapshot() throws Exception {
        Fixture f = new Fixture(); f.open(); f.executor.run(0); popup(f.picker).act(0);
        int calls = f.files.calls; key(popup(f.picker), Input.Keys.DOWN); key(popup(f.picker), Input.Keys.ENTER);
        assertEquals(calls, f.files.calls); assertTrue(f.picker.isLoading());
        f.executor.run(1); popup(f.picker).act(0);
        assertEquals("/root/folder", field(popup(f.picker), "directory"));
        calls = f.files.calls; key(popup(f.picker), Input.Keys.BACKSPACE);
        assertEquals(calls, f.files.calls); f.executor.run(2); popup(f.picker).act(0);
        assertEquals("/root", field(popup(f.picker), "directory"));
        key(popup(f.picker), Input.Keys.BACKSPACE); f.executor.run(3); popup(f.picker).act(0);
        assertEquals(Boolean.TRUE, field(popup(f.picker), "locationsView"));
        calls = f.files.calls; f.picker.search("roo").favorite("/pinned");
        assertEquals(Arrays.asList("Root"), names(popup(f.picker)));
        assertEquals(calls, f.files.calls); assertEquals(4, f.executor.jobs.size());
    }

    @Test void rejectedInitialReadRetriesTheSameInitialContextAndUsesCurrentValue() throws Exception {
        Fixture f = new Fixture(); f.executor.rejectNext = true; f.open();
        assertEquals(0, f.files.calls); assertTrue(confirm(f).isDisabled());
        assertEquals("INITIAL", field(popup(f.picker), "failedReadKind").toString());
        f.picker.setValue("/later/target.txt").refresh(); f.executor.run(0); popup(f.picker).act(0);
        assertEquals("/later", field(popup(f.picker), "directory"));
        assertEquals(Arrays.asList("target.txt"), names(popup(f.picker)));
        assertFalse(confirm(f).isDisabled()); assertNull(field(popup(f.picker), "failedReadKind"));

        f.picker.close(); // Both failed and successful intentions end with their popup.
    }

    @Test void rejectedInitialDirectoryValueDoesNotFallBackToTheEmptyPathOnRefresh() throws Exception {
        Fixture f = new Fixture();
        f.picker.mode(UiFilePicker.Mode.DIRECTORY).setValue("/root/folder");
        f.executor.rejectNext = true; f.open();
        f.picker.refresh(); f.executor.run(0); popup(f.picker).act(0);
        assertEquals("/root/folder", field(popup(f.picker), "directory"));
        assertFalse(confirm(f).isDisabled()); assertNull(field(popup(f.picker), "failedReadKind"));
    }

    @Test void rejectedDirectoryAndParentReadsRetainTheirNavigationIntentForRetry() throws Exception {
        Fixture f = new Fixture(); f.open(); f.executor.run(0); popup(f.picker).act(0);
        f.executor.rejectNext = true;
        key(popup(f.picker), Input.Keys.DOWN); key(popup(f.picker), Input.Keys.ENTER);
        assertEquals("DIRECTORY", field(popup(f.picker), "failedReadKind").toString());
        f.picker.refresh(); f.executor.run(1); popup(f.picker).act(0);
        assertEquals("/root/folder", field(popup(f.picker), "directory"));
        f.executor.rejectNext = true; key(popup(f.picker), Input.Keys.BACKSPACE);
        assertEquals("PARENT", field(popup(f.picker), "failedReadKind").toString());
        assertEquals("/root/folder", field(popup(f.picker), "failedReadPath"));
        f.picker.refresh(); f.executor.run(2); popup(f.picker).act(0);
        assertEquals("/root", field(popup(f.picker), "directory"));
        assertEquals(Arrays.asList("folder", "Alpha.txt", "image.png", "Zulu.txt"), names(popup(f.picker)));
        assertNull(field(popup(f.picker), "failedReadKind"));
    }

    @Test void rejectedRootsReadRetriesLocationsInsteadOfListingAnEmptyDirectory() throws Exception {
        Fixture f = new Fixture(); f.open(); f.executor.run(0); popup(f.picker).act(0);
        f.executor.rejectNext = true; invoke(popup(f.picker), "showRoots");
        assertEquals(Boolean.TRUE, field(popup(f.picker), "locationsView"));
        assertEquals("ROOTS", field(popup(f.picker), "failedReadKind").toString());
        assertTrue(confirm(f).isDisabled());
        f.picker.refresh(); f.executor.run(1); popup(f.picker).act(0);
        assertEquals(Boolean.TRUE, field(popup(f.picker), "locationsView"));
        assertEquals(Arrays.asList("Root"), names(popup(f.picker)));
        assertFalse(confirm(f).isDisabled()); assertNull(field(popup(f.picker), "failedReadKind"));
    }

    @Test void failedRootsAreUnavailableAndRetryableWhileExplicitDirectoriesRemainReadable() throws Exception {
        Fixture f = new Fixture(); f.open(); f.executor.run(0); popup(f.picker).act(0);
        f.files.failRoots = true; invoke(popup(f.picker), "showRoots"); f.executor.run(1); popup(f.picker).act(0);
        assertEquals(Boolean.TRUE, field(popup(f.picker), "locationsView"));
        assertEquals(f.ui.tr("file.unavailable"), field(popup(f.picker), "error"));
        assertTrue(confirm(f).isDisabled());
        f.picker.search("root").favorite("/pinned");
        assertEquals(f.ui.tr("file.unavailable"), field(popup(f.picker), "error"));
        f.files.failRoots = false; f.picker.refresh(); f.executor.run(2); popup(f.picker).act(0);
        assertEquals(Arrays.asList("Root"), names(popup(f.picker))); assertFalse(confirm(f).isDisabled());
        f.picker.close(); f.files.failRoots = true;
        f.picker.setValue("/later/target.txt").search("").open(); f.executor.run(3); popup(f.picker).act(0);
        assertEquals("/later", field(popup(f.picker), "directory"));
        assertEquals(Arrays.asList("target.txt"), names(popup(f.picker))); assertFalse(confirm(f).isDisabled());
    }

    @Test void initialRootDiscoveryFailureRefreshesRootsAndNewNavigationClearsFailedIntent() throws Exception {
        Fixture f = new Fixture(); f.files.failRoots = true; f.open(); f.executor.run(0); popup(f.picker).act(0);
        assertEquals("INITIAL", field(popup(f.picker), "failedReadKind").toString());
        assertTrue(confirm(f).isDisabled());
        f.files.failRoots = false; f.picker.refresh(); f.executor.run(1); popup(f.picker).act(0);
        assertEquals("/root", field(popup(f.picker), "directory"));
        f.executor.rejectNext = true; invoke(popup(f.picker), "showRoots");
        assertEquals("ROOTS", field(popup(f.picker), "failedReadKind").toString());
        invoke(popup(f.picker), "reload"); assertNull(field(popup(f.picker), "failedReadKind"));
        f.picker.close(); f.picker.setValue("/later/target.txt").open();
        f.executor.run(3); popup(f.picker).act(0);
        assertEquals(Arrays.asList("target.txt"), names(popup(f.picker)));
    }

    @Test void parentNavigationIntoFailedRootsKeepsParentIntentUntilSuccessfulRefresh() throws Exception {
        Fixture f = new Fixture(); f.open(); f.executor.run(0); popup(f.picker).act(0);
        f.files.failRoots = true; key(popup(f.picker), Input.Keys.BACKSPACE);
        f.executor.run(1); popup(f.picker).act(0);
        assertEquals(Boolean.TRUE, field(popup(f.picker), "locationsView"));
        assertEquals("PARENT", field(popup(f.picker), "failedReadKind").toString());
        assertEquals("/root", field(popup(f.picker), "failedReadPath"));
        assertEquals(f.ui.tr("file.unavailable"), field(popup(f.picker), "error"));
        assertTrue(confirm(f).isDisabled());
        f.files.failRoots = false; f.picker.refresh(); f.executor.run(2); popup(f.picker).act(0);
        assertEquals(Boolean.TRUE, field(popup(f.picker), "locationsView"));
        assertEquals(Arrays.asList("Root"), names(popup(f.picker)));
        assertFalse(confirm(f).isDisabled()); assertNull(field(popup(f.picker), "failedReadKind"));
    }

    private static UiButton confirm(Fixture fixture) { return fixture.stage.getRoot().findActor("file-picker-confirm"); }
    @SuppressWarnings("unchecked") private static List<String> names(Actor popup) throws Exception {
        List<UiFileSystemAdapter.Entry> entries = (List<UiFileSystemAdapter.Entry>)field(popup, "entries");
        return entries.stream().map(entry -> entry.name).collect(Collectors.toList());
    }
    private static Actor popup(UiFilePicker picker) throws Exception { return (Actor)field(picker, "popup"); }
    private static Object field(Object object, String name) throws Exception {
        Field field = object.getClass().getDeclaredField(name); field.setAccessible(true); return field.get(object);
    }
    private static void invoke(Object object, String name) throws Exception {
        java.lang.reflect.Method method = object.getClass().getDeclaredMethod(name); method.setAccessible(true); method.invoke(object);
    }
    private static void key(Actor actor, int key) {
        InputEvent event = new InputEvent(); event.setType(InputEvent.Type.keyDown); event.setKeyCode(key); actor.fire(event);
    }
    private static final class ManualExecutor implements UiFilePicker.ReadExecutor {
        final List<Runnable> jobs = new ArrayList<Runnable>();
        boolean rejectNext;
        @Override public void execute(Runnable read) {
            if (rejectNext) { rejectNext = false; throw new IllegalStateException("transient executor rejection"); }
            jobs.add(read);
        }
        void run(int index) { jobs.get(index).run(); }
    }
    private static final class TestFiles implements UiFileSystemAdapter {
        int calls, rootCalls, parentCalls;
        Thread lastThread;
        boolean fail, failRoots;
        volatile boolean blockRoot;
        final CountDownLatch started = new CountDownLatch(1), release = new CountDownLatch(1);
        private void called() { calls++; lastThread = Thread.currentThread(); }
        @Override public List<Entry> roots() {
            called(); rootCalls++;
            if (failRoots) throw new IllegalStateException("unavailable locations");
            return Arrays.asList(new Entry("Root", "/root", Kind.DIRECTORY));
        }
        @Override public String parent(String path) {
            called(); parentCalls++;
            if ("/later/target.txt".equals(path)) return "/later";
            return "/root/folder".equals(path) ? "/root" : null;
        }
        @Override public List<Entry> list(String path) {
            called();
            if (fail) throw new IllegalStateException("unavailable");
            if ("/later".equals(path)) return Arrays.asList(new Entry("target.txt", "/later/target.txt", Kind.FILE));
            if ("/root/folder".equals(path)) return Collections.emptyList();
            assertEquals("/root", path);
            if (blockRoot) {
                started.countDown();
                try { if (!release.await(3, TimeUnit.SECONDS)) throw new AssertionError("test never released the slow read"); }
                catch (InterruptedException failure) { Thread.currentThread().interrupt(); throw new AssertionError(failure); }
            }
            return Arrays.asList(new Entry("Zulu.txt", "/root/Zulu.txt", Kind.FILE), new Entry("folder", "/root/folder", Kind.DIRECTORY),
                new Entry("Alpha.txt", "/root/Alpha.txt", Kind.FILE), new Entry("image.png", "/root/image.png", Kind.FILE),
                new Entry(".alpha.txt", "/root/.alpha.txt", Kind.FILE));
        }
    }
    private static final class Fixture {
        final UiContext ui = NoGlUiContext.create();
        final TestStage stage = stage();
        final TestFiles files = new TestFiles();
        final ManualExecutor executor = new ManualExecutor();
        final UiFilePicker picker = new UiFilePicker(ui, files).readExecutor(executor);
        Fixture() { picker.setBounds(20, 500, 240, 44); stage.addActor(picker); }
        void open() { picker.open(); }
    }
    private static TestStage stage() {
        try {
            Class<?> unsafe = Class.forName("sun.misc.Unsafe"); Field field = unsafe.getDeclaredField("theUnsafe"); field.setAccessible(true);
            TestStage stage = (TestStage)unsafe.getMethod("allocateInstance", Class.class).invoke(field.get(null), TestStage.class);
            stage.root = new Root(); stage.root.setSize(600, 640); stage.root.bind(stage); return stage;
        } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
    }
    private static final class Root extends Group { void bind(Stage stage) { super.setStage(stage); } }
    private static final class TestStage extends Stage {
        Root root; Actor focus, scroll;
        @Override public void addActor(Actor actor) { root.addActor(actor); }
        @Override public Group getRoot() { return root; }
        @Override public float getWidth() { return 600; }
        @Override public float getHeight() { return 640; }
        @Override public Actor getKeyboardFocus() { return focus; }
        @Override public Actor getScrollFocus() { return scroll; }
        @Override public boolean setKeyboardFocus(Actor actor) { focus = actor; return true; }
        @Override public boolean setScrollFocus(Actor actor) { scroll = actor; return true; }
        @Override protected void actorRemoved(Actor actor) { }
        @Override public void unfocus(Actor actor) {
            if (focus != null && focus.isDescendantOf(actor)) focus = null;
            if (scroll != null && scroll.isDescendantOf(actor)) scroll = null;
        }
    }
}
