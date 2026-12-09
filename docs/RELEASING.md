# Release process

GdxUI publishes library artifacts from the `Lzt841/GdxUI` GitHub repository through JitPack. The current release version is `1.5.0`, tagged `v1.5.0`; all earlier distributed tags, including `v1.4.0`, are preserved. These instructions describe the required process; a configuration file or local publication alone is not evidence that the remote JitPack build succeeded.

## Artifacts and coordinates

Use the exact Git tag as the dependency version:

```gradle
repositories {
    google() // Required by the Android adapters.
    mavenCentral()
    maven {
        url 'https://jitpack.io'
        metadataSources {
            mavenPom()
            artifact()
            ignoreGradleMetadataRedirection()
        }
    }
}
dependencies {
    implementation 'com.github.Lzt841.GdxUI:ui:v1.5.0'
}
```

| Module/artifact ID | Main artifact |
| --- | --- |
| `ui` | JAR |
| `ui-editor` | JAR |
| `ui-freetype` | JAR |
| `ui-lwjgl3` | JAR |
| `ui-markdown-commonmark` | JAR |
| `ui-svg-batik` | JAR |
| `ui-android` | release AAR |
| `ui-svg-android` | release AAR |
| `ui-ios` | JAR |

All nine use group `com.github.Lzt841.GdxUI` and provide POM, sources and Javadoc artifacts. Internal dependencies must point at the same group, module artifact ID and tag version. Keep showcase applications out of Maven publication. Applications should select platform modules individually; the complete set is not a suitable single runtime dependency for every platform.

JitPack currently rewrites documentation variant file names in Gradle `.module` metadata: source/Javadoc entries can point to the main JAR while retaining the documentation JAR's size and hashes. The `metadataSources` block above uses the correct Maven POM and classifier artifacts instead. All nine main artifacts and all eighteen source/Javadoc artifacts were downloaded and archive-checked for `v1.0.0`; its generated remote `.module` files retain this upstream limitation. Keep this compatibility setting until the remote metadata is verified to preserve classifier names.

