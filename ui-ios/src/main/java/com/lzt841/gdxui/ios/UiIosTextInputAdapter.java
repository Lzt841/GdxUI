package com.lzt841.gdxui.ios;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.backends.iosrobovm.IOSApplication;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiTextInputAdapter;
import org.robovm.apple.coregraphics.CGPoint;
import org.robovm.apple.coregraphics.CGRect;
import org.robovm.apple.foundation.Foundation;
import org.robovm.apple.foundation.NSNotification;
import org.robovm.apple.foundation.NSNotificationCenter;
import org.robovm.apple.foundation.NSObject;
import org.robovm.apple.foundation.NSOperationQueue;
import org.robovm.apple.foundation.NSRange;
import org.robovm.apple.foundation.NSThread;
import org.robovm.apple.foundation.NSValue;
import org.robovm.apple.uikit.*;
import org.robovm.objc.Selector;

/**
 * UIKit input bridge for custom GdxUI text controls. A transparent, non-hit-test
 * UITextView owns native marked text, keyboard switching and hardware editing;
 * GdxUI keeps rendering text, selection, handles and menus. All Session access
 * happens on libGDX's render thread and UIKit access stays on the main thread.
 *
 * <p>Call {@link #updateWindow()} once from the application's render method to
 * follow theme and surface-size changes. Construct after libGDX initialization
 * and install with {@link UiContext#setTextInputAdapter(UiTextInputAdapter)}.</p>
 */
public final class UiIosTextInputAdapter implements UiTextInputAdapter {
    private final IOSApplication application;
    private final UiContext ui;
    private volatile Binding active;
    private volatile boolean disposed;
    private volatile int screenWidth, screenHeight;
    private boolean requestedDark;
    private boolean windowRequested;
    private UIView surface;
    private NativeHost host;
    private NativeEditor editor;
    private UITextViewDelegateAdapter editorDelegate;
    private Binding editorBinding;
    private boolean syncing, publishQueued;
    private long publicationGeneration;
    private NSObject keyboardFrameObserver, keyboardHideObserver;
    private CGRect keyboardFrame;
    private int lastLeft = -1, lastTop = -1, lastRight = -1, lastBottom = -1, lastKeyboard = -1;

    public UiIosTextInputAdapter(IOSApplication application, UiContext ui) {
        if (application == null || ui == null) throw new IllegalArgumentException("Application and context are required");
        this.application = application;
        this.ui = ui;
        updateWindow();
    }

    /** Updates status bar/keyboard appearance and device safe areas without a frame-by-frame UIKit queue. */
    public void updateWindow() {
        if (disposed || Gdx.graphics == null) return;
        int width = Gdx.graphics.getWidth(), height = Gdx.graphics.getHeight();
        final boolean dark = ui.theme().dark;
        if (windowRequested && width == screenWidth && height == screenHeight && dark == requestedDark) return;
        windowRequested = true; screenWidth = width; screenHeight = height; requestedDark = dark;
        onMain(() -> {
            if (disposed) return;
            ensureHost();
            UIApplication.getSharedApplication().setStatusBarStyle(dark ? UIStatusBarStyle.LightContent
                : Foundation.getMajorSystemVersion() >= 13 ? UIStatusBarStyle.DarkContent : UIStatusBarStyle.Default);
            if (editor != null) editor.setKeyboardAppearance(dark ? UIKeyboardAppearance.Dark : UIKeyboardAppearance.Light);
            publishInsets();
        });
    }

    @Override public void open(Session session) {
        if (session == null || disposed) return;
        if (active != null) close(false);
        final Binding binding = new Binding(session);
        final Model model = new Model(binding, 0);
        active = binding;
        onMain(() -> {
            if (!current(binding)) return;
            ensureEditor();
            publicationGeneration++;
            publishQueued = false;
            editorBinding = binding;
            applyModel(binding, model, true);
            binding.lastNative = nativeValue();
            editor.becomeFirstResponder();
        });
        updateCaret(binding.owner, session.getCaretBounds());
    }

    @Override public boolean isOpenFor(Object owner) {
        Binding binding = active;
        return !disposed && binding != null && binding.owner == owner;
    }

    @Override public boolean supportsCancellation() { return false; }

    @Override public void updateConfiguration(Object owner) {
        final Binding binding = active;
        if (binding == null || binding.owner != owner || disposed) return;
        final Model model = new Model(binding, binding.appliedRevision);
        onMain(() -> {
            if (!current(binding) || editorBinding != binding) return;
            applyModel(binding, model, true);
            queuePublish();
        });
    }

