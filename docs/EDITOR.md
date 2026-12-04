# Code editor integration

`ui-editor` wraps the actual `com.github.Lzt841:gdx-code-editor:v1.5.2`
artifact. It does not substitute a text area or a mock editor. The upstream
artifact and source artifact were downloaded from JitPack and their public API
was inspected before implementing the adapter. Its published POM declares
Apache License 2.0 and libGDX 1.14.0.

```java
UiCodeEditor editor = new UiCodeEditor(ui);
editor.setFileName("Main.java");
editor.setText("class Main {\n    int answer = 42;\n}\n");
editor.setLanguageJava();
root.add(editor).grow();

// Full upstream API remains available:
editor.getEditor().setReadOnly(true);
editor.getEditor().setRainbowBracketsEnabled(true);
editor.getEditor().setCursorPosition(1, 4);
editor.onSave(() -> {
    // Persist editor.getText() using the application's storage service.
    editor.markSaved(); // Only after a successful write.
});
```

The adapter includes a file header, caret position and language status, live
theme changes, undo/redo controls, word wrap and a custom find/replace panel.
Ctrl/Cmd+F opens find and Ctrl/Cmd+H opens the same panel with replacement
controls. Enter finds the next result. Escape closes find and returns focus to
the document. Tab/Shift+Tab indent/dedent inside the document; Ctrl/Cmd+Tab
returns to application focus traversal. The find panel uses GdxUI controls.
Hovering the code surface uses the text caret cursor, and wheel events are
routed to the document before an enclosing scrolling layout.
Case sensitivity, whole-word matching and regular-expression matching can each
be toggled from the find bar; the match count remains visible in the editor
status bar. On narrower layouts those toggles are available through the public
search methods on `getEditor()`.
The replacement input and its actions have independent row geometry. Below
360 logical pixels, the replacement actions move to a third row; they do not
overlap the editable field. Disabling or hiding the host cancels an active
document gesture. While disabled, wheel and drag input can pass through to an
enclosing `UiScrollPane` without moving the editor document. Nested panes pass
only movement that the nearer pane cannot consume.
Ctrl/Cmd+S calls an application-provided `onSave` handler. `setDisabled(true)`
disables document editing and the host's action controls; read-only mode keeps
selection, copy, search and navigation available.

Java, Kotlin, JavaScript, Python, JSON, XML and plain text can be selected through
`setLanguage(UiCodeEditor.Language)`. Python selects its indentation structure
provider; other modes use the upstream brace structure provider.

The host owns a separate font data/cache which shares the UiContext font atlas,
and one upstream style-generated texture. Call `editor.dispose()` before
`ui.dispose()`. Changing theme releases the previous style texture and leaves
the document, caret and undo history intact.

The reusable `ui` module has no editor dependency. Apps that need code editing
depend on `ui-editor`; apps that only need normal controls depend on `ui`.
Resolving the optional module requires access to JitPack. No upstream source or
binary is vendored into the deliverable.

The adapter supplies `com.lzt841.gdxui.editor.GdxUiEditor` and
`com.lzt841.GdxCodeEditor` GWT descriptors because the upstream sources artifact
does not include its own descriptor. Web applications must include the upstream
`v1.5.2:sources` artifact and the `ui` / `ui-editor` source directories in the GWT
compiler input. Platform validation is reported in the main project README.

The editor uses libGDX's platform input facilities. Full desktop inline IME
composition and operating-system accessibility semantics require backend
integration. Install the optional incremental FreeType font provider before
creating the context, as the desktop launcher does, to generate CJK glyphs
from actual document text. The core-only bundled bitmap fallback has a limited
repertoire. See the project README for the Windows caret adapter and remaining
platform IME scope. The component lifecycle fixture in
`tools/component-lifecycle-qa.gradle` captures disabled nested scrolling,
cancellation and the actual find/replace actor bounds in both themes.

Touch editing now uses the same `UiTextHandleStyle` and `UiRenderer.textHandle`
as text fields and text areas: 18/20 logical-unit waterdrops with a 48-unit hit
diameter. Handles and actions live in a Stage layer, while exact actor clipping
contains upstream text/selection rendering. Capture routing claims shared
handles immediately even if selection was set in the same frame, preventing
invisible upstream handles from taking the gesture. Release opens the floating
action bar without moving keyboard focus or dismissing a containing dialog.
The magnifier redraws the text instead of reading the framebuffer every frame.
Its current-line rendering does not reproduce syntax token colors.

`tools/editor-touch-selection-qa.gradle` captures the real upstream document and
GL framebuffer at 390×844 and 320×640 in both themes, including crossing,
large fonts, offscreen endpoints, nested edge selection and dialog copy.
The editor's upstream ordinary-pan inertia estimator remains in use; shared
`UiScrollPane` direct tracking and history-based fling apply to the host panes.
