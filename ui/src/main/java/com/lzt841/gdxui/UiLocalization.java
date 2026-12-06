package com.lzt841.gdxui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;

/**
 * Small app-wide localization catalog with English fallback and runtime locale
 * switching. Applications can register catalogs or override individual keys.
 */
public final class UiLocalization {
    private final Map<String, Map<String, String>> catalogs = new HashMap<String, Map<String, String>>();
    private final List<Runnable> listeners = new ArrayList<Runnable>();
    private Locale locale;
    private String localeKey;

    public UiLocalization() { this(Locale.getDefault()); }
    public UiLocalization(Locale initialLocale) {
        addCatalog(Locale.ENGLISH, english());
        // The built-in Chinese messages are a language fallback. Applications
        // can layer an exact regional catalog such as zh-TW over this catalog.
        addCatalog(Locale.CHINESE, simplifiedChinese());
        locale = normalize(initialLocale == null ? Locale.ENGLISH : initialLocale);
        localeKey = catalogKey(locale);
    }

    public Locale getLocale() { return locale; }

    public void setLocale(Locale value) {
        Locale next = normalize(value == null ? Locale.ENGLISH : value);
        if (locale.equals(next)) return;
        locale = next;
        localeKey = catalogKey(next);
        notifyListeners();
    }

    public void setLocale(String languageTag) {
        if (languageTag == null || languageTag.trim().isEmpty()) { setLocale(Locale.ENGLISH); return; }
        setLocale(Locale.forLanguageTag(languageTag.trim().replace('_', '-')));
    }

    /** Returns the localized string, falling back to English and then the key. */
    public String text(String key) {
        if (key == null) return "";
        Map<String, String> current = catalogs.get(localeKey);
        String value = current == null ? null : current.get(key);
        if (value == null && !locale.getLanguage().equals(localeKey)) {
            Map<String, String> languageFallback = catalogs.get(locale.getLanguage());
            value = languageFallback == null ? null : languageFallback.get(key);
        }
        if (value == null) {
            Map<String, String> fallback = catalogs.get(Locale.ENGLISH.getLanguage());
            value = fallback == null ? null : fallback.get(key);
        }
        return value == null ? key : value;
    }

    /** Replaces numbered placeholders such as {0} without requiring a global formatter. */
    public String text(String key, Object... arguments) {
        String value = text(key);
        if (arguments == null) return value;
        for (int i = 0; i < arguments.length; i++)
            value = value.replace("{" + i + "}", String.valueOf(arguments[i]));
        return value;
    }

    /** Adds or replaces one message in the active language catalog. */
    public UiLocalization put(String key, String value) {
        if (key == null || key.isEmpty()) throw new IllegalArgumentException("Message key is required");
        Map<String, String> messages = catalog(locale);
        if (value == null) messages.remove(key); else messages.put(key, value);
        notifyListeners();
        return this;
    }

    /** Registers a complete language catalog. Existing entries with the same keys are replaced. */
    public UiLocalization addCatalog(Locale language, Map<String, String> messages) {
        if (language == null || messages == null) throw new IllegalArgumentException("Locale and messages are required");
        Map<String, String> target = catalog(language);
        target.putAll(messages);
        notifyListeners();
        return this;
    }

    /** Registers or extends a catalog using a BCP-47 tag such as {@code fr-CA}. */
    public UiLocalization addCatalog(String languageTag, Map<String, String> messages) {
        if (languageTag == null || languageTag.trim().isEmpty())
            throw new IllegalArgumentException("Language tag is required");
        return addCatalog(Locale.forLanguageTag(languageTag.trim().replace('_', '-')), messages);
    }

    /** Snapshot of the catalog identifiers currently registered. */
    public Set<String> availableCatalogs() {
        return Collections.unmodifiableSet(new HashSet<String>(catalogs.keySet()));
    }

    public UiLocalization addListener(Runnable listener) {
        if (listener != null && !listeners.contains(listener)) listeners.add(listener);
        return this;
    }

    public void removeListener(Runnable listener) { listeners.remove(listener); }

    private Map<String, String> catalog(Locale language) {
        String key = catalogKey(language);
        Map<String, String> messages = catalogs.get(key);
        if (messages == null) { messages = new HashMap<String, String>(); catalogs.put(key, messages); }
        return messages;
    }

    private static String catalogKey(Locale value) {
        if (value.getCountry() == null || value.getCountry().isEmpty()) return value.getLanguage();
        return value.toLanguageTag().toLowerCase(Locale.ROOT);
    }

    private void notifyListeners() {
        for (Runnable listener : new ArrayList<Runnable>(listeners)) listener.run();
    }

    private static Locale normalize(Locale value) {
        String language = value.getLanguage();
        if (language == null || language.isEmpty()) return Locale.ENGLISH;
        return new Locale(language, value.getCountry());
    }

