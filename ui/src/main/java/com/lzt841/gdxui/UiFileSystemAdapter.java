package com.lzt841.gdxui;

import java.util.List;

/**
 * Platform/application file access used by {@code UiFilePicker}. Calls are
 * synchronous on the UI thread unless the application explicitly configures
 * the picker's read executor. With that opt-in, roots, list and parent are
 * called on the supplied executor; the adapter must support that threading
 * policy and must not access GL resources or Scene2D actors.
 */
public interface UiFileSystemAdapter {
    enum Kind { FILE, DIRECTORY }

    /** Immutable display record; paths are opaque to the picker and adapter-specific. */
    final class Entry {
        public final String name;
        public final String path;
        public final Kind kind;

        public Entry(String name, String path, Kind kind) {
            if (path == null || kind == null) throw new IllegalArgumentException("File path and kind are required");
            this.name = name == null ? path : name;
            this.path = path;
            this.kind = kind;
        }
    }

    /** Available top-level locations, for example app data or user Documents. */
    List<Entry> roots();

    /** Lists immediate children of an opaque path. */
    List<Entry> list(String path);

    /** Returns the parent path, or null when {@code path} is a root. */
    String parent(String path);
}