See [JitPack issue #8128](https://github.com/jitpack/jitpack.io/issues/8128) for the classifier rewrite and [Gradle's metadata source configuration](https://docs.gradle.org/current/userguide/supported_metadata_formats.html#sec:supported_metadata_sources) for the POM compatibility option.

## Prepare and validate

Use JDK 17 and the checked-in Gradle wrapper. Full library publication requires Android SDK platform 35 and the corresponding build tools. Configure `ANDROID_HOME` or an untracked `local.properties`; never commit machine paths, credentials, signing files or native signing secrets.

Run Gradle tasks sequentially in this repository to avoid concurrent asset synchronization:

```powershell
.\gradlew.bat :ui:test :ui-editor:test :ui-freetype:test `
  :ui-markdown-commonmark:test :ui-svg-batik:test :ui-lwjgl3:test `
  -PdesktopOnly=true --console=plain --max-workers=1

.\gradlew.bat publishToMavenLocal -PlibraryOnly=true `
  '-Pgroup=com.github.Lzt841.GdxUI' '-Pversion=v1.5.0' `
  --console=plain --max-workers=1

.\gradlew.bat :lwjgl3:jar -PdesktopOnly=true `
  --console=plain --max-workers=1
```

`-PlibraryOnly=true` configures reusable modules without the desktop, Android, iOS or GWT showcase applications. The iOS library is compiled as Java code; publishing it does not require building a signed native iOS application. `-PdesktopOnly=true` is useful for desktop checks but omits mobile libraries and therefore is not the complete release publication command.

Inspect the local Maven output for all nine modules: main JAR/AAR, sources, Javadoc, POM and internal dependency coordinates. Validate platform-specific dependencies as separate consumers. An isolated consumer without `mavenLocal()` must also resolve the released artifacts from JitPack after the remote build completes. Test resolution with a fresh Gradle user home to avoid a previous local publication masking missing remote files.

The independent [release consumer](../tools/release-consumer/README.md) compiles desktop, Android and iOS API calls and resolves all nine modules without source-project substitution. After publishing locally, run it against the local repository; omit `publicationRepository` to verify JitPack:

```powershell
.\gradlew.bat -p tools/release-consumer verifyReleaseConsumer `
  '-PreleaseVersion=v1.5.0' `
  '-PpublicationRepository=C:/Users/YOUR_USER/.m2/repository' `
  --console=plain --max-workers=1
```

Update `projectVersion`, the changelog and README examples together. The release tag retains the `v` prefix in JitPack coordinates. Verify any advertised downloadable showcase archive by launching it before attaching it to GitHub Releases. Native desktop bundles, Android APKs and iOS IPAs are separate outputs; do not describe an unsigned Java showcase JAR as a signed native installer.

Update the showcase footer version in `ComponentGallery` and run the distributable checks from an empty working directory:

```powershell
.\gradlew.bat -I tools/performance-verification.gradle `
  -I tools/packaged-showcase-qa.gradle :lwjgl3:packagedShowcaseQa `
  :lwjgl3:packagedComponentExpansionQa -PdesktopOnly=true --max-workers=1
```

These tasks resolve application classes and runtime assets only from the packaged showcase JAR. The second runs all 318 component captures at 320×640. Audit all 45 Maven files locally, inside the downloadable library ZIP, and remotely with [verify-release-artifacts.py](../tools/VERIFY_RELEASE_ARTIFACTS.md); the independent consumer additionally verifies all eighteen documentation classifiers. Use `tools/package-release.ps1` to preserve the complete Maven paths when creating a release archive. The original `v1.4.0` library ZIP flattened those paths and should not be used as a Maven repository. Its published tag and assets are preserved. The [1.5.0 release notes](RELEASE_1_5.md) describe the current release scope; the [1.4.1 verification record](RELEASE_1_4_1.md), the [1.4 record](RELEASE_1_4.md), [1.3 record](RELEASE_1_3.md) and [1.2 record](RELEASE_1_2.md) retain preceding evidence and platform limits.

## Publish GitHub and JitPack

1. Review the initial tracked file list and ignore rules. Keep generated build directories, caches, local SDK configuration, diagnostics and temporary source assets out of the repository. Preserve runtime font/emoji resources and their bundled license notices.
2. Push the reviewed source commit to `Lzt841/GdxUI` and wait for the applicable build checks. Create the annotated `v1.5.0` tag on that validated commit and push it.
3. Create a GitHub Release for that exact tag, using the `1.5.0` changelog entry and the actual validation results as release notes. Upload only verified distributable artifacts and their checksums.
4. Request the tagged build on JitPack. Follow the build status and log until it succeeds or reports an actionable failure; merely sending a build request is not successful publication.
5. Resolve all nine module POMs and their main artifacts from JitPack. Resolve Java and Android consumers separately so platform variant selection is exercised, and check that cross-module POM dependencies use `v1.5.0`.
6. Record the Git commit, tag, GitHub Release, JitPack build status and dependency-resolution result in the release notes or release evidence. If a remote build fails, fix the configuration before publishing a new tag; avoid changing an already distributed release tag.

GitHub credentials belong in the host credential manager or the CI secret store. JitPack builds public source from the Git tag; a local Gradle cache and workstation-specific SDK settings cannot be prerequisites for reproducing the build.

## Licenses and platform limits

Retain the third-party notices shipped with fonts, emoji and optional integrations. A dependency's license does not assign that license to GdxUI's own sources; project-wide licensing must be chosen by the project owner. Do not invent a project license in generated POM metadata.

Describe actual validation precisely. JVM tests and framebuffer captures cover their documented fixtures, not every Android keyboard, desktop window manager or native iOS device. The native iOS application still needs macOS/Xcode, and the web showcase needs its own GWT/browser checks. Current platform details are in [MOBILE_INPUT.md](MOBILE_INPUT.md), [WINDOWS.md](WINDOWS.md), [SVG.md](SVG.md) and [UI_PERFORMANCE.md](UI_PERFORMANCE.md).