    private static Map<String, String> english() {
        Map<String, String> m = new HashMap<String, String>();
        m.put("calendar.previousMonth", "Previous month"); m.put("calendar.nextMonth", "Next month");
        m.put("dateRange.placeholder", "Choose a date range");
        m.put("demo.calendar.title", "Calendar");
        m.put("demo.calendar.description", "Browse months and select a day using retained standard buttons and keyboard navigation.");
        m.put("demo.calendar.help", "Arrow keys move focus; Enter selects. The highlighted interval is display-only and does not change the selected day.");
        m.put("demo.calendar.selected", "Selected date: {0}");
        m.put("demo.dateRange.title", "Date range picker");
        m.put("demo.dateRange.description", "Preview inclusive start and end dates, then confirm the interval in one transaction.");
        m.put("demo.dateRange.help", "Choose the start and end, or switch endpoints above the calendar. Only Confirm applies the interval; Cancel keeps the previous value.");
        m.put("demo.dateRange.selected", "Selected interval: {0}");
        m.put("demo.dock.title", "Dock layout");
        m.put("demo.dock.description", "Dock repeated edges in actor order and give the remaining rectangle to the content.");
        m.put("demo.dock.help", "Both toolbars consume space before the sidebar and workspace. Reorder preserves the same controls and their state.");
        m.put("demo.dock.tools", "Tools"); m.put("demo.dock.status", "Ready"); m.put("demo.dock.side", "Files");
        m.put("demo.dock.editor", "This draft stays in the remaining workspace…");
        m.put("demo.scaleBox.title", "Scale box");
        m.put("demo.scaleBox.description", "Fit a fixed design canvas inside a clipped viewport while preserving input coordinates.");
        m.put("demo.scaleBox.help", "Switch between Fit and Fill, then click the preview. Use native layouts for ordinary text pages to preserve font clarity.");
        m.put("demo.scaleBox.mode", "Fit / Fill"); m.put("demo.scaleBox.action", "Preview action");
        m.put("demo.scaleBox.clicked", "The scaled button received the correct input coordinates");
        m.put("multiSelect.placeholder", "Select options"); m.put("multiSelect.search", "Search options…"); m.put("multiSelect.empty", "No matching options");
        m.put("demo.multiSelect.title", "Multiple select");
        m.put("demo.multiSelect.description", "Search and toggle multiple keyed options, then explicitly confirm the draft selection.");
        m.put("demo.multiSelect.help", "Select several platforms, including across search results. Confirm applies the selection; Cancel keeps the previous value. Web is unavailable.");
        m.put("demo.multiSelect.changed", "Selected platforms: {0}");
        m.put("demo.virtualGrid.title", "Virtual grid");
        m.put("demo.virtualGrid.description", "Browse 10,000 resource cards with responsive columns and a bounded pool of real buttons.");
        m.put("demo.virtualGrid.item", "Asset {0}"); m.put("demo.virtualGrid.selected", "Selected asset {0}");
        m.put("demo.virtualGrid.status", "{0} assets · {1} columns · {2} card actors retained");
        m.put("demo.virtualGrid.help", "Resize to change columns, or jump through the data. Only visible cards, overscan and focused cards retain actors.");
        m.put("demo.multiSplit.title", "Multiple split panes");
        m.put("demo.multiSplit.description", "Resize adjacent panes horizontally or vertically while retaining their controls and drafts.");
        m.put("demo.multiSplit.help", "Drag either divider. Click a divider and use arrow keys to resize; Page Up/Down selects another divider. A perpendicular swipe remains available to outer scrolling.");
        m.put("demo.multiSplit.orientation", "Change direction"); m.put("demo.multiSplit.first", "Files");
        m.put("demo.multiSplit.editor", "Edit a retained draft…"); m.put("demo.multiSplit.last", "Details");
        m.put("demo.weightedGrid.title", "Weighted grid");
        m.put("demo.weightedGrid.description", "Arrange an explicit dashboard with row and column spans, minimum sizes and weighted expansion.");
        m.put("demo.weightedGrid.help", "The title spans both columns and the left card spans two rows. Resize to share extra space by track weights; all cards retain their actions.");
        m.put("demo.weightedGrid.header", "Dashboard"); m.put("demo.weightedGrid.main", "Workspace");
        m.put("demo.weightedGrid.top", "Activity"); m.put("demo.weightedGrid.bottom", "Actions");
        m.put("demo.weightedGrid.selected", "Selected dashboard card: {0}");
        m.put("command.placeholder", "Search commands…"); m.put("command.empty", "No matching commands");
        m.put("cascader.placeholder", "Choose an option"); m.put("cascader.back", "Back"); m.put("cascader.root", "All options");
        m.put("demo.commandPalette.title", "Command palette");
        m.put("demo.commandPalette.description", "Search keyed commands and execute the selected enabled result with Enter or a standard button.");
        m.put("demo.commandPalette.help", "Type to filter by name, group or keyword. Up/Down selects a result; Enter executes it. Disabled commands stay visible.");
        m.put("demo.commandPalette.new", "New project"); m.put("demo.commandPalette.save", "Save project");
        m.put("demo.commandPalette.theme", "Switch theme"); m.put("demo.commandPalette.locked", "Publish (unavailable)");
        m.put("demo.commandPalette.project", "Project"); m.put("demo.commandPalette.view", "View");
        m.put("demo.cascader.title", "Cascader");
        m.put("demo.cascader.description", "Browse a hierarchy in adjacent columns, with a single-column view in narrow areas and explicit confirmation.");
        m.put("demo.cascader.help", "Choose a platform family, preview an option, then Confirm. Cancel leaves the committed value unchanged. Back returns to the parent level.");
        m.put("demo.cascader.desktop", "Desktop"); m.put("demo.cascader.mobile", "Mobile"); m.put("demo.cascader.cleared", "Selection cleared");
        m.put("demo.buttonBar.title", "Button bar");
        m.put("demo.buttonBar.description", "Retain the same action actors while automatically changing from a horizontal row to a vertical stack.");
        m.put("demo.buttonBar.help", "Actions use equal widths. When the row no longer fits, the entire bar stacks in its original order.");
        m.put("demo.buttonBar.cancel", "Cancel"); m.put("demo.buttonBar.draft", "Save draft"); m.put("demo.buttonBar.publish", "Publish");
        m.put("demo.radialLayout.title", "Radial layout");
        m.put("demo.radialLayout.description", "Place real shortcut controls on a circle or arc with an automatic radius that fits the available bounds.");
        m.put("demo.radialLayout.help", "These are standard icon buttons. Automatic radius reserves their bounds; densely populated circles can still overlap.");
        m.put("demo.radialLayout.selected", "Shortcut activated");
        m.put("input.search", "Search");
        m.put("password.show", "Show"); m.put("password.hide", "Hide");
        m.put("demo.passwordField.title", "Password field");
        m.put("demo.passwordField.description", "A protected editor with a standard visibility action and automatic masking when focus leaves.");
        m.put("demo.passwordField.placeholder", "Enter a password…");
        m.put("demo.passwordField.help", "This is an example password. Show/Hide preserves the selection; leaving the control masks it again. Copy remains disabled.");
        m.put("demo.passwordField.submitted", "Example password submitted");
        m.put("demo.virtualList.title", "Virtual list");
        m.put("demo.virtualList.description", "Scroll through 10,000 records with a bounded pool of real, reusable row controls.");
        m.put("demo.virtualList.item", "Record {0}"); m.put("demo.virtualList.selected", "Selected record {0}");
        m.put("demo.virtualList.first", "First"); m.put("demo.virtualList.middle", "Middle"); m.put("demo.virtualList.last", "Last");
        m.put("demo.virtualList.status", "{0} records · {1} row actors retained");
        m.put("demo.responsiveLayout.title", "Responsive layout");
        m.put("demo.responsiveLayout.description", "Choose a retained page from width breakpoints while preserving each page's own draft.");
        m.put("demo.responsiveLayout.compact", "Compact page"); m.put("demo.responsiveLayout.wide", "Wide page");
        m.put("demo.responsiveLayout.placeholder", "This page keeps its own draft…");
        m.put("demo.responsiveLayout.help", "Resize this area: 420 units activates the wide page. Each page retains its own input; values are not copied between pages.");
        m.put("demo.uniformGrid.title", "Uniform grid");
        m.put("demo.uniformGrid.description", "Equal column widths and row heights for inventories, keypads and repeated actions.");
        m.put("demo.uniformGrid.help", "Every slot receives the same cell size. Select a numbered action to try the standard button interaction.");
        m.put("demo.uniformGrid.selected", "Selected slot {0}");
        m.put("state.loading", "Loading…");
        m.put("state.empty.title", "No content yet");
        m.put("state.empty.description", "Content will appear here when it is available.");
        m.put("state.error.title", "Unable to load");
        m.put("state.error.description", "Please try again.");
        m.put("state.retry", "Retry");
        m.put("demo.searchField.title", "Search field");
        m.put("demo.searchField.description", "A query editor with standard clear and search buttons, Enter submission and IME protection.");
        m.put("demo.searchField.placeholder", "Search projects…");
        m.put("demo.searchField.help", "Press Enter or Search to submit. The clear button keeps focus in the editor.");
        m.put("demo.searchField.result", "Search submitted: {0}");
        m.put("demo.avatarGroup.title", "Avatar group");
        m.put("demo.avatarGroup.description", "Overlapping identities with a standard button for additional members.");
        m.put("demo.avatarGroup.help", "Three team members are shown. Select +2 to inspect the remaining count.");
        m.put("demo.avatarGroup.more", "{0} additional team members");
        m.put("demo.stateView.title", "State view");
        m.put("demo.stateView.description", "Keep existing content while showing loading, empty or error feedback.");
        m.put("demo.stateView.content", "Content"); m.put("demo.stateView.loading", "Loading");
        m.put("demo.stateView.empty", "Empty"); m.put("demo.stateView.error", "Error");
        m.put("demo.stateView.body", "The content stays in memory while other states are shown. Retry returns to this content.");
        m.put("demo.anchor.title", "Anchor layout");
        m.put("demo.anchor.description", "Use proportional anchors and edge offsets for stretching content and pinned overlays.");
        m.put("demo.anchor.content", "The surface stretches with the container. Each badge stays at its own top corner.");
        m.put("demo.constrained.title", "Constrained box");
        m.put("demo.constrained.description", "Limit content dimensions while preserving alignment and width-aware wrapping.");
        m.put("demo.constrained.content", "This content is limited to 280 layout units and wraps naturally in smaller containers.");
        m.put("demo.deck.title", "Deck layout");
        m.put("demo.deck.description", "Retain keyed pages and activate only the current page for drawing and input.");
        m.put("demo.deck.draft", "Edit"); m.put("demo.deck.previewButton", "Preview");
        m.put("demo.deck.placeholder", "Write a draft, then switch pages…");
        m.put("demo.deck.preview", "This is the preview page. Switch back to Edit to find the original draft intact.");
        m.put("demo.deck.help", "Only the active page acts and receives input. Switching pages retains their actors and values.");
        m.put("demo.tagInput.title", "Tag input");
        m.put("demo.tagInput.description", "Editable tags with keyboard submission, removal and cancellable changes.");
        m.put("demo.tagInput.placeholder", "Type a tag, then press Enter");
        m.put("demo.tagInput.help", "Enter adds a tag; Backspace in an empty input removes the last tag. Up to 8 tags.");
        m.put("demo.checkboxGroup.title", "Checkbox group");
        m.put("demo.checkboxGroup.description", "Several keyed choices managed as one value, with disabled options.");
        m.put("demo.checkboxGroup.help", "Choose target platforms. Web is disabled for this example.");
        m.put("demo.radioGroup.title", "Radio group");
        m.put("demo.radioGroup.description", "One stable keyed selection with keyboard navigation and change cancellation.");
        m.put("demo.radioGroup.stable", "Stable"); m.put("demo.radioGroup.preview", "Preview"); m.put("demo.radioGroup.nightly", "Nightly");
        m.put("demo.radioGroup.help", "Use arrow keys to change the release channel, or Tab to move focus.");
        m.put("demo.card.title", "Card");
        m.put("demo.card.description", "A consistent surface for headings, extra actions, content and footer actions.");
        m.put("demo.card.heading", "Project workspace"); m.put("demo.card.subtitle", "One place for your application");
        m.put("demo.card.copy", "Combine existing controls in the card body. The heading and footer adapt to the available width.");
        m.put("demo.card.more", "Details"); m.put("demo.card.open", "Open"); m.put("demo.card.save", "Save");
        m.put("demo.card.opened", "Workspace opened"); m.put("demo.card.saved", "Workspace saved");
        m.put("demo.collapse.title", "Collapse group");
        m.put("demo.collapse.description", "Coordinate one open panel or several independent expanded sections.");
        m.put("demo.collapse.features", "Features"); m.put("demo.collapse.keyboard", "Keyboard");
        m.put("demo.collapse.featuresCopy", "This example opens one section at a time. Expanding another section closes this one.");
        m.put("demo.collapse.keyboardCopy", "Focus a section heading with Tab and press Enter or Space to expand it.");
        m.put("demo.border.title", "Border layout");
        m.put("demo.border.description", "Reserve top, bottom and side regions around a flexible center.");
        m.put("demo.border.top", "Toolbar"); m.put("demo.border.bottom", "Status"); m.put("demo.border.left", "Tools"); m.put("demo.border.center", "Workspace");
        m.put("demo.spanningGrid.title", "Spanning grid");
        m.put("demo.spanningGrid.description", "Fixed columns, content-sized rows and explicit column spans.");
        m.put("demo.spanningGrid.full", "Full-width heading: 3 columns");
        m.put("demo.spanningGrid.single", "1 column"); m.put("demo.spanningGrid.double", "2 columns");
        m.put("demo.masonry.title", "Masonry layout");
        m.put("demo.masonry.description", "Responsive equal-width columns place each card in the shortest column.");
        m.put("demo.masonry.first", "A short note.");
        m.put("demo.masonry.second", "A longer project update. Each card keeps its natural height as the number of columns changes.");
        m.put("demo.masonry.third", "A checklist\nDesign\nDevelop\nVerify");
        m.put("demo.masonry.fourth", "Cards flow into a single column in narrow windows.");
        m.put("carousel.previous", "Previous page"); m.put("carousel.next", "Next page"); m.put("carousel.page", "Page {0} of {1}");
        m.put("demo.platformBackend", "Platform backend");
        m.put("rating.value", "{0} out of {1}");
        m.put("demo.rating.title", "Rating"); m.put("demo.rating.description", "Half-star ratings with pointer preview and keyboard controls.");
        m.put("demo.rating.help", "Tap a star or drag horizontally. Left/Right changes by half a star; Home clears. Tap the current value again to clear.");
        m.put("demo.carousel.title", "Carousel"); m.put("demo.carousel.description", "Custom content pages with horizontal swipe, page buttons and keyboard navigation.");
        m.put("demo.carousel.slide1", "Build your workspace"); m.put("demo.carousel.detail1", "Each page accepts your own actors. Resize the preview and the content follows its viewport.");
        m.put("demo.carousel.slide2", "Touch and keyboard"); m.put("demo.carousel.detail2", "Swipe horizontally to change pages. Vertical swipes remain available to the surrounding page.");
        m.put("demo.carousel.slide3", "Stay in control"); m.put("demo.carousel.detail3", "Use the dots or arrow buttons. Optional autoplay pauses while hovered, focused or being touched.");
        m.put("demo.grid.title", "Responsive grid"); m.put("demo.grid.description", "Equal-width columns adapt to the available space and measure wrapped content per row.");
        m.put("demo.grid.item1", "Design tokens"); m.put("demo.grid.detail1", "Theme, typography and spacing share the same application settings.");
        m.put("demo.grid.item2", "Adaptive columns"); m.put("demo.grid.detail2", "Keep the minimum readable width; switch to one column on a narrow phone.");
        m.put("demo.grid.item3", "Wrapped content"); m.put("demo.grid.detail3", "CJK text, emoji 👩‍💻 and larger fonts determine each row's height.");
        m.put("demo.grid.item4", "Custom actors"); m.put("demo.grid.detail4", "Cards, forms and interactive controls can all be placed in the grid.");
        m.put("demo.grid.help", "Resize the window or change font size and spacing in Settings. Hidden items collapse and rows stay aligned to the top.");
        m.put("demo.wrap.title", "Wrapping layout"); m.put("demo.wrap.description", "Natural-width actions flow onto additional rows without horizontal overflow.");
        m.put("demo.wrap.review", "Review"); m.put("demo.wrap.export", "Export report"); m.put("demo.wrap.publish", "Publish changes"); m.put("demo.wrap.archive", "Archive");
        m.put("demo.wrap.action", "{0} selected"); m.put("demo.wrap.help", "Wrapping follows translated labels and font size. Row alignment supports start, center, end and space between.");
        m.put("demo.flex.title", "Flex layout");
        m.put("demo.flex.description", "Grow weighted rows and columns without rebuilding stable layouts.");
        m.put("demo.flex.first", "Weight 1");
        m.put("demo.flex.second", "Weight 2");
        m.put("demo.stack.title", "Stack layout");
        m.put("demo.stack.description", "Align interactive actions over background content.");
        m.put("demo.stack.content", "Background content with an independent overlay action.");
        m.put("demo.stack.action", "Open");
        m.put("demo.stack.clicked", "Overlay action selected");
        m.put("demo.aspect.title", "Aspect ratio");
        m.put("demo.aspect.description", "Fit proportional media inside a resizable preview.");
        m.put("demo.treeSelect.title", "Tree select");
        m.put("demo.treeSelect.description", "Navigate the hierarchy, then explicitly confirm your selection.");
        m.put("demo.treeSelect.placeholder", "Select a module");
        m.put("demo.treeSelect.project", "Project");
        m.put("demo.treeSelect.ui", "Core UI");
        m.put("demo.treeSelect.platform", "Platforms");
        m.put("demo.treeSelect.desktop", "Desktop");
        m.put("demo.transfer.title", "Transfer");
        m.put("demo.transfer.description", "Select and move items; narrow windows use stacked lists.");
        m.put("demo.transfer.editor", "Code editor");
        m.put("demo.transfer.locked", "Managed item (locked)");
        m.put("transfer.source", "Available");
        m.put("transfer.target", "Selected");
        m.put("transfer.add", "Add selected");
        m.put("transfer.remove", "Remove selected");
        m.put("transfer.selectAll", "Select all");
        m.put("transfer.clear", "Clear");
        m.put("transfer.empty", "No items");
        m.put("demo.form.title", "Form validation"); m.put("demo.form.description", "Responsive field labels, required values and inline validation.");
        m.put("demo.form.name", "Project name"); m.put("demo.form.placeholder", "Name your project");
        m.put("demo.form.nameHelp", "Required fields are marked with an asterisk."); m.put("demo.form.email", "Contact email");
        m.put("demo.form.required", "This field is required."); m.put("demo.form.invalidEmail", "Enter an email such as name@example.com.");
        m.put("demo.form.submit", "Validate"); m.put("demo.form.clearErrors", "Clear errors"); m.put("demo.form.accepted", "All fields are valid");
        m.put("demo.range.title", "Range slider"); m.put("demo.range.description", "Select both endpoints with touch, pointer or keyboard.");
        m.put("demo.range.value", "Range: {0} – {1}"); m.put("demo.range.help", "Drag either handle. Space switches handles; arrows adjust the active value. Tab moves to the next control.");
        m.put("demo.dropdown.title", "Action dropdown"); m.put("demo.dropdown.description", "A standard button with the shared keyboard-ready action menu.");
        m.put("demo.dropdown.actions", "Project actions"); m.put("demo.dropdown.export", "Export report"); m.put("demo.dropdown.exported", "Report export action selected");
        m.put("demo.dropdown.notifications", "Notifications"); m.put("demo.dropdown.enabled", "Notifications enabled"); m.put("demo.dropdown.muted", "Notifications muted");
        m.put("demo.dropdown.unavailable", "Archive (unavailable)"); m.put("demo.dropdown.help", "Enter or Down opens the menu. Arrows choose an action; Escape dismisses and restores focus.");
        m.put("demo.descriptions.title", "Descriptions"); m.put("demo.descriptions.description", "Readable key/value details that adapt to the available width.");
        m.put("demo.details.project", "Project"); m.put("demo.details.platform", "Platform"); m.put("demo.details.status", "Status");
        m.put("demo.details.ready", "Ready"); m.put("demo.details.updated", "Updated just now"); m.put("demo.details.note", "Notes");
        m.put("demo.details.noteValue", "Long values wrap naturally, including Chinese text and emoji 👩‍💻."); m.put("demo.details.update", "Update status");
        m.put("demo.statistic.title", "Statistic"); m.put("demo.statistic.description", "Show a metric, units, trend and supporting context.");
        m.put("demo.statistic.label", "Monthly active users"); m.put("demo.statistic.unit", " users"); m.put("demo.statistic.context", "Illustrative data · compared with the previous month");
        m.put("demo.result.title", "Result"); m.put("demo.result.description", "Explain an operation outcome and offer a useful next action.");
        m.put("demo.result.heading", "Setup complete"); m.put("demo.result.copy", "Your workspace is ready. Continue to the project or review your settings.");
        m.put("demo.result.continue", "Open project"); m.put("demo.result.retry", "Review settings"); m.put("demo.result.opened", "Open project action selected"); m.put("demo.result.review", "Review your settings");
        m.put("window.defaultTitle", "Window"); m.put("window.minimize", "Minimize");
        m.put("window.maximize", "Maximize"); m.put("window.restore", "Restore"); m.put("window.close", "Close");
        m.put("input.enterText", "Enter text"); m.put("input.textArea", "Text area");
        m.put("input.number", "Number"); m.put("input.clear", "Clear");
        m.put("input.cut", "Cut"); m.put("input.copy", "Copy");
        m.put("input.paste", "Paste"); m.put("input.selectAll", "Select all");
        m.put("markdown.openLink", "Open link"); m.put("markdown.copyLink", "Copy link address");
        m.put("markdown.simulateTouch", "Simulate touch selection");
        m.put("markdown.selectionHelp", "Mouse: drag to select; double-click a word, triple-click a paragraph. Touch: swipe to scroll; long-press and drag the handles to select. Right-click or use the touch toolbar to copy.");
        m.put("demo.simulateTouch", "Simulate touch");
        m.put("demo.input.projectName", "Project name"); m.put("demo.input.namePlaceholder", "Give your project a name");
        m.put("demo.input.searchPlaceholder", "Search anything..."); m.put("demo.input.notePlaceholder", "Write a note...");
        m.put("demo.input.mobileTitle", "Mobile & secure inputs");
        m.put("demo.input.mobileDescription", "Choose the keyboard and reveal a password while keeping your selection.");
        m.put("demo.input.email", "Email address"); m.put("demo.input.emailPlaceholder", "name@example.com");
        m.put("demo.input.pin", "Six-digit PIN"); m.put("demo.input.pinPlaceholder", "Numbers only · up to 6 digits");
        m.put("demo.input.password", "Password"); m.put("demo.input.passwordPlaceholder", "Enter a password");
        m.put("demo.input.showPassword", "Show"); m.put("demo.input.hidePassword", "Hide");
        m.put("demo.input.secureHelp", "Reveal keeps the caret and selection. Password fields disable copy, cut, text magnification and autocorrection, including while revealed.");
        m.put("demo.input.keyboardHelp", "On a phone, tap Email or PIN to use the matching keyboard. Try switching input methods while text is selected, then continue editing or scrolling. Turn on simulated touch to explore the handles with a mouse.");
        m.put("demo.input.gestureHelp", "Mouse: drag or double-click to select; right-click for editing commands. Touch: tap to place the caret, drag its knob to reposition, or hold to select a word. Release a selection handle to show editing actions; holding inside a selection keeps it intact.");
        m.put("demo.input.multilineHelp", "Touch: swipe to scroll, hold to select, then drag the handles across lines. A magnifier follows the moving endpoint; hold near an edge to keep selecting. Release to show editing actions. A regular pan passes its remaining scroll to the outer page.");
        m.put("demo.input.noteSample", "# Welcome\n你好，世界！ 👩🏽‍💻\nA space to get things right.\n\nSelect this sentence with a mouse.\nLong-press when touch mode is on.\nDrag the handles across lines.\nScroll inside this editor.\nCtrl/Cmd+A selects all.\nCtrl/Cmd+Z undoes an edit.\nTry an emoji: 👨‍👩‍👧‍👦 🇨🇳\nEnd of note.");
        m.put("demo.alert.savedTitle", "Changes saved"); m.put("demo.alert.savedDescription", "Your project is up to date.");
        m.put("demo.alert.reviewTitle", "Review required"); m.put("demo.alert.reviewDescription", "Check the deployment settings before continuing.");
        m.put("demo.alert.dismissed", "Notification dismissed");
        m.put("demo.empty.title", "Nothing here yet"); m.put("demo.empty.description", "Create an item to see it in this list.");
        m.put("demo.empty.create", "Create item"); m.put("demo.empty.created", "Ready for the first item");
        m.put("demo.tree.open", "Open in editor"); m.put("demo.tree.opened", "Opened {0}");
        m.put("demo.tree.pin", "Pin to sidebar"); m.put("demo.tree.pinned", "Pinned to sidebar"); m.put("demo.tree.unpinned", "Removed from sidebar");
        m.put("demo.tree.copyPath", "Copy path"); m.put("demo.tree.pathCopied", "Path copied to clipboard");
        m.put("demo.tree.expandAll", "Expand all"); m.put("demo.tree.collapseAll", "Collapse all");
        m.put("demo.tree.gestureHelp", "Click to select; use the disclosure arrows or keyboard to expand. Drag vertically to browse. Right-click, or long-press in touch mode, for node commands.");
        m.put("file.choose", "Choose file"); m.put("file.chooseFolder", "Choose folder…");
        m.put("file.open", "Choose file…"); m.put("file.name", "File name");
        m.put("file.empty", "This folder is empty"); m.put("file.unavailable", "Folder is unavailable");
        m.put("file.noLocations", "No locations are available"); m.put("file.parentUnavailable", "Parent folder is unavailable");
        m.put("file.chooseFolderFirst", "Choose a folder first"); m.put("file.today", "Today");
        m.put("file.cancel", "Cancel"); m.put("file.done", "Done"); m.put("file.locations", "Locations");
        m.put("file.folderTitle", "Select a folder"); m.put("file.saveTitle", "Save file"); m.put("file.openTitle", "Open file");
        m.put("file.currentFolder", "Current folder"); m.put("file.availableLocations", "Available locations");
        m.put("file.filename", "File name"); m.put("file.itemCount", "{0} items"); m.put("file.itemCount.one", "{0} item");
        m.put("file.up", "Up"); m.put("file.chooseAction", "Choose"); m.put("file.saveAction", "Save"); m.put("file.openAction", "Open");
        m.put("file.noFiles", "No files match this filter"); m.put("file.hidden", "Show hidden files");
        m.put("file.search", "Search files and folders"); m.put("file.folder", "Folder"); m.put("file.file", "File");
        m.put("date.chooseTime", "Choose time"); m.put("date.hour", "Hour"); m.put("date.minute", "Minute");
        m.put("date.today", "Today"); m.put("date.cancel", "Cancel"); m.put("date.done", "Done");
        m.put("date.rangeStart", "Start"); m.put("date.rangeEnd", "End");
        m.put("date.choose", "Choose date and time"); m.put("date.chooseDate", "Choose date"); m.put("date.keyboardHelp", "Arrow keys adjust the time fields");
        m.put("date.second", "Second");
        String[] months = {"January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"};
        for (int i = 0; i < months.length; i++) m.put("date.month." + (i + 1), months[i]);
        String[] weekdays = {"M", "T", "W", "T", "F", "S", "S"};
        for (int i = 0; i < weekdays.length; i++) m.put("date.weekday." + i, weekdays[i]);
        m.put("action.cancel", "Cancel"); m.put("action.confirm", "Confirm"); m.put("action.continue", "Continue");
        m.put("empty.heading", "No data"); m.put("empty.description", "There is nothing to show here yet.");
        m.put("file.gridView", "Grid view"); m.put("file.listView", "List view");
        m.put("date.previous", "Previous period"); m.put("date.next", "Next period");
        m.put("color.choose", "Choose color"); m.put("color.title", "Color"); m.put("color.hex", "Hex");
        m.put("color.editPresets", "Edit colors"); m.put("color.editingPresets", "Tap a color to save");
        m.put("settings.title", "Workspace preferences"); m.put("settings.description", "A workspace that feels like your own.");
        m.put("settings.appearance", "Appearance"); m.put("settings.reduceMotion", "Reduce animations");
        m.put("settings.uiScale", "UI scale"); m.put("settings.fontScale", "Font scale");
        m.put("settings.paddingScale", "Padding"); m.put("settings.marginScale", "Margins");
        m.put("settings.gapScale", "Gaps"); m.put("settings.language", "Language"); m.put("settings.done", "Done");
        m.put("settings.metricsHint", "Typography updates across the interface. Padding and margin helpers affect application layouts live.");
        m.put("chart.series", "Series {0}"); m.put("chart.cell", "Cell {0}, {1}"); m.put("chart.more", "+{0} more");
        m.put("graph.editNode", "Edit node"); m.put("graph.editEdge", "Edit connection");
        m.put("graph.title", "Title"); m.put("graph.description", "Description");
        m.put("graph.addNode", "Add node"); m.put("graph.newNode", "New node");
        m.put("graph.delete", "Delete"); m.put("graph.duplicate", "Duplicate");
        m.put("graph.fit", "Fit content"); m.put("graph.select", "Select all");
        m.put("graph.undo", "Undo"); m.put("graph.redo", "Redo"); m.put("graph.connect", "Connect selected nodes");
        m.put("graph.addChild", "Add child"); m.put("graph.addSibling", "Add sibling");
        m.put("graph.fold", "Fold / unfold"); m.put("graph.addStep", "Add step");
        m.put("graph.newIdea", "New idea"); m.put("graph.newWorkflowStep", "New step");
        m.put("graph.addRoot", "Add topic"); m.put("graph.collapse", "Collapse"); m.put("graph.expand", "Expand");
        m.put("graph.addStart", "Add start"); m.put("graph.addTask", "Add task"); m.put("graph.addDecision", "Add decision");
        m.put("graph.addEnd", "Add end"); m.put("graph.addSubprocess", "Add subprocess");
        m.put("graph.arrange", "Auto layout"); m.put("graph.copy", "Copy"); m.put("graph.paste", "Paste");
        m.put("graph.boxSelect", "Box selection"); m.put("graph.connectFromNode", "Connect from this node");
        m.put("graph.tools", "Editing and view tools");
        m.put("graph.resetPath", "Reset connection path");
        m.put("graph.promote", "Promote branch"); m.put("graph.indent", "Indent branch");
        m.put("graph.moveUp", "Move earlier"); m.put("graph.moveDown", "Move later");
        m.put("graph.makeRoot", "Detach as root"); m.put("graph.dropAsChild", "Drop as child");
        m.put("graph.dropBefore", "Insert before"); m.put("graph.dropAfter", "Insert after");
        m.put("graph.dropRejected", "Cannot move here");
        m.put("graph.pathHelp", "Double-click nodes and connections to edit. Drag ports to connect; drag a selected connection's handles to reshape its path. Empty-drag selects; Space/middle-drag pans. Right-click or long-press opens commands.");
        m.put("graph.flowHelp", "Double-click a symbol or connection to edit. Drag ports to connect; select a connection and drag its control points or midpoint to reshape it. Space/middle-drag pans; Ctrl/Cmd + wheel or pinch zooms.");
        m.put("graph.mindMapHelp", "Double-click or F2 edits an idea. Tab adds a child; Enter adds a sibling. Drop a branch on another topic to reparent; drop at its edge to reorder. Alt + arrow keys edit the hierarchy. Right-click or long-press opens the same commands.");
        return m;
    }