    @Override public void showKeyboard(Object owner) {
        final Binding binding = active;
        if (binding == null || binding.owner != owner) return;
        onMain(() -> { if (current(binding) && editorBinding == binding) editor.becomeFirstResponder(); });
    }

    @Override public void updateCaret(Object owner, Rectangle bounds) {
        updateWindow();
        final Binding binding = active;
        if (binding == null || binding.owner != owner || disposed) return;
        final Model model = binding.applying ? null : new Model(binding, binding.appliedRevision);
        final Caret caret = screenCaret(owner, bounds);
        if (model != null && model.same(binding.lastModel) && Caret.same(caret, binding.lastCaret)) return;
        binding.lastModel = model; binding.lastCaret = caret;
        onMain(() -> {
            if (!current(binding) || editorBinding != binding) return;
            if (model != null) applyModel(binding, model, false);
            if (caret == null) return;
            CGRect frame = surface.getBounds();
            double scaleX = frame.getWidth() / Math.max(1, caret.width);
            double scaleY = frame.getHeight() / Math.max(1, caret.height);
            CGRect next = new CGRect(caret.left * scaleX, caret.top * scaleY,
                Math.max(1, (caret.right - caret.left) * scaleX), Math.max(1, (caret.bottom - caret.top) * scaleY));
            if (editor.caretRect.equalsTo(next)) return;
            UITextInputDelegate delegate = editor.getInputDelegate();
            if (delegate != null) delegate.selectionWillChange(editor);
            editor.caretRect = next;
            if (delegate != null) delegate.selectionDidChange(editor);
        });
    }

    @Override public void close(boolean sendReturn) {
        final Binding binding = active;
        if (binding == null) return;
        active = null;
        onMain(() -> {
            if (editorBinding != binding) return;
            NativeValue value = nativeValue();
            publicationGeneration++;
            publishQueued = false;
            editorBinding = null;
            application.postRunnable(() -> {
                binding.session.updateComposition(value.text, value.caret, value.anchor, -1, -1);
                if (sendReturn) binding.session.submit();
                binding.session.closed();
            });
            if (active == null) {
                editor.resignFirstResponder();
                syncing = true;
                try { editor.setText(""); } finally { syncing = false; }
            }
        });
    }

    @Override public void dispose() {
        close(false);
        disposed = true;
        onMain(() -> {
            NSNotificationCenter center = NSNotificationCenter.getDefaultCenter();
            if (keyboardFrameObserver != null) center.removeObserver(keyboardFrameObserver);
            if (keyboardHideObserver != null) center.removeObserver(keyboardHideObserver);
            keyboardFrameObserver = keyboardHideObserver = null;
            if (editor != null) { editor.setDelegate(null); editor.resignFirstResponder(); }
            if (host != null) host.removeFromSuperview();
            editor = null; editorDelegate = null; host = null; surface = null; editorBinding = null;
        });
    }

    /** The native input buffer. It paints no UI and receives no pointer hit tests. */
    public UITextView getInputView() { return editor; }

    private boolean current(Binding binding) { return !disposed && active == binding; }

    private static void onMain(Runnable action) {
        if (NSThread.isCurrentThreadMainThread()) action.run();
        else NSOperationQueue.getMainQueue().addOperation(action);
    }

    private void ensureHost() {
        if (host != null) return;
        surface = application.getUIViewController().getView();
        host = new NativeHost();
        host.setFrame(surface.getBounds());
        host.setAutoresizingMask(UIViewAutoresizing.FlexibleWidth.set(UIViewAutoresizing.FlexibleHeight));
        host.setOpaque(false); host.setBackgroundColor(UIColor.clear()); host.setAlpha(0);
        // The intermediate view also prevents libGDX's default keyboard handler
        // from repositioning this input buffer as a visible native text field.
        surface.addSubview(host);
        NSNotificationCenter center = NSNotificationCenter.getDefaultCenter();
        keyboardFrameObserver = center.addObserver(UIWindow.KeyboardWillChangeFrameNotification(), null,
            NSOperationQueue.getMainQueue(), this::keyboardChanged);
        keyboardHideObserver = center.addObserver(UIWindow.KeyboardWillHideNotification(), null,
            NSOperationQueue.getMainQueue(), notification -> { keyboardFrame = null; publishInsets(); });
    }

