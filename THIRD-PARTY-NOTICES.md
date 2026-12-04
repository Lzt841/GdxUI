# Third-party notices

This document records the third-party resources and major library dependencies used by GdxUI. Each upstream license applies to its own material. GdxUI currently has no root project license file; this document does not assign a license to GdxUI's original source code.

## Resources included in the repository and core library

| Resource | Included files | Upstream license and source |
| --- | --- | --- |
| Inter | `ui/src/main/resources/gdxui/fonts/inter-regular*`, `inter-medium*`; regeneration sources in `tools/font-source/` | SIL Open Font License 1.1. Copyright 2020 The Inter Project Authors. Complete notice: [`Inter-OFL.txt`](ui/src/main/resources/gdxui/fonts/Inter-OFL.txt). Source: [Inter on Google Fonts](https://github.com/google/fonts/tree/main/ofl/inter). |
| JetBrains Mono | `ui/src/main/resources/gdxui/fonts/jetbrains-mono*`; regeneration source in `tools/font-source/` | SIL Open Font License 1.1. Copyright 2020 The JetBrains Mono Project Authors. Complete notice: [`JetBrainsMono-OFL.txt`](ui/src/main/resources/gdxui/fonts/JetBrainsMono-OFL.txt). Source: [JetBrains Mono on Google Fonts](https://github.com/google/fonts/tree/main/ofl/jetbrainsmono). |
| Noto Sans SC | `ui/src/main/resources/gdxui/fonts/noto-*`; regeneration sources in `tools/font-source/` | SIL Open Font License 1.1. Included notice credits Copyright 2014–2021 Adobe, with Reserved Font Name “Source”. Complete notice: [`NotoSansSC-OFL.txt`](ui/src/main/resources/gdxui/fonts/NotoSansSC-OFL.txt). Source: [Noto Sans SC on Google Fonts](https://github.com/google/fonts/tree/main/ofl/notosanssc). |
| Twemoji raster artwork, package `@sableclient/twemoji-assets` 17.0.5 | Source PNGs in `tools/emoji-source/twemoji-17.0.5/72x72/`; generated atlas pages and index in `ui/src/main/resources/gdxui/emoji/atlas/` | Creative Commons Attribution 4.0 International, CC BY 4.0. Copyright 2025 Twitter, Inc and other contributors, as recorded in the existing [artwork attribution](ui/src/main/resources/gdxui/emoji/LICENSE.txt). Source package: [npm package version 17.0.5](https://www.npmjs.com/package/@sableclient/twemoji-assets/v/17.0.5); [upstream repository](https://git.sable.moe/SableClient/twemoji). Complete license: [`CC-BY-4.0.txt`](ui/src/main/resources/gdxui/emoji/CC-BY-4.0.txt), obtained from [Creative Commons](https://creativecommons.org/licenses/by/4.0/legalcode.txt). |

GdxUI generates static font instances and bitmap font atlases from the font sources. Emoji artwork is repacked into atlas pages with extruded edges by `tools/EmojiAtlasBaker.java`; individual artwork is not redrawn. The resource license and attribution files are distributed beside the generated resources. `assets/gdxui/` is the showcase's generated copy of those resources.

## Major library dependencies

These are separate Gradle/Maven dependencies, rather than relicensed GdxUI source. Applications resolve the optional adapters' dependencies through their published POMs. The runnable showcase also packages desktop runtime dependencies; their original license and notice files must accompany binary redistributions.

| Dependency | Used by | License and authoritative source |
| --- | --- | --- |
| libGDX 1.14.0, including its Java backends and extensions | `ui`, platform adapters and showcase launchers | Apache License 2.0. [Version 1.14.0 license](https://github.com/libgdx/libgdx/blob/1.14.0/LICENSE). |
| `com.github.Lzt841:gdx-code-editor:v1.5.2` | `ui-editor` | Apache License 2.0. [Version v1.5.2 license](https://github.com/Lzt841/gdx-code-editor/blob/v1.5.2/LICENSE). |
| CommonMark Java 0.21.0 and its GFM table, strikethrough and task-list extensions | `ui-markdown-commonmark` | BSD 2-Clause. Copyright 2015 Atlassian Pty Ltd. [Version 0.21.0 license](https://github.com/commonmark/commonmark-java/blob/commonmark-parent-0.21.0/LICENSE.txt). |
| Apache Batik 1.20 | `ui-svg-batik` | Apache License 2.0. [Batik license page](https://xmlgraphics.apache.org/batik/license.html); [version 1.20 published POM](https://repo.maven.apache.org/maven2/org/apache/xmlgraphics/batik/1.20/batik-1.20.pom). Batik's own third-party components retain the licenses listed in its distribution. |
| AndroidSVG 1.4 | `ui-svg-android` | Apache License 2.0. [Upstream license](https://github.com/BigBadaboom/androidsvg/blob/master/LICENSE); [version 1.4 published POM](https://repo.maven.apache.org/maven2/com/caverock/androidsvg-aar/1.4/androidsvg-aar-1.4.pom). |
| AndroidX Core 1.15.0 | `ui-android` | Apache License 2.0. [AndroidX license](https://github.com/androidx/androidx/blob/androidx-main/LICENSE.txt). |
| MobiVM RoboVM runtime and CocoaTouch 2.3.23 | `ui-ios` | Apache License 2.0, as declared in the [runtime's published POM](https://repo.maven.apache.org/maven2/com/mobidevelop/robovm/robovm-rt/2.3.23/robovm-rt-2.3.23.pom). The runtime distribution can contain additional third-party notices. |

The upstream distributions also include transitive libraries and native components, including LWJGL and FreeType. Their individual notices and licenses remain applicable. This list of major dependencies does not replace the license and notice files shipped by each upstream artifact.
