# Published-library consumer verification

This is an independent Gradle build, with no project dependencies or composite
build substitution. It compiles actual public API calls against all nine GdxUI
publications and resolves each platform's complete runtime dependency graph.
The desktop consumer compiles all thirty components and layouts introduced in
1.2.0, alongside the 1.3.0 Android back navigation API, earlier APIs, asynchronous
file reads, batched tree updates and Emoji resource diagnostics. Android and iOS compile representative portable
controls through their platform adapters' transitive core dependency.
The source classes are compile-only: verification never starts a window, creates
GL resources, launches RoboVM, or requires an Android emulator.

Run from the repository root using its wrapper. Java 17 or newer and Android SDK
platform 35 are required; set `ANDROID_HOME` or provide an ignored
`tools/release-consumer/local.properties` containing `sdk.dir`.

```powershell
.\gradlew.bat -p tools/release-consumer verifyReleaseConsumer '-PreleaseVersion=v1.3.0'
```

The default group is `com.github.Lzt841.GdxUI`, with modules resolved exclusively
from JitPack. `mavenLocal()` is deliberately absent. To verify a local staging
repository before publishing, pass its absolute path or a repository URL:

```powershell
.\gradlew.bat -p tools/release-consumer verifyReleaseConsumer `
  '-PreleaseVersion=v1.3.0' `
  '-PpublicationRepository=D:\Project\GdxUI\build\release-repository'
```

For `jitpack.io`, verification uses Maven POM metadata and ignores Gradle metadata
redirection, matching the README's repository configuration. JitPack currently
rewrites source/Javadoc classifier URLs in generated `.module` files; the actual
classifier JARs are present. Local staging repositories retain Gradle metadata
resolution so the original publication variants are also checked.

`'-PreleaseGroup=...'` supports a fork's JitPack group. All GdxUI modules are pinned
to the selected repository; a missing module cannot silently fall back to a
previous local or remote build. The independent upstream code editor remains
resolvable from JitPack. No direct libGDX, LWJGL3, RoboVM, or upstream editor
dependency is added to conceal missing transitive API dependencies.

`desktop` covers `ui`, `ui-editor`, `ui-freetype`, `ui-lwjgl3`,
`ui-markdown-commonmark`, and `ui-svg-batik`; `ios` covers `ui-ios`; `android`
covers `ui-android` and `ui-svg-android`, plus the portable FreeType and Markdown
adapters. Successful verification writes resolved coordinates to
`tools/release-consumer/build/reports/release-consumer.txt`.

Verification also requires the exact expected GdxUI module set on each platform,
so a desktop adapter leaking into a mobile dependency graph fails the check.
All eighteen source/Javadoc classifier JARs are resolved independently, opened
as ZIP archives and checked for Java sources or the Javadoc index. Missing or
empty documentation attachments fail the same verification task. No published
artifacts are substituted with source-project outputs.