    private void ensureEditor() {
        ensureHost();
        if (editor != null) return;
        editor = new NativeEditor();
        editor.setFrame(host.getBounds());
        editor.setAutoresizingMask(UIViewAutoresizing.FlexibleWidth.set(UIViewAutoresizing.FlexibleHeight));
        editor.setBackgroundColor(UIColor.clear()); editor.setTextColor(UIColor.clear()); editor.setTintColor(UIColor.clear());
        editor.setOpaque(false); editor.setScrollEnabled(false); editor.setBounces(false);
        editor.setTextContainerInset(UIEdgeInsets.Zero()); editor.getTextContainer().setLineFragmentPadding(0);
        editor.setKeyboardAppearance(requestedDark ? UIKeyboardAppearance.Dark : UIKeyboardAppearance.Light);
        editorDelegate = new UITextViewDelegateAdapter() {
            @Override public boolean shouldChangeCharacters(UITextView view, NSRange range, String text) {
                Binding binding = editorBinding;
                if (binding == null || !current(binding)) return false;
                if (!binding.multiline && "\n".equals(text) && view.getMarkedTextRange() == null) {
                    publishNative(true); return false;
                }
                return true;
            }
            @Override public void didChange(UITextView view) { queuePublish(); }
            @Override public void didChangeSelection(UITextView view) { queuePublish(); }
            @Override public void didEndEditing(UITextView view) {
                Binding binding = editorBinding;
                if (binding == null || !current(binding)) return;
                publishNative(false);
                application.postRunnable(() -> { if (current(binding)) close(false); });
            }
        };
        editor.setDelegate(editorDelegate);
        host.addSubview(editor);
    }

    private void keyboardChanged(NSNotification notification) {
        if (disposed || notification.getUserInfo() == null) return;
        NSObject value = notification.getUserInfo().get(UIKeyboardAnimation.Keys.FrameEnd());
        if (value instanceof NSValue) keyboardFrame = ((NSValue)value).rectValue();
        publishInsets();
    }

    private void publishInsets() {
        if (disposed || surface == null || screenWidth <= 0 || screenHeight <= 0) return;
        CGRect bounds = surface.getBounds();
        if (bounds.getWidth() <= 0 || bounds.getHeight() <= 0) return;
        UIEdgeInsets safe = surface.getSafeAreaInsets();
        double scaleX = screenWidth / bounds.getWidth(), scaleY = screenHeight / bounds.getHeight();
        final int left = (int)Math.ceil(safe.getLeft() * scaleX), top = (int)Math.ceil(safe.getTop() * scaleY);
        final int right = (int)Math.ceil(safe.getRight() * scaleX), bottom = (int)Math.ceil(safe.getBottom() * scaleY);
        int obscured = 0;
        if (keyboardFrame != null) {
            CGRect local = surface.convertRectFromCoordinateSpace(keyboardFrame, UIScreen.getMainScreen().getCoordinateSpace());
            // A floating iPad keyboard does not obscure the entire bottom of the
            // surface. Do not turn its full height into a fictitious bottom inset.
            if (local.getMaxY() >= bounds.getMaxY() - 1 && local.getWidth() >= bounds.getWidth() * .7)
                obscured = (int)Math.ceil(Math.max(0, bounds.getMaxY() - Math.max(bounds.getMinY(), local.getMinY())) * scaleY);
        }
        final int keyboard = Math.max(0, Math.min(screenHeight, obscured));
        if (left == lastLeft && top == lastTop && right == lastRight && bottom == lastBottom && keyboard == lastKeyboard) return;
        lastLeft = left; lastTop = top; lastRight = right; lastBottom = bottom; lastKeyboard = keyboard;
        application.postRunnable(() -> { if (!disposed) ui.setWindowInsets(left, top, right, bottom, keyboard); });
    }

