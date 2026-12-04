package com.lzt841.gdxui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.ObjectMap;
import java.io.BufferedReader;
import java.io.StringReader;

/**
 * Small, self-contained colour emoji renderer used by every custom text widget.
 *
 * <p>The UI toolkit deliberately does not depend on a platform emoji font. Emoji
 * are parsed as grapheme-like clusters and rasterised into a tiny cache on the
 * render thread from a small, shared texture-atlas set. Atlas pages are loaded
 * only when first used, keeping startup free of emoji texture uploads while
 * avoiding a separate GPU texture for every cluster.</p>
 */
public final class UiEmojiRenderer implements Disposable {
    private static final int SIZE = 96;
    private static final String ATLAS_ROOT = "gdxui/emoji/atlas/";
    private static final String ATLAS_INDEX = ATLAS_ROOT + "index.txt";
    private static final int ATLAS_TEXTURE_SIZE = 1024;
    private static final int ATLAS_CELL_SIZE = 76;
    private static final int ATLAS_GUTTER = 2;
    private final ObjectMap<String, AtlasEntry> atlasEntries = new ObjectMap<String, AtlasEntry>();
    private final ObjectMap<Integer, Texture> atlasTextures = new ObjectMap<Integer, Texture>();
    private final ObjectMap<String, Entry> entries = new ObjectMap<String, Entry>();
    private boolean atlasIndexLoaded;
    private boolean disposed;
    private long generation;

    public long generation() { return generation; }

    /** Returns the UTF-16 end index of the next emoji grapheme-like cluster. */
    public static int nextClusterEnd(String text, int start) {
        if (text == null || start < 0 || start >= text.length()) return start;
        int cp = text.codePointAt(start);
        if (!isEmojiBase(cp)) return start;
        int end = start + Character.charCount(cp);
        // Regional indicator flags are a pair of code points.
        if (isRegionalIndicator(cp) && end < text.length()) {
            int second = text.codePointAt(end);
            if (isRegionalIndicator(second)) end += Character.charCount(second);
        }
        while (end < text.length()) {
            int mark = text.codePointAt(end);
            if (isVariationSelector(mark) || isEmojiModifier(mark) || mark == 0x20e3
                || isTag(mark)) {
                end += Character.charCount(mark);
                continue;
            }
            if (mark == 0x200d) {
                int next = end + 1;
                if (next < text.length()) {
                    int joined = text.codePointAt(next);
                    if (isEmojiBase(joined)) {
                        end = next + Character.charCount(joined);
                        continue;
                    }
                }
            }
            break;
        }
        return end;
    }

    public static boolean isEmojiAt(String text, int start) {
        return text != null && start >= 0 && start < text.length()
            && isEmojiBase(text.codePointAt(start));
    }

    /** True for Unicode emoji ranges and the common symbol emoji used in UI copy. */
    public static boolean isEmojiBase(int cp) {
        return (cp >= 0x1f000 && cp <= 0x1faff)
            || (cp >= 0x2600 && cp <= 0x27bf)
            || cp == 0x00a9 || cp == 0x00ae || cp == 0x203c || cp == 0x2049
            || cp == 0x2122 || cp == 0x2139 || cp == 0x3030 || cp == 0x303d
            || cp == 0x3297 || cp == 0x3299;
    }

    private static boolean isVariationSelector(int cp) { return cp == 0xfe0e || cp == 0xfe0f; }
    private static boolean isEmojiModifier(int cp) { return cp >= 0x1f3fb && cp <= 0x1f3ff; }
    private static boolean isRegionalIndicator(int cp) { return cp >= 0x1f1e6 && cp <= 0x1f1ff; }
    private static boolean isTag(int cp) { return cp >= 0xe0020 && cp <= 0xe007f; }

    public boolean hasEmoji(String text) {
        if (text == null) return false;
        for (int i = 0; i < text.length();) {
            if (isEmojiAt(text, i)) return true;
            i += Character.charCount(text.codePointAt(i));
        }
        return false;
    }

    /** Emoji occupies one em by default; joined/flag clusters remain one visual cell. */
    public float advance(String cluster, float size) { return Math.max(0, size); }

