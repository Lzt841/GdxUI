# Font assets

GdxUI ships **Inter**, **JetBrains Mono**, and **Noto Sans SC**, all licensed
under the SIL Open Font License 1.1. Original licenses are alongside the
generated atlases in `ui/src/main/resources/gdxui/fonts/`.

Original font sources:

- Inter: https://github.com/google/fonts/tree/main/ofl/inter
- JetBrains Mono: https://github.com/google/fonts/tree/main/ofl/jetbrainsmono
- Noto Sans SC: https://github.com/google/fonts/tree/main/ofl/notosanssc

The source `.ttf` files here are for regeneration only. Java AWT is used by the
offline utilities and is never referenced by the application/library.

From the project root, with JDK 17:

```powershell
java tools/FontBaker.java tools/font-source/Inter-Regular.ttf ui/src/main/resources/gdxui/fonts inter-regular
java tools/FontBaker.java tools/font-source/Inter-Medium.ttf ui/src/main/resources/gdxui/fonts inter-medium
java tools/FontBaker.java tools/font-source/JetBrainsMono.ttf ui/src/main/resources/gdxui/fonts jetbrains-mono
java tools/CjkFontBaker.java tools/font-source/NotoSansSC-Regular.ttf ui/src/main/resources/gdxui/fonts
```

Atlases use 32px source glyphs and linear filtering, suited for the default
12–24 logical pixel UI. The Latin sets cover Basic Latin, Latin-1, and Latin
Extended-A, plus available UI symbols. The default fonts use **incremental CJK**:
the first frame loads only the three Latin atlases. When a GB2312 Han character,
Chinese punctuation, or fullwidth form is drawn, `UiFonts` queues its Noto Sans
SC page; `UiApplication` calls `fonts.update()` once per frame and uploads at
most one 1024×1024 page by default. Nine page PNGs are shared by all font
styles, keeping first-frame memory light and avoiding duplicate pages. Coverage
is GB2312, not every Unicode character; rare supplementary-plane characters
require a custom font. `UiFonts(BitmapFont,BitmapFont,BitmapFont,...)` allows
app-specific typefaces.

Inter Regular/Medium are static instances at optical size 14 and weights 400/500.
AWT does not consistently select variable weights, so static instances provide
consistent typography. To recreate them from `Inter.ttf`, install the build-only
Python `fonttools` package and run `python tools/instantiate-fonts.py`.

The GB2312 set is decoded as two-byte GB2312 using `CharsetDecoder` and emitted
as UTF-16 BMP code units. All included CJK characters are inside the BMP. The
`CjkFontBaker` utility emits nine independent 1024px pages, one BMFont file per
page, and `noto-sc-index.txt` mapping code points to pages. `UiFonts` clones
loaded page glyphs into regular, medium, mono, and editor fonts on the render
thread; CJK advances become a full em in JetBrains Mono for editor alignment.
`requestGlyph(int)` can proactively queue a page, and `maxPagesPerUpdate` bounds
per-frame texture uploads. The GL/render thread creates all textures on desktop,
Android, iOS, and GWT; no worker thread or native font library is used.

For a custom source font, pass `regular` as the fourth argument to
`FontBaker.java` and a UTF-8 file with extra characters as the fifth. Each
generated font retains its own source license.
