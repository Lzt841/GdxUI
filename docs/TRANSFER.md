# Transfer lists

`UiTransfer` moves keyed items between an available list and a selected list. Both lists support checkbox-style multiple selection, optional Select all / Clear actions, keyboard navigation, and independent scrolling. The transfer actions are standard `UiButton` instances.

```java
UiTransfer transfer = new UiTransfer(ui)
    .items(
        new UiTransfer.Item("design", "Design"),
        new UiTransfer.Item("engineering", "Engineering"),
        new UiTransfer.Item("finance", "Finance").disabled(true))
    .targetKeys("engineering")
    .listHeight(220)
    .onChange(keys -> saveSelectedKeys(keys));
```

Item keys are nonempty, unique, case-sensitive strings. Labels may be duplicated. `Item` is immutable; `disabled(boolean)` returns another item. Replace items through `items(...)` or `setItems(Collection<Item>)` when labels or disabled states change.

Both columns always follow the original item collection's order. Clicking items in another order, moving a group, returning items, and passing target keys in reverse order do not reorder the source data. Identity and membership use keys, not labels.

## Membership and local selection

```java
transfer.select("design", true);
transfer.moveToTarget();

transfer.selectAll(UiTransfer.Side.TARGET, true);
transfer.moveToSource();

List<String> selectedMembership = transfer.getTargetKeys();
List<String> checkedRows = transfer.getSelectedKeys(UiTransfer.Side.SOURCE);
```

Checkboxes represent the rows to move in the next action. Being in the right column represents target membership. These are separate states. Accepted moves clear checks for the moved rows while retaining checks for unchanged rows.

`moveToTarget()`, `moveToSource()`, and `setTargetKeys(Collection<String>)` return whether membership changed and was accepted. They emit one native, cancellable Scene2D `ChangeEvent` on the transfer. A listener sees the proposed membership and partitioned lists; cancelling the event restores membership and checked rows. The `onChange` callback runs only after acceptance. A no-op or checkbox change does not emit a membership event.

```java
transfer.addListener(new ChangeListener() {
    @Override public void changed(ChangeEvent event, Actor actor) {
        if (transfer.getTargetKeys().size() > 5) event.cancel();
    }
});
```

Do not mutate membership, items, disabled state, or checkbox selection from the `ChangeEvent` handler. Reentrant mutations are rejected and restore the outer transaction. Use `onChange` for follow-up changes after acceptance.

`getItems()`, `getSourceItems()`, `getTargetItems()`, `getTargetKeys()`, and `getSelectedKeys(side)` return immutable snapshots. Previously returned snapshots stay valid after later updates. Unknown target keys and invalid item collections are rejected before applying changes.

Replacing the item collection retains surviving target keys and valid checked keys, removes missing keys, and unchecks newly disabled items. Dataset replacement itself does not emit a membership event. Programmatic `targetKeys(...)` / `setTargetKeys(...)` can initialize a disabled item in either column. User checkbox, Select all, and transfer actions always skip disabled items. `setDisabled(true)` blocks user selection and moving while allowing the lists to remain scrollable for viewing.

## Layout and input

Below the default 560-unit breakpoint, source and target columns stack vertically and the transfer buttons sit between them. Wider surfaces use two columns with a central button lane. `listHeight(height)` sets the preferred viewport height, and `breakpoint(width)` changes the transition width. Parents can assign a larger or smaller actual height using ordinary Scene2D layout.

```java
transfer.breakpoint(600).listHeight(180).showSelectionControls(false);
transfer.titles("Available users", "Assigned users");
```

Each list has a separate `UiScrollPane`, available through `getScrollPane(side)`. Press Up/Down, Page Up/Page Down, Home/End to navigate enabled rows; Space or Enter toggles the active row. Ctrl/Command+A checks eligible rows, Escape clears checks, and Tab remains available to Stage focus traversal. Pointer activation requires release on the same row and inside the visible list; parent scrolling can cancel a pending tap.

## Localization and button customization

The component's default captions are English. Bind the existing button and label widgets to the application's catalog:

```java
transfer.getTitleLabel(UiTransfer.Side.SOURCE).localize("transfer.source");
transfer.getTitleLabel(UiTransfer.Side.TARGET).localize("transfer.target");
transfer.getAddButton().localize("transfer.add");
transfer.getRemoveButton().localize("transfer.remove");
for (UiTransfer.Side side : UiTransfer.Side.values()) {
    transfer.getSelectAllButton(side).localize("transfer.selectAll");
    transfer.getClearSelectionButton(side).localize("transfer.clear");
}
transfer.localizeEmpty("transfer.empty");
```

Suggested messages:

| Key | English | Chinese |
| --- | --- | --- |
| `transfer.source` | Available | 可选项目 |
| `transfer.target` | Selected | 已选项目 |
| `transfer.add` | Add selected | 添加选中项 |
| `transfer.remove` | Remove selected | 移回选中项 |
| `transfer.selectAll` | Select all | 全选 |
| `transfer.clear` | Clear | 清空勾选 |
| `transfer.empty` | No items | 暂无项目 |

`emptyText(text)` sets a custom plain empty-state message. Button variants, icons, accessible names, and application callbacks can use the exposed `UiButton` APIs. Replacing an action button's click callback also replaces its transfer behavior; call `moveToTarget()` / `moveToSource()` explicitly from a replacement callback.

## Large datasets

The component keeps a constant number of Scene2D actors regardless of item count. List drawing computes visible row indices directly from the scroll offset, then draws that viewport plus one row of overscan on each edge. It does not create 2,000 row actors, traverse all items during `act()`, or allocate row strings on unchanged frames. Each column retains at most 128 fitted captions and refreshes them on data, width, or font-generation changes.

Membership/item replacement rebuilds partitions in O(n); Select all is O(n) when invoked. Ordinary selection updates and action availability do not scan the complete dataset. Item labels remain single-line and are fitted with a grapheme-safe ellipsis. The enclosing scroll pane clips both drawing and pointer interaction.

`getLastDrawnRowCount(side)` and `getCaptionLayoutCount()` are diagnostic counters for actual draw traversal and caption-fitting work. A viewport containing thousands of simultaneously visible rows still performs work proportional to those visible rows. Search, drag reordering, remote paging, and custom row actors are outside this component's scope.