    /** Draws a cluster and returns its layout advance. Must be called on the GL thread. */
    public float draw(Batch batch, String cluster, float x, float baseline, float size, float alpha) {
        if (cluster == null || cluster.length() == 0 || size <= 0 || alpha <= 0) return 0;
        Entry entry = entries.get(cluster);
        if (entry == null) {
            entry = new Entry();
            entries.put(cluster, entry);
        }
        if (entry.region == null) createTexture(cluster, entry);
        if (entry.region != null) {
            Color old = batch.getColor();
            float oldR = old.r, oldG = old.g, oldB = old.b, oldA = old.a;
            batch.setColor(1, 1, 1, alpha);
            float side = size * .98f;
            batch.draw(entry.region, x + (size - side) * .02f, baseline - size * .88f,
                side, side);
            batch.setColor(oldR, oldG, oldB, oldA);
        }
        return advance(cluster, size);
    }

    private void createTexture(String cluster, Entry entry) {
        if (disposed) return;
        AtlasEntry atlasEntry = atlasEntry(cluster);
        if (atlasEntry != null) {
            Texture texture = atlasTextures.get(atlasEntry.page);
            if (texture == null) {
                FileHandle page = findFile(ATLAS_ROOT + atlasPageName(atlasEntry.page));
                if (page.exists()) {
                    texture = new Texture(page, false);
                    texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
                    atlasTextures.put(atlasEntry.page, texture);
                }
            }
            if (texture != null) {
                entry.region = new TextureRegion(texture, atlasEntry.x, atlasEntry.y, 72, 72);
                generation++;
                return;
            }
        }
        Texture asset = loadTwemoji(cluster);
        if (asset != null) {
            entry.texture = asset;
            entry.region = new TextureRegion(asset);
            generation++;
            return;
        }
        // A few newly assigned Unicode sequences may not exist in the pinned
        // Twemoji asset set. Keep a deterministic, colour fallback until the
        // application installs a newer asset pack.
        Pixmap pixmap = new Pixmap(SIZE, SIZE, Pixmap.Format.RGBA8888);
        pixmap.setBlending(Pixmap.Blending.SourceOver);
        pixmap.setColor(0, 0, 0, 0); pixmap.fill();
        int first = cluster.codePointAt(0);
        if (first == 0x2764 || first == 0x1f493 || first == 0x1f496 || first == 0x1f497
            || first == 0x1f498 || first == 0x1f499 || first == 0x1f49a || first == 0x1f49b
            || first == 0x1f49c || first == 0x1f49d || first == 0x1f49e || first == 0x1f49f) {
            heart(pixmap);
        } else if (first == 0x1f525) {
            fire(pixmap);
        } else if (first == 0x26a0) {
            warning(pixmap);
        } else if (first == 0x2705 || first == 0x2714) {
            check(pixmap);
        } else if (first == 0x2b50) {
            star(pixmap);
        } else if (first == 0x1f680) {
            rocket(pixmap);
        } else if (first == 0x1f4c1 || first == 0x1f4c2) {
            folder(pixmap);
        } else if (first == 0x1f389) {
            party(pixmap);
        } else if (first == 0x1f44d || first == 0x1f44e) {
            hand(pixmap, first == 0x1f44d);
        } else if (isRegionalIndicator(first)) {
            flag(pixmap, cluster);
        } else if (first >= 0x1f600 && first <= 0x1f64f) {
            face(pixmap, first);
        } else {
            generic(pixmap, first);
        }
        Texture texture = new Texture(pixmap, true);
        texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        entry.texture = texture;
        entry.region = new TextureRegion(texture);
        generation++;
        pixmap.dispose();
    }

    private static Texture loadTwemoji(String cluster) {
        String key = assetKey(cluster);
        FileHandle file = findFile("gdxui/emoji/72x72/" + key + ".png");
        if (!file.exists() && key.indexOf("-fe0f") >= 0) {
            String plain = key.replace("-fe0f", "");
            file = findFile("gdxui/emoji/72x72/" + plain + ".png");
        }
        if (!file.exists()) return null;
        Texture texture = new Texture(file, true);
        texture.setFilter(Texture.TextureFilter.MipMapLinearLinear, Texture.TextureFilter.Linear);
        return texture;
    }

