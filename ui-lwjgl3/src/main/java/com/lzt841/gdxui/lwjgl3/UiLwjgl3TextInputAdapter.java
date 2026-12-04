package com.lzt841.gdxui.lwjgl3;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Graphics;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.lzt841.gdxui.GdxTextInputAdapter;
import org.lwjgl.glfw.GLFWNativeWin32;
import org.lwjgl.system.JNI;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.Platform;
import org.lwjgl.system.SharedLibrary;
import org.lwjgl.system.windows.WindowsLibrary;

import java.nio.ByteBuffer;

/**
 * Desktop text bridge. On Windows, reports the focused editor's insertion point
 * to the window's IMM input context, so compatible IMEs can anchor composition
 * and candidate windows to the caret. Text continues through GLFW's char input.
 * Other operating systems retain the portable input dialog implementation.
 *
 * <p>Install one adapter per window/context. Modern TSF IMEs may choose their own
 * placement; this bridge does not expose marked-text composition to Scene2D.</p>
 */
public final class UiLwjgl3TextInputAdapter extends GdxTextInputAdapter {
    private final Vector2 top = new Vector2(), bottom = new Vector2();
    private boolean lastPlacementSucceeded;

    /** Whether this runtime can call Windows' IMM caret-placement functions. */
    public boolean isCaretPlacementAvailable() { return NativeBindings.INSTANCE != null; }

    /** Result of the most recent candidate-window placement request. */
    public boolean wasLastPlacementSuccessful() { return lastPlacementSucceeded; }

    @Override public void updateCaret(Object owner, Rectangle caretBounds) {
        if (!(owner instanceof Actor) || caretBounds == null || !(Gdx.graphics instanceof Lwjgl3Graphics)) return;
        NativeBindings bindings = NativeBindings.INSTANCE;
        if (bindings == null) return;
        Actor actor = (Actor) owner;
        Stage stage = actor.getStage();
        if (stage == null) return;
        Actor focus = stage.getKeyboardFocus();
        if (focus == null || focus != actor && !focus.isDescendantOf(actor)) return;
        long glfwWindow = ((Lwjgl3Graphics) Gdx.graphics).getWindow().getWindowHandle();
        long hwnd = GLFWNativeWin32.glfwGetWin32Window(glfwWindow);
        long inputContext = JNI.callPP(hwnd, bindings.getContext);
        if (inputContext == 0L) { lastPlacementSucceeded = false; return; }
        // stageToScreenCoordinates returns top-left client coordinates, matching
        // the units used by GLFW mouse input and IMM's POINT/RECT structures.
        stage.stageToScreenCoordinates(top.set(caretBounds.x, caretBounds.y + caretBounds.height));
        stage.stageToScreenCoordinates(bottom.set(caretBounds.x + caretBounds.width, caretBounds.y));
        int left = Math.round(top.x), upper = Math.round(top.y);
        int right = Math.max(left + 1, Math.round(bottom.x)), lower = Math.max(upper + 1, Math.round(bottom.y));
        try (MemoryStack stack = MemoryStack.stackPush()) {
            // CANDIDATEFORM: index, style, current position, exclusion rectangle.
            ByteBuffer candidate = stack.calloc(32);
            candidate.putInt(0, 0).putInt(4, 0x0080); // CFS_EXCLUDE
            candidate.putInt(8, left).putInt(12, lower + 2);
            candidate.putInt(16, left).putInt(20, upper).putInt(24, right).putInt(28, lower + 2);
            lastPlacementSucceeded = JNI.callPPI(inputContext, org.lwjgl.system.MemoryUtil.memAddress(candidate), bindings.setCandidate) != 0;
            // COMPOSITIONFORM: CFS_POINT and the top of the insertion line.
            ByteBuffer composition = stack.calloc(28);
            composition.putInt(0, 0x0002).putInt(4, left).putInt(8, upper);
            JNI.callPPI(inputContext, org.lwjgl.system.MemoryUtil.memAddress(composition), bindings.setComposition);
        } finally {
            JNI.callPPI(hwnd, inputContext, bindings.releaseContext);
        }
    }

    /** Process-lifetime system library, shared across all independently owned windows. */
    private static final class NativeBindings {
        static final NativeBindings INSTANCE = load();
        final SharedLibrary library;
        final long getContext, releaseContext, setCandidate, setComposition;
        NativeBindings() {
            library = new WindowsLibrary("imm32.dll");
            getContext = library.getFunctionAddress("ImmGetContext");
            releaseContext = library.getFunctionAddress("ImmReleaseContext");
            setCandidate = library.getFunctionAddress("ImmSetCandidateWindow");
            setComposition = library.getFunctionAddress("ImmSetCompositionWindow");
            if (getContext == 0 || releaseContext == 0 || setCandidate == 0 || setComposition == 0) {
                library.free();
                throw new IllegalStateException("IMM placement functions unavailable");
            }
        }
        private static NativeBindings load() {
            if (Platform.get() != Platform.WINDOWS) return null;
            try { return new NativeBindings(); }
            catch (UnsatisfiedLinkError unavailable) { return null; }
            catch (IllegalStateException unavailable) { return null; }
        }
    }
}