    private static Map<String, String> simplifiedChinese() {
        Map<String, String> m = new HashMap<String, String>();
        m.put("calendar.previousMonth", "上个月"); m.put("calendar.nextMonth", "下个月");
        m.put("dateRange.placeholder", "选择日期区间");
        m.put("demo.calendar.title", "日历");
        m.put("demo.calendar.description", "通过复用的标准日期按钮和键盘导航浏览月份、选择日期。");
        m.put("demo.calendar.help", "方向键只移动焦点，回车选择日期。高亮区间仅用于展示，不会改变选中日期。");
        m.put("demo.calendar.selected", "已选日期：{0}");
        m.put("demo.dateRange.title", "日期区间选择器");
        m.put("demo.dateRange.description", "预览包含首尾的起止日期，明确确认后一次提交整个区间。");
        m.put("demo.dateRange.help", "依次选择开始和结束日期，也可通过上方按钮切换端点。确认后才应用，取消保留原值。");
        m.put("demo.dateRange.selected", "已选区间：{0}");
        m.put("demo.dock.title", "顺序停靠布局");
        m.put("demo.dock.description", "按控件顺序重复停靠边缘，再把剩余矩形分配给正文。");
        m.put("demo.dock.help", "两条工具栏先占据空间，然后排列侧栏和工作区。重排时保留同一批控件和编辑状态。");
        m.put("demo.dock.tools", "工具"); m.put("demo.dock.status", "就绪"); m.put("demo.dock.side", "文件");
        m.put("demo.dock.editor", "编辑草稿会保留在剩余工作区内…");
        m.put("demo.scaleBox.title", "内容缩放容器");
        m.put("demo.scaleBox.description", "将固定设计画布缩放到裁剪视口中，同时正确转换输入坐标。");
        m.put("demo.scaleBox.help", "切换完整显示和填满模式，再点击预览按钮。普通文字页面应使用原生尺寸布局以保持字体清晰。");
        m.put("demo.scaleBox.mode", "完整 / 填满"); m.put("demo.scaleBox.action", "预览操作");
        m.put("demo.scaleBox.clicked", "缩放后的按钮已收到正确的输入坐标");
        m.put("multiSelect.placeholder", "请选择选项"); m.put("multiSelect.search", "搜索选项…"); m.put("multiSelect.empty", "没有匹配选项");
        m.put("demo.multiSelect.title", "多选下拉框");
        m.put("demo.multiSelect.description", "搜索并勾选多个稳定键选项，显式确认后统一提交选择。");
        m.put("demo.multiSelect.help", "可跨搜索结果勾选多个平台。确认后应用选择，取消保留原值。Web 选项不可用。");
        m.put("demo.multiSelect.changed", "已选平台：{0}");
        m.put("demo.virtualGrid.title", "虚拟网格");
        m.put("demo.virtualGrid.description", "用响应式列数与有界的真实按钮控件池浏览 10000 张资源卡片。");
        m.put("demo.virtualGrid.item", "资源 {0}"); m.put("demo.virtualGrid.selected", "已选资源 {0}");
        m.put("demo.virtualGrid.status", "共 {0} 项资源 · {1} 列 · 保留 {2} 个卡片 Actor");
        m.put("demo.virtualGrid.help", "调整宽度可改变列数，也可直接跳转。仅为可见卡片、预留行和持焦卡片保留控件。");
        m.put("demo.multiSplit.title", "多区域分隔布局");
        m.put("demo.multiSplit.description", "横向或纵向调整相邻区域，保留原控件和编辑草稿。");
        m.put("demo.multiSplit.help", "拖动任意分隔条；点击后可用方向键调整，Page Up/Down 切换分隔条。与分隔方向垂直的滑动可交给外层滚动。");
        m.put("demo.multiSplit.orientation", "切换方向"); m.put("demo.multiSplit.first", "文件");
        m.put("demo.multiSplit.editor", "编辑保留的草稿…"); m.put("demo.multiSplit.last", "详情");
        m.put("demo.weightedGrid.title", "权重网格布局");
        m.put("demo.weightedGrid.description", "用行列跨度、最小尺寸和权重分配组织明确区域的仪表盘。");
        m.put("demo.weightedGrid.help", "标题跨两列，左侧卡片跨两行。调整尺寸按权重共享剩余空间，各卡片保留原操作。");
        m.put("demo.weightedGrid.header", "仪表盘"); m.put("demo.weightedGrid.main", "工作区");
        m.put("demo.weightedGrid.top", "活动"); m.put("demo.weightedGrid.bottom", "操作");
        m.put("demo.weightedGrid.selected", "已选仪表盘卡片：{0}");
        m.put("command.placeholder", "搜索命令…"); m.put("command.empty", "没有匹配的命令");
        m.put("cascader.placeholder", "请选择"); m.put("cascader.back", "返回"); m.put("cascader.root", "全部选项");
        m.put("demo.commandPalette.title", "命令面板");
        m.put("demo.commandPalette.description", "搜索以稳定键标识的命令，用回车或标准按钮执行当前可用结果。");
        m.put("demo.commandPalette.help", "按名称、分组或关键词筛选。上下键选择，回车执行。禁用命令仍可查看。");
        m.put("demo.commandPalette.new", "新建项目"); m.put("demo.commandPalette.save", "保存项目");
        m.put("demo.commandPalette.theme", "切换主题"); m.put("demo.commandPalette.locked", "发布（不可用）");
        m.put("demo.commandPalette.project", "项目"); m.put("demo.commandPalette.view", "视图");
        m.put("demo.cascader.title", "多级联动选择器");
        m.put("demo.cascader.description", "宽屏并列显示相邻层级，窄屏切换为单列浏览，明确确认后才提交选择。");
        m.put("demo.cascader.help", "先选择平台分类，再预览具体选项，最后点击确认。取消保留原值，返回可退回父级。");
        m.put("demo.cascader.desktop", "桌面端"); m.put("demo.cascader.mobile", "移动端"); m.put("demo.cascader.cleared", "已清空选择");
        m.put("demo.buttonBar.title", "自适应操作栏");
        m.put("demo.buttonBar.description", "在横向排列与纵向堆叠间自动切换，保留原有操作控件。");
        m.put("demo.buttonBar.help", "各操作使用相同宽度。横向空间不足时整栏按原顺序纵向排列。");
        m.put("demo.buttonBar.cancel", "取消"); m.put("demo.buttonBar.draft", "保存草稿"); m.put("demo.buttonBar.publish", "发布");
        m.put("demo.radialLayout.title", "径向布局");
        m.put("demo.radialLayout.description", "将真实快捷控件排列在圆或圆弧上，自动半径为子控件边界预留空间。");
        m.put("demo.radialLayout.help", "这些均为标准图标按钮。自动半径保证边界适配；圆周上项目过密时仍可能相互重叠。");
        m.put("demo.radialLayout.selected", "已触发快捷操作");
        m.put("input.search", "搜索");
        m.put("password.show", "显示"); m.put("password.hide", "隐藏");
        m.put("demo.passwordField.title", "密码输入框");
        m.put("demo.passwordField.description", "组合受保护的编辑器与标准显示按钮，焦点离开后自动恢复遮罩。");
        m.put("demo.passwordField.placeholder", "输入密码…");
        m.put("demo.passwordField.help", "这里使用示例密码。显示或隐藏会保留选区，离开控件后自动遮罩，复制操作始终禁用。");
        m.put("demo.passwordField.submitted", "已提交示例密码");
        m.put("demo.virtualList.title", "虚拟列表");
        m.put("demo.virtualList.description", "浏览 10,000 条记录，仅保留可见区域附近的真实行控件并循环复用。");
        m.put("demo.virtualList.item", "记录 {0}"); m.put("demo.virtualList.selected", "已选择记录 {0}");
        m.put("demo.virtualList.first", "首项"); m.put("demo.virtualList.middle", "中间"); m.put("demo.virtualList.last", "末项");
        m.put("demo.virtualList.status", "共 {0} 条记录 · 保留 {1} 个行 Actor");
        m.put("demo.responsiveLayout.title", "断点响应式布局");
        m.put("demo.responsiveLayout.description", "根据宽度断点自动选择保留页面，每个页面独立保留自己的草稿。");
        m.put("demo.responsiveLayout.compact", "紧凑页面"); m.put("demo.responsiveLayout.wide", "宽屏页面");
        m.put("demo.responsiveLayout.placeholder", "此页面会保留自己的草稿…");
        m.put("demo.responsiveLayout.help", "调整可用宽度：达到 420 个布局单位时切换为宽屏页。各页分别保留输入，不自动相互复制内容。");
        m.put("demo.uniformGrid.title", "等尺寸网格");
        m.put("demo.uniformGrid.description", "为物品栏、数字键盘与重复操作分配等宽列、等高行。");
        m.put("demo.uniformGrid.help", "每个槽位使用相同的单元尺寸。点击数字即可体验标准按钮交互。");
        m.put("demo.uniformGrid.selected", "已选择槽位 {0}");
        m.put("state.loading", "正在加载…");
        m.put("state.empty.title", "暂无内容");
        m.put("state.empty.description", "有可用内容时会在此显示。");
        m.put("state.error.title", "加载失败");
        m.put("state.error.description", "请重试。");
        m.put("state.retry", "重试");
        m.put("demo.searchField.title", "搜索输入框");
        m.put("demo.searchField.description", "组合标准清除、搜索按钮，支持回车提交和输入法组合保护。");
        m.put("demo.searchField.placeholder", "搜索项目…");
        m.put("demo.searchField.help", "回车或点击搜索提交查询。清除后焦点留在输入框中。");
        m.put("demo.searchField.result", "已提交搜索：{0}");
        m.put("demo.avatarGroup.title", "头像组");
        m.put("demo.avatarGroup.description", "重叠展示成员头像，并通过标准按钮显示其余人数。");
        m.put("demo.avatarGroup.help", "显示 3 位成员，点击 +2 查看其余成员数量。");
        m.put("demo.avatarGroup.more", "另有 {0} 位团队成员");
        m.put("demo.stateView.title", "内容状态视图");
        m.put("demo.stateView.description", "保留原有内容，在加载中、空内容和错误状态之间切换。");
        m.put("demo.stateView.content", "内容"); m.put("demo.stateView.loading", "加载中");
        m.put("demo.stateView.empty", "空内容"); m.put("demo.stateView.error", "错误");
        m.put("demo.stateView.body", "切换状态时内容保留在内存中。错误页点击重试后会返回此内容。");
        m.put("demo.anchor.title", "锚点布局");
        m.put("demo.anchor.description", "使用比例锚点与边缘偏移，组合拉伸内容和固定角落浮层。");
        m.put("demo.anchor.content", "背景随容器拉伸，两个角标分别固定在各自的顶部角落。");
        m.put("demo.constrained.title", "尺寸约束容器");
        m.put("demo.constrained.description", "限制内容尺寸，保留对齐与按实际宽度换行的能力。");
        m.put("demo.constrained.content", "此内容最大宽度为 280 个布局单位，在更窄的容器内会自然换行。");
        m.put("demo.deck.title", "页面切换布局");
        m.put("demo.deck.description", "按键名保留多个页面，仅激活当前页面的绘制和输入。");
        m.put("demo.deck.draft", "编辑"); m.put("demo.deck.previewButton", "预览");
        m.put("demo.deck.placeholder", "输入草稿后切换页面…");
        m.put("demo.deck.preview", "这是预览页。返回编辑页，之前输入的草稿仍然保留。");
        m.put("demo.deck.help", "仅当前页面执行 act 并接收输入。切换时保留页面实例与输入值。");
        m.put("demo.tagInput.title", "标签输入");
        m.put("demo.tagInput.description", "支持键盘提交、逐项移除和可取消变更的标签输入框。");
        m.put("demo.tagInput.placeholder", "输入标签后按回车");
        m.put("demo.tagInput.help", "回车添加标签；输入为空时按退格移除末项。最多 8 个标签。");
        m.put("demo.checkboxGroup.title", "复选框组");
        m.put("demo.checkboxGroup.description", "用一个值管理多个稳定键选项，支持禁用单项。");
        m.put("demo.checkboxGroup.help", "选择目标平台。本示例中的 Web 选项已禁用。");
        m.put("demo.radioGroup.title", "单选框组");
        m.put("demo.radioGroup.description", "管理唯一选中键，支持键盘导航与变更取消。");
        m.put("demo.radioGroup.stable", "稳定版"); m.put("demo.radioGroup.preview", "预览版"); m.put("demo.radioGroup.nightly", "每日构建");
        m.put("demo.radioGroup.help", "方向键切换发布通道，Tab 移动焦点。");
        m.put("demo.card.title", "卡片");
        m.put("demo.card.description", "统一组合标题、附加操作、内容和底部按钮的容器。");
        m.put("demo.card.heading", "项目工作区"); m.put("demo.card.subtitle", "集中管理应用内容");
        m.put("demo.card.copy", "内容区可以组合现有控件。标题区和底部操作会随可用宽度调整布局。");
        m.put("demo.card.more", "详情"); m.put("demo.card.open", "打开"); m.put("demo.card.save", "保存");
        m.put("demo.card.opened", "已打开工作区"); m.put("demo.card.saved", "已保存工作区");
        m.put("demo.collapse.title", "折叠面板组");
        m.put("demo.collapse.description", "统一管理面板展开状态，可选择单展开或多展开。");
        m.put("demo.collapse.features", "功能说明"); m.put("demo.collapse.keyboard", "键盘操作");
        m.put("demo.collapse.featuresCopy", "本示例一次展开一个面板。展开其他面板时，此面板会收起。");
        m.put("demo.collapse.keyboardCopy", "使用 Tab 聚焦面板标题，然后按回车或空格切换展开状态。");
        m.put("demo.border.title", "边框布局");
        m.put("demo.border.description", "先为顶部、底部与两侧保留区域，再分配中间工作区。");
        m.put("demo.border.top", "工具栏"); m.put("demo.border.bottom", "状态栏"); m.put("demo.border.left", "工具"); m.put("demo.border.center", "工作区");
        m.put("demo.spanningGrid.title", "跨列网格");
        m.put("demo.spanningGrid.description", "固定列数、按内容计算行高，并支持指定跨列数。");
        m.put("demo.spanningGrid.full", "通栏标题：跨 3 列");
        m.put("demo.spanningGrid.single", "1 列"); m.put("demo.spanningGrid.double", "2 列");
        m.put("demo.masonry.title", "瀑布流布局");
        m.put("demo.masonry.description", "等宽列随容器宽度变化，新增卡片进入当前最短列。");
        m.put("demo.masonry.first", "一则简短便笺。");
        m.put("demo.masonry.second", "一则较长的项目进展。列数变化时，每张卡片仍按实际内容保持自然高度。");
        m.put("demo.masonry.third", "工作清单\n设计\n开发\n验证");
        m.put("demo.masonry.fourth", "窄窗口中自动排成一列，便于阅读。");
        m.put("window.defaultTitle", "窗口"); m.put("window.minimize", "最小化");
        m.put("window.maximize", "最大化"); m.put("window.restore", "还原"); m.put("window.close", "关闭");
        m.put("input.enterText", "输入文本"); m.put("input.textArea", "文本区域");
        m.put("input.number", "数字"); m.put("input.clear", "清除");
        m.put("input.cut", "剪切"); m.put("input.copy", "复制");
        m.put("input.paste", "粘贴"); m.put("input.selectAll", "全选");
        m.put("markdown.openLink", "打开链接"); m.put("markdown.copyLink", "复制链接地址");
        m.put("markdown.simulateTouch", "模拟触摸选择");
        m.put("markdown.selectionHelp", "鼠标：拖动选字，双击选词，三击选段。触摸：滑动滚动，长按后拖动手柄调整选区。右键菜单或触摸浮动工具栏可复制文字。");
        m.put("demo.simulateTouch", "模拟触摸");
        m.put("demo.input.projectName", "项目名称"); m.put("demo.input.namePlaceholder", "为项目起一个名字");
        m.put("demo.input.searchPlaceholder", "搜索内容…"); m.put("demo.input.notePlaceholder", "写一条笔记…");
        m.put("carousel.previous", "上一页"); m.put("carousel.next", "下一页"); m.put("carousel.page", "第 {0} 页，共 {1} 页");
        m.put("demo.platformBackend", "平台后端");
        m.put("rating.value", "{0} 分，满分 {1} 分");
        m.put("demo.rating.title", "评分"); m.put("demo.rating.description", "支持半星、指针预览与键盘操作的评分组件。");
        m.put("demo.rating.help", "轻点星星或横向拖动评分。左右方向键调整半星，Home 清空；再次轻点当前值也可清空。");
        m.put("demo.carousel.title", "轮播容器"); m.put("demo.carousel.description", "自定义内容页面，支持横向滑动、分页按钮和键盘导航。");
        m.put("demo.carousel.slide1", "构建你的工作空间"); m.put("demo.carousel.detail1", "每页可以放入自定义组件。调整预览宽度后，页面会同步适应可视区域。");
        m.put("demo.carousel.slide2", "触摸与键盘"); m.put("demo.carousel.detail2", "横向滑动切换页面；纵向滑动仍交给外层页面滚动。");
        m.put("demo.carousel.slide3", "保留操作控制"); m.put("demo.carousel.detail3", "使用分页点或箭头按钮切换。可选自动播放在悬停、聚焦或触摸时暂停。");
        m.put("demo.grid.title", "响应式网格"); m.put("demo.grid.description", "等宽列随空间自动调整，按当前宽度测量换行内容和每行高度。");
        m.put("demo.grid.item1", "统一设计参数"); m.put("demo.grid.detail1", "主题、文字和间距都使用应用的统一配置。");
        m.put("demo.grid.item2", "自适应列数"); m.put("demo.grid.detail2", "保留可读的最小列宽，手机窄屏自动改为单列。");
        m.put("demo.grid.item3", "内容自然换行"); m.put("demo.grid.detail3", "中文、彩色表情 👩‍💻 与大字号共同决定每行需要的高度。");
        m.put("demo.grid.item4", "自定义内容"); m.put("demo.grid.detail4", "卡片、表单和其他交互控件都能放入网格中。");
        m.put("demo.grid.help", "调整窗口或在设置中修改字号与间距；隐藏项自动收起，每行内容始终居顶。");
        m.put("demo.wrap.title", "自动折行布局"); m.put("demo.wrap.description", "按操作项的自然宽度换行，避免按钮横向挤出。");
        m.put("demo.wrap.review", "检查"); m.put("demo.wrap.export", "导出报告"); m.put("demo.wrap.publish", "发布更改"); m.put("demo.wrap.archive", "归档");
        m.put("demo.wrap.action", "已选择“{0}”"); m.put("demo.wrap.help", "翻译和字号变化后重新折行。每行支持左对齐、居中、右对齐及两端分布。");
        m.put("demo.flex.title", "弹性布局");
        m.put("demo.flex.description", "按权重分配行列空间，稳定状态复用测量结果。");
        m.put("demo.flex.first", "权重 1");
        m.put("demo.flex.second", "权重 2");
        m.put("demo.stack.title", "叠层布局");
        m.put("demo.stack.description", "在背景内容上对齐叠放可交互操作。");
        m.put("demo.stack.content", "底层内容与上方操作可独立交互。");
        m.put("demo.stack.action", "打开");
        m.put("demo.stack.clicked", "已触发叠层操作");
        m.put("demo.aspect.title", "宽高比容器");
        m.put("demo.aspect.description", "窗口变化时保持预览比例，并让内容完整适配。");
        m.put("demo.treeSelect.title", "树形选择器");
        m.put("demo.treeSelect.description", "浏览层级并预览选择，确认后才提交值。");
        m.put("demo.treeSelect.placeholder", "请选择模块");
        m.put("demo.treeSelect.project", "项目");
        m.put("demo.treeSelect.ui", "核心 UI");
        m.put("demo.treeSelect.platform", "平台适配");
        m.put("demo.treeSelect.desktop", "桌面端");
        m.put("demo.transfer.title", "穿梭框");
        m.put("demo.transfer.description", "勾选并迁移项目；窄窗口自动上下排列。");
        m.put("demo.transfer.editor", "代码编辑器");
        m.put("demo.transfer.locked", "托管项目（锁定）");
        m.put("transfer.source", "可用项目");
        m.put("transfer.target", "已选项目");
        m.put("transfer.add", "添加所选");
        m.put("transfer.remove", "移除所选");
        m.put("transfer.selectAll", "全选");
        m.put("transfer.clear", "清空勾选");
        m.put("transfer.empty", "暂无项目");
        m.put("demo.form.title", "表单校验"); m.put("demo.form.description", "统一标签、必填标记与错误反馈，窄窗口自动改为上下布局。");
        m.put("demo.form.name", "项目名称"); m.put("demo.form.placeholder", "为项目起一个名字");
        m.put("demo.form.nameHelp", "带星号的项目为必填项。"); m.put("demo.form.email", "联系邮箱");
        m.put("demo.form.required", "此项不能为空。"); m.put("demo.form.invalidEmail", "请输入类似 name@example.com 的邮箱。");
        m.put("demo.form.submit", "校验表单"); m.put("demo.form.clearErrors", "清除错误"); m.put("demo.form.accepted", "所有字段已通过校验");
        m.put("demo.range.title", "范围滑块"); m.put("demo.range.description", "通过触摸、鼠标或键盘调整范围的两个端点。");
        m.put("demo.range.value", "当前范围：{0} – {1}"); m.put("demo.range.help", "拖动任一滑块。空格切换端点，方向键调整数值；Tab 跳到下一个控件。");
        m.put("demo.dropdown.title", "操作下拉按钮"); m.put("demo.dropdown.description", "标准按钮与统一操作菜单组合，支持完整键盘导航。");
        m.put("demo.dropdown.actions", "项目操作"); m.put("demo.dropdown.export", "导出报告"); m.put("demo.dropdown.exported", "已选择导出报告操作");
        m.put("demo.dropdown.notifications", "接收通知"); m.put("demo.dropdown.enabled", "已开启通知"); m.put("demo.dropdown.muted", "已关闭通知");
        m.put("demo.dropdown.unavailable", "归档（暂不可用）"); m.put("demo.dropdown.help", "按回车或向下键打开菜单，方向键选择操作；Esc 关闭并恢复焦点。");
        m.put("demo.descriptions.title", "键值详情"); m.put("demo.descriptions.description", "展示结构化详情，列数与文本换行随可用宽度调整。");
        m.put("demo.details.project", "项目"); m.put("demo.details.platform", "平台"); m.put("demo.details.status", "状态");
        m.put("demo.details.ready", "已就绪"); m.put("demo.details.updated", "刚刚更新"); m.put("demo.details.note", "说明");
        m.put("demo.details.noteValue", "长内容会自然换行，中文与彩色表情 👩‍💻 也能完整展示。"); m.put("demo.details.update", "更新状态");
        m.put("demo.statistic.title", "统计数值"); m.put("demo.statistic.description", "展示主要数值、单位、变化趋势与补充说明。");
        m.put("demo.statistic.label", "月活跃用户"); m.put("demo.statistic.unit", " 人"); m.put("demo.statistic.context", "示例数据 · 与上个月相比");
        m.put("demo.result.title", "结果页"); m.put("demo.result.description", "清楚说明操作结果，并提供下一步操作。");
        m.put("demo.result.heading", "设置完成"); m.put("demo.result.copy", "工作区已准备就绪。可以进入项目，也可以继续检查设置。");
        m.put("demo.result.continue", "进入项目"); m.put("demo.result.retry", "检查设置"); m.put("demo.result.opened", "已选择进入项目操作"); m.put("demo.result.review", "检查你的设置");
        m.put("demo.input.mobileTitle", "移动端与安全输入");
        m.put("demo.input.mobileDescription", "指定输入键盘，切换密码可见性，同时保留光标和选区。");
        m.put("demo.input.email", "电子邮箱"); m.put("demo.input.emailPlaceholder", "name@example.com");
        m.put("demo.input.pin", "六位数字密码"); m.put("demo.input.pinPlaceholder", "仅限数字，最多 6 位");
        m.put("demo.input.password", "密码"); m.put("demo.input.passwordPlaceholder", "输入密码");
        m.put("demo.input.showPassword", "显示"); m.put("demo.input.hidePassword", "隐藏");
        m.put("demo.input.secureHelp", "显示密码时保留光标和选区。密码输入始终禁用复制、剪切、文字放大镜和自动纠错。");
        m.put("demo.input.keyboardHelp", "手机上点击邮箱或数字密码可使用对应键盘；选中文字时切换输入法，再继续编辑或滚动。桌面端可打开模拟触摸，用鼠标体验光标和选区手柄。");
        m.put("demo.input.gestureHelp", "鼠标：拖动或双击选字，右键打开编辑菜单。触摸：轻点定位光标，拖动单光标手柄微调；长按选词，拖动选区手柄调整，松手自动显示编辑菜单。在已有选区内长按会保留原选区。");
        m.put("demo.input.multilineHelp", "触摸：滑动滚动，长按选词，拖动手柄跨行选字。拖选时显示放大镜，停在边缘可连续选取，松手自动显示编辑菜单。普通滑动到边缘后，剩余滚动交给外层页面。");
        m.put("demo.input.noteSample", "# 欢迎\n你好，世界！ 👩🏽‍💻\n让每一个想法都有舒适的空间。\n\n用鼠标拖动选择这句话。\n开启触摸模式后长按选字。\n拖动手柄调整跨行选区。\n在编辑器内上下滑动。\nCtrl/Cmd+A 可全选。\nCtrl/Cmd+Z 可撤销编辑。\n试试彩色表情：👨‍👩‍👧‍👦 🇨🇳\n笔记到这里结束。");
        m.put("demo.alert.savedTitle", "更改已保存"); m.put("demo.alert.savedDescription", "项目内容已更新。");
        m.put("demo.alert.reviewTitle", "请检查设置"); m.put("demo.alert.reviewDescription", "继续之前，请检查部署设置。");
        m.put("demo.alert.dismissed", "通知已关闭");
        m.put("demo.empty.title", "这里还没有内容"); m.put("demo.empty.description", "创建一个项目，让它出现在此列表中。");
        m.put("demo.empty.create", "创建项目"); m.put("demo.empty.created", "可以开始创建第一个项目了");
        m.put("demo.tree.open", "在编辑器中打开"); m.put("demo.tree.opened", "已打开 {0}");
        m.put("demo.tree.pin", "固定到侧边栏"); m.put("demo.tree.pinned", "已固定到侧边栏"); m.put("demo.tree.unpinned", "已从侧边栏移除");
        m.put("demo.tree.copyPath", "复制路径"); m.put("demo.tree.pathCopied", "路径已复制到剪贴板");
        m.put("demo.tree.expandAll", "全部展开"); m.put("demo.tree.collapseAll", "全部折叠");
        m.put("demo.tree.gestureHelp", "单击选中，使用展开箭头或方向键展开层级；上下拖动浏览。鼠标右键或触摸模式下长按，可打开节点菜单。");
        m.put("file.choose", "选择文件"); m.put("file.chooseFolder", "选择文件夹…");
        m.put("file.open", "选择文件…"); m.put("file.name", "文件名");
        m.put("file.empty", "此文件夹为空"); m.put("file.unavailable", "无法访问此文件夹");
        m.put("file.noLocations", "没有可用位置"); m.put("file.parentUnavailable", "无法访问上级文件夹");
        m.put("file.chooseFolderFirst", "请先选择文件夹"); m.put("file.today", "今天");
        m.put("file.cancel", "取消"); m.put("file.done", "完成"); m.put("file.locations", "位置");
        m.put("file.folderTitle", "选择文件夹"); m.put("file.saveTitle", "保存文件"); m.put("file.openTitle", "打开文件");
        m.put("file.currentFolder", "当前文件夹"); m.put("file.availableLocations", "可用位置");
        m.put("file.filename", "文件名"); m.put("file.itemCount", "{0} 个项目"); m.put("file.itemCount.one", "{0} 个项目");
        m.put("file.up", "上一级"); m.put("file.chooseAction", "选择"); m.put("file.saveAction", "保存"); m.put("file.openAction", "打开");
        m.put("file.noFiles", "没有符合筛选条件的文件"); m.put("file.hidden", "显示隐藏文件");
        m.put("file.search", "搜索文件和文件夹"); m.put("file.folder", "文件夹"); m.put("file.file", "文件");
        m.put("date.chooseTime", "选择时间"); m.put("date.hour", "小时"); m.put("date.minute", "分钟");
        m.put("date.today", "今天"); m.put("date.cancel", "取消"); m.put("date.done", "完成");
        m.put("date.rangeStart", "开始"); m.put("date.rangeEnd", "结束");
        m.put("date.choose", "选择日期和时间"); m.put("date.chooseDate", "选择日期"); m.put("date.keyboardHelp", "使用方向键调整时间");
        m.put("date.second", "秒");
        String[] months = {"一月", "二月", "三月", "四月", "五月", "六月", "七月", "八月", "九月", "十月", "十一月", "十二月"};
        for (int i = 0; i < months.length; i++) m.put("date.month." + (i + 1), months[i]);
        String[] weekdays = {"一", "二", "三", "四", "五", "六", "日"};
        for (int i = 0; i < weekdays.length; i++) m.put("date.weekday." + i, weekdays[i]);
        m.put("action.cancel", "取消"); m.put("action.confirm", "确定"); m.put("action.continue", "继续");
        m.put("empty.heading", "暂无数据"); m.put("empty.description", "这里暂时没有可显示的内容。");
        m.put("file.gridView", "网格视图"); m.put("file.listView", "列表视图");
        m.put("date.previous", "上一页"); m.put("date.next", "下一页");
        m.put("color.choose", "选择颜色"); m.put("color.title", "颜色"); m.put("color.hex", "十六进制");
        m.put("color.editPresets", "编辑预设"); m.put("color.editingPresets", "点选颜色以保存");
        m.put("settings.title", "工作区偏好设置"); m.put("settings.description", "打造符合你习惯的工作区。");
        m.put("settings.appearance", "外观"); m.put("settings.reduceMotion", "减少动画");
        m.put("settings.uiScale", "界面缩放"); m.put("settings.fontScale", "字体缩放");
        m.put("settings.paddingScale", "内边距"); m.put("settings.marginScale", "外边距");
        m.put("settings.gapScale", "间距"); m.put("settings.language", "语言"); m.put("settings.done", "完成");
        m.put("settings.metricsHint", "字体会实时更新。内边距与外边距工具会实时影响应用布局。");
        m.put("chart.series", "系列 {0}"); m.put("chart.cell", "单元格 {0}，{1}"); m.put("chart.more", "另有 {0} 项");
        m.put("graph.editNode", "编辑节点"); m.put("graph.editEdge", "编辑连线");
        m.put("graph.title", "标题"); m.put("graph.description", "说明");
        m.put("graph.addNode", "添加节点"); m.put("graph.newNode", "新节点");
        m.put("graph.delete", "删除"); m.put("graph.duplicate", "创建副本");
        m.put("graph.fit", "适应内容"); m.put("graph.select", "全选");
        m.put("graph.undo", "撤销"); m.put("graph.redo", "重做"); m.put("graph.connect", "连接已选节点");
        m.put("graph.addChild", "添加子节点"); m.put("graph.addSibling", "添加同级节点");
        m.put("graph.fold", "折叠 / 展开"); m.put("graph.addStep", "添加步骤");
        m.put("graph.newIdea", "新想法"); m.put("graph.newWorkflowStep", "新步骤");
        m.put("graph.addRoot", "添加主题"); m.put("graph.collapse", "折叠"); m.put("graph.expand", "展开");
        m.put("graph.addStart", "添加开始"); m.put("graph.addTask", "添加任务"); m.put("graph.addDecision", "添加判断");
        m.put("graph.addEnd", "添加结束"); m.put("graph.addSubprocess", "添加子流程");
        m.put("graph.arrange", "自动布局"); m.put("graph.copy", "复制"); m.put("graph.paste", "粘贴");
        m.put("graph.boxSelect", "框选模式"); m.put("graph.connectFromNode", "从此节点连接");
        m.put("graph.tools", "编辑与视图工具");
        m.put("graph.resetPath", "重置连线路径");
        m.put("graph.promote", "提升分支"); m.put("graph.indent", "缩进分支");
        m.put("graph.moveUp", "向前移动"); m.put("graph.moveDown", "向后移动");
        m.put("graph.makeRoot", "脱离为根主题"); m.put("graph.dropAsChild", "放置为子分支");
        m.put("graph.dropBefore", "插入之前"); m.put("graph.dropAfter", "插入之后");
        m.put("graph.dropRejected", "不能移动到这里");
        m.put("graph.pathHelp", "双击节点或连线进行编辑。拖动端口连接；选中连线后拖动手柄调整路径。空白处拖动框选；空格或鼠标中键拖动画布。右键或长按打开命令菜单。");
        m.put("graph.flowHelp", "双击图形或连线进行编辑。拖动端口连接；选中连线后拖动控制点或中点调整路径。空格或鼠标中键平移；Ctrl/Cmd 加滚轮或双指捏合缩放。");
        m.put("graph.mindMapHelp", "双击或 F2 编辑主题。Tab 添加子主题，Enter 添加同级主题。将分支拖到主题中央可改挂，拖到边缘可排序。Alt 加方向键调整层级；右键或长按打开相同命令。");
        return m;
    }
}
