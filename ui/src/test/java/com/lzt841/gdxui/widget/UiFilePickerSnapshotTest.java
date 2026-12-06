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
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class UiFilePickerSnapshotTest {
    private Files previousFiles;
    @BeforeEach void prepareFilesIdentity() {
        previousFiles = Gdx.files;
        if (Gdx.files == null) Gdx.files = (Files)Proxy.newProxyInstance(Files.class.getClassLoader(),
            new Class<?>[] {Files.class}, (proxy, method, args) -> null);
    }
    @AfterEach void restoreFiles() { Gdx.files = previousFiles; }

    @Test void typingSearchUsesTheCurrentSnapshotWithoutFilesystemCalls() throws Exception {
        Fixture f = new Fixture();
        int roots = f.files.rootCalls, parents = f.files.parentCalls;
        UiTextField search = (UiTextField)f.stage.getRoot().findActor("file-picker-search");
        search.setText("a"); search.setText("al"); search.setText("alp");
        assertEquals(1, f.files.listCalls);
        assertEquals(roots, f.files.rootCalls, "Typing must not rebuild breadcrumbs or reload platform roots");
        assertEquals(parents, f.files.parentCalls);
        assertEquals(Arrays.asList("Alpha.txt"), names(f.picker));
        search.setText("/ROOT/IMAGE");
        assertEquals(Arrays.asList("image.png"), names(f.picker));
        assertEquals(1, f.files.listCalls);
    }

    @Test void extensionAndHiddenFiltersReuseAllOriginalDirectoryEntries() throws Exception {
        Fixture f = new Fixture();
        assertEquals(Arrays.asList("folder", "Alpha.txt", "image.png", "Zulu.txt"), names(f.picker));
        f.picker.extensions(".TXT");
        assertEquals(Arrays.asList("folder", "Alpha.txt", "Zulu.txt"), names(f.picker));
        f.picker.showHiddenFiles(true);
        assertEquals(Arrays.asList("folder", ".hidden.txt", "Alpha.txt", "Zulu.txt"), names(f.picker));
        f.picker.extensions(); f.picker.showHiddenFiles(false);
        assertEquals(Arrays.asList("folder", "Alpha.txt", "image.png", "Zulu.txt"), names(f.picker));
        assertEquals(1, f.files.listCalls);
    }

    @Test void explicitRefreshAndF5SeeChangesWhileTypingRetainsTheSnapshot() throws Exception {
        Fixture f = new Fixture();
        f.files.contents.add(file("Added.txt"));
        f.picker.search("Added");
        assertTrue(names(f.picker).isEmpty()); assertEquals(1, f.files.listCalls);
        assertSame(f.picker, f.picker.refresh());
        assertEquals(Arrays.asList("Added.txt"), names(f.picker)); assertEquals(2, f.files.listCalls);
        f.files.contents.add(file("Added-again.txt"));
        key(popup(f.picker), Input.Keys.F5);
        assertEquals(Arrays.asList("Added-again.txt", "Added.txt"), names(f.picker));
        assertEquals(3, f.files.listCalls);
    }

    @Test void failedNavigationNeverRefiltersEntriesFromThePreviousDirectory() throws Exception {
        Fixture f = new Fixture(); f.files.failChild = true;
        Actor popup = popup(f.picker);
        key(popup, Input.Keys.DOWN); key(popup, Input.Keys.ENTER);
        assertEquals(2, f.files.listCalls); assertEquals("/root/folder", field(popup, "directory"));
        assertTrue(names(f.picker).isEmpty());
        assertEquals(f.ui.tr("file.unavailable"), field(popup, "error"));
        f.picker.search("Alpha"); f.picker.showHiddenFiles(true); f.picker.extensions("txt");
        assertEquals(2, f.files.listCalls); assertTrue(names(f.picker).isEmpty());
        assertEquals(f.ui.tr("file.unavailable"), field(popup, "error"));
        f.files.failChild = false; f.picker.search(""); f.picker.refresh();
        assertEquals(3, f.files.listCalls); assertEquals(Arrays.asList("child.txt"), names(f.picker));
        key(popup, Input.Keys.BACKSPACE);
        assertEquals(4, f.files.listCalls);
        assertEquals("/root", field(popup, "directory"));
        assertTrue(names(f.picker).contains("Alpha.txt"));
    }

    @Test void failedRefreshClearsSnapshotUntilTheCallerRefreshesAgain() throws Exception {
        Fixture f = new Fixture(); f.files.failRoot = true;
        f.picker.refresh();
        assertTrue(names(f.picker).isEmpty());
        f.files.failRoot = false; f.picker.search("Zulu");
        assertTrue(names(f.picker).isEmpty()); assertEquals(2, f.files.listCalls);
        f.picker.refresh();
        assertEquals(Arrays.asList("Zulu.txt"), names(f.picker)); assertEquals(3, f.files.listCalls);
    }

    @Test void locationsSearchStaysInLocationsAndDoesNotListAnEmptyPath() throws Exception {
        Fixture f = new Fixture(); Actor popup = popup(f.picker);
        key(popup, Input.Keys.BACKSPACE);
        assertEquals(Boolean.TRUE, field(popup, "locationsView"));
        f.picker.search("roo");
        assertEquals(Boolean.TRUE, field(popup, "locationsView"));
        assertEquals(Arrays.asList("Root"), names(f.picker)); assertEquals(1, f.files.listCalls);
        f.picker.refresh(); assertEquals(1, f.files.listCalls);
        f.picker.search(""); key(popup, Input.Keys.DOWN); key(popup, Input.Keys.ENTER);
        assertEquals(Boolean.FALSE, field(popup, "locationsView")); assertEquals(2, f.files.listCalls);
    }

    @Test void reopeningObtainsAFreshSnapshotAndClosedRefreshDoesNoIo() throws Exception {
        Fixture f = new Fixture(); f.picker.close();
        f.files.contents.add(file("Later.txt")); f.picker.refresh();
        assertEquals(1, f.files.listCalls);
        f.picker.open(); assertEquals(2, f.files.listCalls);
        assertTrue(names(f.picker).contains("Later.txt"));
    }

    @Test void emptyAndNullDirectoriesRemainSuccessfulEmptySnapshots() throws Exception {
        Fixture f = new Fixture(); f.files.contents.clear(); f.picker.refresh();
        assertTrue(names(f.picker).isEmpty());
        assertEquals(f.ui.tr("file.empty"), field(popup(f.picker), "error"));
        f.files.nullListing = true; f.picker.refresh(); f.picker.search("missing");
        assertEquals(f.ui.tr("file.noFiles"), field(popup(f.picker), "error"));
        assertEquals(3, f.files.listCalls);
    }

    @Test void cachedExtensionsPreserveUnicodeAndLeadingDotRules() throws Exception {
        Fixture f = new Fixture();
        f.files.contents.clear();
        f.files.contents.addAll(Arrays.asList(file("\u0130.txt"), file("report.TXT"), file("trailing."),
            file(".txt"), file(".hidden.txt"), file("noextension")));
        f.picker.refresh().extensions("TXT");
        assertEquals(Arrays.asList("\u0130.txt", "report.TXT"), names(f.picker));
        f.picker.showHiddenFiles(true);
        assertEquals(Arrays.asList(".hidden.txt", "\u0130.txt", "report.TXT"), names(f.picker));
        assertEquals(2, f.files.listCalls);
    }

    private static UiFileSystemAdapter.Entry file(String name) {
        return new UiFileSystemAdapter.Entry(name, "/root/" + name, UiFileSystemAdapter.Kind.FILE);
    }
    @SuppressWarnings("unchecked") private static List<String> names(UiFilePicker picker) throws Exception {
        List<UiFileSystemAdapter.Entry> entries = (List<UiFileSystemAdapter.Entry>)field(popup(picker), "entries");
        return entries.stream().map(entry -> entry.name).collect(Collectors.toList());
    }
    private static Actor popup(UiFilePicker picker) throws Exception { return (Actor)field(picker, "popup"); }
    private static Object field(Object object, String name) throws Exception {
        Field field = object.getClass().getDeclaredField(name); field.setAccessible(true); return field.get(object);
    }
    private static void key(Actor actor, int key) {
        InputEvent event = new InputEvent(); event.setType(InputEvent.Type.keyDown); event.setKeyCode(key); actor.fire(event);
    }

    private static final class CountingFileSystem implements UiFileSystemAdapter {
        int listCalls, rootCalls, parentCalls;
        boolean failRoot, failChild, nullListing;
        final List<Entry> contents = new ArrayList<Entry>(Arrays.asList(file("Zulu.txt"),
            new Entry("folder", "/root/folder", Kind.DIRECTORY), file("Alpha.txt"), file(".hidden.txt"), file("image.png"), null));
        @Override public List<Entry> roots() { rootCalls++; return Arrays.asList(new Entry("Root", "/root", Kind.DIRECTORY)); }
        @Override public List<Entry> list(String path) {
            listCalls++;
            if ("/root/folder".equals(path)) {
                if (failChild) throw new IllegalStateException("unavailable child");
                return Arrays.asList(new Entry("child.txt", "/root/folder/child.txt", Kind.FILE));
            }
            if (!"/root".equals(path)) throw new AssertionError("Unexpected directory: " + path);
            if (failRoot) throw new IllegalStateException("unavailable root");
            return nullListing ? null : contents;
        }
        @Override public String parent(String path) { parentCalls++; return "/root".equals(path) ? null : "/root"; }
    }

    private static final class Fixture {
        final UiContext ui = NoGlUiContext.create();
        final TestStage stage = stage();
        final CountingFileSystem files = new CountingFileSystem();
        final UiFilePicker picker = new UiFilePicker(ui, files);
        Fixture() { picker.setBounds(20, 500, 240, 44); stage.addActor(picker); picker.open(); }
    }
    private static TestStage stage() {
        try {
            Class<?> unsafe = Class.forName("sun.misc.Unsafe"); Field field = unsafe.getDeclaredField("theUnsafe"); field.setAccessible(true);
            TestStage stage = (TestStage)unsafe.getMethod("allocateInstance", Class.class).invoke(field.get(null), TestStage.class);
            stage.root = new Root(); stage.root.setSize(600, 640); stage.root.bind(stage); return stage;
        } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
    }
    private static final class Root extends Group { void bind(Stage stage) { super.setStage(stage); } }
    /** Scene ownership/focus only; no viewport, batch, native libraries or graphics context. */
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