    private void applyModel(Binding binding, Model model, boolean configure) {
        if (!configure && (model.revision != binding.nativeRevision || publishQueued)) return;
        syncing = true;
        try {
            if (configure) {
                NSRange selected = editor.getSelectedRange();
                UIKeyboardType keyboard = keyboardType(model.type);
                boolean changed = !binding.configured || editor.getKeyboardType() != keyboard || editor.isSecureTextEntry() != model.password
                    || binding.autocorrect != model.autocorrect || binding.multiline != model.multiline;
                if (changed) {
                    if (editor.getKeyboardType() != keyboard) editor.setKeyboardType(keyboard);
                    // Revealing a password affects only GdxUI's rendering.
                    // Native secure input remains enabled for keyboard privacy.
                    if (editor.isSecureTextEntry() != model.password) editor.setSecureTextEntry(model.password);
                    editor.setAutocorrectionType(model.autocorrect && !model.password ? UITextAutocorrectionType.Yes : UITextAutocorrectionType.No);
                    editor.setSpellCheckingType(model.autocorrect && !model.password ? UITextSpellCheckingType.Yes : UITextSpellCheckingType.No);
                    editor.setAutocapitalizationType(model.password || model.type == Input.OnscreenKeyboardType.Email
                        || model.type == Input.OnscreenKeyboardType.URI ? UITextAutocapitalizationType.None : UITextAutocapitalizationType.Sentences);
                    editor.setSmartQuotesType(model.password ? UITextSmartQuotesType.No : UITextSmartQuotesType.Default);
                    editor.setSmartDashesType(model.password ? UITextSmartDashesType.No : UITextSmartDashesType.Default);
                    editor.setReturnKeyType(model.multiline ? UIReturnKeyType.Default : UIReturnKeyType.Done);
                    editor.setTextContentType(model.password ? UITextContentType.Password
                        : model.type == Input.OnscreenKeyboardType.Email ? UITextContentType.EmailAddress : null);
                }
                binding.configured = true;
                binding.password = model.password; binding.autocorrect = model.autocorrect; binding.multiline = model.multiline;
                if (model.revision != binding.nativeRevision || publishQueued) editor.setSelectedRange(selected);
                if (changed && editor.isFirstResponder()) editor.reloadInputViews();
            }
            if (model.revision != binding.nativeRevision || publishQueued) return;
            if (!model.text.equals(editor.getText())) editor.setText(model.text);
            int length = model.text.length(), caret = clamp(model.caret, length), anchor = clamp(model.anchor, length);
            NSRange selection = editor.getSelectedRange();
            int start = Math.min(caret, anchor), count = Math.abs(caret - anchor);
            if (selection.getLocation() != start || selection.getLength() != count) editor.setSelectedRange(new NSRange(start, count));
            editor.setSelectionAffinity(caret < anchor ? UITextStorageDirection.Backward : UITextStorageDirection.Forward);
            // A filter may reject/rewrite an IME edit. Compare the next edit
            // against the accepted native buffer, not the rejected proposal.
            binding.lastNative = nativeValue();
        } finally { syncing = false; }
    }

    private void queuePublish() {
        if (syncing || editorBinding == null || publishQueued) return;
        final Binding binding = editorBinding;
        final long publication = ++publicationGeneration;
        publishQueued = true;
        NSOperationQueue.getMainQueue().addOperation(() -> {
            if (publication != publicationGeneration) return;
            publishQueued = false;
            if (current(binding) && editorBinding == binding && editor != null) publishNative(false);
        });
    }

    private NativeValue nativeValue() {
        String text = editor.getText();
        if (text == null) text = "";
        NSRange range = editor.getSelectedRange();
        int start = clamp((int)range.getLocation(), text.length()), end = clamp((int)range.getMaxRange(), text.length());
        boolean backwards = editor.getSelectionAffinity() == UITextStorageDirection.Backward;
        UITextRange marked = editor.getMarkedTextRange();
        int composingStart = -1, composingEnd = -1;
        if (marked != null) {
            UITextPosition beginning = editor.getBeginningOfDocument();
            composingStart = clamp((int)editor.getOffset(beginning, marked.getStart()), text.length());
            composingEnd = clamp((int)editor.getOffset(beginning, marked.getEnd()), text.length());
        }
        return new NativeValue(text, backwards ? start : end, backwards ? end : start, composingStart, composingEnd);
    }

    private void publishNative(boolean submit) {
        final Binding binding = editorBinding;
        if (syncing || binding == null || !current(binding)) return;
        final NativeValue value = nativeValue();
        if (!submit && value.same(binding.lastNative)) return;
        binding.lastNative = value;
        final long revision = ++binding.nativeRevision;
        application.postRunnable(() -> {
            if (!current(binding)) return;
            binding.applying = true;
            try { binding.session.updateComposition(value.text, value.caret, value.anchor, value.composingStart, value.composingEnd); }
            finally { binding.applying = false; binding.appliedRevision = revision; }
            final Model accepted = new Model(binding, revision);
            if (submit) { binding.session.submit(); return; }
            onMain(() -> {
                if (!current(binding) || editorBinding != binding || binding.nativeRevision != revision) return;
                applyModel(binding, accepted, false);
            });
        });
    }

    private static int clamp(int value, int length) { return Math.max(0, Math.min(length, value)); }

