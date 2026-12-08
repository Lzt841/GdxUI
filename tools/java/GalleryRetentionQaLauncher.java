import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Action;
import com.badlogic.gdx.scenes.scene2d.utils.FocusListener;
import com.badlogic.gdx.utils.ScreenUtils;
import com.badlogic.gdx.utils.viewport.ScreenViewport;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiStage;
import com.lzt841.gdxui.UiTextInputAdapter;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.text.UiTextBoundary;
import com.lzt841.gdxui.widget.UiRating;
import com.lzt841.gdxui.widget.UiFilePicker;
import com.lzt841.gdxui.widget.UiScrollPane;
import com.lzt841.gdxui.widget.UiTagInput;
import com.lzt841.gdxui.widget.UiTextField;
import com.lzt841.ui.demo.ComponentGallery;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Actual-GL regression checks for retained gallery previews and draw-only text caches. */
public final class GalleryRetentionQaLauncher extends ApplicationAdapter {
    private final FileHandle output;
    private final StringBuilder report = new StringBuilder();
    private UiContext ui;
    private UiStage stage;
    private ComponentGallery gallery;
    private final CapturingInput input = new CapturingInput();

    private GalleryRetentionQaLauncher(String output) { this.output = new FileHandle(output); }
    public static void main(String[] args) {
        UiFreeType.installDefault();
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI gallery retention QA"); config.setWindowedMode(1200, 900);
        config.setInitialVisible(false); config.setDecorated(false); config.useVsync(false); config.setForegroundFPS(0);
        config.setBackBufferConfig(8, 8, 8, 8, 24, 8, 4);
        new Lwjgl3Application(new GalleryRetentionQaLauncher(args[0]), config);
    }
    @Override public void create() {
        try {
            output.mkdirs(); ui = new UiContext(); stage = new UiStage(ui, new ScreenViewport());
            stage.getViewport().update(1200, 900, true); ui.setTextInputAdapter(input);
            String page = System.getProperty("gdxui.page"), query = System.getProperty("gdxui.query");
            System.setProperty("gdxui.page", "Components"); System.setProperty("gdxui.query", "");
            try { gallery = new ComponentGallery(ui); }
            finally { restore("gdxui.page", page); restore("gdxui.query", query); }
            ui.metrics().setUiScale(1); ui.metrics().setFontScale(1); ui.metrics().setPaddingScale(1);
            ui.metrics().setSpacingScale(1); ui.metrics().setMarginScale(1); ui.setLocale("en"); ui.setReducedMotion(true);
            ui.fonts().maxGlyphsPerUpdate = 256;
            gallery.setFillParent(true); stage.addActor(gallery); gallery.validate();
            check(number(gallery, "previewBuildCount") == 0, "Full catalog construction creates no offscreen demo previews");
            settle();
            long initial = number(gallery, "previewBuildCount");
            check(initial > 0 && initial < 12, "First viewport creates only nearby previews: " + initial);
            check(gallery.findActor("demo-virtual-list") == null && gallery.findActor("demo-virtual-grid") == null,
                "Ten-thousand-item list and grid metadata stay lazy offscreen");
            capture("catalog-top.png");

            filter("new UiTagInput("); settle();
            UiTagInput tags = gallery.findActor("demo-tag-input");
            check(tags != null, "Single requested preview is immediately discoverable");
            tags.setDraft("retained draft");
            Object originalCard = cardFor(tags);
            Object catalog = value(gallery, "componentDemos");
            long created = number(gallery, "previewBuildCount");
            int[] acts = {0}; tags.addAction(new Action() {
                @Override public boolean act(float delta) { acts[0]++; return false; }
            });
            stage.setKeyboardFocus(tags.getField()); tags.getField().requestNativeInput();
            UiTextInputAdapter.Session old = input.session;
            check(old != null && input.isOpenFor(tags.getField()), "Preview text field opens a native input session");
            filter("new UiCalendar("); settle();
            old.update("late hidden mutation", 20, 20);
            check("retained draft".equals(tags.getDraft()) && !input.isOpenFor(tags.getField()), "Filtering out preview cancels its old IME session");
            check(!tags.getField().isFocused(), "Filtered-out preview releases keyboard focus");
            filter("new UiTagInput("); settle();
            check(tags == gallery.findActor("demo-tag-input") && originalCard == cardFor(tags), "Search restore reuses preview and complete card identity");
            check("retained draft".equals(tags.getDraft()), "Search restore retains a temporary unbound edit");
            old.update("late restored mutation", 22, 22);
            check("retained draft".equals(tags.getDraft()), "Reattaching preview never revives the old IME session");
            check(created + 1 == number(gallery, "previewBuildCount"), "Repeated search constructs only the newly requested calendar");
            check(catalog == value(gallery, "componentDemos"), "Filtering retains the catalog descriptors");

            stage.getViewport().update(900, 900, true); frames(3);
            check(tags == gallery.findActor("demo-tag-input") && originalCard == cardFor(tags), "Compact shell reuses desktop previews");
            stage.getViewport().update(700, 900, true); frames(3);
            check(tags == gallery.findActor("demo-tag-input") && originalCard == cardFor(tags), "Single-column reflow reuses previews");
            capture("retained-single-column.png");
            stage.getViewport().update(1200, 900, true); frames(3);
            check(tags == gallery.findActor("demo-tag-input"), "Wider shell restores same desktop construction branch");

            filter(""); settle();
            int beforeActs = acts[0]; frames(5);
            check(acts[0] - beforeActs == 5, "An existing offscreen preview keeps receiving Scene2D actions");
            check(tags == gallery.findActor("demo-tag-input"), "Full catalog includes the previously built retained preview");
            UiScrollPane scroll = gallery.findActor("page-scroll");
            scroll.setSmoothScrolling(false); scroll.setScrollY(scroll.getMaxY()); scroll.updateVisualScroll(); settle();
            check(gallery.findActor("demo-scale-box") != null, "Scrolling to the bottom builds the actual visible preview");
            check(gallery.findActor("demo-virtual-list") == null, "Jump scrolling does not construct skipped offscreen previews");
            check(scroll.getVisualScrollY() >= scroll.getMaxY() - .5f,
                "Bottom scroll stays anchored after visible placeholder heights resolve");
            float bottomBeforeScale = scroll.getMaxY();
            ui.metrics().setFontScale(1.25f); settle();
            check(scroll.getMaxY() > bottomBeforeScale && scroll.getVisualScrollY() >= scroll.getMaxY() - .5f,
                "Bottom scroll follows a later typography reflow without another scroll request");
            ui.metrics().setFontScale(1); settle();
            beforeActs = acts[0]; frames(5);
            check(acts[0] - beforeActs == 5, "Retained preview acts exactly once per frame after a bottom jump");
            capture("catalog-bottom.png");
            scroll.setSmoothScrolling(true);
            float upwardRequest = scroll.getMaxY() - 160;
            scroll.setScrollY(upwardRequest);
            check(scroll.getVisualScrollY() > scroll.getScrollY(), "Smooth upward scroll begins with a distinct requested position");
            ui.metrics().setFontScale(1.1f); settle();
            check(Math.abs(scroll.getScrollY() - upwardRequest) < .5f && scroll.getScrollY() < scroll.getMaxY() - 1,
                "Typography reflow preserves a pending user scroll away from the bottom");
            ui.metrics().setFontScale(1); scroll.setSmoothScrolling(false);
            scroll.setScrollY(0); scroll.updateVisualScroll(); settle();
            check(scroll.getVisualScrollY() == 0 && tags == gallery.findActor("demo-tag-input"),
                "Returning to the first viewport preserves scroll position and retained preview identity");

            filter("new UiTagInput("); settle();
            tags.getField().addListener(new FocusListener() {
                @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) { if (!focused) event.cancel(); }
            });
            stage.setKeyboardFocus(tags.getField()); tags.getField().requestNativeInput(); old = input.session;
            filter("new UiCalendar("); settle(); old.update("veto late mutation", 18, 18);
            check("retained draft".equals(tags.getDraft()) && !input.isOpenFor(tags.getField()), "Focus-loss veto cannot keep a detached preview session alive");
            filter("new UiTagInput("); settle();
            UiTagInput desktop = gallery.findActor("demo-tag-input");
            stage.getViewport().update(390, 844, true); settle();
            UiTagInput phone = gallery.findActor("demo-tag-input");
            check(phone != null && phone != desktop && phone.getStage() == stage, "Phone breakpoint constructs its appropriate layout branch");
            capture("phone-preview.png");

            filter("new UiRating("); settle();
            UiRating rating = gallery.findActor("demo-rating");
            check(rating != null, "Rating preview is available");
            long formats = number(gallery, "ratingFormatCount"); frames(120);
            check(formats == number(gallery, "ratingFormatCount"), "Stable rating text formats no strings during 120 frames");
            rating.setValue(4); frames(2);
            check(formats + 1 == number(gallery, "ratingFormatCount"), "Changing rating formats once");
            ui.setLocale("zh-CN"); settle();
            check(formats + 2 == number(gallery, "ratingFormatCount"), "Locale change refreshes rating once");
            ui.localization().put("rating.value", "{0} / {1} changed"); frames(2);
            check(formats + 3 == number(gallery, "ratingFormatCount"), "Replacing active catalog text refreshes rating once");

            verifyCodeStrip();
            verifyFileReadConfiguration();
            report.append("GALLERY_RETENTION_QA_OK\n");
            output.child("report.txt").writeString(report.toString(), false, "UTF-8");
            System.out.print(report);
        } catch (Throwable failure) {
            report.append("FAIL ").append(failure).append('\n');
            output.mkdirs(); output.child("report.txt").writeString(report.toString(), false, "UTF-8");
            throw new IllegalStateException("Gallery retention QA failed", failure);
        } finally {
            if (gallery != null) gallery.dispose();
            if (stage != null) stage.dispose(); if (ui != null) ui.dispose(); Gdx.app.exit();
        }
    }
    private void verifyFileReadConfiguration() {
        java.util.List<Runnable> reads = new java.util.ArrayList<Runnable>();
        filter("new UiFilePicker("); settle();
        UiFilePicker picker = gallery.findActor("demo-file-picker");
        check(picker != null, "Existing file preview is discoverable before configuring the platform read executor");
        gallery.fileReadExecutor(reads::add);
        picker.open();
        check(picker.isLoading() && reads.size() == 1, "Existing gallery picker uses the configured executor without calling its adapter");
        picker.close();
        filter("new UiCalendar("); settle(); filter("new UiFilePicker("); settle();
        check(picker == gallery.findActor("demo-file-picker"), "Retained file preview keeps its identity and executor across filtering");
        picker.open();
        check(picker.isLoading() && reads.size() == 2, "Retained file picker keeps worker configuration when reopened");
        gallery.dispose();
        check(!picker.isOpen() && !picker.isLoading(), "Gallery disposal closes the configured picker before application workers stop");
        for (Runnable read : reads) read.run();
        check(!picker.isOpen(), "Cancelled queued preview reads cannot reopen a disposed gallery");
    }
    private void verifyCodeStrip() throws Exception {
        String code = "new UiLabel(ui, \"family 👨‍👩‍👧‍👦, cafe\u0301, key 1\ufe0f\u20e3, 完整文字\")";
        Class<?> type = Class.forName("com.lzt841.ui.demo.ComponentGallery$CodeStrip");
        Constructor<?> constructor = type.getDeclaredConstructor(ComponentGallery.class, String.class); constructor.setAccessible(true);
        Actor strip = (Actor)constructor.newInstance(gallery, code);
        Method fit = type.getDeclaredMethod("fittedCode"); fit.setAccessible(true);
        int[] boundaries = UiTextBoundary.boundaries(code);
        for (int width = 66; width <= 360; width += 7) {
            strip.setSize(width, 39); String visible = (String)fit.invoke(strip);
            check(ui.fonts().monoWidth(null, visible, 10) <= Math.max(0, width - 65) + .01f, "Code caption stays within its available width " + width);
            String prefix = visible.endsWith("...") ? visible.substring(0, visible.length() - 3) : visible;
            boolean boundary = false; for (int at : boundaries) if (at == prefix.length()) boundary = true;
            check(code.startsWith(prefix) && boundary, "Code clipping preserves grapheme boundary " + width);
        }
        strip.setSize(250, 39); fit.invoke(strip);
        while (ui.fonts().pendingGlyphCount() > 0 || ui.fonts().pendingPageCount() > 0) ui.updateFonts();
        fit.invoke(strip);
        long fitted = number(gallery, "codeFitBuildCount");
        stage.getBatch().begin();
        try { for (int i = 0; i < 120; i++) strip.draw(stage.getBatch(), 1); }
        finally { stage.getBatch().end(); }
        check(fitted == number(gallery, "codeFitBuildCount"), "Stable CodeStrip drawing reuses its own fitted caption for 120 draws");
        strip.setWidth(260); fit.invoke(strip);
        check(fitted + 1 == number(gallery, "codeFitBuildCount"), "Code caption recomputes once after width changes");
        ui.fonts().setScaleMultiplier(1.2f); fit.invoke(strip);
        check(fitted + 2 == number(gallery, "codeFitBuildCount"), "Code caption recomputes after typography changes");
    }
    private void filter(String query) {
        UiTextField search = gallery.findActor("global-search");
        if (search == null) throw new AssertionError("Missing gallery search"); search.setText(query);
    }
    private void settle() {
        long builds = -1; int stable = 0;
        for (int i = 0; i < 500; i++) {
            frame(); long current = number(gallery, "previewBuildCount");
            stable = current == builds && ui.fonts().pendingGlyphCount() == 0 && ui.fonts().pendingPageCount() == 0 ? stable + 1 : 0;
            builds = current; if (stable >= 12) return;
        }
        throw new AssertionError("Gallery did not settle");
    }
    private void frames(int count) { for (int i = 0; i < count; i++) frame(); }
    private void frame() { ui.updateFonts(); ScreenUtils.clear(ui.theme().background); stage.act(1f / 60); stage.draw(); }
    private Object cardFor(Actor actor) {
        Actor current = actor;
        while (current != null && !current.getClass().getSimpleName().equals("PreviewSlot")) current = current.getParent();
        return current == null ? null : current.getParent();
    }
    private static Object value(Object owner, String name) {
        try { Field field = owner.getClass().getDeclaredField(name); field.setAccessible(true); return field.get(owner); }
        catch (ReflectiveOperationException failure) { throw new IllegalStateException(failure); }
    }
    private static long number(Object owner, String name) { return ((Number)value(owner, name)).longValue(); }
    private void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); report.append("PASS ").append(message).append('\n'); }
    private void capture(String name) {
        Pixmap image = ScreenUtils.getFrameBufferPixmap(stage.getViewport().getScreenX(), stage.getViewport().getScreenY(),
            stage.getViewport().getScreenWidth(), stage.getViewport().getScreenHeight());
        try { PixmapIO.writePNG(output.child(name), image, -1, true); } finally { image.dispose(); }
    }
    private static void restore(String key, String value) { if (value == null) System.clearProperty(key); else System.setProperty(key, value); }
    private static final class CapturingInput implements UiTextInputAdapter {
        Session session;
        @Override public void open(Session value) { session = value; }
        @Override public boolean isOpenFor(Object owner) { return session != null && session.getOwner() == owner; }
        @Override public boolean supportsCancellation() { return false; }
        @Override public void close(boolean sendReturn) { session = null; }
    }
}
