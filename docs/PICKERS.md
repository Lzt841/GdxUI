# Picker controls

`UiColorPicker`, `UiDateTimePicker` and `UiFilePicker` extend `UiButton` and use the shared flat theme. They have draft/confirm/cancel flows, keyboard navigation, mouse and touch targets, and bounded popups. Small viewports clip and scroll popup content while retaining full-sized controls. Hiding, disabling or detaching the owner closes its popup.

## Color and presets

```java
UiColorPicker color = new UiColorPicker(ui, Color.valueOf("7357E8FF"))
    .swatches(Color.valueOf("D54C7A66"), Color.valueOf("5B6CFFFF"))
    .onChange(value -> preview.setColor(value))
    .onPresetsChange(presets -> savePalette(presets));
```

The popup includes an HSV square, hue and alpha controls, an editable hexadecimal field, RGBA preview, and up to ten preset slots. Its confirmation actions remain at the bottom. Selecting or editing a color changes the draft; confirmation commits the value, while cancellation preserves the previously committed color. A preset restores all four channels, and selected-preset feedback compares alpha as well as RGB.

The small pencil action enters preset editing. Choose the draft color, select a slot to replace, and confirm the palette edit. Applications can configure named colors with `savePreset(name, color)`, restore `presets(Map<String, Color>)`, update `editPreset(index, color)`, and remove presets by index or name. `getValue()`, `getSwatches()` and `getNamedPresets()` return defensive color copies. `onPresetsChange` supplies a copied map for application persistence; it does not choose a storage format or write application settings automatically. ICC profiles and wide-gamut color management are outside this picker.

## Dates, times and ranges

```java
UiDateTimePicker dateTime = new UiDateTimePicker(ui)
    .mode(UiDateTimePicker.Mode.DATE_TIME)
    .precision(UiDateTimePicker.Precision.SECOND)
    .setValue(new UiDateTime(2026, 12, 4, 14, 35, 20));

UiDateTimePicker interval = new UiDateTimePicker(ui)
    .mode(UiDateTimePicker.Mode.DATE_TIME)
    .precision(UiDateTimePicker.Precision.SECOND)
    .rangeSelection(true)
    .selectionRange(start, end)
    .onRangeChange((from, to) -> saveInterval(from, to));
```

Modes are `DATE`, `TIME`, `DATE_TIME`, `MONTH` and `YEAR`. Range selection uses the same modes, with separately editable endpoints. `Precision.YEAR/MONTH/DAY/HOUR/MINUTE/SECOND` selects the smallest retained unit. Lower units are normalized at commit, and irrelevant editors are hidden. The hour/minute/second editors reuse `UiNumberField`, including direct numeric typing and the integrated left/right steppers. `minuteStep(1..60)` adjusts the minute editor. Confirmation applies both typed values and calendar selections; cancellation discards drafts.

`range(minimum, maximum)` defines allowed values; `selectionRange(start, end)` defines the selected interval. `firstDayOfWeek(0..6)` uses Monday=0 through Sunday=6. `UiDateTime` is an immutable Gregorian value with leap-year and weekday validation, and avoids `java.time` for the shared source set. It represents local date/time fields, without time-zone conversion or DST resolution.

## Files and directories

```java
UiFilePicker file = new UiFilePicker(ui, myFileSystem)
    .mode(UiFilePicker.Mode.OPEN_FILE)
    .extensions("svg", "md")
    .viewMode(UiFilePicker.ViewMode.GRID)
    .favorite(documentsPath)
    .onSelect(path -> loadDocument(path));
file.setValue(currentFilePath);
```

The browser supports `OPEN_FILE`, `SAVE_FILE` and `DIRECTORY`, `UiBreadcrumb` paths, locations/favorites, single-click directory navigation, a search filter, optional hidden files, and list/grid views. Reopening from a selected file navigates to its parent and marks that file. Grid Up/Down moves by the current column count; Left/Right moves by one item. Keyboard selection is revealed in the viewport and updates the filename in save mode. The search field accepts ordinary text editing and its shared context menu. Favorites are retained through libGDX Preferences when available and remain in memory when the backend cannot persist them.

File access comes from `UiFileSystemAdapter`: `roots()` supplies platform-appropriate common locations, `list(path)` supplies children, and `parent(path)` maps opaque paths. The default local adapter is useful for prototypes; applications targeting platform document providers or sandboxed storage should install their own adapter. The picker returns paths and leaves actual reads/writes, permissions and overwrite policy to the application.

## Verification

`tools/picker-input-experience-qa.gradle` checks real Stage keyboard and touch events at 900×800 and 390×844, including grid navigation, save-name synchronization, palette alpha and editing, and field/area selection handles. `tools/picker-buttons-qa.gradle` covers mode/precision, confirmation footers, clipped actions and live font scaling in smaller viewports. `tools/touch-interaction-qa.gradle` covers 240×240 and 320×480 popups. All use actual GL framebuffer captures. The new input and component audit is recorded in [COMPONENT_EXPERIENCE_QA.md](COMPONENT_EXPERIENCE_QA.md); desktop simulations do not establish native Android/iOS device behavior.
