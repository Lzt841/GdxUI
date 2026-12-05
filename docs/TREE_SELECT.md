# Tree select

`UiTreeSelect` combines the standard `UiButton` surface with the existing virtualized `UiTreeView`. It chooses one stable string key from hierarchical application data. Tree navigation previews a row; **Confirm** or **Enter** commits the value. **Cancel**, **Escape**, and clicking outside discard the preview.

## Basic use

```java
UiTreeSelect department = new UiTreeSelect(ui,
    new UiTreeSelect.Node("engineering", "Engineering",
        new UiTreeSelect.Node("platform", "Platform"),
        new UiTreeSelect.Node("applications", "Applications")),
    new UiTreeSelect.Node("design", "Design"))
    .placeholder("Choose a department")
    .popupSize(340, 380)
    .onChange(node -> {
        String key = node == null ? null : node.getKey();
        saveDepartment(key);
    });

department.setSelectedKey("platform");
String selectedKey = department.getSelectedKey();
String selectedLabel = department.getSelectedLabel();
```

Add the selector to an ordinary Scene2D layout. `open()` requires an attached, enabled, visible owner and non-empty data. `close()` is idempotent. The popup uses a `UiPanel`, two standard `UiButton` actions, the existing picker positioning helper, and the owned `UiTreeView`; it adds no second tree drawing or scrolling implementation.

## Data and identity

`Node` is immutable and defensively copies its children. A node has a non-empty `key`, a non-null `label`, an optional `UiIcon`, and children:

```java
UiTreeSelect.Node assets = new UiTreeSelect.Node("assets", "Assets", UiIcon.FOLDER,
    new UiTreeSelect.Node("images", "Images"),
    new UiTreeSelect.Node("fonts", "Fonts"));
```

Keys must be unique across the entire tree. Duplicate labels are allowed. Empty labels are accepted. Invalid data, duplicate keys, and depth beyond 128 levels fail before replacing the existing data.

`items(Node...)` replaces the data in one configuration operation, closing an open popup. It preserves the committed key when that key remains eligible, refreshes its displayed label, and retains expansion by matching key. A missing key becomes `null`. This configuration operation does **not** fire a value ChangeEvent or `onChange`; applications that replace data should read the resulting selection if the old key may disappear. Scroll resets when data changes. Returned model lists are unmodifiable.

## Leaves, branches, and validation

Leaves are selectable by default. Branch rows remain navigable and expandable, while their Confirm action is disabled. To permit committing a branch:

```java
department.allowBranchSelection(true);
department.setSelectedKey("engineering");
```

`setSelectedKey(null)` clears the value. An unknown key, or a branch while branch selection is disabled, throws `IllegalArgumentException`. It returns `false` if a native ChangeEvent cancels the change; `selectedKey(key)` provides a fluent alternative.

Both programmatic selection and user confirmation dispatch a normal, bubbling Scene2D `ChangeListener.ChangeEvent`. During that event the candidate key and caption are readable. Cancellation restores the previous key and caption, suppresses `onChange`, and leaves an open popup and its preview intact:

```java
department.addListener(new ChangeListener() {
    @Override public void changed(ChangeEvent event, Actor actor) {
        if (!canChoose(department.getSelectedKey())) event.cancel();
    }
});
```

Selecting the already committed key succeeds without another event. `onChange` runs only after acceptance and receives the immutable selected node, or `null` on clear. ChangeEvent listeners should cancel an invalid candidate rather than replacing data or recursively selecting another value during the event; those reentrant mutations are rejected. Accepted `onChange` callbacks may update application state normally.

Turning branch selection off while a branch is committed attempts a cancellable clear. If that clear is rejected, the previous value **and** branch-selection policy remain intact.

The tree also emits its own native ChangeEvents for the highlighted row. Those events identify the `UiTreeView` as their target; they are navigation events, not a committed selector-value event.

## Input, focus, and lifecycle

- Click/tap, Enter, Space, or Up/Down on the trigger opens the chooser.
- Up/Down and Home/End navigate the existing tree. Left/Right expand, collapse, and move between parents and children.
- Enter/Space on an eligible tree row confirms it. On a non-selectable branch it retains the existing expand/collapse behavior.
- Tab and Shift+Tab cycle through the tree, Cancel, and the enabled Confirm action. Tab stays inside the popup.
- The tree retains its existing touch-sized rows, disclosure targets, drag scrolling, scroll-wheel behavior, and mouse/touch interaction modes.
- Closing restores the previous valid keyboard and scroll focus. A newly focused actor is preserved rather than overwritten.
- Disabling, hiding, or detaching the trigger closes immediately. A hidden ancestor, moved/resized owner, resized stage, or focus moving outside the chooser closes it on the popup's next `act()`.
- Reopening retains tree expansion and its last scroll position. A newly assigned committed key expands its ancestors and is revealed.

`getTreeView()` exposes the **owned** view for expansion or interaction-mode configuration:

```java
department.getTreeView().interactionMode(UiTreeView.InteractionMode.TOUCH);
department.getTreeView().expandAll();
```

Do not reparent this view, replace its roots, or replace its `onSelect` handler; replace application data through `items(...)`. The selector owns those relationships. The popup is a transient picker, matching other picker widgets; it is not an entry in `UiOverlays`' dialog stack. Escape and outside clicks are handled by the picker itself.

## Localization and sizing

The default placeholder is `Select an item`. `placeholder(text)` supplies application text; `localize(key)` binds the empty-value placeholder to an existing catalog key. Selected labels always come from the data and are not translated implicitly. Cancel/Confirm use the existing `action.cancel` and `action.confirm` keys.

`popupSize(width, height)` requests a logical size; the picker clamps it to the stage with the shared positioning helper. The tree receives the remaining area above fixed footer actions and scrolls internally. Preferred trigger width measures only its current caption; a long offscreen label elsewhere in the tree cannot force the trigger wider. Use the surrounding layout's width constraints as with `UiButton`.

## Performance and boundaries

The selector builds its key index and `UiTreeView.Node` mapping only when data is supplied. It retains one mapped tree and at most one popup. There is no history of previous popups, unbounded per-open cache, or per-`act()` tree flattening. The existing tree performs visible-row drawing and internal viewport scrolling. Collapsed descendants do not become row actors.

Model/index memory is O(N) for N supplied nodes. Existing tree flattening/measurement runs on structural edits and expansion, not stable animation ticks. Ancestor expansion and selected-row reveal are on-demand operations when opening or assigning a value. The API is a single-select chooser over supplied data: it does not fetch remote children, perform asynchronous search, or implement checkbox multi-selection. Use a dedicated file browser for lazily loaded filesystem trees.

The JUnit suite covers key identity, atomic input validation, controlled changes and cancellation, leaf/branch policy, keyboard/touch confirmation, focus restoration, scroll restoration, owner lifecycle, and stable ticks over a 1000-row tree. Rendered popup appearance and platform-native input still require the desktop/mobile GL gallery checks appropriate to the target platform.
