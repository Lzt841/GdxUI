# GdxUI implementation contract

The reusable Java 8 library lives in `ui`, package `com.lzt841.gdxui`.
The existing `core` is the interactive component gallery. `ui-editor` is an
optional adapter for `com.github.Lzt841:gdx-code-editor:v1.5.2`.

## Shared API

- `UiContext`: `theme()`, `renderer()`, `fonts()`, `stage()`, `setTheme(UiTheme)`,
  `isReducedMotion()`, `setReducedMotion(boolean)`, `requestRendering()`.
- `UiTheme`: public final colors `background`, `surface`, `surfaceAlt`, `control`,
  `hover`, `border`, `text`, `muted`, `subtle`, `accent`, `accentHover`,
  `accentSoft`, `success`, `warning`, `danger`, `overlay`; public final boolean
  `dark`; static `light()` and `dark()` factories.
- `UiRenderer`: instance methods `rect(Batch,float x,float y,float w,float h,Color,float alpha)`,
  `roundRect(Batch,float x,float y,float w,float h,float radius,Color,float alpha)`,
  `border(Batch,float x,float y,float w,float h,float radius,float thickness,Color,float alpha)`,
  `shadow(Batch,float x,float y,float w,float h,float radius,float alpha)`,
  `line(Batch,float x1,float y1,float x2,float y2,float thickness,Color,float alpha)`,
  `icon(Batch,UiIcon,float x,float y,float size,Color,float alpha)`.
  All drawing methods preserve the batch color.
- `UiIcon`: PLUS, MINUS, CHECK, CLOSE, CHEVRON_DOWN, CHEVRON_RIGHT, CHEVRON_LEFT,
  SEARCH, SETTINGS, GRID, CODE, PALETTE, TYPE, LAYOUT, SUN, MOON, COPY, ARROW_RIGHT,
  EXTERNAL, INFO, WARNING, FOLDER, FILE, BELL, MORE, REFRESH, PLAY, SLIDERS,
  COMMAND, COMPONENTS, GITHUB, TERMINAL.
- `UiFonts`: `draw(Batch,String,float x,float top,float size,Color,float alpha)`,
  `drawMedium(...)`, `drawMono(...)` with the same parameters; `width(String,float size)`,
  `mediumWidth(String,float size)`, `monoWidth(String,float size)`; `regular()`,
  `medium()`, `mono()` return BitmapFont. Drawing methods restore font scale and color.
- `UiControl extends Widget`: protected final `UiContext ui`; constructor
  `UiControl(UiContext)`; `isHovered()`, `isPressed()`, `isDisabled()`,
  `setDisabled(boolean)`, `isFocused()`, `setFocusable(boolean)`, `isFocusable()`;
  protected `activated()`, `drawFocus(Batch,float alpha,float radius)`,
  `stateColor(Color normal,Color hover,Color pressed)` returning a Color;
  `onClick(Runnable)` returns UiControl; `getPrefHeight()` defaults to 36.
  Base handles left pointer press/release, pointer hover, Space/Enter activation,
  focus and disabled state. A subclass can attach listeners for custom drag/keys.
  Override `interactionCancelled()` to clear local pointer state when hidden,
  disabled or detached; call `super` when a parent control owns an overlay.
  Keyboard focus loss cancels a pending Space/Enter activation.
- `UiStage extends Stage`: handles Tab / Shift+Tab focus traversal, native cursor
  changes, global shortcuts and escape overlays; accepts ScreenViewport.

Widgets are in `com.lzt841.gdxui.widget`. All widget constructors take
`UiContext` first. Custom drawing may use Scene2D Actor, Widget, WidgetGroup,
Table and layout utilities, but no stock styled controls or Skin files.

## Ownership

Rendering agent: UiTheme, UiRenderer, UiIcon, UiFonts; fonts + licenses + generator.
Controls agent: all files under ui/.../widget; component model tests as appropriate.
Editor agent: ui-editor module + optional upstream source fallback and license only.
Parent: build scripts, context/application/stage/control, overlays, gallery, docs,
launchers, integration and end-to-end verification.

Use only the files assigned to your role. Notify parent before changing shared API.
