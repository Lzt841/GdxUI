package com.lzt841.gdxui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Application;
import com.badlogic.gdx.files.FileHandle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Local-user-data browser for desktop and other backends that expose local files. */
public final class GdxLocalFileSystemAdapter implements UiFileSystemAdapter {
    @Override public List<Entry> roots() {
        if (Gdx.files == null) return Collections.emptyList();
        FileHandle root = Gdx.files.local("");
        List<Entry> result = new ArrayList<Entry>();
        addUnique(result, new Entry(root.name().isEmpty() ? "User files" : root.name(), root.path(), Kind.DIRECTORY));
        // Desktop users expect the familiar locations shown by native choosers.
        // They are offered only when they exist; mobile and HTML backends keep
        // the app-scoped local root and never assume a host file system.
        if (Gdx.app != null && Gdx.app.getType() == Application.ApplicationType.Desktop) {
            FileHandle home = Gdx.files.external("");
            if (home != null) {
                addDirectory(result, "Home", home);
                addDirectory(result, "Desktop", home.child("Desktop"));
                addDirectory(result, "Documents", home.child("Documents"));
                addDirectory(result, "Downloads", home.child("Downloads"));
                addDirectory(result, "Pictures", home.child("Pictures"));
                addDirectory(result, "Music", home.child("Music"));
                addDirectory(result, "Videos", home.child("Videos"));
            }
            FileHandle working = Gdx.files.absolute("");
            if (working != null) addDirectory(result, "Working directory", working);
        }
        return result;
    }

    private static void addDirectory(List<Entry> result, String name, FileHandle directory) {
        if (directory != null && directory.exists() && directory.isDirectory()) addUnique(result,
            new Entry(name, directory.path(), Kind.DIRECTORY));
    }
    private static void addUnique(List<Entry> result, Entry candidate) {
        for (Entry existing : result) if (existing.path.equals(candidate.path)) return;
        result.add(candidate);
    }

    @Override public List<Entry> list(String path) {
        if (Gdx.files == null) return Collections.emptyList();
        FileHandle directory = Gdx.files.absolute(path == null || path.isEmpty() ? "." : path);
        if (!directory.exists()) directory = Gdx.files.local(path == null ? "" : path);
        if (!directory.exists() || !directory.isDirectory()) return Collections.emptyList();
        FileHandle[] children = directory.list();
        List<Entry> result = new ArrayList<Entry>(children.length);
        for (FileHandle child : children) result.add(new Entry(child.name(), child.path(),
            child.isDirectory() ? Kind.DIRECTORY : Kind.FILE));
        Collections.sort(result, new Comparator<Entry>() {
            @Override public int compare(Entry left, Entry right) {
                if (left.kind != right.kind) return left.kind == Kind.DIRECTORY ? -1 : 1;
                return left.name.compareToIgnoreCase(right.name);
            }
        });
        return result;
    }

    @Override public String parent(String path) {
        if (path == null || path.isEmpty()) return null;
        FileHandle handle = Gdx.files.absolute(path);
        if (!handle.exists()) handle = Gdx.files.local(path);
        FileHandle parent = handle.parent();
        return parent == null || parent.path().equals(handle.path()) ? null : parent.path();
    }
}