    private AtlasEntry atlasEntry(String cluster) {
        if (!atlasIndexLoaded) loadAtlasIndex();
        String key = assetKey(cluster);
        AtlasEntry result = atlasEntries.get(key);
        if (result == null && key.indexOf("-fe0f") >= 0) result = atlasEntries.get(key.replace("-fe0f", ""));
        return result;
    }

    private void loadAtlasIndex() {
        atlasIndexLoaded = true;
        FileHandle index = findFile(ATLAS_INDEX);
        if (!index.exists()) return;
        try {
            ObjectMap<String, AtlasEntry> parsed = parseAtlasIndex(index.readString("UTF-8"));
            atlasEntries.putAll(parsed);
        } catch (RuntimeException ignored) {
            // A missing or stale atlas should not prevent fallback emoji rendering.
            atlasEntries.clear();
        }
    }

    static ObjectMap<String, AtlasEntry> parseAtlasIndex(String contents) {
        ObjectMap<String, AtlasEntry> parsed = new ObjectMap<String, AtlasEntry>();
        if (contents == null) return parsed;
        try {
            BufferedReader reader = new BufferedReader(new StringReader(contents));
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.length() == 0 || line.charAt(0) == '#') continue;
                String[] fields = line.split("\\s+");
                if (fields.length != 4) throw new IllegalArgumentException("Invalid emoji atlas row");
                int page = Integer.parseInt(fields[1]);
                int x = Integer.parseInt(fields[2]);
                int y = Integer.parseInt(fields[3]);
                if (page < 0 || x < 0 || y < 0 || x + 72 > ATLAS_TEXTURE_SIZE || y + 72 > ATLAS_TEXTURE_SIZE
                    || parsed.containsKey(fields[0])) throw new IllegalArgumentException("Invalid emoji atlas coordinate");
                parsed.put(fields[0], new AtlasEntry(page, x, y));
            }
        } catch (java.io.IOException impossible) {
            throw new IllegalArgumentException(impossible);
        }
        return parsed;
    }

    private static FileHandle findFile(String path) {
        FileHandle file = Gdx.files.internal(path);
        if (!file.exists()) file = Gdx.files.classpath(path);
        return file;
    }

    private static String atlasPageName(int page) {
        return page < 10 ? "emoji-0" + page + ".png" : "emoji-" + page + ".png";
    }

    /** Twemoji's filename is the lower-case hexadecimal code-point sequence. */
    public static String assetKey(String cluster) {
        StringBuilder key = new StringBuilder();
        for (int offset = 0; offset < cluster.length();) {
            int cp = cluster.codePointAt(offset);
            if (key.length() > 0) key.append('-');
            key.append(Integer.toHexString(cp));
            offset += Character.charCount(cp);
        }
        return key.toString();
    }

    private static void face(Pixmap p, int cp) {
        p.setColor(1f, .82f, .18f, 1); p.fillCircle(48, 48, 39);
        p.setColor(.18f, .14f, .10f, 1); p.fillCircle(34, 38, 5); p.fillCircle(62, 38, 5);
        p.setColor(.18f, .14f, .10f, 1);
        if (cp == 0x1f602 || cp == 0x1f62d) { p.fillCircle(27, 39, 4); p.fillCircle(69, 39, 4); }
        if (cp == 0x1f620 || cp == 0x1f621) { line(p, 27, 27, 40, 32, 4); line(p, 69, 27, 56, 32, 4); }
        if (cp == 0x1f60d || cp == 0x1f618) { p.setColor(.9f, .15f, .22f, 1); p.fillCircle(34, 38, 6); p.fillCircle(62, 38, 6); }
        p.setColor(.25f, .12f, .10f, 1);
        if (cp == 0x1f62d || cp == 0x1f622) line(p, 30, 67, 66, 67, 4);
        else line(p, 31, 62, 65, 62, 4);
    }

    private static void heart(Pixmap p) {
        p.setColor(.95f, .12f, .23f, 1); p.fillCircle(34, 37, 19); p.fillCircle(62, 37, 19);
        p.fillTriangle(16, 41, 80, 41, 48, 83);
        p.setColor(1, .55f, .62f, .7f); p.fillCircle(31, 30, 5);
    }
    private static void fire(Pixmap p) {
        p.setColor(.95f, .18f, .05f, 1); p.fillTriangle(48, 6, 84, 78, 12, 78);
        p.setColor(1f, .68f, .08f, 1); p.fillTriangle(49, 26, 69, 76, 29, 76);
        p.setColor(1f, .92f, .35f, 1); p.fillTriangle(49, 43, 59, 76, 39, 76);
    }
    private static void warning(Pixmap p) {
        p.setColor(1f, .72f, .06f, 1); p.fillTriangle(48, 7, 90, 84, 6, 84);
        p.setColor(.18f, .13f, .06f, 1); p.fillRectangle(44, 30, 8, 30); p.fillCircle(48, 72, 5);
    }
    private static void check(Pixmap p) { p.setColor(.18f, .78f, .35f, 1); p.fillCircle(48, 48, 40); p.setColor(Color.WHITE); line(p, 26, 49, 42, 65, 8); line(p, 42, 65, 72, 30, 8); }
    private static void star(Pixmap p) { p.setColor(1f, .72f, .08f, 1); p.fillTriangle(48, 5, 60, 38, 92, 39); p.fillTriangle(92, 39, 67, 58, 76, 91); p.fillTriangle(76, 91, 48, 71, 20, 91); p.fillTriangle(20, 91, 29, 58, 4, 39); p.fillTriangle(4, 39, 36, 38, 48, 5); }
    private static void rocket(Pixmap p) { p.setColor(.82f, .86f, .94f, 1); p.fillCircle(58, 34, 27); p.setColor(.24f, .42f, .82f, 1); p.fillCircle(65, 30, 8); p.setColor(.9f, .15f, .25f, 1); p.fillTriangle(34, 58, 5, 87, 42, 76); p.setColor(1f, .65f, .08f, 1); p.fillTriangle(27, 67, 8, 91, 39, 80); }
    private static void folder(Pixmap p) { p.setColor(.98f, .69f, .12f, 1); p.fillRectangle(9, 25, 78, 53); p.setColor(1f, .78f, .24f, 1); p.fillRectangle(14, 17, 35, 13); }
    private static void party(Pixmap p) { p.setColor(.28f, .58f, .95f, 1); p.fillTriangle(10, 75, 54, 21, 80, 83); p.setColor(1f, .7f, .1f, 1); p.fillCircle(60, 26, 15); p.setColor(.95f, .2f, .3f, 1); p.fillCircle(20, 20, 6); p.fillCircle(82, 43, 6); }
    private static void hand(Pixmap p, boolean up) { p.setColor(1f, .76f, .35f, 1); p.fillCircle(47, 54, 28); p.fillRectangle(30, 30, 35, 32); p.fillRectangle(35, 12, 10, 30); p.fillRectangle(48, 20, 10, 29); if (!up) { p.setColor(.8f, .5f, .22f, 1); line(p, 29, 63, 67, 63, 4); } }
    private static void flag(Pixmap p, String cluster) { int cp = cluster.codePointAt(0); float r = ((cp - 0x1f1e6) % 3) / 3f; p.setColor(.9f, .15f + r * .3f, .2f, 1); p.fillCircle(48, 48, 39); p.setColor(1, 1, 1, .85f); p.fillRectangle(19, 39, 58, 8); }
    private static void generic(Pixmap p, int cp) { p.setColor(.35f, .62f, .92f, 1); p.fillCircle(48, 48, 39); p.setColor(1f, .8f, .18f, 1); p.fillCircle(34, 35, 7); p.fillCircle(62, 35, 7); p.setColor(.12f, .2f, .35f, 1); line(p, 29, 65, 67, 65, 5); }
    private static void line(Pixmap p, int x1, int y1, int x2, int y2, int width) {
        p.drawLine(x1, y1, x2, y2);
        int radius = Math.max(1, width / 2);
        p.fillCircle(x1, y1, radius); p.fillCircle(x2, y2, radius);
    }

    @Override public void dispose() {
        if (disposed) return;
        disposed = true;
        for (Texture texture : atlasTextures.values()) texture.dispose();
        atlasTextures.clear();
        for (Entry entry : entries.values()) if (entry.texture != null) entry.texture.dispose();
        entries.clear();
        atlasEntries.clear();
    }

    static final class AtlasEntry {
        final int page, x, y;
        AtlasEntry(int page, int x, int y) { this.page = page; this.x = x; this.y = y; }
    }

    private static final class Entry {
        Texture texture;
        TextureRegion region;
    }
}
