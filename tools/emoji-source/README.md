# Emoji atlas assets

The UI runtime ships a small set of 1024x1024 atlas pages instead of thousands
of individual emoji textures. The source art is the 72x72 PNG set from
`@sableclient/twemoji-assets` 17.0.5 (CC BY 4.0), recorded in
`ui/src/main/resources/gdxui/emoji/LICENSE.txt`.

The pinned source PNGs are kept under `tools/emoji-source/twemoji-17.0.5/72x72`
for reproducible rebuilds. Run:

```powershell
java tools/EmojiAtlasBaker.java tools/emoji-source/twemoji-17.0.5/72x72 ui/src/main/resources/gdxui/emoji/atlas
.\gradlew syncUiAssets
```

The atlas baker sorts source names before packing so the index and page
coordinates are deterministic. It writes `index.txt` plus numbered pages with
two pixels of edge extrusion around each 72px image. Pages are loaded on first
use, so creating `UiFonts` or `UiEmojiRenderer` does not upload emoji textures.