    private static UIKeyboardType keyboardType(Input.OnscreenKeyboardType type) {
        if (type == Input.OnscreenKeyboardType.NumberPad) return UIKeyboardType.NumberPad;
        if (type == Input.OnscreenKeyboardType.PhonePad) return UIKeyboardType.PhonePad;
        if (type == Input.OnscreenKeyboardType.Email) return UIKeyboardType.EmailAddress;
        if (type == Input.OnscreenKeyboardType.URI) return UIKeyboardType.URL;
        return UIKeyboardType.Default;
    }

    private static Caret screenCaret(Object owner, Rectangle bounds) {
        if (!(owner instanceof Actor) || bounds == null || Gdx.graphics == null) return null;
        Stage stage = ((Actor)owner).getStage();
        if (stage == null) return null;
        Vector2 top = stage.stageToScreenCoordinates(new Vector2(bounds.x, bounds.y + bounds.height));
        Vector2 bottom = stage.stageToScreenCoordinates(new Vector2(bounds.x + bounds.width, bounds.y));
        return new Caret(top.x, top.y, bottom.x, bottom.y, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
    }

    private final class NativeHost extends UIView {
        @Override public UIView hitTest(CGPoint point, UIEvent event) { return null; }
        @Override public void layoutSubviews() { super.layoutSubviews(); publishInsets(); }
        @Override public void safeAreaInsetsDidChange() { super.safeAreaInsetsDidChange(); publishInsets(); }
    }

    private final class NativeEditor extends UITextView {
        CGRect caretRect = new CGRect(0, 0, 1, 18);
        @Override public UIView hitTest(CGPoint point, UIEvent event) { return null; }
        @Override public boolean canBecomeFirstResponder() { return true; }
        @Override public CGRect getCaretRect(UITextPosition position) { return caretRect; }
        @Override public CGRect getFirstRect(UITextRange range) { return caretRect; }
        @Override public void setMarkedText(String text, NSRange selectedRange) {
            super.setMarkedText(text, selectedRange); queuePublish();
        }
        @Override public void unmarkText() { super.unmarkText(); queuePublish(); }
        @Override public boolean canPerformAction(Selector action, NSObject sender) {
            if (editorBinding != null && editorBinding.password
                && ("copy:".equals(action.getName()) || "cut:".equals(action.getName()))) return false;
            return super.canPerformAction(action, sender);
        }
        @Override public void copy(NSObject sender) { if (editorBinding == null || !editorBinding.password) super.copy(sender); }
        @Override public void cut(NSObject sender) { if (editorBinding == null || !editorBinding.password) super.cut(sender); }
    }

    private static final class Binding {
        final Session session;
        final Object owner;
        volatile long nativeRevision, appliedRevision;
        boolean applying, password, autocorrect, multiline, configured;
        Model lastModel;
        Caret lastCaret;
        NativeValue lastNative;
        Binding(Session session) { this.session = session; owner = session.getOwner(); }
    }

    private static final class Model {
        final String text;
        final int caret, anchor;
        final long revision;
        final boolean password, autocorrect, multiline;
        final Input.OnscreenKeyboardType type;
        Model(Binding binding, long revision) {
            Session session = binding.session;
            this.revision = revision; text = session.getText();
            caret = session.getCaretPosition(); anchor = session.getSelectionAnchor();
            password = session.isPassword(); autocorrect = session.isAutocorrectEnabled();
            multiline = session.isMultiline(); type = session.getKeyboardType();
        }
        boolean same(Model other) { return other != null && text.equals(other.text) && caret == other.caret && anchor == other.anchor && revision == other.revision; }
    }

    private static final class NativeValue {
        final String text;
        final int caret, anchor, composingStart, composingEnd;
        NativeValue(String text, int caret, int anchor, int start, int end) {
            this.text = text; this.caret = caret; this.anchor = anchor; composingStart = start; composingEnd = end;
        }
        boolean same(NativeValue other) { return other != null && text.equals(other.text) && caret == other.caret && anchor == other.anchor && composingStart == other.composingStart && composingEnd == other.composingEnd; }
    }

    private static final class Caret {
        final float left, top, right, bottom;
        final int width, height;
        Caret(float left, float top, float right, float bottom, int width, int height) {
            this.left = left; this.top = top; this.right = right; this.bottom = bottom; this.width = width; this.height = height;
        }
        static boolean same(Caret a, Caret b) { return a == b || a != null && b != null && a.left == b.left && a.top == b.top && a.right == b.right && a.bottom == b.bottom && a.width == b.width && a.height == b.height; }
    }
}
